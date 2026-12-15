package com.parkinglot.model;

public class ParkingSlot {
    private final String slotId;
    private final int floor;
    private final SlotType type;
    private boolean occupied;
    private String currentTicketId;

    public ParkingSlot(String slotId, int floor, SlotType type) {
        this.slotId = slotId;
        this.floor = floor;
        this.type = type;
        this.occupied = false;
        this.currentTicketId = null;
    }

    public String getSlotId() {
        return slotId;
    }

    public int getFloor() {
        return floor;
    }

    public SlotType getType() {
        return type;
    }

    public boolean isOccupied() {
        return occupied;
    }

    public String getCurrentTicketId() {
        return currentTicketId;
    }

    public void assignTicket(String ticketId) {
        this.occupied = true;
        this.currentTicketId = ticketId;
    }

    public void release() {
        this.occupied = false;
        this.currentTicketId = null;
    }
}

