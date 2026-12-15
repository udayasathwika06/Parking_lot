package com.parkinglot.model;

public enum VehicleType {
    MOTORCYCLE("Motorcycle", 2.00),
    CAR("Car", 5.00),
    TRUCK("Truck", 8.00);

    private final String displayName;
    private final double hourlyRate;

    VehicleType(String displayName, double hourlyRate) {
        this.displayName = displayName;
        this.hourlyRate = hourlyRate;
    }

    public String getDisplayName() {
        return displayName;
    }

    public double getHourlyRate() {
        return hourlyRate;
    }

    public static VehicleType fromString(String value) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException("Vehicle type is required.");
        }
        String normalized = value.trim().toUpperCase();
        for (VehicleType type : values()) {
            if (type.name().equals(normalized)) {
                return type;
            }
        }
        throw new IllegalArgumentException("Unsupported vehicle type: " + value + ". Allowed: MOTORCYCLE, CAR, TRUCK.");
    }
}

