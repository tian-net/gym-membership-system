package com.gym.members.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import java.time.Duration;
import java.util.Map;

@Service
public class PlanClient {

    private static final Logger log = LoggerFactory.getLogger(PlanClient.class);
    private final WebClient webClient;

    public PlanClient(@Value("${gym.plans-api.url}") String plansApiUrl) {
        this.webClient = WebClient.create(plansApiUrl);
    }

    public Map<String, Object> getPlan(Long planId) {
        try {
            return webClient.get()
                    .uri("/api/plans/{id}", planId)
                    .retrieve()
                    .bodyToMono(Map.class)
                    .timeout(Duration.ofSeconds(2))
                    .block();
        } catch (Exception e) {
            log.error("Error al consultar plan {} desde gym-plans-api: {}", planId, e.getMessage());
            return null;
        }
    }
}
