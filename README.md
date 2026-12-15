# SmartPark — Parking Lot Management System

A simple, dependency-free **Parking Lot Management System** built strictly with **Java (JDK 17)**, **HTML**, **CSS**, and **JavaScript**.

## Features

- **Multi-Floor Parking Layout**: 2 floors, 24 total slots (`BIKE`, `CAR`, and `LARGE` slots per floor).
- **Smart Vehicle Check-In**:
  - Supports `MOTORCYCLE` ($2/hr), `CAR` ($5/hr), and `TRUCK` ($8/hr).
  - Automatic best-fit slot assignment (exact slot size first, larger compatible slot fallback) or manual slot selection directly from the live map.
  - Optional floor preference and driver name.
  - Prevents duplicate active license plates and incompatible slot assignments.
- **Check-Out & Automated Billing**:
  - Exit using Ticket ID (e.g. `TKT-1001`), License Plate, or one-click check-out from the live map / active vehicles table.
  - Calculates duration, billed hours (minimum 1 hour, rounded up), total fee, and generates an instant receipt.
- **Live Dashboard & Map**:
  - Real-time KPI cards (Total Slots, Available, Occupied %, Total Revenue).
  - Interactive floor-by-floor parking map with search and filters (floor, slot type, status).
  - Active Vehicles and Completed History tables.
- **Local Persistence**: Saves active tickets, history, and revenue to `data/parking-state.db` so data survives server restarts.

## Project Structure

```
Parking_lot/
├── src/com/parkinglot/
│   ├── Main.java                  # Application entry point
│   ├── model/                     # VehicleType, SlotType, ParkingSlot, ParkingTicket
│   ├── service/                   # ParkingLotService, PricingPolicy, StorageService
│   ├── server/                    # ParkingHttpServer, JsonUtil
│   └── test/ParkingLotTest.java   # Automated unit & HTTP API tests
├── web/
│   ├── index.html                 # Dashboard UI
│   ├── styles.css                 # Responsive styling
│   └── app.js                     # Frontend state, API calls, live map & receipts
└── run.ps1                        # PowerShell compile & start helper
```

## Quick Start (JDK 17+)

### Windows PowerShell

```powershell
.\run.ps1
```

Or compile and run manually from the `Parking_lot` root directory:

```powershell
New-Item -ItemType Directory -Force -Path out | Out-Null
javac -d out (Get-ChildItem -Recurse -Filter *.java src | ForEach-Object { $_.FullName })
java -cp out com.parkinglot.Main
```

Then open **http://localhost:8080** in your browser.

## Run Automated Tests

```powershell
New-Item -ItemType Directory -Force -Path out | Out-Null
javac -d out (Get-ChildItem -Recurse -Filter *.java src | ForEach-Object { $_.FullName })
java -cp out com.parkinglot.test.ParkingLotTest
```

