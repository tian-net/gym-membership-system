package com.gym.plans.controller;

import com.gym.plans.model.Plan;
import com.gym.plans.service.PlanService;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api")
public class PlanController {

    private final PlanService planService;
    private final MeterRegistry meterRegistry;
    private final Counter plansCreatedCounter;
    private final Timer planRequestTimer;
    private final Counter requestCounter;

    @Value("${artificial.delay.ms:0}")
    private int artificialDelayMs;

    public PlanController(PlanService planService, MeterRegistry meterRegistry) {
        this.planService = planService;
        this.meterRegistry = meterRegistry;

        this.plansCreatedCounter = Counter.builder("gym.plans.created.total")
                .description("Total de planes creados")
                .tag("servicio", "gym-plans-api")
                .register(meterRegistry);

        this.planRequestTimer = Timer.builder("gym.plans.request.duration")
                .description("Duracion de peticiones de planes")
                .tag("servicio", "gym-plans-api")
                .publishPercentileHistogram(true)
                .register(meterRegistry);

        this.requestCounter = Counter.builder("gym.requests.total")
                .description("Total de peticiones recibidas")
                .tag("servicio", "gym-plans-api")
                .register(meterRegistry);

        Gauge.builder("gym.active.plans", planService, PlanService::getActivePlanCount)
                .description("Numero de planes activos")
                .tag("servicio", "gym-plans-api")
                .register(meterRegistry);

        Gauge.builder("gym.plans.api.delay.ms", this, PlanController::getArtificialDelayMs)
                .description("Delay artificial configurado en ms")
                .tag("servicio", "gym-plans-api")
                .register(meterRegistry);
    }

    private void simulateDelay() {
        if (artificialDelayMs > 0) {
            try {
                Thread.sleep(artificialDelayMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    @GetMapping("/health")
    public ResponseEntity<String> health() {
        return ResponseEntity.ok("OK");
    }

    @GetMapping("/plans")
    public ResponseEntity<List<Plan>> getAllPlans() {
        requestCounter.increment();
        simulateDelay();
        Timer.Sample sample = Timer.start(meterRegistry);
        List<Plan> plans = planService.getAllPlans();
        sample.stop(planRequestTimer);
        return ResponseEntity.ok(plans);
    }

    @GetMapping("/plans/{id}")
    public ResponseEntity<Plan> getPlan(@PathVariable Long id) {
        requestCounter.increment();
        simulateDelay();
        Timer.Sample sample = Timer.start(meterRegistry);
        Plan plan = planService.getPlan(id);
        sample.stop(planRequestTimer);
        if (plan == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(plan);
    }

    @PostMapping("/plans")
    public ResponseEntity<Plan> createPlan(@RequestBody Plan request) {
        requestCounter.increment();
        plansCreatedCounter.increment();
        Plan plan = planService.createPlan(request.getName(), request.getPrice(), request.getDurationMonths());
        return ResponseEntity.ok(plan);
    }

    @PutMapping("/plans/{id}")
    public ResponseEntity<Plan> updatePlan(@PathVariable Long id, @RequestBody Plan request) {
        requestCounter.increment();
        Plan plan = planService.updatePlan(id, request.getName(), request.getPrice(),
                request.getDurationMonths(), request.isActive());
        if (plan == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(plan);
    }

    public int getArtificialDelayMs() {
        return artificialDelayMs;
    }
}
