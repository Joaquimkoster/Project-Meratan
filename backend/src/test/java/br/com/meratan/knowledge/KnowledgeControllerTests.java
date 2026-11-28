package br.com.meratan.knowledge;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class KnowledgeControllerTests {

    @TempDir
    Path dir;

    @ParameterizedTest
    @ValueSource(strings = {"relatório.PDF", "notas.txt", "dados.csv", "markup.xml"})
    void servesOriginalInlineWithTheExpectedContentType(String name) throws Exception {
        byte[] content = "<script>alert('example')</script>".getBytes(StandardCharsets.UTF_8);
        Path path = Files.write(dir.resolve("original"), content);
        KnowledgeService service = mock(KnowledgeService.class);
        when(service.file("knowledge", 1L)).thenReturn(new KnowledgeService.StoredFile(path, name));
        KnowledgeController controller = new KnowledgeController(service);

        var response = controller.file("knowledge", 1L);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(name.endsWith(".PDF") ? MediaType.APPLICATION_PDF
                : MediaType.parseMediaType("text/plain; charset=UTF-8"), response.getHeaders().getContentType());
        assertEquals("nosniff", response.getHeaders().getFirst("X-Content-Type-Options"));
        var disposition = ContentDisposition.parse(response.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION));
        assertEquals("inline", disposition.getType());
        assertEquals(name, disposition.getFilename());
        try (var stream = response.getBody().getInputStream()) {
            assertArrayEquals(content, stream.readAllBytes());
        }
    }
}
