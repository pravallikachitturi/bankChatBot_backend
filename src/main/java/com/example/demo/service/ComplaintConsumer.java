package com.example.demo.service;

import com.example.demo.model.ComplaintRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;

@Service
public class ComplaintConsumer {

    private static final Logger log = LoggerFactory.getLogger(ComplaintConsumer.class);
    private final ComplaintService complaintService;
    private final ObjectMapper mapper = new ObjectMapper();

    public ComplaintConsumer(ComplaintService complaintService) {
        this.complaintService = complaintService;
    }

    @KafkaListener(topics = "complaints")
    public void consume(String payload) throws Exception {
        ComplaintRequest request = mapper.readValue(payload, ComplaintRequest.class);
        var response = complaintService.process(request, true);
        log.info("Processed complaint for {} -> status={}", request.customerName(), response.status());
    }
}