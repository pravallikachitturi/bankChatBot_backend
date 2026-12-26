package com.example.demo.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.example.demo.service.BankingAssistant;
import com.example.demo.service.BankingTools;
import com.example.demo.service.ComplaintClassifier;
import com.example.demo.service.ComplaintResponder;
import com.example.demo.service.DocumentAssistant;

import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.memory.ChatMemory;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.embedding.onnx.allminilml6v2.AllMiniLmL6V2EmbeddingModel;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.rag.content.retriever.ContentRetriever;
import dev.langchain4j.rag.content.retriever.EmbeddingStoreContentRetriever;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.filter.MetadataFilterBuilder;
import dev.langchain4j.store.embedding.inmemory.InMemoryEmbeddingStore;
import dev.langchain4j.store.embedding.pgvector.PgVectorEmbeddingStore;

@Configuration
public class AiConfig {
	@org.springframework.beans.factory.annotation.Value("${pgvector.host:localhost}")
	private String pgHost;
	@org.springframework.beans.factory.annotation.Value("${pgvector.port:5455}")
	private int pgPort;
    private final BankingTools bankingTools;

    public AiConfig(BankingTools bankingTools) {
        this.bankingTools = bankingTools;
    }

    @Bean
    public ChatMemory chatMemory() {
        return MessageWindowChatMemory.withMaxMessages(10);
    }

    @Bean
    public BankingAssistant bankingAssistant(OpenAiChatModel chatModel,
                                              ChatMemory chatMemory) {
        return AiServices.builder(BankingAssistant.class)
            .chatLanguageModel(chatModel)
            .chatMemory(chatMemory)
            .tools(bankingTools)
            .build();
    }
    @Bean
    public EmbeddingModel embeddingModel() {
        return new AllMiniLmL6V2EmbeddingModel();
    }
    @Bean
    public ComplaintClassifier complaintClassifier(OpenAiChatModel chatModel) {
        return AiServices.builder(ComplaintClassifier.class)
            .chatLanguageModel(chatModel)
            .build();
    }

    @Bean
    public EmbeddingStore<TextSegment> embeddingStore() {
        return PgVectorEmbeddingStore.builder()
            .host(pgHost)
            .port(pgPort)
            .database("vectordb")
            .user("vectoruser")
            .password("vectorpass")
            .table("document_embeddings")
            .dimension(384)
            .createTable(true)
            .dropTableFirst(false)
            .build();
    }

    @Bean
    public DocumentAssistant documentAssistant(OpenAiChatModel chatModel,
                                               EmbeddingModel embeddingModel,
                                               EmbeddingStore<TextSegment> embeddingStore) {
        ContentRetriever retriever = EmbeddingStoreContentRetriever.builder()
            .embeddingStore(embeddingStore)
            .embeddingModel(embeddingModel)
            .maxResults(3)
            .minScore(0.4)
            .build();

        return AiServices.builder(DocumentAssistant.class)
            .chatLanguageModel(chatModel)
            .contentRetriever(retriever)
            .build();
    }
    @Bean
    public ComplaintResponder complaintResponder(OpenAiChatModel chatModel,
                                                 EmbeddingModel embeddingModel,
                                                 EmbeddingStore<TextSegment> embeddingStore) {
        ContentRetriever policyRetriever = EmbeddingStoreContentRetriever.builder()
            .embeddingStore(embeddingStore)
            .embeddingModel(embeddingModel)
            .filter(MetadataFilterBuilder.metadataKey("source").isEqualTo("omplaint Handling Policy.pdf"))
            .maxResults(3)
            .minScore(0.5)
            .build();

        return AiServices.builder(ComplaintResponder.class)
            .chatLanguageModel(chatModel)
            .tools(bankingTools)
            .contentRetriever(policyRetriever)
            .build();
    } 
}