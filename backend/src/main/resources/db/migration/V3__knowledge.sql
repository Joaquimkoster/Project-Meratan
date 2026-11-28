CREATE TABLE kb_document (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  base        VARCHAR(20)  NOT NULL,
  name        VARCHAR(255) NOT NULL,
  sha256      VARCHAR(64)  NOT NULL,
  chunks      INT          NOT NULL,
  created_at  TIMESTAMP    NOT NULL
);

CREATE TABLE kb_chunk (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  document_id BIGINT NOT NULL REFERENCES kb_document(id) ON DELETE CASCADE,
  base        VARCHAR(20) NOT NULL,
  location    VARCHAR(50),
  chunk_text  CLOB NOT NULL,
  embedding   BLOB NOT NULL
);

CREATE INDEX idx_kb_chunk_base ON kb_chunk(base);
