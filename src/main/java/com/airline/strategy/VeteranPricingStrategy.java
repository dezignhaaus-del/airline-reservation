package com.airline.strategy;

import com.airline.model.Flight;
import org.springframework.stereotype.Component;

// Veterans receive a 25% discount off the base price.
@Component
public class VeteranPricingStrategy implements PricingStrategy {

    private static final double DISCOUNT = 0.75;

    @Override
    public double calculatePrice(Flight flight) {
        return flight.getBasePrice() * DISCOUNT;
    }
}
