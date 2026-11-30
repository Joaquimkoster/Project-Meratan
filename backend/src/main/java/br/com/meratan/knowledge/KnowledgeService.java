package br.com.meratan.knowledge;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class KnowledgeService {

    public static final Set<String> BASES = Set.of("knowledge", "evidence");

    public record Hit(String document, String sha256, String location, String text, double score) {}

    private final KbDocumentRepository docs;
    private final KbChunkRepository chunks;
    private final OllamaClient ollama;
    private final TextExtractor extractor;
    private final Path dir = Paths.get("kb-files");

    public KnowledgeService(KbDocumentRepository docs, KbChunkRepository chunks,
                            OllamaClient ollama, TextExtractor extractor) {
        this.docs = docs;
        this.chunks = chunks;
        this.ollama = ollama;
        this.extractor = extractor;
        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            throw new RuntimeException("Could not create kb-files folder", e);
        }
    }

    @Transactional
    public KbDocument ingest(String base, MultipartFile file) throws Exception {
        validateBase(base);
        byte[] data = file.getBytes();
        List<TextExtractor.Piece> pieces =
                extractor.extract(file.getOriginalFilename(), file.getContentType(), data);
        if (pieces.isEmpty())
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "No text found in the file");

        List<float[]> vecs = ollama.embed(
                pieces.stream().map(p -> p.text()).toList());
        validateEmbeddings(vecs, pieces.size());

        KbDocument d = new KbDocument();
        d.base = base;
        d.name = file.getOriginalFilename();
        d.sha256 = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        d.chunks = pieces.size();
        d.createdAt = Instant.now();
        d = docs.save(d);
        Files.write(dir.resolve(d.id.toString()), data);

        List<KbChunk> list = new ArrayList<>();
        for (int i = 0; i < pieces.size(); i++) {
            KbChunk c = new KbChunk();
            c.documentId = d.id;
            c.base = base;
            c.location = pieces.get(i).location();
            c.chunkText = pieces.get(i).text();
            c.embedding = toBytes(vecs.get(i));
            list.add(c);
        }
        chunks.saveAll(list);
        return d;
    }

    public List<KbDocument> list(String base) {
        validateBase(base);
        return docs.findByBaseOrderByCreatedAtDesc(base);
    }

    public List<Hit> search(String base, String query, int k) {
        validateBase(base);
        if (k <= 0)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "k must be greater than zero");

        List<float[]> vecs = ollama.embed(List.of(query));
        validateEmbeddings(vecs, 1);
        float[] q = vecs.get(0);
        Map<Long, KbDocument> byId = docs.findByBaseOrderByCreatedAtDesc(base).stream()
                .collect(Collectors.toMap(d -> d.id, d -> d));
        return chunks.findByBase(base).stream()
                .filter(c -> byId.containsKey(c.documentId))
                .map(c -> {
                    KbDocument d = byId.get(c.documentId);
                    return new Hit(d.name, d.sha256, c.location, c.chunkText,
                                   cosine(q, toFloats(c.embedding)));
                })
                .sorted(Comparator.comparingDouble((Hit hit) -> Objects.requireNonNull(hit).score()).reversed())
                .limit(k)
                .toList();
    }

    @Transactional
    public void delete(String base, Long id) {
        validateBase(base);
        KbDocument d = docs.findById(id)
                .filter(x -> x.base.equals(base))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        chunks.deleteByDocumentId(d.id);
        deleteFile(d.id);
        docs.delete(d);
    }

    @Transactional
    public void deleteBase(String base) {
        validateBase(base);
        for (KbDocument d : docs.findByBaseOrderByCreatedAtDesc(base)) {
            chunks.deleteByDocumentId(d.id);
            deleteFile(d.id);
            docs.delete(d);
        }
    }

    private static void validateBase(String base) {
        if (base == null || !BASES.contains(base))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid base");
    }

    private static void validateEmbeddings(List<float[]> vecs, int expectedCount) {
        if (vecs == null || vecs.size() != expectedCount ||
                vecs.stream().anyMatch(v -> v == null || v.length == 0))
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Invalid embedding response from Ollama");

        int dimensions = vecs.get(0).length;
        if (vecs.stream().anyMatch(v -> v.length != dimensions))
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Ollama embeddings have inconsistent dimensions");
    }

    private static byte[] toBytes(float[] v) {
        ByteBuffer b = ByteBuffer.allocate(v.length * 4);
        for (float x : v) b.putFloat(x);
        return b.array();
    }

    private static float[] toFloats(byte[] bytes) {
        if (bytes == null || bytes.length == 0 || bytes.length % Float.BYTES != 0)
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Invalid stored embedding. Reindex the document");
        FloatBuffer fb = ByteBuffer.wrap(bytes).asFloatBuffer();
        float[] v = new float[fb.remaining()];
        fb.get(v);
        return v;
    }

    private static double cosine(float[] a, float[] b) {
        if (a.length == 0 || a.length != b.length)
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Incompatible embedding dimensions. Reindex the documents using the current model");
        double dot = 0, na = 0, nb = 0;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
            na += a[i] * a[i];
            nb += b[i] * b[i];
        }
        return dot / (Math.sqrt(na) * Math.sqrt(nb) + 1e-9);
    }

    public record StoredFile(Path path, String name) {}

    public StoredFile file(String base, Long id) {
        validateBase(base);
        KbDocument d = docs.findById(id)
                .filter(x -> x.base.equals(base))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        Path p = dir.resolve(d.id.toString());
        if (!Files.exists(p))
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Original file not stored. Upload it again.");
        return new StoredFile(p, d.name);
    }

    private void deleteFile(Long id) {
        try {
            Files.deleteIfExists(dir.resolve(id.toString()));
        } catch (IOException ignored) {}
    }
}
