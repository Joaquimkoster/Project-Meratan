package br.com.meratan.knowledge;

import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.List;

@RestController
@RequestMapping("/api/kb/{base}")
public class KnowledgeController {

    private final KnowledgeService service;

    public KnowledgeController(KnowledgeService service) {
        this.service = service;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public KbDocument upload(@PathVariable String base, @RequestParam("file") MultipartFile file) throws Exception {
        check(base);
        return service.ingest(base, file);
    }

    @GetMapping
    public List<KbDocument> list(@PathVariable String base) {
        check(base);
        return service.list(base);
    }

    @GetMapping("/search")
    public List<KnowledgeService.Hit> search(@PathVariable String base,
                                             @RequestParam String q,
                                             @RequestParam(defaultValue = "4") int k) {
        check(base);
        return service.search(base, q, k);
    }

    @GetMapping("/{id}/file")
    public ResponseEntity<Resource> file(@PathVariable String base, @PathVariable Long id) throws Exception {
        check(base);
        KnowledgeService.StoredFile f = service.file(base, id);
        boolean pdf = f.name().toLowerCase(Locale.ROOT).endsWith(".pdf");
        return ResponseEntity.ok()
                .contentType(pdf ? MediaType.APPLICATION_PDF
                                 : MediaType.parseMediaType("text/plain; charset=UTF-8"))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.inline().filename(f.name(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(new UrlResource(f.path().toUri()));
    }

    @DeleteMapping("/{id}")
    public void delete(@PathVariable String base, @PathVariable Long id) {
        check(base);
        service.delete(base, id);
    }

    @DeleteMapping
    public void deleteAll(@PathVariable String base) {
        check(base);
        service.deleteBase(base);
    }

    private void check(String base) {
        if (!KnowledgeService.BASES.contains(base))
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Base must be 'knowledge' or 'evidence'");
    }
}
