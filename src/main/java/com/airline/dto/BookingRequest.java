package com.airline.dto;

import com.airline.model.SeatClass;
import lombok.Builder;
import lombok.Getter;
import lombok.extern.jackson.Jacksonized;

// Builder pattern showcase.
// @Jacksonized lets Jackson deserialize JSON into a @Builder class without a no-args constructor.
// In tests, construct it as: BookingRequest.builder().flightId("FL001").passengerName("Alice")
//                                          .seatClass(SeatClass.ECONOMY).build();
@Getter
@Builder
@Jacksonized
public class BookingRequest {
    private final String flightId;
    private final String passengerName;
    private final SeatClass seatClass;
}