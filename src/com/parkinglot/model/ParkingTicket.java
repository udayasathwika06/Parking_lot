package com.parkinglot.model;

import java.time.Instant;

public class ParkingTicket {
    private final String ticketId;
    private final String plateNumber;
    private final VehicleType vehicleType;
    private final String driverName;
    private final String slotId;
    private final int floor;
    private final SlotType slotType;
    private final Instant entryTime;

    private Instant exitTime;
    private long durationSeconds;
    private long billedHours;
    private double hourlyRate;
    private double totalFee;
    private boolean active;

    public ParkingTicket(
            String ticketId,
            String plateNumber,
            VehicleType vehicleType,
            String driverName,
            String slotId,
            int floor,
            SlotType slotType,
            Instant entryTime) {
        this.ticketId = ticketId;
        this.plateNumber = plateNumber;
        this.vehicleType = vehicleType;
        this.driverName = driverName == null ? "" : driverName.trim();
        this.slotId = slotId;
        this.floor = floor;
        this.slotType = slotType;
        this.entryTime = entryTime;
        this.hourlyRate = vehicleType.getHourlyRate();
        this.active = true;
    }

    public void completeExit(Instant exitTime, long durationSeconds, long billedHours, double hourlyRate, double totalFee) {
        this.exitTime = exitTime;
        this.durationSeconds = durationSeconds;
        this.billedHours = billedHours;
        this.hourlyRate = hourlyRate;
        this.totalFee = totalFee;
        this.active = false;
    }

    public String getTicketId() {
        return ticketId;
    }

    public String getPlateNumber() {
        return plateNumber;
    }

    public VehicleType getVehicleType() {
        return vehicleType;
    }

    public String getDriverName() {
        return driverName;
    }

    public String getSlotId() {
        return slotId;
    }

    public int getFloor() {
        return floor;
    }

    public SlotType getSlotType() {
        return slotType;
    }

    public Instant getEntryTime() {
        return entryTime;
    }

    public Instant getExitTime() {
        return exitTime;
    }

    public long getDurationSeconds() {
        return durationSeconds;
    }

    public long getBilledHours() {
        return billedHours;
    }

    public double getHourlyRate() {
        return hourlyRate;
    }

    public double getTotalFee() {
        return totalFee;
    }

    public boolean isActive() {
        return active;
    }
}

