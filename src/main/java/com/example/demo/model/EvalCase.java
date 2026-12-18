package com.example.demo.model;

public record EvalCase(String id, String customerName, String complaint,
                       String expectedCategory, String expectedRoute) {}