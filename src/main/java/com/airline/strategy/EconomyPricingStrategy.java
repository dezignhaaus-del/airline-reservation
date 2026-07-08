package com.airline.strategy;

import com.airline.model.Flight;
import org.springframework.stereotype.Component;

@Component
public class EconomyPricingStrategy implements PricingStrategy {

    @Override
    public double calculatePrice(Flight flight) {
        return flight.getBasePrice();
    }
}