package com.parkinglot.server;

import com.parkinglot.model.ParkingSlot;
import com.parkinglot.model.ParkingTicket;
import com.parkinglot.model.SlotType;
import com.parkinglot.model.VehicleType;
import com.parkinglot.service.ParkingLotService;
import com.parkinglot.service.PricingPolicy;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ParkingHttpServer {
    private final ParkingLotService service;
    private final Path webRoot;
    private final HttpServer server;
    private final ExecutorService executor;

    public ParkingHttpServer(int port, ParkingLotService service, Path webRoot) throws IOException {
        this.service = service;
        this.webRoot = webRoot.toAbsolutePath().normalize();
        this.server = HttpServer.create(new InetSocketAddress(port), 0);
        this.executor = Executors.newFixedThreadPool(8);
        this.server.setExecutor(this.executor);
        registerRoutes();
    }

    public int getPort() {
        return server.getAddress().getPort();
    }

    public void start() {
        server.start();
    }

    public void stop(int delaySeconds) {
        server.stop(delaySeconds);
        executor.shutdownNow();
    }

    private void registerRoutes() {
        server.createContext("/api/health", this::handleHealth);
        server.createContext("/api/state", this::handleState);
        server.createContext("/api/park", this::handlePark);
        server.createContext("/api/exit", this::handleExit);
        server.createContext("/api/search", this::handleSearch);
        server.createContext("/api/reset", this::handleReset);
        server.createContext("/", this::handleStatic);
    }

    private void handleHealth(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendError(exchange, 405, "Method not allowed.");
            return;
        }
        sendJson(exchange, 200, Map.of("status", "ok"));
    }

    private void handleState(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendError(exchange, 405, "Method not allowed.");
            return;
        }
        sendJson(exchange, 200, buildStatePayload());
    }

    private void handlePark(HttpExchange exchange) throws IOException {
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendError(exchange, 405, "Method not allowed.");
            return;
        }
        try {
            Map<String, Object> body = readJsonBody(exchange);
            String plate = asString(body.get("plateNumber"));
            VehicleType vehicleType = VehicleType.fromString(asString(body.get("vehicleType")));
            String driverName = asString(body.get("driverName"));
            Integer preferredFloor = asInteger(body.get("preferredFloor"));
            String preferredSlotId = asString(body.get("preferredSlotId"));

            ParkingTicket ticket = service.parkVehicle(plate, vehicleType, driverName, preferredFloor, preferredSlotId);
            Map<String, Object> response = new LinkedHashMap<>();
            response.put("ticket", toTicketMap(ticket, Instant.now()));
            response.put("state", buildStatePayload());
            sendJson(exchange, 201, response);
        } catch (ParkingLotService.BadRequestException | IllegalArgumentException e) {
            sendError(exchange, 400, e.getMessage());
        } catch (ParkingLotService.NotFoundException e) {
            sendError(exchange, 404, e.getMessage());
        } catch (ParkingLotService.ConflictException e) {
            sendError(exchange, 409, e.getMessage());
        } catch (Exception e) {
            sendError(exchange, 500, "Internal error: " + e.getMessage());
        }
    }

    private void handleExit(HttpExchange exchange) throws IOException {
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendError(exchange, 405, "Method not allowed.");
            return;
        }
        try {
            Map<String, Object> body = readJsonBody(exchange);
            String identifier = asString(body.get("identifier"));
            ParkingTicket receipt = service.exitVehicle(identifier);

            Map<String, Object> response = new LinkedHashMap<>();
            response.put("receipt", toTicketMap(receipt, Instant.now()));
            response.put("state", buildStatePayload());
            sendJson(exchange, 200, response);
        } catch (ParkingLotService.BadRequestException | IllegalArgumentException e) {
            sendError(exchange, 400, e.getMessage());
        } catch (ParkingLotService.NotFoundException e) {
            sendError(exchange, 404, e.getMessage());
        } catch (Exception e) {
            sendError(exchange, 500, "Internal error: " + e.getMessage());
        }
    }

    private void handleSearch(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendError(exchange, 405, "Method not allowed.");
            return;
        }
        String query = getQueryParam(exchange.getRequestURI().getRawQuery(), "q");
        Instant now = Instant.now();
        List<Map<String, Object>> results = new ArrayList<>();
        for (ParkingTicket ticket : service.searchTickets(query)) {
            results.add(toTicketMap(ticket, now));
        }
        sendJson(exchange, 200, Map.of("results", results));
    }

    private void handleReset(HttpExchange exchange) throws IOException {
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendError(exchange, 405, "Method not allowed.");
            return;
        }
        service.resetLot();
        sendJson(exchange, 200, Map.of("state", buildStatePayload()));
    }

    private void handleStatic(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendError(exchange, 405, "Method not allowed.");
            return;
        }
        String rawPath = exchange.getRequestURI().getPath();
        String relPath = ("/".equals(rawPath) || rawPath.isEmpty()) ? "index.html" : rawPath.substring(1);
        Path target = webRoot.resolve(relPath).normalize();

        if (!target.startsWith(webRoot) || !Files.exists(target) || Files.isDirectory(target)) {
            byte[] notFound = "404 Not Found".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
            exchange.sendResponseHeaders(404, notFound.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(notFound);
            }
            return;
        }

        byte[] content = Files.readAllBytes(target);
        exchange.getResponseHeaders().set("Content-Type", contentTypeFor(target.getFileName().toString()));
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(200, content.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(content);
        }
    }

    private Map<String, Object> buildStatePayload() {
        Instant now = Instant.now();
        List<ParkingSlot> allSlots = service.getAllSlots();
        List<ParkingTicket> activeTickets = service.getActiveTickets();
        List<ParkingTicket> historyTickets = service.getHistory();

        int totalSlots = allSlots.size();
        int occupiedSlots = activeTickets.size();
        int availableSlots = totalSlots - occupiedSlots;
        int occupancyPercent = totalSlots == 0 ? 0 : (int) Math.round((occupiedSlots * 100.0) / totalSlots);

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalSlots", totalSlots);
        summary.put("availableSlots", availableSlots);
        summary.put("occupiedSlots", occupiedSlots);
        summary.put("occupancyPercent", occupancyPercent);
        summary.put("totalRevenue", service.getTotalRevenue());
        summary.put("completedCount", historyTickets.size());

        Map<String, Object> byVehicle = new LinkedHashMap<>();
        for (VehicleType vt : VehicleType.values()) {
            byVehicle.put(vt.name(), service.countAvailableForVehicle(vt));
        }
        summary.put("availableForVehicle", byVehicle);

        Map<String, Object> bySlot = new LinkedHashMap<>();
        for (SlotType st : SlotType.values()) {
            bySlot.put(st.name(), service.countAvailableBySlotType(st));
        }
        summary.put("availableBySlotType", bySlot);

        List<Map<String, Object>> rates = new ArrayList<>();
        for (VehicleType vt : VehicleType.values()) {
            Map<String, Object> rate = new LinkedHashMap<>();
            rate.put("vehicleType", vt.name());
            rate.put("displayName", vt.getDisplayName());
            rate.put("hourlyRate", vt.getHourlyRate());
            rates.add(rate);
        }

        List<Map<String, Object>> slotMaps = new ArrayList<>();
        for (ParkingSlot slot : allSlots) {
            Map<String, Object> sm = new LinkedHashMap<>();
            sm.put("slotId", slot.getSlotId());
            sm.put("floor", slot.getFloor());
            sm.put("type", slot.getType().name());
            sm.put("typeLabel", slot.getType().getDisplayName());
            sm.put("occupied", slot.isOccupied());
            sm.put("currentTicketId", slot.getCurrentTicketId());
            if (slot.isOccupied() && slot.getCurrentTicketId() != null) {
                service.getActiveTicketById(slot.getCurrentTicketId())
                        .ifPresent(ticket -> sm.put("ticket", toTicketMap(ticket, now)));
            } else {
                sm.put("ticket", null);
            }
            slotMaps.add(sm);
        }

        List<Map<String, Object>> activeMaps = new ArrayList<>();
        for (ParkingTicket t : activeTickets) {
            activeMaps.add(toTicketMap(t, now));
        }

        List<Map<String, Object>> historyMaps = new ArrayList<>();
        for (ParkingTicket t : historyTickets) {
            historyMaps.add(toTicketMap(t, now));
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("summary", summary);
        payload.put("rates", rates);
        payload.put("slots", slotMaps);
        payload.put("activeTickets", activeMaps);
        payload.put("history", historyMaps);
        return payload;
    }

    private Map<String, Object> toTicketMap(ParkingTicket t, Instant now) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("ticketId", t.getTicketId());
        map.put("plateNumber", t.getPlateNumber());
        map.put("vehicleType", t.getVehicleType().name());
        map.put("vehicleLabel", t.getVehicleType().getDisplayName());
        map.put("driverName", t.getDriverName());
        map.put("slotId", t.getSlotId());
        map.put("floor", t.getFloor());
        map.put("slotType", t.getSlotType().name());
        map.put("entryTime", t.getEntryTime().toString());
        map.put("exitTime", t.getExitTime() == null ? null : t.getExitTime().toString());
        map.put("hourlyRate", t.getHourlyRate());
        map.put("active", t.isActive());

        if (t.isActive()) {
            PricingPolicy.FeeCalculation est = PricingPolicy.calculate(t.getVehicleType(), t.getEntryTime(), now);
            map.put("durationSeconds", est.durationSeconds());
            map.put("billedHours", est.billedHours());
            map.put("totalFee", est.totalFee());
        } else {
            map.put("durationSeconds", t.getDurationSeconds());
            map.put("billedHours", t.getBilledHours());
            map.put("totalFee", t.getTotalFee());
        }
        return map;
    }

    private Map<String, Object> readJsonBody(HttpExchange exchange) throws IOException {
        try (InputStream is = exchange.getRequestBody()) {
            String body = new String(is.readAllBytes(), StandardCharsets.UTF_8);
            return JsonUtil.parseObject(body);
        }
    }

    private void sendJson(HttpExchange exchange, int status, Object payload) throws IOException {
        byte[] bytes = JsonUtil.toJson(payload).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private void sendError(HttpExchange exchange, int status, String message) throws IOException {
        sendJson(exchange, status, Map.of("error", message == null ? "Request failed." : message));
    }

    private static String asString(Object val) {
        return val == null ? null : String.valueOf(val);
    }

    private static Integer asInteger(Object val) {
        if (val == null) {
            return null;
        }
        if (val instanceof Number n) {
            int i = n.intValue();
            return i <= 0 ? null : i;
        }
        String s = String.valueOf(val).trim();
        if (s.isEmpty()) {
            return null;
        }
        int parsed = Integer.parseInt(s);
        return parsed <= 0 ? null : parsed;
    }

    private static String getQueryParam(String rawQuery, String key) {
        if (rawQuery == null || rawQuery.isEmpty()) {
            return "";
        }
        for (String pair : rawQuery.split("&")) {
            int idx = pair.indexOf('=');
            if (idx > 0) {
                String k = URLDecoder.decode(pair.substring(0, idx), StandardCharsets.UTF_8);
                if (k.equals(key)) {
                    return URLDecoder.decode(pair.substring(idx + 1), StandardCharsets.UTF_8);
                }
            }
        }
        return "";
    }

    private static String contentTypeFor(String fileName) {
        String lower = fileName.toLowerCase();
        if (lower.endsWith(".html")) {
            return "text/html; charset=utf-8";
        }
        if (lower.endsWith(".css")) {
            return "text/css; charset=utf-8";
        }
        if (lower.endsWith(".js")) {
            return "application/javascript; charset=utf-8";
        }
        if (lower.endsWith(".json")) {
            return "application/json; charset=utf-8";
        }
        if (lower.endsWith(".svg")) {
            return "image/svg+xml";
        }
        return "application/octet-stream";
    }
}

