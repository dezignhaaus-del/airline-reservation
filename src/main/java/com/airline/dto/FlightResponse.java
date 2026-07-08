package com.airline.dto;

import java.time.LocalDateTime;

public record FlightResponse(
        String id,
        String origin,
        String destination,
        LocalDateTime departureTime,
        int availableSeats,
        double basePrice
) {}