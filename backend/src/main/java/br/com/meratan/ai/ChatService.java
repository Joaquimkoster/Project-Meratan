package br.com.meratan.ai;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

import br.com.meratan.ai.ChatController.Message;

@Service
public class ChatService {

    public record Config(String defaultProvider, List<String> providers, boolean cloudConfigured) {}
    public record Reply(String content, String provider, String model) {}

    private final RestClient ollama;
    private final RestClient groq;
    private final String localModel;
    private final String cloudModel;
    private final String mode;
    private final boolean cloudConfigured;
    private final int cloudMaxTokens;

    @Autowired
    public ChatService(@Value("${ollama.url}") String localUrl,
                       @Value("${ollama.model}") String localModel,
                       @Value("${groq.url}") String cloudUrl,
                       @Value("${groq.api-key:}") String apiKey,
                       @Value("${groq.model}") String cloudModel,
                       @Value("${ai.mode:hybrid}") String mode,
                       @Value("${groq.max-completion-tokens:400}") int cloudMaxTokens) {
        this(client(localUrl, 300_000).build(),
                client(cloudUrl, 60_000).defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey.trim()).build(),
                localModel, cloudModel, mode, !apiKey.isBlank(), cloudMaxTokens);
    }

    ChatService(RestClient ollama, RestClient groq, String localModel, String cloudModel,
                String mode, boolean cloudConfigured, int cloudMaxTokens) {
        if (!Set.of("local", "cloud", "hybrid").contains(mode))
            throw new IllegalArgumentException("ai.mode must be local, cloud, or hybrid");
        if (cloudMaxTokens <= 0)
            throw new IllegalArgumentException("groq.max-completion-tokens must be greater than zero");
        this.ollama = ollama;
        this.groq = groq;
        this.localModel = localModel;
        this.cloudModel = cloudModel;
        this.mode = mode;
        this.cloudConfigured = cloudConfigured;
        this.cloudMaxTokens = cloudMaxTokens;
    }

    private static RestClient.Builder client(String url, int readTimeout) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5_000);
        factory.setReadTimeout(readTimeout);
        return RestClient.builder().baseUrl(url).requestFactory(factory);
    }

    public Config config() {
        List<String> providers = switch (mode) {
            case "local" -> List.of("local");
            case "cloud" -> List.of("cloud");
            default -> List.of("local", "cloud");
        };
        return new Config(mode.equals("cloud") ? "cloud" : "local", providers, cloudConfigured);
    }

    public String resolveProvider(String requested) {
        String provider = requested == null ? config().defaultProvider() : requested;
        if (!config().providers().contains(provider))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "AI provider is invalid or disabled");
        if (provider.equals("cloud") && !cloudConfigured)
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Groq is not configured. Set GROQ_API_KEY in backend/.env and restart the backend.");
        return provider;
    }

    public Reply reply(String requested, List<Message> messages) {
        String provider = resolveProvider(requested);
        boolean cloud = provider.equals("cloud");
        Map<String, Object> body = cloud
                ? Map.of("model", cloudModel, "messages", messages, "stream", false, "max_completion_tokens", cloudMaxTokens)
                : Map.of("model", localModel, "messages", messages, "stream", false, "think", false,
                        "options", Map.of("num_ctx", 4096, "num_predict", 400, "num_thread", 2, "temperature", 0.2));
        try {
            Map<?, ?> response = (cloud ? groq : ollama).post()
                    .uri(cloud ? "/chat/completions" : "/api/chat")
                    .body(body).retrieve().body(Map.class);
            Object message = response == null ? null : response.get("message");
            if (cloud && response != null && response.get("choices") instanceof List<?> choices
                    && !choices.isEmpty() && choices.getFirst() instanceof Map<?, ?> choice)
                message = choice.get("message");
            if (!(message instanceof Map<?, ?> value) || !(value.get("content") instanceof String content))
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "The selected AI returned an invalid response.");
            String cleaned = content.replaceAll("(?s)<think>.*?</think>", "").trim();
            if (cleaned.isEmpty())
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "The selected AI returned an empty response.");
            return new Reply(cleaned, provider, cloud ? cloudModel : localModel);
        } catch (RestClientResponseException e) {
            // Never return the upstream body, which may contain prompts or credentials.
            String reason = cloud ? switch (e.getStatusCode().value()) {
                case 401, 403 -> "Groq rejected the API key or model access. Check your Groq account settings.";
                case 404 -> "The configured Groq model is unavailable. Check GROQ_MODEL.";
                case 429 -> e.getResponseBodyAsString().contains("Request too large")
                        ? "Groq rejected the response size. Reduce GROQ_MAX_COMPLETION_TOKENS in backend/.env and restart the backend."
                        : "Groq usage limit reached. Wait and try again, or select Local (Ollama).";
                default -> "Groq could not answer (HTTP " + e.getStatusCode().value() + "). Try again or select Local (Ollama).";
            } : "Ollama could not answer. Check the server and installed chat model.";
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, reason);
        } catch (RestClientException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, cloud
                    ? "Could not reach Groq. Check your internet connection or select Local (Ollama)."
                    : "Could not reach Ollama. Check the local AI server.");
        }
    }
}
