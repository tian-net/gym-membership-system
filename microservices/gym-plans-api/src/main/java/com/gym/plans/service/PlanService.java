package com.gym.plans.service;

import com.gym.plans.model.Plan;
import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Service;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.List;
import java.util.ArrayList;

@Service
public class PlanService {
    private final ConcurrentHashMap<Long, Plan> plans = new ConcurrentHashMap<>();
    private final AtomicLong idCounter = new AtomicLong(1);

    @PostConstruct
    public void init() {
        plans.put(idCounter.getAndIncrement(), new Plan(1L, "Mensual", 49.99, 1, true));
        plans.put(idCounter.getAndIncrement(), new Plan(2L, "Trimestral", 129.99, 3, true));
        plans.put(idCounter.getAndIncrement(), new Plan(3L, "Anual", 399.99, 12, true));
    }

    public List<Plan> getAllPlans() {
        return new ArrayList<>(plans.values());
    }

    public Plan getPlan(Long id) {
        return plans.get(id);
    }

    public Plan createPlan(String name, double price, int durationMonths) {
        Long id = idCounter.getAndIncrement();
        Plan plan = new Plan(id, name, price, durationMonths, true);
        plans.put(id, plan);
        return plan;
    }

    public Plan updatePlan(Long id, String name, double price, int durationMonths, boolean active) {
        if (!plans.containsKey(id)) return null;
        Plan plan = new Plan(id, name, price, durationMonths, active);
        plans.put(id, plan);
        return plan;
    }

    public long getActivePlanCount() {
        return plans.values().stream().filter(Plan::isActive).count();
    }
}
