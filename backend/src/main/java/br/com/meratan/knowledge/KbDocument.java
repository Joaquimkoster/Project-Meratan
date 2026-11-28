package br.com.meratan.knowledge;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "kb_document")
public class KbDocument {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    public String base;
    public String name;
    public String sha256;
    public int chunks;
    public Instant createdAt;
}