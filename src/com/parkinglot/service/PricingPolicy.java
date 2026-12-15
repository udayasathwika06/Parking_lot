package com.parkinglot.service;

import com.parkinglot.model.VehicleType;

import java.time.Duration;
import java.time.Instant;

public final class PricingPolicy {
    private PricingPolicy() {
    }

    public record FeeCalculation(long durationSeconds, long billedHours, double hourlyRate, double totalFee) {
    }

    public static FeeCalculation calculate(VehicleType vehicleType, Instant entryTime, Instant exitTime) {
        if (vehicleType == null || entryTime == null || exitTime == null) {
            throw new IllegalArgumentException("Vehicle type, entry time, and exit time are required.");
        }
        long seconds = Math.max(0L, Duration.between(entryTime, exitTime).getSeconds());
        // Minimum charge is 1 hour; any partial hour beyond that rounds up to the next whole hour.
        long billedHours = Math.max(1L, (seconds + 3599L) / 3600L);
        double rate = vehicleType.getHourlyRate();
        double total = Math.round(billedHours * rate * 100.0) / 100.0;
        return new FeeCalculation(seconds, billedHours, rate, total);
    }
}

