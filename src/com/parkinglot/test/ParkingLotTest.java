package com.parkinglot.test;

import com.parkinglot.model.ParkingTicket;
import com.parkinglot.model.SlotType;
import com.parkinglot.model.VehicleType;
import com.parkinglot.server.ParkingHttpServer;
import com.parkinglot.service.ParkingLotService;
import com.parkinglot.service.PricingPolicy;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

public class ParkingLotTest {
    private static int passed = 0;

    public static void main(String[] args) throws Exception {
        testPricingPolicy();
        testServiceAllocationAndValidation();
        testPersistenceAcrossReload();
        testHttpEndpoints();
        System.out.println("ALL TESTS PASSED (" + passed + " assertions)");
    }

    private static void testPricingPolicy() {
        Instant entry = Instant.parse("2026-01-01T10:00:00Z");

        var minCar = PricingPolicy.calculate(VehicleType.CAR, entry, entry.plusSeconds(30));
        assertEq(1L, minCar.billedHours(), "30s should bill minimum 1 hour");
        assertClose(5.00, minCar.totalFee(), "Car 1h fee");

        var exactHour = PricingPolicy.calculate(VehicleType.MOTORCYCLE, entry, entry.plus(60, ChronoUnit.MINUTES));
        assertEq(1L, exactHour.billedHours(), "60m should bill 1 hour");
        assertClose(2.00, exactHour.totalFee(), "Motorcycle 1h fee");

        var overHour = PricingPolicy.calculate(VehicleType.TRUCK, entry, entry.plus(61, ChronoUnit.MINUTES));
        assertEq(2L, overHour.billedHours(), "61m should round up to 2 hours");
        assertClose(16.00, overHour.totalFee(), "Truck 2h fee");
    }

    private static void testServiceAllocationAndValidation() throws Exception {
        Path tempDir = Files.createTempDirectory("parking-service-test");
        Path stateFile = tempDir.resolve("state.db");
        ParkingLotService service = new ParkingLotService(stateFile);

        assertEq(24, service.getAllSlots().size(), "Default lot should have 24 slots");
        assertEq(8, service.countAvailableBySlotType(SlotType.BIKE), "Should have 8 bike slots");
        assertEq(12, service.countAvailableBySlotType(SlotType.CAR), "Should have 12 car slots");
        assertEq(4, service.countAvailableBySlotType(SlotType.LARGE), "Should have 4 large slots");

        // Exact-fit allocation
        ParkingTicket bike = service.parkVehicle("ka-01-b-100", VehicleType.MOTORCYCLE, "Sam", null, null);
        assertEq("F1-B1", bike.getSlotId(), "First motorcycle gets F1-B1");
        assertEq("KA-01-B-100", bike.getPlateNumber(), "Plate should be normalized uppercase");

        ParkingTicket car = service.parkVehicle("KA 01 C 200", VehicleType.CAR, "Alex", null, null);
        assertEq("F1-C1", car.getSlotId(), "First car gets F1-C1");

        ParkingTicket truck = service.parkVehicle("KA-01-T-300", VehicleType.TRUCK, "", null, null);
        assertEq("F1-L1", truck.getSlotId(), "First truck gets F1-L1");

        // Duplicate plate rejected
        assertThrows(ParkingLotService.ConflictException.class,
                () -> service.parkVehicle("ka 01 c 200", VehicleType.CAR, "", null, null),
                "Duplicate active plate must fail with ConflictException");

        // Invalid plate rejected
        assertThrows(ParkingLotService.BadRequestException.class,
                () -> service.parkVehicle("A", VehicleType.CAR, "", null, null),
                "1-char plate must fail validation");

        // Incompatible manual slot rejected
        assertThrows(ParkingLotService.BadRequestException.class,
                () -> service.parkVehicle("KA-01-T-301", VehicleType.TRUCK, "", null, "F1-C2"),
                "Truck in CAR slot must fail");

        // Exit by plate after 2.5 hours -> bills 3 hours for Car ($15)
        Instant entryTime = car.getEntryTime();
        ParkingTicket receipt = service.exitVehicleAt("KA 01 C 200", entryTime.plus(150, ChronoUnit.MINUTES));
        assertEq(3L, receipt.getBilledHours(), "2.5h should bill 3 hours");
        assertClose(15.00, receipt.getTotalFee(), "Car 3h fee should be 15.00");
        assertClose(15.00, service.getTotalRevenue(), "Total revenue should be 15.00");
        assertEq(12, service.countAvailableBySlotType(SlotType.CAR), "Freed car slot should be available again");
    }

