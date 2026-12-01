package br.com.meratan.ai;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class ChatServiceTests {
    private final RestClient.Builder local = RestClient.builder().baseUrl("http://ollama.test");
    private final RestClient.Builder cloud = RestClient.builder().baseUrl("https://api.groq.com/openai/v1")
            .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer test-key");
    private final MockRestServiceServer localServer = MockRestServiceServer.bindTo(local).build();
    private final MockRestServiceServer cloudServer = MockRestServiceServer.bindTo(cloud).build();
    private final List<ChatController.Message> messages = List.of(new ChatController.Message("user", "Hello"));

    private ChatService service(String mode, boolean keyPresent) {
        return new ChatService(local.build(), cloud.build(), "local-model", "cloud-model", mode, keyPresent, 400);
    }

    @Test
    void hybridDefaultsToLocalAndAllowsBothProviders() {
        var ai = service("hybrid", true);
        assertEquals("local", ai.resolveProvider(null));
        assertEquals(List.of("local", "cloud"), ai.config().providers());
        assertTrue(ai.config().cloudConfigured());
    }

    @Test
    void localSelectionNeverCallsCloudAndUsesOllamaPayload() {
        localServer.expect(requestTo("http://ollama.test/api/chat"))
                .andExpect(request -> {
                    assertNull(request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION));
                    String body = ((MockClientHttpRequest) request).getBodyAsString();
                    assertTrue(body.contains("\"model\":\"local-model\""));
                    assertTrue(body.contains("\"options\""));
                })
                .andRespond(withSuccess("{\"message\":{\"content\":\"<think>private</think> Local answer\"}}", MediaType.APPLICATION_JSON));

        var reply = service("hybrid", true).reply("local", messages);

        assertEquals(new ChatService.Reply("Local answer", "local", "local-model"), reply);
        localServer.verify();
        cloudServer.verify();
    }

    @Test
    void cloudSelectionUsesGroqAuthorizationAndCompletionPayload() {
        cloudServer.expect(requestTo("https://api.groq.com/openai/v1/chat/completions"))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer test-key"))
                .andExpect(request -> {
                    String body = ((MockClientHttpRequest) request).getBodyAsString();
                    assertTrue(body.contains("\"model\":\"cloud-model\""));
                    assertTrue(body.contains("\"max_completion_tokens\":400"));
                    assertFalse(body.contains("\"options\""));
                    assertFalse(body.contains("\"think\""));
                    assertFalse(body.contains("test-key"));
                })
                .andRespond(withSuccess("{\"choices\":[{\"message\":{\"content\":\"Cloud answer\"}}]}", MediaType.APPLICATION_JSON));

        var reply = service("hybrid", true).reply("cloud", messages);

        assertEquals(new ChatService.Reply("Cloud answer", "cloud", "cloud-model"), reply);
        cloudServer.verify();
        localServer.verify();
    }

    @ParameterizedTest
    @ValueSource(ints = {401, 403, 404, 429, 500})
    void cloudFailureNeverFallsBackOrExposesUpstreamDetails(int status) {
        cloudServer.expect(requestTo("https://api.groq.com/openai/v1/chat/completions"))
                .andRespond(withStatus(HttpStatus.valueOf(status)).body("secret prompt and test-key"));

        var error = assertThrows(ResponseStatusException.class,
                () -> service("hybrid", true).reply("cloud", messages));

        assertEquals(HttpStatus.BAD_GATEWAY, error.getStatusCode());
        assertFalse(error.getReason().contains("secret"));
        assertFalse(error.getReason().contains("test-key"));
        cloudServer.verify();
        localServer.verify();
    }

    @Test
    void missingCloudKeyIsRejectedBeforeAnyRequest() {
        var ai = service("hybrid", false);
        assertFalse(ai.config().cloudConfigured());
        var error = assertThrows(ResponseStatusException.class, () -> ai.reply("cloud", messages));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.getStatusCode());
        assertEquals("local", ai.resolveProvider("local"));
        localServer.verify();
        cloudServer.verify();
    }

    @Test
    void explainsAnOversizedGroqRequestInsteadOfAskingTheUserToWait() {
        cloudServer.expect(requestTo("https://api.groq.com/openai/v1/chat/completions"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).body("Request too large: secret account details"));
        var error = assertThrows(ResponseStatusException.class,
                () -> service("hybrid", true).reply("cloud", messages));
        assertTrue(error.getReason().contains("GROQ_MAX_COMPLETION_TOKENS"));
        assertFalse(error.getReason().contains("secret"));
        cloudServer.verify();
        localServer.verify();
    }

    @Test
    void singleProviderModesRejectTheOtherProvider() {
        assertEquals("cloud", service("cloud", true).resolveProvider(null));
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> service("local", true).resolveProvider("cloud")).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> service("cloud", true).resolveProvider("local")).getStatusCode());
        assertThrows(IllegalArgumentException.class, () -> service("unknown", true));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"choices\":[]}", "{\"choices\":[null]}",
            "{\"choices\":[{\"message\":{\"content\":\"  \"}}]}", "{\"choices\":[{\"message\":{\"content\":42}}]}"})
    void rejectsInvalidProviderResponses(String body) {
        cloudServer.expect(requestTo("https://api.groq.com/openai/v1/chat/completions"))
                .andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
        var error = assertThrows(ResponseStatusException.class,
                () -> service("hybrid", true).reply("cloud", messages));
        assertEquals(HttpStatus.BAD_GATEWAY, error.getStatusCode());
        cloudServer.verify();
        localServer.verify();
    }
}
