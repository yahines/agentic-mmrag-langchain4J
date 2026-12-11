package nesrine_dev.transactionservice.config;

import dev.langchain4j.data.document.Document;
import dev.langchain4j.data.document.DocumentSplitter;
import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.document.splitter.DocumentSplitters;
import dev.langchain4j.data.image.Image;
import dev.langchain4j.data.message.ImageContent;
import dev.langchain4j.data.message.TextContent;
import dev.langchain4j.data.message.UserMessage;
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
import dev.langchain4j.store.embedding.pgvector.PgVectorEmbeddingStore;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageTree;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.graphics.PDXObject;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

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
            @Value("classpath:/docs/cv_jm_mm.pdf") Resource pdfResource) {
        return args -> {
//          List<Document> documents = FileSystemDocumentLoader.loadDocuments(folderResource.getFile().toPath());
//          EmbeddingStoreIngestor.ingest(documents, embeddingStore);

//          var doc = FileSystemDocumentLoader.loadDocument(pdfResource.getFile().toPath()); // fails in JAR: use getInputStream() instead

          var ingestor = EmbeddingStoreIngestor.builder()
                    .documentSplitter(DocumentSplitters.recursive(500, 50, tokenizer))
                    .embeddingModel(embeddingModel)
                    .embeddingStore(embeddingStore)
                    .build();

//          // for simple rag
//          DocumentParser parser = new ApachePdfBoxDocumentParser();
//          Document document = parser.parse(pdfResource.getInputStream());
//          ingestor.ingest(document);

            // for mm rag
            loadDataIntoVectorStoreWithMetaData(pdfResource, tokenizer, chatLanguageModel, ingestor);
        };
    }

    /**
     * Multimodal RAG ingestion pipeline for PDF documents.
     *
     * Strategy: PDFBox reads the PDF page by page so we can track which page
     * each chunk came from. For each page we do two passes:
     *   1. TEXT  — extract raw text, split into overlapping chunks (recursive
     *              splitter avoids cutting sentences), embed and store immediately.
     *   2. IMAGES — PDF images are not searchable by an embedding model, so we
     *              ask the vision-capable ChatLanguageModel to describe each image
     *              in natural language. That description becomes a regular text
     *              Document that can be embedded and retrieved like any other chunk.
     *
     * Both passes attach "page" and "type" metadata so the retriever can later
     * cite the source page and distinguish text chunks from image descriptions.
     *
     * We use getInputStream() instead of getFile() so this works inside a JAR
     * (getFile() fails when the resource is bundled inside a Spring Boot fat-jar).
     *
     * Image documents are collected across all pages and ingested in one batch
     * at the end to minimise round-trips to the embedding store.
     */
    private void loadDataIntoVectorStore(Resource pdfResource, Tokenizer tokenizer,
                                         ChatLanguageModel chatLanguageModel,
                                         EmbeddingStoreIngestor embeddingStoreIngestor) throws IOException {

        PDDocument pdDocument = PDDocument.load(pdfResource.getInputStream());
        PDPageTree pdPages = pdDocument.getPages();
        PDFTextStripper pdfTextStripper = new PDFTextStripper();
        int page = 0;
        // Recursive splitter: chunks of 1000 tokens with 100-token overlap to preserve context at boundaries
        DocumentSplitter documentSplitter = DocumentSplitters.recursive(1000, 100, tokenizer);
        List<Document> imagesDocuments = new ArrayList<>();

        for (PDPage pdPage : pdPages) {
            ++page;
            // Restrict the stripper to the current page only before calling getText()
            pdfTextStripper.setStartPage(page);
            pdfTextStripper.setEndPage(page);
            PDResources resources = pdPage.getResources();
            String textContent = pdfTextStripper.getText(pdDocument);

            // PASS 1 — TEXT: embed and store the page text with its page number
            if (!textContent.isBlank()) {
                Document textDoc = Document.from(textContent, Metadata.metadata("page", String.valueOf(page)).put("type", "text"));
                // ingestor handles splitting + embedding internally
                embeddingStoreIngestor.ingest(textDoc);
            }

            // PASS 2 — IMAGES: iterate over all XObjects embedded in the page resources
            for (var name : resources.getXObjectNames()) {
                PDXObject pdxObject = resources.getXObject(name);
                if (pdxObject instanceof PDImageXObject pdImage) {
                    // Render the image to PNG bytes, then encode as base64 for the vision API

                    ByteArrayOutputStream baos = new ByteArrayOutputStream();
                    ImageIO.write(pdImage.getImage(), "PNG", baos);
                    String base64 = Base64.getEncoder().encodeToString(baos.toByteArray());

                    // Send the image to GPT-4o vision: the natural-language description
                    // is what gets embedded — images themselves cannot be embedded directly
                    UserMessage userMessage = UserMessage.from(
                            ImageContent.from(base64, "image/png"),
                            TextContent.from("Décris cette image en détail pour un système RAG multimodal.")
                    );

                    String description = chatLanguageModel.generate(userMessage).content().text();
                    System.out.println(description);

                    imagesDocuments.add(Document.from(
                            description,
                            Metadata.metadata("page", String.valueOf(page)).put("type", "image"))
                    );
                }
            }
        }

        // Batch-ingest all image descriptions after the loop (one embedding call per document)
        if (!imagesDocuments.isEmpty()) {
            embeddingStoreIngestor.ingest(imagesDocuments);
        }
        pdDocument.close();
    }

    private void loadDataIntoVectorStoreWithMetaData(Resource pdfResource,
                                                     Tokenizer tokenizer,
                                                     ChatLanguageModel chatLanguageModel,
                                                     EmbeddingStoreIngestor embeddingStoreIngestor
    ) throws IOException {

        PDDocument pdDocument = PDDocument.load(pdfResource.getInputStream());
        PDPageTree pdPages = pdDocument.getPages();
        PDFTextStripper pdfTextStripper = new PDFTextStripper();
        int index = 0;
        int page = 0;
        DocumentSplitter documentSplitter = DocumentSplitters.recursive(1000, 100, tokenizer);
        List<Document> imagesDocuments = new ArrayList<>();
        new java.io.File("images").mkdirs();
        for (PDPage pdPage : pdPages) {
            ++page;
            pdfTextStripper.setStartPage(page);
            pdfTextStripper.setEndPage(page);
            PDResources resources = pdPage.getResources();
            List<String> media = new ArrayList<>();
            String textContent = pdfTextStripper.getText(pdDocument);
            List<Document> documentList = new ArrayList<>();
            for (var name : resources.getXObjectNames()) {
                PDXObject pdxObject = resources.getXObject(name);
                if (pdxObject instanceof PDImageXObject pdImage) {
                    ++index;
                    BufferedImage image = pdImage.getImage();
                    String imagePath = "images/page_" + page + "_im_" + index + ".png";
                    media.add(imagePath);
                    FileOutputStream fileOutputStream = new FileOutputStream(imagePath);
                    ImageIO.write(image, "png", fileOutputStream);
                    ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();
                    ImageIO.write(image, "png", byteArrayOutputStream);
                    byte[] imageBytes = byteArrayOutputStream.toByteArray();
                    String imageBase64 = Base64.getEncoder().encodeToString(imageBytes);
                    Image img = Image.builder()
                            .base64Data(imageBase64)
                            .mimeType("image/png")
                            .build();

                    UserMessage userMessage = UserMessage.from(
                            ImageContent.from(img),
                            TextContent.from("Give a description of the provided image")
                    );

                    String description = chatLanguageModel.generate(userMessage).content().text();
                    System.out.println(description);
                    textContent = textContent + "\n" + "IMAGE : " + imagePath + "\n" + "Description : \n" + description;
                    Metadata metadata = new Metadata();
                    metadata.put("Page", String.valueOf(page));
                    metadata.put("media", imagePath);
                    Document doc = new Document(description, metadata);
                    imagesDocuments.add(doc);
                }
                Metadata metadata = new Metadata();
                metadata.add("Page", String.valueOf(page));
                metadata.add("media", String.valueOf(media));
                Document pageDoc = new Document(textContent, metadata);
                embeddingStoreIngestor.ingest(pageDoc);
            }
        }
        if (!imagesDocuments.isEmpty()) {
            embeddingStoreIngestor.ingest(imagesDocuments);
        }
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
