package com.example.demo.service;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.stereotype.Service;

import com.example.demo.entity.ReviewItem;
import com.example.demo.model.ComplaintCategory;
import com.example.demo.model.ComplaintRequest;
import com.example.demo.model.ComplaintResponse;
import com.example.demo.model.ComplaintResult;
import com.example.demo.model.PolicyRule;
import com.example.demo.model.Priority;
import com.example.demo.repository.ReviewItemRepository;

import dev.langchain4j.service.Result;

@Service
public class ComplaintService {

    private final ComplaintClassifier classifier;
    private final ComplaintResponder responder;
    private final ReviewItemRepository reviewRepository;

    public ComplaintService(ComplaintClassifier classifier,
                            ComplaintResponder responder,
                            ReviewItemRepository reviewRepository) {
        this.classifier = classifier;
        this.responder = responder;
        this.reviewRepository = reviewRepository;
    }

    public ComplaintResponse process(ComplaintRequest request, boolean saveToQueue) {
        ComplaintResult classification;
        try {
            classification = classifier.classify(request.complaint());
        } catch (RuntimeException e) {
            if (!causedBy(e, "Json", "BEGIN_OBJECT")) {
                throw e;   // rate limits and network errors keep their normal handling
            }
            ComplaintResult fallback = new ComplaintResult(
                ComplaintCategory.OTHER, Priority.MEDIUM, "Classification failed", PolicyRule.NONE);
            String reason = "Classification failed: the model did not return a valid result";
            if (saveToQueue) {
                saveReview(request, fallback, "", reason);
            }
            return new ComplaintResponse(fallback, "", List.of(), "SENT_TO_REVIEW", reason);
        }

        if (classification.policyRule() == null
                || classification.policyRule() == PolicyRule.NONE
                || classification.category() == ComplaintCategory.OTHER) {
            String reason = "No policy rule covers this complaint";
            if (saveToQueue) {
                saveReview(request, classification, "", reason);
            }
            return new ComplaintResponse(classification, "", List.of(), "SENT_TO_REVIEW", reason);
        }

        Result<String> reply = responder.respond(request.customerName(), request.complaint());

        // the model sometimes returns a blank message: try once more
        if (reply.content() == null || reply.content().isBlank()) {
            reply = responder.respond(request.customerName(), request.complaint());
        }

        String content = reply.content() == null ? "" : reply.content();

        List<String> sources = reply.sources().stream()
            .map(c -> c.textSegment().text().substring(0,
                    Math.min(150, c.textSegment().text().length())))
            .toList();

        String reason = null;
        if (content.isBlank()) {
            reason = "Empty draft reply from model";
        } else if (sources.isEmpty()) {
            reason = "No matching policy text retrieved";
        } else if (content.toLowerCase().contains("human agent")) {
            reason = "Model could not resolve it and deferred to a human";
        }

        String status = "AUTO_REPLIED";
        if (reason != null) {
            status = "SENT_TO_REVIEW";
            if (saveToQueue) {
                saveReview(request, classification, content, reason);
            }
        }
        return new ComplaintResponse(classification, content, sources, status, reason);
    }

    private void saveReview(ComplaintRequest request, ComplaintResult classification,
                            String draftReply, String reason) {
        ReviewItem item = new ReviewItem();
        item.setCustomerName(request.customerName());
        item.setComplaint(request.complaint());
        item.setCategory(classification.category().name());
        item.setPriority(classification.priority().name());
        item.setDraftReply(draftReply);
        item.setReason(reason);
        item.setStatus("PENDING");
        item.setCreatedAt(LocalDateTime.now());
        reviewRepository.save(item);
    }

    private boolean causedBy(Throwable t, String... markers) {
        while (t != null) {
            String text = t.getClass().getSimpleName() + " " + t.getMessage();
            for (String m : markers) {
                if (text.contains(m)) return true;
            }
            t = t.getCause();
        }
        return false;
    }
}