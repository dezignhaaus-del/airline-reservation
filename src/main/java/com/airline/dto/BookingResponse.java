package com.airline.dto;

import com.airline.model.BookingStatus;
import com.airline.model.SeatClass;

import java.time.LocalDateTime;

public record BookingResponse(
        String id,
        String flightId,
        String passengerName,
        SeatClass seatClass,
        BookingStatus status,
        double totalPrice,
        LocalDateTime bookedAt
) {}