package com.example.demo.controller;

import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.demo.entity.ReviewItem;
import com.example.demo.model.ComplaintRequest;
import com.example.demo.model.ComplaintResponse;
import com.example.demo.model.ComplaintResult;
import com.example.demo.repository.ReviewItemRepository;
import com.example.demo.service.ComplaintClassifier;
import com.example.demo.service.ComplaintService;

@RestController
@RequestMapping("/api/complaints")
public class ComplaintController {

    private final ComplaintClassifier classifier;
    private final ComplaintService service;
    private final ReviewItemRepository reviewRepository;
    private final org.springframework.kafka.core.KafkaTemplate<String, String> kafka;
    private final com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();

    public ComplaintController(ComplaintClassifier classifier,
                               ComplaintService service,
                               ReviewItemRepository reviewRepository,
                               org.springframework.kafka.core.KafkaTemplate<String, String> kafka) {
        this.classifier = classifier;
        this.service = service;
        this.reviewRepository = reviewRepository;
      
        this.kafka = kafka;
    }
    @PostMapping("/submit")
    public ResponseEntity<Map<String, String>> submit(@RequestBody ComplaintRequest request) throws Exception {
        String trackingId = java.util.UUID.randomUUID().toString();
        kafka.send("complaints", trackingId, mapper.writeValueAsString(request));
        return ResponseEntity.accepted().body(Map.of("trackingId", trackingId, "status", "QUEUED"));
    }
    @PostMapping
    public ResponseEntity<ComplaintResult> classify(@RequestBody String complaint) {
        return ResponseEntity.ok(classifier.classify(complaint));
    }

    @PostMapping("/handle")
    public ResponseEntity<ComplaintResponse> handle(@RequestBody ComplaintRequest request) {
        return ResponseEntity.ok(service.process(request, true));
    }

    @GetMapping("/review")
    public ResponseEntity<List<ReviewItem>> pending(
            @RequestParam(defaultValue = "PENDING") String status) {
        return ResponseEntity.ok(reviewRepository.findByStatusOrderByCreatedAtDesc(status));
    }

    @PostMapping("/review/{id}/resolve")
    public ResponseEntity<ReviewItem> resolve(@PathVariable Long id) {
        return reviewRepository.findById(id)
            .map(item -> {
                item.setStatus("RESOLVED");
                return ResponseEntity.ok(reviewRepository.save(item));
            })
            .orElse(ResponseEntity.notFound().build());
    }
}