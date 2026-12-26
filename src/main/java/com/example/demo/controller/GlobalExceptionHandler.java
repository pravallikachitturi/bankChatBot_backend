package com.example.demo.controller;

import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(RuntimeException.class)
    public ResponseEntity<Map<String, String>> handle(RuntimeException e) {
        if (isRateLimit(e)) {
            return ResponseEntity.status(429)
                .header("Retry-After", "30")
                .body(Map.of(
                    "error", "AI provider rate limit reached",
                    "message", "Please retry in about 30 seconds, or use /api/complaints/submit, which retries automatically."));
        }
        return ResponseEntity.status(500)
            .body(Map.of("error", "Internal error", "message", String.valueOf(e.getMessage())));
    }

    private boolean isRateLimit(Throwable t) {
        while (t != null) {
            if (String.valueOf(t.getMessage()).contains("rate_limit_exceeded")) return true;
            t = t.getCause();
        }
        return false;
    }
}