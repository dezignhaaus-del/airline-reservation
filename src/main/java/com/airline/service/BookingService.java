package com.airline.service;

import com.airline.dto.BookingRequest;
import com.airline.dto.BookingResponse;
import com.airline.exception.BookingException;
import com.airline.factory.PricingStrategyFactory;
import com.airline.model.Booking;
import com.airline.model.BookingStatus;
import com.airline.model.Flight;
import com.airline.repository.BookingRepository;
import com.airline.repository.FlightRepository;
import com.airline.strategy.PricingStrategy;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

// The heart of the application. Notice what is NOT here:
//   - No "if seatClass == BUSINESS" — the strategy handles that
//   - No "new InMemoryBookingRepository()" — Spring injects the interface
//   - No HTTP concepts (status codes, @RequestBody) — that belongs in the controller
@Service
public class BookingService {

    private final BookingRepository bookingRepository;
    private final FlightRepository flightRepository;
    private final PricingStrategyFactory pricingStrategyFactory;

    public BookingService(BookingRepository bookingRepository,
                          FlightRepository flightRepository,
                          PricingStrategyFactory pricingStrategyFactory) {
        this.bookingRepository = bookingRepository;
        this.flightRepository = flightRepository;
        this.pricingStrategyFactory = pricingStrategyFactory;
    }

    public BookingResponse createBooking(BookingRequest request) {
        Flight flight = flightRepository.findById(request.getFlightId())
                .orElseThrow(() -> new BookingException("Flight not found: " + request.getFlightId()));

        // Factory gives us the right strategy; we call it without caring which one it is
        PricingStrategy pricingStrategy = pricingStrategyFactory.getStrategy(request.getSeatClass());
        double totalPrice = pricingStrategy.calculatePrice(flight);

        // reserveSeat() is atomic — returns false if the seat was already taken by a concurrent request
        if (!flight.reserveSeat()) {
            throw new BookingException("No seats available on flight " + request.getFlightId());
        }
        flightRepository.save(flight);

        // Builder pattern: readable construction with many fields, impossible to mix up order
        Booking booking = Booking.builder()
                .id(UUID.randomUUID().toString())
                .flightId(request.getFlightId())
                .passengerName(request.getPassengerName())
                .seatClass(request.getSeatClass())
                .status(BookingStatus.CONFIRMED)
                .totalPrice(totalPrice)
                .bookedAt(LocalDateTime.now())
                .build();

        return toResponse(bookingRepository.save(booking));
    }

    public BookingResponse getBooking(String id) {
        Booking booking = bookingRepository.findById(id)
                .orElseThrow(() -> new BookingException("Booking not found: " + id));
        return toResponse(booking);
    }

    public BookingResponse cancelBooking(String id) {
        Booking booking = bookingRepository.findById(id)
                .orElseThrow(() -> new BookingException("Booking not found: " + id));

        if (booking.getStatus() == BookingStatus.CANCELLED) {
            throw new BookingException("Booking " + id + " is already cancelled");
        }

        booking.cancel();

        flightRepository.findById(booking.getFlightId()).ifPresent(flight -> {
            flight.releaseSeat();
            flightRepository.save(flight);
        });

        return toResponse(bookingRepository.save(booking));
    }

    public List<BookingResponse> getAllBookings() {
        return bookingRepository.findAll().stream()
                .map(this::toResponse)
                .toList();
    }

    private BookingResponse toResponse(Booking booking) {
        return new BookingResponse(
                booking.getId(),
                booking.getFlightId(),
                booking.getPassengerName(),
                booking.getSeatClass(),
                booking.getStatus(),
                booking.getTotalPrice(),
                booking.getBookedAt()
        );
    }
}