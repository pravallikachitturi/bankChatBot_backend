package com.example.demo.model;

import java.util.List;

public record ComplaintResponse(
        ComplaintResult classification,
        String draftReply,
        List<String> policySources,
        String status,
        String reviewReason) {}