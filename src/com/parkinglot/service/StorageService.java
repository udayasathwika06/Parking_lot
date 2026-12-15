package com.parkinglot.service;

import com.parkinglot.model.ParkingTicket;
import com.parkinglot.model.SlotType;
import com.parkinglot.model.VehicleType;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Simple zero-dependency line-based persistence for active tickets, history, and revenue.
 */
public class StorageService {
    private final Path stateFile;

    public StorageService(Path stateFile) {
        this.stateFile = stateFile;
    }

    public record LoadedState(
            int nextTicketNumber,
            double totalRevenue,
            List<ParkingTicket> activeTickets,
            List<ParkingTicket> historyTickets) {
    }

    public void save(int nextTicketNumber, double totalRevenue, List<ParkingTicket> activeTickets, List<ParkingTicket> historyTickets) {
        if (stateFile == null) {
            return;
        }
        try {
            Path parent = stateFile.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            StringBuilder sb = new StringBuilder();
            sb.append("NEXT_TICKET=").append(nextTicketNumber).append('\n');
            sb.append("TOTAL_REVENUE=").append(totalRevenue).append('\n');
            for (ParkingTicket ticket : activeTickets) {
                sb.append("ACTIVE|").append(serializeTicket(ticket)).append('\n');
            }
            for (ParkingTicket ticket : historyTickets) {
                sb.append("HISTORY|").append(serializeTicket(ticket)).append('\n');
            }
            Files.writeString(stateFile, sb.toString(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            System.err.println("Warning: Failed to save parking lot state: " + e.getMessage());
        }
    }

    public LoadedState load() {
        List<ParkingTicket> active = new ArrayList<>();
        List<ParkingTicket> history = new ArrayList<>();
        int nextTicket = 1001;
        double revenue = 0.0;

        if (stateFile == null || !Files.exists(stateFile)) {
            return new LoadedState(nextTicket, revenue, active, history);
        }

        try {
            List<String> lines = Files.readAllLines(stateFile, StandardCharsets.UTF_8);
            for (String line : lines) {
                if (line.isBlank()) {
                    continue;
                }
                if (line.startsWith("NEXT_TICKET=")) {
                    nextTicket = Integer.parseInt(line.substring("NEXT_TICKET=".length()).trim());
                } else if (line.startsWith("TOTAL_REVENUE=")) {
                    revenue = Double.parseDouble(line.substring("TOTAL_REVENUE=".length()).trim());
                } else if (line.startsWith("ACTIVE|")) {
                    active.add(deserializeTicket(line.substring("ACTIVE|".length()), true));
                } else if (line.startsWith("HISTORY|")) {
                    history.add(deserializeTicket(line.substring("HISTORY|".length()), false));
                }
            }
        } catch (Exception e) {
            System.err.println("Warning: Failed to load saved state, starting fresh: " + e.getMessage());
            return new LoadedState(1001, 0.0, new ArrayList<>(), new ArrayList<>());
        }
        return new LoadedState(nextTicket, revenue, active, history);
    }

    private String serializeTicket(ParkingTicket t) {
        return String.join("|",
                escape(t.getTicketId()),
                escape(t.getPlateNumber()),
                t.getVehicleType().name(),
                escape(t.getDriverName()),
                escape(t.getSlotId()),
                String.valueOf(t.getFloor()),
                t.getSlotType().name(),
                t.getEntryTime().toString(),
                t.getExitTime() == null ? "" : t.getExitTime().toString(),
                String.valueOf(t.getDurationSeconds()),
                String.valueOf(t.getBilledHours()),
                String.valueOf(t.getHourlyRate()),
                String.valueOf(t.getTotalFee())
        );
    }

    private ParkingTicket deserializeTicket(String raw, boolean active) {
        List<String> parts = splitEscaped(raw);
        if (parts.size() < 13) {
            throw new IllegalStateException("Corrupt ticket record");
        }
        ParkingTicket ticket = new ParkingTicket(
                unescape(parts.get(0)),
                unescape(parts.get(1)),
                VehicleType.valueOf(parts.get(2)),
                unescape(parts.get(3)),
                unescape(parts.get(4)),
                Integer.parseInt(parts.get(5)),
                SlotType.valueOf(parts.get(6)),
                Instant.parse(parts.get(7))
        );
        if (!active && !parts.get(8).isEmpty()) {
            ticket.completeExit(
                    Instant.parse(parts.get(8)),
                    Long.parseLong(parts.get(9)),
                    Long.parseLong(parts.get(10)),
                    Double.parseDouble(parts.get(11)),
                    Double.parseDouble(parts.get(12))
            );
        }
        return ticket;
    }

    private static String escape(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\")
                .replace("|", "\\p")
                .replace("\n", "\\n")
                .replace("\r", "");
    }

    private static String unescape(String value) {
        StringBuilder sb = new StringBuilder();
        boolean escaped = false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (escaped) {
                if (c == 'p') {
                    sb.append('|');
                } else if (c == 'n') {
                    sb.append('\n');
                } else {
                    sb.append(c);
                }
                escaped = false;
            } else if (c == '\\') {
                escaped = true;
            } else {
                sb.append(c);
            }
        }
        if (escaped) {
            sb.append('\\');
        }
        return sb.toString();
    }

    private static List<String> splitEscaped(String raw) {
        List<String> parts = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean escaped = false;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (escaped) {
                current.append('\\').append(c);
                escaped = false;
            } else if (c == '\\') {
                escaped = true;
            } else if (c == '|') {
                parts.add(current.toString());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        if (escaped) {
            current.append('\\');
        }
        parts.add(current.toString());
        return parts;
    }
}

