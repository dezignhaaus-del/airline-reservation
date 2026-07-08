package com.airline.strategy;

import com.airline.model.Flight;
import org.springframework.stereotype.Component;

@Component
public class BusinessPricingStrategy implements PricingStrategy {

    private static final double MULTIPLIER = 1.8;

    @Override
    public double calculatePrice(Flight flight) {
        return flight.getBasePrice() * MULTIPLIER;
    }
}