package com.parkinglot.service;

import com.parkinglot.model.ParkingSlot;
import com.parkinglot.model.ParkingTicket;
import com.parkinglot.model.SlotType;
import com.parkinglot.model.VehicleType;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

public class ParkingLotService {
    private static final Pattern VALID_PLATE = Pattern.compile("^[A-Z0-9][A-Z0-9 -]{0,13}[A-Z0-9]$");
    private static final int MAX_HISTORY = 100;

    public static class BadRequestException extends RuntimeException {
        public BadRequestException(String message) {
            super(message);
        }
    }

    public static class ConflictException extends RuntimeException {
        public ConflictException(String message) {
            super(message);
        }
    }

    public static class NotFoundException extends RuntimeException {
        public NotFoundException(String message) {
            super(message);
        }
    }

    private final List<ParkingSlot> slots = new ArrayList<>();
    private final Map<String, ParkingTicket> activeByTicketId = new LinkedHashMap<>();
    private final Map<String, ParkingTicket> activeByPlate = new LinkedHashMap<>();
    private final List<ParkingTicket> history = new ArrayList<>();
    private final StorageService storage;

    private int nextTicketNumber = 1001;
    private double totalRevenue = 0.0;

    public ParkingLotService(Path stateFile) {
        this.storage = new StorageService(stateFile);
        initializeDefaultLayout();
        restoreState();
    }

    private void initializeDefaultLayout() {
        slots.clear();
        for (int floor = 1; floor <= 2; floor++) {
            for (int i = 1; i <= 4; i++) {
                slots.add(new ParkingSlot("F" + floor + "-B" + i, floor, SlotType.BIKE));
            }
            for (int i = 1; i <= 6; i++) {
                slots.add(new ParkingSlot("F" + floor + "-C" + i, floor, SlotType.CAR));
            }
            for (int i = 1; i <= 2; i++) {
                slots.add(new ParkingSlot("F" + floor + "-L" + i, floor, SlotType.LARGE));
            }
        }
    }

    private void restoreState() {
        StorageService.LoadedState loaded = storage.load();
        this.nextTicketNumber = Math.max(1001, loaded.nextTicketNumber());
        this.totalRevenue = Math.max(0.0, loaded.totalRevenue());

        for (ParkingTicket ticket : loaded.activeTickets()) {
            findSlotById(ticket.getSlotId()).ifPresent(slot -> {
                if (!slot.isOccupied()) {
                    slot.assignTicket(ticket.getTicketId());
                    activeByTicketId.put(ticket.getTicketId(), ticket);
                    activeByPlate.put(ticket.getPlateNumber(), ticket);
                }
            });
        }
        history.addAll(loaded.historyTickets());
    }

    private void persist() {
        storage.save(
                nextTicketNumber,
                totalRevenue,
                new ArrayList<>(activeByTicketId.values()),
                new ArrayList<>(history)
        );
    }

    public synchronized ParkingTicket parkVehicle(
            String rawPlate,
            VehicleType vehicleType,
            String driverName,
            Integer preferredFloor,
            String preferredSlotId) {
        return parkVehicleAt(rawPlate, vehicleType, driverName, preferredFloor, preferredSlotId, Instant.now());
    }

    public synchronized ParkingTicket parkVehicleAt(
            String rawPlate,
            VehicleType vehicleType,
            String driverName,
            Integer preferredFloor,
            String preferredSlotId,
            Instant entryTime) {

        String plate = normalizeAndValidatePlate(rawPlate);
        if (vehicleType == null) {
            throw new BadRequestException("Vehicle type is required.");
        }
        if (activeByPlate.containsKey(plate)) {
            ParkingTicket existing = activeByPlate.get(plate);
            throw new ConflictException("Vehicle " + plate + " is already parked in slot " + existing.getSlotId() + " (" + existing.getTicketId() + ").");
        }

        ParkingSlot chosenSlot = selectSlot(vehicleType, preferredFloor, preferredSlotId);
        String ticketId = "TKT-" + (nextTicketNumber++);
        ParkingTicket ticket = new ParkingTicket(
                ticketId,
                plate,
                vehicleType,
                driverName,
                chosenSlot.getSlotId(),
                chosenSlot.getFloor(),
                chosenSlot.getType(),
                entryTime
        );

        chosenSlot.assignTicket(ticketId);
        activeByTicketId.put(ticketId, ticket);
        activeByPlate.put(plate, ticket);
        persist();
        return ticket;
    }

    public synchronized ParkingTicket exitVehicle(String ticketIdOrPlate) {
        return exitVehicleAt(ticketIdOrPlate, Instant.now());
    }

    public synchronized ParkingTicket exitVehicleAt(String ticketIdOrPlate, Instant exitTime) {
        if (ticketIdOrPlate == null || ticketIdOrPlate.trim().isEmpty()) {
            throw new BadRequestException("Please enter a ticket ID or license plate number.");
        }
        String key = ticketIdOrPlate.trim().toUpperCase();
        ParkingTicket ticket = activeByTicketId.get(key);
        if (ticket == null) {
            ticket = activeByPlate.get(normalizePlateCharacters(key));
        }
        if (ticket == null) {
            throw new NotFoundException("No active vehicle found for \"" + ticketIdOrPlate.trim() + "\".");
        }

        PricingPolicy.FeeCalculation fee = PricingPolicy.calculate(ticket.getVehicleType(), ticket.getEntryTime(), exitTime);
        ticket.completeExit(exitTime, fee.durationSeconds(), fee.billedHours(), fee.hourlyRate(), fee.totalFee());

        activeByTicketId.remove(ticket.getTicketId());
        activeByPlate.remove(ticket.getPlateNumber());
        findSlotById(ticket.getSlotId()).ifPresent(ParkingSlot::release);

        history.add(0, ticket);
        if (history.size() > MAX_HISTORY) {
            history.subList(MAX_HISTORY, history.size()).clear();
        }
        totalRevenue = Math.round((totalRevenue + fee.totalFee()) * 100.0) / 100.0;
        persist();
        return ticket;
    }

