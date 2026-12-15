package com.parkinglot;

import com.parkinglot.server.ParkingHttpServer;
import com.parkinglot.service.ParkingLotService;

import java.nio.file.Path;
import java.nio.file.Paths;

public class Main {
    public static void main(String[] args) throws Exception {
        int port = 8080;
        String envPort = System.getenv("PORT");
        if (envPort != null && !envPort.isBlank()) {
            port = Integer.parseInt(envPort.trim());
        } else if (args.length > 0 && !args[0].isBlank()) {
            port = Integer.parseInt(args[0].trim());
        }

        Path projectRoot = Paths.get("").toAbsolutePath().normalize();
        Path dataFile = projectRoot.resolve("data").resolve("parking-state.db");
        Path webRoot = projectRoot.resolve("web");

        ParkingLotService service = new ParkingLotService(dataFile);
        ParkingHttpServer server = new ParkingHttpServer(port, service, webRoot);
        server.start();

        System.out.println("========================================");
        System.out.println("  SmartPark - Parking Lot System");
        System.out.println("  Running at: http://localhost:" + server.getPort());
        System.out.println("  Data file : " + dataFile);
        System.out.println("========================================");

        Runtime.getRuntime().addShutdownHook(new Thread(() -> server.stop(0)));
    }
}

