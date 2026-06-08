package com.gym.members.service;

import com.gym.members.model.Member;
import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Service;
import java.time.LocalDate;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.List;
import java.util.ArrayList;

@Service
public class MemberService {
    private final ConcurrentHashMap<Long, Member> members = new ConcurrentHashMap<>();
    private final AtomicLong idCounter = new AtomicLong(1);

    @PostConstruct
    public void init() {
        members.put(idCounter.getAndIncrement(), new Member(1L, "Juan Perez", "juan@email.com", 1L, "Mensual", LocalDate.now(), true));
        members.put(idCounter.getAndIncrement(), new Member(2L, "Maria Gomez", "maria@email.com", 3L, "Anual", LocalDate.now(), true));
    }

    public List<Member> getAllMembers() {
        return new ArrayList<>(members.values());
    }

    public Member getMember(Long id) {
        return members.get(id);
    }

    public Member registerMember(String name, String email, Long planId, String planName) {
        Long id = idCounter.getAndIncrement();
        Member member = new Member(id, name, email, planId, planName, LocalDate.now(), true);
        members.put(id, member);
        return member;
    }

    public long getActiveMemberCount() {
        return members.values().stream().filter(Member::isActive).count();
    }

    public List<Member> getMembersByPlan(Long planId) {
        return members.values().stream()
                .filter(m -> m.getPlanId().equals(planId))
                .toList();
    }
}
