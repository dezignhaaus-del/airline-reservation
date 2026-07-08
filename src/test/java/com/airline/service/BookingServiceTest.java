package com.airline.service;

import com.airline.dto.BookingRequest;
import com.airline.dto.BookingResponse;
import com.airline.exception.BookingException;
import com.airline.factory.PricingStrategyFactory;
import com.airline.model.Booking;
import com.airline.model.BookingStatus;
import com.airline.model.Flight;
import com.airline.model.SeatClass;
import com.airline.repository.BookingRepository;
import com.airline.repository.FlightRepository;
import com.airline.strategy.BusinessPricingStrategy;
import com.airline.strategy.EconomyPricingStrategy;
import com.airline.strategy.FirstClassPricingStrategy;
import com.airline.strategy.VeteranPricingStrategy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class BookingServiceTest {

    private BookingRepository bookingRepository;
    private FlightRepository flightRepository;
    private BookingService bookingService;

    @BeforeEach
    void setUp() {
        bookingRepository = mock(BookingRepository.class);
        flightRepository  = mock(FlightRepository.class);

        // Real strategies — we want to test their pricing, not mock it away
        PricingStrategyFactory factory = new PricingStrategyFactory(
                new EconomyPricingStrategy(),
                new BusinessPricingStrategy(),
                new FirstClassPricingStrategy(),
                new VeteranPricingStrategy()
        );
        bookingService = new BookingService(bookingRepository, flightRepository, factory);
    }

    @Test
    void businessSeatCostsMoreThanEconomy() {
        when(flightRepository.findById("FL001")).thenReturn(Optional.of(sampleFlight(100.00)));
        when(flightRepository.save(any())).thenAnswer(call -> call.getArgument(0));
        when(bookingRepository.save(any())).thenAnswer(call -> call.getArgument(0));

        // Builder pattern makes the intent of each request clear
        BookingRequest economyRequest  = BookingRequest.builder().flightId("FL001").passengerName("Alice").seatClass(SeatClass.ECONOMY).build();
        BookingRequest businessRequest = BookingRequest.builder().flightId("FL001").passengerName("Bob").seatClass(SeatClass.BUSINESS).build();

        double economyPrice  = bookingService.createBooking(economyRequest).totalPrice();
        double businessPrice = bookingService.createBooking(businessRequest).totalPrice();

        assertTrue(businessPrice > economyPrice, "Business class should cost more than economy");
    }

    @Test
    void firstClassCostsMoreThanBusiness() {
        when(flightRepository.findById("FL001")).thenReturn(Optional.of(sampleFlight(100.00)));
        when(flightRepository.save(any())).thenAnswer(call -> call.getArgument(0));
        when(bookingRepository.save(any())).thenAnswer(call -> call.getArgument(0));

        BookingRequest businessRequest   = BookingRequest.builder().flightId("FL001").passengerName("Bob").seatClass(SeatClass.BUSINESS).build();
        BookingRequest firstClassRequest = BookingRequest.builder().flightId("FL001").passengerName("Carol").seatClass(SeatClass.FIRST_CLASS).build();

        double businessPrice   = bookingService.createBooking(businessRequest).totalPrice();
        double firstClassPrice = bookingService.createBooking(firstClassRequest).totalPrice();

        assertTrue(firstClassPrice > businessPrice, "First class should cost more than business");
    }

    @Test
    void cancellingABookingChangesStatusToCancelled() {
        Booking confirmedBooking = sampleBooking(BookingStatus.CONFIRMED);
        when(bookingRepository.findById("B001")).thenReturn(Optional.of(confirmedBooking));
        when(bookingRepository.save(any())).thenAnswer(call -> call.getArgument(0));
        when(flightRepository.findById("FL001")).thenReturn(Optional.of(sampleFlight(100.00)));
        when(flightRepository.save(any())).thenAnswer(call -> call.getArgument(0));

        BookingResponse response = bookingService.cancelBooking("B001");

        assertEquals(BookingStatus.CANCELLED, response.status());
    }

    @Test
    void cancellingAnAlreadyCancelledBookingThrows() {
        Booking alreadyCancelled = sampleBooking(BookingStatus.CANCELLED);
        when(bookingRepository.findById("B001")).thenReturn(Optional.of(alreadyCancelled));

        assertThrows(BookingException.class, () -> bookingService.cancelBooking("B001"));
    }

    @Test
    void bookingAFlightWithNoSeatsThrows() {
        Flight fullFlight = Flight.builder()
                .id("FL001").origin("NY").destination("LA")
                .departureTime(LocalDateTime.now().plusDays(1))
                .availableSeats(0)
                .basePrice(100.00)
                .build();
        when(flightRepository.findById("FL001")).thenReturn(Optional.of(fullFlight));

        BookingRequest request = BookingRequest.builder()
                .flightId("FL001").passengerName("Alice").seatClass(SeatClass.ECONOMY).build();

        assertThrows(BookingException.class, () -> bookingService.createBooking(request));
    }

    // ---- helpers ----

    private Flight sampleFlight(double basePrice) {
        return Flight.builder()
                .id("FL001")
                .origin("New York")
                .destination("London")
                .departureTime(LocalDateTime.now().plusDays(3))
                .availableSeats(50)
                .basePrice(basePrice)
                .build();
    }

    private Booking sampleBooking(BookingStatus status) {
        return Booking.builder()
                .id("B001")
                .flightId("FL001")
                .passengerName("Alice")
                .seatClass(SeatClass.ECONOMY)
                .status(status)
                .totalPrice(100.00)
                .bookedAt(LocalDateTime.now())
                .build();
    }
}