package com.gym.members.model;

import java.time.LocalDate;

public class Member {
    private Long id;
    private String name;
    private String email;
    private Long planId;
    private String planName;
    private LocalDate registrationDate;
    private boolean active;

    public Member() {}

    public Member(Long id, String name, String email, Long planId, String planName, LocalDate registrationDate, boolean active) {
        this.id = id;
        this.name = name;
        this.email = email;
        this.planId = planId;
        this.planName = planName;
        this.registrationDate = registrationDate;
        this.active = active;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public Long getPlanId() { return planId; }
    public void setPlanId(Long planId) { this.planId = planId; }
    public String getPlanName() { return planName; }
    public void setPlanName(String planName) { this.planName = planName; }
    public LocalDate getRegistrationDate() { return registrationDate; }
    public void setRegistrationDate(LocalDate registrationDate) { this.registrationDate = registrationDate; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
}
