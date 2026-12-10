package nesrine_dev.transactionservice.web;

import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingStore;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
public class VectorStoreController {

    private EmbeddingModel embeddingModel;
    private EmbeddingStore embeddingStore;
    private JdbcTemplate jdbcTemplate;

    public VectorStoreController(EmbeddingModel embeddingModel, EmbeddingStore embeddingStore, JdbcTemplate jdbcTemplate) {
        this.embeddingModel = embeddingModel;
        this.embeddingStore = embeddingStore;
        this.jdbcTemplate = jdbcTemplate;
    }

    // Interroge la table pgvector et retourne tous les documents ingérés (id, contenu, métadonnées)
    @GetMapping("/documents")
    public List<Map<String, Object>> documentList() {
        List<Map<String, Object>> response = this.jdbcTemplate.query("SELECT * FROM public.data_vs", (rs, rowNum) -> {
            Map<String, Object> map = new HashMap<>();
            map.put("embedding_id", rs.getObject("embedding_id"));
            map.put("text", rs.getObject("text"));
            map.put("embedding", rs.getObject("embedding"));
            map.put("metadata", rs.getObject("metadata"));
            return map;
        });
        return response;
    }
    // TODO
    // autre method pour afficher lembedding
    //3h30
}