    public synchronized void resetLot() {
        activeByTicketId.clear();
        activeByPlate.clear();
        history.clear();
        nextTicketNumber = 1001;
        totalRevenue = 0.0;
        for (ParkingSlot slot : slots) {
            slot.release();
        }
        persist();
    }

    public synchronized List<ParkingSlot> getAllSlots() {
        return Collections.unmodifiableList(new ArrayList<>(slots));
    }

    public synchronized List<ParkingTicket> getActiveTickets() {
        return Collections.unmodifiableList(new ArrayList<>(activeByTicketId.values()));
    }

    public synchronized List<ParkingTicket> getHistory() {
        return Collections.unmodifiableList(new ArrayList<>(history));
    }

    public synchronized Optional<ParkingTicket> getActiveTicketById(String ticketId) {
        if (ticketId == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(activeByTicketId.get(ticketId));
    }

    public synchronized double getTotalRevenue() {
        return totalRevenue;
    }

    public synchronized int countAvailableForVehicle(VehicleType type) {
        int count = 0;
        for (ParkingSlot slot : slots) {
            if (!slot.isOccupied() && slot.getType().canFit(type)) {
                count++;
            }
        }
        return count;
    }

    public synchronized int countAvailableBySlotType(SlotType slotType) {
        int count = 0;
        for (ParkingSlot slot : slots) {
            if (!slot.isOccupied() && slot.getType() == slotType) {
                count++;
            }
        }
        return count;
    }

    public synchronized List<ParkingTicket> searchTickets(String query) {
        if (query == null || query.trim().isEmpty()) {
            return List.of();
        }
        String q = query.trim().toUpperCase();
        List<ParkingTicket> matches = new ArrayList<>();
        for (ParkingTicket ticket : activeByTicketId.values()) {
            if (matchesQuery(ticket, q)) {
                matches.add(ticket);
            }
        }
        for (ParkingTicket ticket : history) {
            if (matchesQuery(ticket, q)) {
                matches.add(ticket);
            }
        }
        return matches;
    }

    private boolean matchesQuery(ParkingTicket ticket, String upperQuery) {
        return ticket.getTicketId().toUpperCase().contains(upperQuery)
                || ticket.getPlateNumber().toUpperCase().contains(upperQuery)
                || ticket.getSlotId().toUpperCase().contains(upperQuery)
                || ticket.getDriverName().toUpperCase().contains(upperQuery);
    }

    private ParkingSlot selectSlot(VehicleType vehicleType, Integer preferredFloor, String preferredSlotId) {
        if (preferredSlotId != null && !preferredSlotId.trim().isEmpty()) {
            String normalizedSlotId = preferredSlotId.trim().toUpperCase();
            ParkingSlot specific = findSlotById(normalizedSlotId)
                    .orElseThrow(() -> new NotFoundException("Parking slot " + normalizedSlotId + " does not exist."));
            if (specific.isOccupied()) {
                throw new ConflictException("Parking slot " + normalizedSlotId + " is already occupied.");
            }
            if (!specific.getType().canFit(vehicleType)) {
                throw new BadRequestException(vehicleType.getDisplayName() + " cannot fit in a " + specific.getType().getDisplayName() + " slot (" + normalizedSlotId + ").");
            }
            return specific;
        }

        Comparator<ParkingSlot> allocationOrder = Comparator
                .comparing((ParkingSlot s) -> !s.getType().isExactMatch(vehicleType))
                .thenComparingInt(s -> s.getType().getCapacityRank())
                .thenComparingInt(ParkingSlot::getFloor);

        // If user selected a preferred floor, try that floor first.
        if (preferredFloor != null) {
            Optional<ParkingSlot> floorMatch = slots.stream()
                    .filter(s -> !s.isOccupied() && s.getFloor() == preferredFloor && s.getType().canFit(vehicleType))
                    .min(allocationOrder);
            if (floorMatch.isPresent()) {
                return floorMatch.get();
            }
            throw new ConflictException("No available slot for " + vehicleType.getDisplayName() + " on Floor " + preferredFloor + ".");
        }

        return slots.stream()
                .filter(s -> !s.isOccupied() && s.getType().canFit(vehicleType))
                .min(allocationOrder)
                .orElseThrow(() -> new ConflictException("Parking lot is full for " + vehicleType.getDisplayName() + "."));
    }

    private Optional<ParkingSlot> findSlotById(String slotId) {
        for (ParkingSlot slot : slots) {
            if (slot.getSlotId().equalsIgnoreCase(slotId)) {
                return Optional.of(slot);
            }
        }
        return Optional.empty();
    }

    private String normalizeAndValidatePlate(String rawPlate) {
        if (rawPlate == null || rawPlate.trim().isEmpty()) {
            throw new BadRequestException("License plate number is required.");
        }
        String normalized = normalizePlateCharacters(rawPlate);
        if (!VALID_PLATE.matcher(normalized).matches()) {
            throw new BadRequestException("Invalid license plate. Use 2–15 letters, numbers, spaces, or hyphens (e.g. KA-01-AB-1234).");
        }
        return normalized;
    }

    private String normalizePlateCharacters(String raw) {
        return raw.trim().replaceAll("\\s+", " ").toUpperCase();
    }
}

