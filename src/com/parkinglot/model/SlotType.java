package com.parkinglot.model;

public enum SlotType {
    BIKE("Bike", 1),
    CAR("Car", 2),
    LARGE("Large", 3);

    private final String displayName;
    private final int capacityRank;

    SlotType(String displayName, int capacityRank) {
        this.displayName = displayName;
        this.capacityRank = capacityRank;
    }

    public String getDisplayName() {
        return displayName;
    }

    public int getCapacityRank() {
        return capacityRank;
    }

    public boolean canFit(VehicleType vehicleType) {
        if (vehicleType == null) {
            return false;
        }
        return switch (vehicleType) {
            case MOTORCYCLE -> true;
            case CAR -> this == CAR || this == LARGE;
            case TRUCK -> this == LARGE;
        };
    }

    public boolean isExactMatch(VehicleType vehicleType) {
        if (vehicleType == null) {
            return false;
        }
        return switch (vehicleType) {
            case MOTORCYCLE -> this == BIKE;
            case CAR -> this == CAR;
            case TRUCK -> this == LARGE;
        };
    }
}

