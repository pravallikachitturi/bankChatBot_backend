package com.example.demo.controller;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import com.example.demo.service.DocumentAssistant;

import dev.langchain4j.data.document.Document;
import dev.langchain4j.data.document.parser.apache.pdfbox.ApachePdfBoxDocumentParser;
import dev.langchain4j.data.document.splitter.DocumentSplitters;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.rag.content.retriever.EmbeddingStoreContentRetriever;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.Result;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.EmbeddingStoreIngestor;
import dev.langchain4j.store.embedding.filter.MetadataFilterBuilder;


@RestController
@RequestMapping("/api/docs")
public class RagController {

    private final OpenAiChatModel chatModel;
    private final EmbeddingModel embeddingModel;
    private final EmbeddingStore<TextSegment> embeddingStore;
    private final Map<String, DocumentAssistant> assistants = new ConcurrentHashMap<>();

    public RagController(OpenAiChatModel chatModel,
                         EmbeddingModel embeddingModel,
                         EmbeddingStore<TextSegment> embeddingStore) {
        this.chatModel = chatModel;
        this.embeddingModel = embeddingModel;
        this.embeddingStore = embeddingStore;
    }

    @PostMapping("/upload")
    public ResponseEntity<String> upload(@RequestParam("file") MultipartFile file) throws IOException {
        Document document = new ApachePdfBoxDocumentParser().parse(file.getInputStream());
        document.metadata().put("source", file.getOriginalFilename());

        EmbeddingStoreIngestor.builder()
            .documentSplitter(DocumentSplitters.recursive(500, 50))
            .embeddingModel(embeddingModel)
            .embeddingStore(embeddingStore)
            .build()
            .ingest(document);

        return ResponseEntity.ok("Ingested: " + file.getOriginalFilename());
    }

    @PostMapping("/ask")
    public ResponseEntity<Map<String, Object>> ask(
            @RequestBody String question,
            @RequestParam(required = false) String source) {

        DocumentAssistant assistant = assistants.computeIfAbsent(
            source == null ? "ALL" : source, this::buildAssistant);

        Result<String> result = assistant.answer(question);
        boolean refused = result.content().startsWith("I couldn't find that");
        List<Map<String, String>> sources = refused ? List.of() : result.sources().stream()
            .map(c -> Map.of(
                "file", String.valueOf(c.textSegment().metadata().getString("source")),
                "excerpt", c.textSegment().text().substring(0,
                        Math.min(150, c.textSegment().text().length()))))
            .toList();

        return ResponseEntity.ok(Map.of("answer", result.content(), "sources", sources));
    }

    private DocumentAssistant buildAssistant(String key) {
        EmbeddingStoreContentRetriever.EmbeddingStoreContentRetrieverBuilder builder =
            EmbeddingStoreContentRetriever.builder()
                .embeddingStore(embeddingStore)
                .embeddingModel(embeddingModel)
                .maxResults(3)
                .minScore(0.55);

        if (!"ALL".equals(key)) {
            builder.filter(MetadataFilterBuilder.metadataKey("source").isEqualTo(key));
        }

        return AiServices.builder(DocumentAssistant.class)
            .chatLanguageModel(chatModel)
            .contentRetriever(builder.build())
            .build();
    }
}