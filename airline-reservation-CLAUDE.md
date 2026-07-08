# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Purpose

A teaching codebase — not a production system. Every design decision should be explainable. Prefer one well-commented class that demonstrates a principle clearly over three abstract classes that hide it.

## Commands

```bash
# Run the application
mvn spring-boot:run

# Run all tests
mvn test

# Run a single test class
mvn test -Dtest=BookingServiceTest

# Build without running tests
mvn package -DskipTests

# Hit the API once running (port 8080)
curl http://localhost:8080/api/flights
curl -X POST http://localhost:8080/api/bookings -H "Content-Type: application/json" \
     -d '{"flightId":"FL001","passengerName":"Alice","seatClass":"BUSINESS"}'
```

## Package Layout

```
com.airline
├── controller/       HTTP layer only — no business logic, no null checks
├── service/          All business rules live here
├── repository/       In-memory HashMap stores; interfaces only, no Spring Data
├── model/            Plain Java objects (no annotations beyond @Getter/@Builder)
├── dto/              Request/Response shapes — decoupled from model
├── strategy/         Pricing strategies (the main pattern showcase)
├── factory/          PricingStrategyFactory — the secondary pattern showcase
└── exception/        Custom exceptions + one @ControllerAdvice handler
```

## Architecture: How the Layers Connect

```
HTTP Request
    -> Controller        (validates shape of request, delegates immediately)
    -> Service           (owns business logic, calls repository + strategy)
    -> Repository        (pure storage: get/save/delete over a HashMap)
    -> Strategy          (called by service to calculate price)
```

The controller never touches the repository. The repository never calls the service. Each layer has exactly one reason to change.

## The Three Design Patterns

### Strategy — `strategy/PricingStrategy.java`
The core teaching example. One interface, three implementations.

```
PricingStrategy (interface)
    calculatePrice(Flight flight) -> double

EconomyPricingStrategy    — base price * 1.0
BusinessPricingStrategy   — base price * 1.8
FirstClassPricingStrategy — base price * 2.5
```

The `BookingService` never says `if (seatClass == BUSINESS)`. It just calls `strategy.calculatePrice(flight)`. That is the entire point. When a new seat class appears, you add one class, nothing else changes — this is the Open/Closed Principle made concrete.

### Factory — `factory/PricingStrategyFactory.java`
Single method: `getStrategy(SeatClass seatClass) -> PricingStrategy`. Keeps the `switch` in one place. `BookingService` asks for a strategy by seat class and never knows which implementation it gets.

### Builder — `model/Flight.java`, `model/Booking.java`, `dto/BookingRequest.java`
Lombok `@Builder`. The seed data in `AirlineReservationApplication` and the booking creation in `BookingService` show why Builder matters: many fields, readable construction, impossible to silently mix up argument order. `@Jacksonized` on `BookingRequest` lets Jackson deserialize JSON into a `@Builder` class.

## The Five Key Classes (read these first)

| Class | What it teaches |
|---|---|
| `BookingService` | Single Responsibility + Dependency Inversion (depends on interfaces, not impls) |
| `PricingStrategy` + implementations | Open/Closed Principle + Strategy pattern |
| `PricingStrategyFactory` | Factory pattern; the one switch statement lives here alone |
| `BookingRequest` | Builder pattern + `@Jacksonized` for JSON compatibility |
| `GlobalExceptionHandler` | Single place for error formatting; keeps controllers clean |

## Models

**`Flight`** — `id`, `origin`, `destination`, `departureTime` (LocalDateTime), `availableSeats`, `basePrice` (double)

**`Booking`** — `id`, `flightId`, `passengerName`, `seatClass` (enum), `status` (enum: CONFIRMED / CANCELLED), `totalPrice`, `bookedAt`

`availableSeats` and `status` are the only mutable fields — they change via `flight.reserveSeat()` / `flight.releaseSeat()` and `booking.cancel()`.

## Repository Contract

Each repository is an interface with a HashMap implementation alongside it:

```java
public interface BookingRepository {
    Booking save(Booking booking);
    Optional<Booking> findById(String id);
    List<Booking> findAll();
}
```

`BookingService` depends on the interface — swap the implementation without touching the service. That is Dependency Inversion shown directly.

## REST Endpoints

| Method | Path | What it does |
|---|---|---|
| GET | `/api/flights` | List all flights |
| GET | `/api/flights/{id}` | Get one flight |
| POST | `/api/bookings` | Create a booking (triggers pricing) |
| GET | `/api/bookings/{id}` | Get booking details |
| DELETE | `/api/bookings/{id}` | Cancel a booking |
| GET | `/api/bookings` | List all bookings |

Controllers return `ResponseEntity<T>`. They contain no `if` statements about business rules.

## Exception Handling

Two custom exceptions:
- `FlightNotFoundException` — flight ID does not exist
- `BookingException` — business rule failures (no seats, already cancelled, not found)

One `@RestControllerAdvice` (`GlobalExceptionHandler`) maps each to an HTTP status and a consistent JSON error body `{ "error": "...", "message": "..." }`. Controllers never catch exceptions.

## SOLID Cheat-Sheet for This Codebase

| Principle | Where to see it |
|---|---|
| **S**ingle Responsibility | `BookingService` books; `PricingStrategyFactory` chooses strategies. They never swap jobs. |
| **O**pen/Closed | Add `PremiumEconomyPricingStrategy` without editing any existing class. |
| **L**iskov Substitution | Any `PricingStrategy` implementation can replace another without breaking `BookingService`. |
| **I**nterface Segregation | `BookingRepository` and `FlightRepository` are separate interfaces — nothing implements both. |
| **D**ependency Inversion | `BookingService` takes `BookingRepository` (interface) in its constructor, not `InMemoryBookingRepository`. |

## What to Avoid

- Do not add a database or Spring Data JPA — the HashMap repositories are the point.
- Do not add authentication or security — it obscures the patterns.
- Do not put business logic (`if seatClass == ...`) in controllers or repositories.
- Do not use `@Autowired` on fields — constructor injection only (testable, visible dependencies).