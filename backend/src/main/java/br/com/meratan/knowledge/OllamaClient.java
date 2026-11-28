package br.com.meratan.knowledge;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import java.util.*;

@Component
public class OllamaClient {

    private final RestClient http;
    private final String embedModel;

    public OllamaClient(@Value("${ollama.url}") String url,
            @Value("${ollama.embed-model}") String embedModel) {
        SimpleClientHttpRequestFactory f = new SimpleClientHttpRequestFactory();
        f.setConnectTimeout(5_000);
        f.setReadTimeout(300_000); 
        this.http = RestClient.builder().baseUrl(url).requestFactory(f).build();
        this.embedModel = embedModel;
    }

    @SuppressWarnings("unchecked")
    public List<float[]> embed(List<String> texts) {
        List<float[]> out = new ArrayList<>();
        for (int i = 0; i < texts.size(); i += 16) { 
            List<String> batch = texts.subList(i, Math.min(i + 16, texts.size()));
            Map<String, Object> resp = http.post().uri("/api/embed")
                    .body(Map.of("model", embedModel, "input", batch))
                    .retrieve().body(Map.class);
            for (List<Number> v : (List<List<Number>>) resp.get("embeddings")) {
                float[] vec = new float[v.size()];
                for (int j = 0; j < vec.length; j++)
                    vec[j] = v.get(j).floatValue();
                out.add(vec);
            }
        }
        return out;
    }
}