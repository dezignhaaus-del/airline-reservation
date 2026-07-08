package com.airline.model;

import lombok.Builder;
import lombok.Getter;

import java.time.LocalDateTime;

@Getter
@Builder
public class Booking {
    private final String id;
    private final String flightId;
    private final String passengerName;
    private final SeatClass seatClass;
    private BookingStatus status;     // mutable — changes when cancelled
    private final double totalPrice;
    private final LocalDateTime bookedAt;

    public void cancel() {
        this.status = BookingStatus.CANCELLED;
    }
}