    private static void testPersistenceAcrossReload() throws Exception {
        Path tempDir = Files.createTempDirectory("parking-persist-test");
        Path stateFile = tempDir.resolve("state.db");

        ParkingLotService first = new ParkingLotService(stateFile);
        ParkingTicket t1 = first.parkVehicle("MH-12-XY-9999", VehicleType.CAR, "Priya", 2, null);
        assertEq(2, t1.getFloor(), "Preferred floor 2 should be respected");
        ParkingTicket t2 = first.parkVehicle("MH-12-AB-1111", VehicleType.MOTORCYCLE, "Ravi", null, null);
        first.exitVehicleAt(t2.getTicketId(), t2.getEntryTime().plusSeconds(120));

        // Reload new service instance from same state file
        ParkingLotService reloaded = new ParkingLotService(stateFile);
        assertEq(1, reloaded.getActiveTickets().size(), "Reloaded service should restore 1 active ticket");
        assertEq(1, reloaded.getHistory().size(), "Reloaded service should restore 1 history ticket");
        assertClose(2.00, reloaded.getTotalRevenue(), "Reloaded service should restore revenue");
        assertTrue(reloaded.getActiveTicketById(t1.getTicketId()).isPresent(), "Active ticket should exist after reload");
    }

    private static void testHttpEndpoints() throws Exception {
        Path tempDir = Files.createTempDirectory("parking-http-test");
        Path stateFile = tempDir.resolve("state.db");
        Path webRoot = Path.of("web").toAbsolutePath().normalize();

        ParkingLotService service = new ParkingLotService(stateFile);
        ParkingHttpServer server = new ParkingHttpServer(0, service, webRoot);
        server.start();

        try {
            int port = server.getPort();
            String baseUrl = "http://127.0.0.1:" + port;
            HttpClient client = HttpClient.newHttpClient();

            HttpResponse<String> indexRes = client.send(
                    HttpRequest.newBuilder(URI.create(baseUrl + "/")).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEq(200, indexRes.statusCode(), "GET / should return 200");
            assertTrue(indexRes.body().contains("SmartPark"), "Index page should contain SmartPark");

            HttpResponse<String> healthRes = client.send(
                    HttpRequest.newBuilder(URI.create(baseUrl + "/api/health")).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEq(200, healthRes.statusCode(), "GET /api/health should return 200");

            HttpResponse<String> parkRes = client.send(
                    HttpRequest.newBuilder(URI.create(baseUrl + "/api/park"))
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString("{\"plateNumber\":\"DL-04-CA-7788\",\"vehicleType\":\"CAR\",\"driverName\":\"Neha\"}"))
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEq(201, parkRes.statusCode(), "POST /api/park should return 201");
            assertTrue(parkRes.body().contains("DL-04-CA-7788"), "Park response should include plate");

            HttpResponse<String> dupRes = client.send(
                    HttpRequest.newBuilder(URI.create(baseUrl + "/api/park"))
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString("{\"plateNumber\":\"DL-04-CA-7788\",\"vehicleType\":\"CAR\"}"))
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEq(409, dupRes.statusCode(), "Duplicate park should return 409");

            HttpResponse<String> exitRes = client.send(
                    HttpRequest.newBuilder(URI.create(baseUrl + "/api/exit"))
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString("{\"identifier\":\"DL-04-CA-7788\"}"))
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEq(200, exitRes.statusCode(), "POST /api/exit should return 200");
            assertTrue(exitRes.body().contains("\"totalFee\":5.0"), "Exit receipt should show 5.0 fee");

            HttpResponse<String> resetRes = client.send(
                    HttpRequest.newBuilder(URI.create(baseUrl + "/api/reset"))
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString("{}"))
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEq(200, resetRes.statusCode(), "POST /api/reset should return 200");
        } finally {
            server.stop(0);
        }
    }

    private static void assertEq(Object expected, Object actual, String msg) {
        if (!expected.equals(actual)) {
            throw new AssertionError(msg + " — expected: " + expected + ", actual: " + actual);
        }
        passed++;
    }

    private static void assertClose(double expected, double actual, String msg) {
        if (Math.abs(expected - actual) > 0.001) {
            throw new AssertionError(msg + " — expected: " + expected + ", actual: " + actual);
        }
        passed++;
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) {
            throw new AssertionError(msg);
        }
        passed++;
    }

    private static void assertThrows(Class<? extends Throwable> expectedType, ThrowingRunnable fn, String msg) {
        try {
            fn.run();
        } catch (Throwable t) {
            if (expectedType.isInstance(t)) {
                passed++;
                return;
            }
            throw new AssertionError(msg + " — threw " + t.getClass().getSimpleName() + " instead of " + expectedType.getSimpleName());
        }
        throw new AssertionError(msg + " — nothing thrown");
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }
}

