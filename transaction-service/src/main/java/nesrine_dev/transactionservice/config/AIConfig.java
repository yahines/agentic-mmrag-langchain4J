package nesrine_dev.transactionservice.config;

import dev.langchain4j.data.document.Document;
import dev.langchain4j.data.document.DocumentParser;
import dev.langchain4j.data.document.loader.FileSystemDocumentLoader;
import dev.langchain4j.data.document.parser.apache.pdfbox.ApachePdfBoxDocumentParser;
import dev.langchain4j.data.document.splitter.DocumentSplitters;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.memory.chat.ChatMemoryProvider;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.Tokenizer;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.rag.content.retriever.ContentRetriever;
import dev.langchain4j.rag.content.retriever.EmbeddingStoreContentRetriever;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.EmbeddingStoreIngestor;
import dev.langchain4j.store.embedding.inmemory.InMemoryEmbeddingStore;
import dev.langchain4j.store.embedding.pgvector.PgVectorEmbeddingStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;

@Configuration
public class AIConfig {

    @Bean
    ChatMemoryProvider chatMemoryProvider(Tokenizer tokenizer) {
//        return chatId -> TokenWindowChatMemory.withMaxTokens(1000, tokenizer);
        return chatId -> MessageWindowChatMemory.withMaxMessages(10);
    }

    @Value("${pgvector.host:localhost}")
    private String pgvectorHost;

    @Bean
    EmbeddingStore<TextSegment> embeddingStore(EmbeddingModel embeddingModel) {
//        return new InMemoryEmbeddingStore<>();
        return PgVectorEmbeddingStore.builder()
                .host(pgvectorHost)
                .port(5432)
                .database("agenticRagDb")
                .user("admin")
                .password("1234")
                .table("data_vs")
                .dimension(embeddingModel.dimension())
                .dropTableFirst(true)
                .build();
    }

    @Bean
    ApplicationRunner loadDocumentToVectorStore(
            ChatLanguageModel chatLanguageModel,
            EmbeddingModel embeddingModel,
            EmbeddingStore embeddingStore,
            Tokenizer tokenizer,
            @Value("classpath:/docs/rapport.txt") Resource textResource,
            @Value("classpath:/docs") Resource folderResource,
            @Value("classpath:/docs/cv_jm.pdf") Resource pdfResource) {
        return args -> {
//          List<Document> documents = FileSystemDocumentLoader.loadDocuments(folderResource.getFile().toPath());
//          EmbeddingStoreIngestor.ingest(documents, embeddingStore);

//          var doc = FileSystemDocumentLoader.loadDocument(pdfResource.getFile().toPath()); // fails in JAR: use getInputStream() instead
            var ingestor = EmbeddingStoreIngestor.builder()
                    .documentSplitter(DocumentSplitters.recursive(1000, 100, tokenizer))
                    .embeddingModel(embeddingModel)
                    .embeddingStore(embeddingStore)
                    .build();
            DocumentParser parser = new ApachePdfBoxDocumentParser();
            Document document = parser.parse(pdfResource.getInputStream());
            ingestor.ingest(document);
//          loadDataIntoVectorStore(pdfResource, tokenizer, chatLanguageModel, ingestor);
        };
    }

    @Bean
    ContentRetriever contentRetriever(EmbeddingModel embeddingModel, EmbeddingStore<TextSegment> embeddingStore ) {
        return EmbeddingStoreContentRetriever.builder()
                .embeddingModel(embeddingModel)
                .embeddingStore(embeddingStore)
               //nombre de chunks les plus proches a recuperer
                .maxResults(2)
                .minScore(0.6)
                .build();
    }
}
