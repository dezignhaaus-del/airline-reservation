package com.airline.model;

import lombok.Builder;
import lombok.Getter;
import lombok.AccessLevel;

import java.time.LocalDateTime;
import java.util.concurrent.atomic.AtomicInteger;

@Getter
@Builder
public class Flight {
    private final String id;
    private final String origin;
    private final String destination;
    private final LocalDateTime departureTime;
    // Suppressed so we can expose int getAvailableSeats() instead of AtomicInteger.
    // Callers never need to know the internal representation is atomic.
    @Getter(AccessLevel.NONE)
    private final AtomicInteger availableSeats;
    private final double basePrice;

    // Same signature as before — FlightService and FlightResponse need no changes.
    public int getAvailableSeats() {
        return availableSeats.get();
    }

    // Returns true if the seat was reserved, false if none were available.
    // compareAndSet loop guarantees no two threads can both decrement the same count:
    //   Thread A reads 1, Thread B reads 1 — only one compareAndSet(1→0) wins;
    //   the other retries, finds 0, and returns false.
    public boolean reserveSeat() {
        int current;
        do {
            current = availableSeats.get();
            if (current <= 0) {
                return false;
            }
        } while (!availableSeats.compareAndSet(current, current - 1));
        return true;
    }

    public void releaseSeat() {
        availableSeats.incrementAndGet();
    }

    // Partial builder — Lombok merges this with its generated FlightBuilder.
    // We override only availableSeats(int) so callers keep using plain ints (.availableSeats(120)).
    // Lombok skips generating its own availableSeats setter because ours already exists.
    public static class FlightBuilder {
        private AtomicInteger availableSeats;

        public FlightBuilder availableSeats(int seats) {
            this.availableSeats = new AtomicInteger(seats);
            return this;
        }
    }
}