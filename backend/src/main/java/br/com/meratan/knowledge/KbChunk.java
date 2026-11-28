package br.com.meratan.knowledge;

import jakarta.persistence.*;

@Entity
@Table(name = "kb_chunk")
public class KbChunk {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    public Long documentId;
    public String base;
    public String location;
    @Lob public String chunkText;
    @Lob public byte[] embedding;
}