package com.gym.plans.model;

public class Plan {
    private Long id;
    private String name;
    private double price;
    private int durationMonths;
    private boolean active;

    public Plan() {}

    public Plan(Long id, String name, double price, int durationMonths, boolean active) {
        this.id = id;
        this.name = name;
        this.price = price;
        this.durationMonths = durationMonths;
        this.active = active;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public double getPrice() { return price; }
    public void setPrice(double price) { this.price = price; }
    public int getDurationMonths() { return durationMonths; }
    public void setDurationMonths(int durationMonths) { this.durationMonths = durationMonths; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
}
