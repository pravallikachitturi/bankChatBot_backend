package com.example.demo.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.ExponentialBackOffWithMaxRetries;

@Configuration
public class KafkaConfig {

    @Bean
    NewTopic complaintsTopic() {
        return TopicBuilder.name("complaints").partitions(1).replicas(1).build();
    }

    @Bean
    NewTopic complaintsDlt() {
        return TopicBuilder.name("complaints.DLT").partitions(1).replicas(1).build();
    }

    // 3 retries with waits of 20s, 40s, 80s (fits the Groq per-minute limit),
    // then the message goes to complaints.DLT
    @Bean
    DefaultErrorHandler errorHandler(KafkaTemplate<String, String> template) {
        var backOff = new ExponentialBackOffWithMaxRetries(3);
        backOff.setInitialInterval(20_000);
        backOff.setMultiplier(2);
        return new DefaultErrorHandler(new DeadLetterPublishingRecoverer(template), backOff);
    }
}