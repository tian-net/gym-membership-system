package com.gym.members.controller;

import com.gym.members.model.Member;
import com.gym.members.service.MemberService;
import com.gym.members.service.PlanClient;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class MemberController {

    private final MemberService memberService;
    private final PlanClient planClient;
    private final MeterRegistry meterRegistry;
    private final Counter membersRegisteredCounter;
    private final Timer registrationTimer;
    private final Counter registrationErrorsCounter;

    public MemberController(MemberService memberService, PlanClient planClient, MeterRegistry meterRegistry) {
        this.memberService = memberService;
        this.planClient = planClient;
        this.meterRegistry = meterRegistry;

        this.membersRegisteredCounter = Counter.builder("gym.members.registered.total")
                .description("Total de miembros registrados")
                .tag("servicio", "gym-members-api")
                .register(meterRegistry);

        this.registrationTimer = Timer.builder("gym.member.registration.duration")
                .description("Duracion del registro de miembros")
                .tag("servicio", "gym-members-api")
                .register(meterRegistry);

        this.registrationErrorsCounter = Counter.builder("gym.members.registration.errors")
                .description("Total de errores en registro")
                .tag("servicio", "gym-members-api")
                .register(meterRegistry);

        Gauge.builder("gym.active.members", memberService, MemberService::getActiveMemberCount)
                .description("Numero de miembros activos")
                .tag("servicio", "gym-members-api")
                .register(meterRegistry);
    }

    @GetMapping("/health")
    public ResponseEntity<String> health() {
        return ResponseEntity.ok("OK");
    }

    @GetMapping("/members")
    public ResponseEntity<List<Member>> getAllMembers() {
        return ResponseEntity.ok(memberService.getAllMembers());
    }

    @GetMapping("/members/{id}")
    public ResponseEntity<Member> getMember(@PathVariable Long id) {
        Member member = memberService.getMember(id);
        if (member == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(member);
    }

    @PostMapping("/members")
    public ResponseEntity<?> registerMember(@RequestBody Map<String, Object> request) {
        Timer.Sample sample = Timer.start(meterRegistry);

        String name = (String) request.get("name");
        String email = (String) request.get("email");
        Long planId = Long.valueOf(request.get("planId").toString());

        Map<String, Object> plan = planClient.getPlan(planId);

        if (plan == null) {
            registrationErrorsCounter.increment();
            sample.stop(registrationTimer);
            return ResponseEntity.status(503)
                    .body(Map.of("error", "No se pudo validar el plan. Servicio de planes no disponible."));
        }

        boolean planActive = (boolean) plan.get("active");
        if (!planActive) {
            registrationErrorsCounter.increment();
            sample.stop(registrationTimer);
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "El plan seleccionado no esta activo."));
        }

        String planName = (String) plan.get("name");
        Member member = memberService.registerMember(name, email, planId, planName);
        membersRegisteredCounter.increment();
        sample.stop(registrationTimer);
        return ResponseEntity.ok(member);
    }

    @GetMapping("/members/plan/{planId}")
    public ResponseEntity<List<Member>> getMembersByPlan(@PathVariable Long planId) {
        return ResponseEntity.ok(memberService.getMembersByPlan(planId));
    }
}
