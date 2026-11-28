package br.com.meratan.knowledge;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;

@Component
public class TextExtractor {

    public record Piece(String location, String text) {}

    private static final int SIZE = 1000;
    private static final int OVERLAP = 150;

    public List<Piece> extract(String filename, String contentType, byte[] data) throws IOException {
        String name = filename == null ? "" : filename.toLowerCase();
        if (name.endsWith(".pdf") || "application/pdf".equals(contentType)) return fromPdf(data);
        if (contentType != null && contentType.startsWith("image/"))
            throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Image text extraction is not supported yet");
        return fromText(new String(data, StandardCharsets.UTF_8));
    }

    private List<Piece> fromPdf(byte[] data) throws IOException {
        List<Piece> out = new ArrayList<>();
        try (PDDocument doc = Loader.loadPDF(data)) {
            PDFTextStripper st = new PDFTextStripper();
            for (int p = 1; p <= doc.getNumberOfPages(); p++) {
                st.setStartPage(p);
                st.setEndPage(p);
                String t = st.getText(doc).replaceAll("\\s+", " ").trim();
                for (int i = 0; i < t.length(); i += SIZE - OVERLAP) {
                    out.add(new Piece("page " + p, t.substring(i, Math.min(t.length(), i + SIZE))));
                    if (i + SIZE >= t.length()) break;
                }
            }
        }
        return out;
    }

    private List<Piece> fromText(String text) {
        List<Piece> out = new ArrayList<>();
        String[] lines = text.split("\\R");
        StringBuilder sb = new StringBuilder();
        int start = 1;
        for (int i = 0; i < lines.length; i++) {
            if (sb.length() + lines[i].length() > SIZE && !sb.toString().isBlank()) {
                out.add(new Piece("lines " + start + "–" + i, sb.toString().trim()));
                sb.setLength(0);
                start = i + 1;
            }
            sb.append(lines[i]).append('\n');
        }
        if (!sb.toString().isBlank())
            out.add(new Piece("lines " + start + "–" + lines.length, sb.toString().trim()));
        return out;
    }
}
