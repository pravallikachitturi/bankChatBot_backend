package com.example.demo.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.demo.model.ComplaintResult;
import com.example.demo.service.ComplaintClassifier;

@RestController
@RequestMapping("/api/complaints")
public class ComplaintController {

    private final ComplaintClassifier classifier;

    public ComplaintController(ComplaintClassifier classifier) {
        this.classifier = classifier;
    }

    @PostMapping
    public ResponseEntity<ComplaintResult> classify(@RequestBody String complaint) {
        return ResponseEntity.ok(classifier.classify(complaint));
    }
}