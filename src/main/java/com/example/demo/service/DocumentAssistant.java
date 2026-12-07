package com.example.demo.service;

import dev.langchain4j.service.Result;
import dev.langchain4j.service.SystemMessage;

public interface DocumentAssistant {

    @SystemMessage("""
        You answer questions using ONLY the provided document context.
        If the answer is not in the context, say:
        "I couldn't find that in the uploaded document."
        Never guess or use outside knowledge.
        """)
    Result<String> answer(String question);
}