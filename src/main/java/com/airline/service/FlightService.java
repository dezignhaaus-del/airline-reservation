package com.airline.service;

import com.airline.dto.FlightResponse;
import com.airline.exception.FlightNotFoundException;
import com.airline.model.Flight;
import com.airline.repository.FlightRepository;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class FlightService {

    private final FlightRepository flightRepository;

    public FlightService(FlightRepository flightRepository) {
        this.flightRepository = flightRepository;
    }

    public List<FlightResponse> getAllFlights() {
        return flightRepository.findAll().stream()
                .map(this::toResponse)
                .toList();
    }

    public FlightResponse getFlightById(String id) {
        return toResponse(loadFlight(id));
    }

    // Package-private so BookingService can load the Flight model (not just the DTO)
    // without duplicating the not-found logic.
    Flight loadFlight(String id) {
        return flightRepository.findById(id)
                .orElseThrow(() -> new FlightNotFoundException(id));
    }

    private FlightResponse toResponse(Flight flight) {
        return new FlightResponse(
                flight.getId(),
                flight.getOrigin(),
                flight.getDestination(),
                flight.getDepartureTime(),
                flight.getAvailableSeats(),
                flight.getBasePrice()
        );
    }
}