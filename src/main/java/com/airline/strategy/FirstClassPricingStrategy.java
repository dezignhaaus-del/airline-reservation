package com.airline.strategy;

import com.airline.model.Flight;
import org.springframework.stereotype.Component;

@Component
public class FirstClassPricingStrategy implements PricingStrategy {

    private static final double MULTIPLIER = 2.5;

    @Override
    public double calculatePrice(Flight flight) {
        return flight.getBasePrice() * MULTIPLIER;
    }
}