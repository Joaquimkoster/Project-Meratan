package br.com.meratan.knowledge;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class KnowledgeServiceTests {

    private final KbDocumentRepository docs = mock(KbDocumentRepository.class);
    private final KbChunkRepository chunks = mock(KbChunkRepository.class);
    private final OllamaClient ollama = mock(OllamaClient.class);
    private final TextExtractor extractor = mock(TextExtractor.class);
    private final KnowledgeService service = new KnowledgeService(docs, chunks, ollama, extractor);

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "unknown"})
    void rejectsInvalidBasesBeforeReadingOrChangingData(String base) {
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.ingest(base, null));
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.list(base));
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.search(base, "text", 1));
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.delete(base, 1L));
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.deleteBase(base));
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.file(base, 1L));
        verifyNoInteractions(docs, chunks, ollama, extractor);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1})
    void rejectsInvalidLimitsBeforeCallingOllama(int k) {
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.search("knowledge", "text", k));
        verifyNoInteractions(docs, chunks, ollama, extractor);
    }

    @Test
    void rejectsInvalidEmbeddingsBeforeSavingAnyDocument() throws Exception {
        var file = new MockMultipartFile("file", "notes.txt", "text/plain", new byte[] {1});
        when(extractor.extract(anyString(), anyString(), any(byte[].class))).thenReturn(List.of(
                new TextExtractor.Piece("lines 1–2", "first passage"),
                new TextExtractor.Piece("lines 3–4", "second passage")));

        List<List<float[]>> invalidResponses = Arrays.asList(
                null,
                List.of(),
                List.of(new float[] {1}),
                List.of(new float[0], new float[0]),
                Arrays.asList(new float[] {1}, null),
                List.of(new float[] {1}, new float[] {1, 0}));
        for (List<float[]> response : invalidResponses) {
            when(ollama.embed(anyList())).thenReturn(response);
            assertStatus(HttpStatus.BAD_GATEWAY, () -> service.ingest("knowledge", file));
        }
        verifyNoInteractions(docs, chunks);
    }

    @Test
    void rejectsMissingQueryEmbeddingWithoutAccessingTheDatabase() {
        when(ollama.embed(anyList())).thenReturn(List.of());
        assertStatus(HttpStatus.BAD_GATEWAY, () -> service.search("knowledge", "text", 1));
        verifyNoInteractions(docs, chunks);
    }

    @Test
    void reportsStoredEmbeddingsThatNeedReindexing() {
        KbDocument document = document(1L, "notes.txt");
        KbChunk chunk = chunk(document.id, new float[] {1});
        when(ollama.embed(anyList())).thenReturn(List.of(new float[] {1, 0}));
        when(docs.findByBaseOrderByCreatedAtDesc("knowledge")).thenReturn(List.of(document));
        when(chunks.findByBase("knowledge")).thenReturn(List.of(chunk));

        for (byte[] embedding : Arrays.asList(null, new byte[0], new byte[3], chunk.embedding)) {
            chunk.embedding = embedding;
            var error = assertStatus(HttpStatus.CONFLICT,
                    () -> service.search("knowledge", "text", 1));
            assertTrue(error.getReason().contains("Reindex"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"knowledge", "evidence"})
    void returnsTheMostRelevantHitWithinTheRequestedLimit(String base) {
        KbDocument first = document(1L, "relevant.txt");
        KbDocument second = document(2L, "other.txt");
        when(ollama.embed(anyList())).thenReturn(List.of(new float[] {1, 0}));
        when(docs.findByBaseOrderByCreatedAtDesc(base)).thenReturn(List.of(first, second));
        when(chunks.findByBase(base)).thenReturn(List.of(
                chunk(second.id, new float[] {0, 1}), chunk(first.id, new float[] {1, 0})));

        List<KnowledgeService.Hit> hits = service.search(base, "text", 1);

        assertEquals(1, hits.size());
        assertEquals("relevant.txt", hits.get(0).document());
        assertEquals(1.0, hits.get(0).score(), 1e-8);
    }

    @Test
    void storesTheOriginalAndDeletesItWithTheDocument() throws Exception {
        long id = UUID.randomUUID().getMostSignificantBits() & Long.MAX_VALUE;
        Path path = Path.of("kb-files", Long.toString(id));
        byte[] data = "Original content: résumé".getBytes(StandardCharsets.UTF_8);
        var file = new MockMultipartFile("file", "résumé.txt", "text/plain", data);
        when(extractor.extract(anyString(), anyString(), any(byte[].class)))
                .thenReturn(List.of(new TextExtractor.Piece("lines 1–1", "Original content: résumé")));
        when(ollama.embed(anyList())).thenReturn(List.of(new float[] {1, 0}));
        when(docs.save(any(KbDocument.class))).thenAnswer(invocation -> {
            KbDocument d = invocation.getArgument(0);
            d.id = id;
            return d;
        });

        try {
            KbDocument d = service.ingest("knowledge", file);
            when(docs.findById(id)).thenReturn(Optional.of(d));

            assertArrayEquals(data, Files.readAllBytes(path));
            var stored = service.file("knowledge", id);
            assertEquals(path, stored.path());
            assertEquals("résumé.txt", stored.name());
            assertStatus(HttpStatus.NOT_FOUND, () -> service.file("evidence", id));

            service.delete("knowledge", id);
            assertFalse(Files.exists(path));
            verify(chunks).deleteByDocumentId(id);
            verify(docs).delete(d);
        } finally {
            Files.deleteIfExists(path);
        }
    }

    @Test
    void reportsAnOriginalThatWasNotStored() {
        long id = UUID.randomUUID().getMostSignificantBits() & Long.MAX_VALUE;
        KbDocument d = document(id, "old.txt");
        d.base = "knowledge";
        when(docs.findById(id)).thenReturn(Optional.of(d));

        var error = assertStatus(HttpStatus.NOT_FOUND, () -> service.file("knowledge", id));
        assertTrue(error.getReason().contains("Upload it again"));
        assertStatus(HttpStatus.NOT_FOUND, () -> service.file("knowledge", -1L));
    }

    @Test
    void deletingABaseRemovesOriginalsAndAllowsMissingFiles() throws Exception {
        long id = UUID.randomUUID().getMostSignificantBits() & Long.MAX_VALUE;
        Path path = Path.of("kb-files", Long.toString(id));
        KbDocument stored = document(id, "stored.txt");
        KbDocument legacy = document(-1L, "legacy.txt");
        when(docs.findByBaseOrderByCreatedAtDesc("knowledge")).thenReturn(List.of(stored, legacy));

        try {
            Files.writeString(path, "original");
            service.deleteBase("knowledge");
            assertFalse(Files.exists(path));
            verify(docs).delete(stored);
            verify(docs).delete(legacy);
            verify(chunks).deleteByDocumentId(stored.id);
            verify(chunks).deleteByDocumentId(legacy.id);
        } finally {
            Files.deleteIfExists(path);
        }
    }

    private static ResponseStatusException assertStatus(HttpStatus status, Executable action) {
        var error = assertThrows(ResponseStatusException.class, action);
        assertEquals(status, error.getStatusCode());
        return error;
    }

    private static KbDocument document(Long id, String name) {
        KbDocument document = new KbDocument();
        document.id = id;
        document.name = name;
        document.sha256 = "abc123";
        return document;
    }

    private static KbChunk chunk(Long documentId, float[] embedding) {
        KbChunk chunk = new KbChunk();
        chunk.documentId = documentId;
        chunk.location = "lines 1–2";
        chunk.chunkText = "content";
        ByteBuffer bytes = ByteBuffer.allocate(embedding.length * Float.BYTES);
        for (float value : embedding) bytes.putFloat(value);
        chunk.embedding = bytes.array();
        return chunk;
    }
}
