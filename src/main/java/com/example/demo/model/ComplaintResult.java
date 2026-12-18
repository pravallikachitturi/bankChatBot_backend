package com.example.demo.model;

public record ComplaintResult(ComplaintCategory category, Priority priority, String summary,PolicyRule policyRule) {}