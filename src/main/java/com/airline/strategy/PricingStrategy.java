package com.airline.strategy;

import com.airline.model.Flight;

// Strategy pattern: one interface, many interchangeable implementations.
// BookingService calls calculatePrice() without knowing which strategy it's using.
// To add a new seat class: add one class that implements this interface. Nothing else changes.
public interface PricingStrategy {
    double calculatePrice(Flight flight);
}