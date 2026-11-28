package br.com.meratan.knowledge;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;

public interface KbChunkRepository extends JpaRepository<KbChunk, Long> {
    List<KbChunk> findByBase(String base);

    @Transactional
    void deleteByDocumentId(Long documentId);
}