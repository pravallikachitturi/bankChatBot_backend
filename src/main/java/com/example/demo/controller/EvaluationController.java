package com.example.demo.controller;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.core.io.ClassPathResource;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.demo.model.ComplaintRequest;
import com.example.demo.model.ComplaintResponse;
import com.example.demo.model.EvalCase;
import com.example.demo.service.ComplaintService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

@RestController
@RequestMapping("/api/complaints")
public class EvaluationController {

    private final ComplaintService service;
    private final ObjectMapper mapper;

    public EvaluationController(ComplaintService service, ObjectMapper mapper) {
        this.service = service;
        this.mapper = mapper;
    }

    @PostMapping("/evaluate")
    public ResponseEntity<Map<String, Object>> evaluate(
            @RequestParam(defaultValue = "0") int offset,
            @RequestParam(defaultValue = "100") int limit) throws Exception {

        List<EvalCase> cases;
        try (InputStream in = new ClassPathResource("eval/complaints.json").getInputStream()) {
            cases = mapper.readValue(in, new TypeReference<List<EvalCase>>() {});
        }
        cases = cases.subList(Math.min(offset, cases.size()),
                              Math.min(offset + limit, cases.size()));

        int categoryOk = 0, routeOk = 0, falseAuto = 0, falseReview = 0, errors = 0;
        List<Map<String, String>> failures = new ArrayList<>();

        for (EvalCase c : cases) {
            try {
                ComplaintResponse r = processWithRetry(
                    new ComplaintRequest(c.customerName(), c.complaint()));

                String actualCategory = r.classification().category().name();
                boolean categoryMatch = actualCategory.equals(c.expectedCategory());
                boolean routeMatch = r.status().equals(c.expectedRoute());

                if (categoryMatch) categoryOk++;
                if (routeMatch) {
                    routeOk++;
                } else if ("AUTO_REPLIED".equals(r.status())) {
                    falseAuto++;
                } else {
                    falseReview++;
                }

                if (!categoryMatch || !routeMatch) {
                    Map<String, String> f = new LinkedHashMap<>();
                    f.put("id", c.id());
                    f.put("complaint", c.complaint());
                    f.put("expected", c.expectedCategory() + " / " + c.expectedRoute());
                    f.put("actual", actualCategory + " / " + r.status());
                    f.put("reason", String.valueOf(r.reviewReason()));
                    f.put("policyRule", String.valueOf(r.classification().policyRule()));
                    failures.add(f);
                }
            } catch (Exception e) {
                errors++;
                Map<String, String> f = new LinkedHashMap<>();
                f.put("id", c.id());
                f.put("error", String.valueOf(e.getMessage()));
                failures.add(f);
            }
            Thread.sleep(15000);
        }

        int total = cases.size();
        Map<String, Object> report = new LinkedHashMap<>();
        report.put("offset", offset);
        report.put("totalCases", total);
        report.put("errors", errors);
        report.put("categoryCorrect", categoryOk);
        report.put("routingCorrect", routeOk);
        report.put("categoryAccuracyPercent", pct(categoryOk, total));
        report.put("routingAccuracyPercent", pct(routeOk, total));
        report.put("falseAutoReplies_dangerous", falseAuto);
        report.put("unnecessaryReviews_costly", falseReview);
        report.put("failures", failures);
        return ResponseEntity.ok(report);
    }

    private ComplaintResponse processWithRetry(ComplaintRequest req) throws Exception {
        for (int attempt = 1; ; attempt++) {
            try {
                return service.process(req, false);
            } catch (Exception e) {
                String msg = String.valueOf(e.getMessage())
                        + (e.getCause() != null ? e.getCause().getMessage() : "");
                boolean rateLimited = msg.contains("rate_limit")
                        || msg.contains("Rate limit") || msg.contains("429");
                if (!rateLimited || attempt >= 4) throw e;
                Thread.sleep(20000L * attempt);
            }
        }
    }

    private double pct(int part, int total) {
        return total == 0 ? 0 : Math.round(1000.0 * part / total) / 10.0;
    }
}