package com.airline.repository;

import com.airline.model.Flight;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

// Dependency Inversion in action: BookingService depends on FlightRepository (the interface above),
// not on this class. Swap this out for a real DB implementation and nothing else changes.
@Repository
public class InMemoryFlightRepository implements FlightRepository {

    private final Map<String, Flight> store = new HashMap<>();

    @Override
    public Flight save(Flight flight) {
        store.put(flight.getId(), flight);
        return flight;
    }

    @Override
    public Optional<Flight> findById(String id) {
        return Optional.ofNullable(store.get(id));
    }

    @Override
    public List<Flight> findAll() {
        return new ArrayList<>(store.values());
    }
}