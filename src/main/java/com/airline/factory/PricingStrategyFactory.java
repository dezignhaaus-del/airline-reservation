package com.airline.factory;

import com.airline.model.SeatClass;
import com.airline.strategy.BusinessPricingStrategy;
import com.airline.strategy.EconomyPricingStrategy;
import com.airline.strategy.FirstClassPricingStrategy;
import com.airline.strategy.PricingStrategy;
import com.airline.strategy.VeteranPricingStrategy;
import org.springframework.stereotype.Component;

// Factory pattern: one place that decides which strategy to use.
// BookingService asks "give me a strategy for BUSINESS class" and never sees the switch statement.
// Adding a new seat class means adding a new strategy class and one line here — nowhere else.
@Component
public class PricingStrategyFactory {

    private final EconomyPricingStrategy economyStrategy;
    private final BusinessPricingStrategy businessStrategy;
    private final FirstClassPricingStrategy firstClassStrategy;
    private final VeteranPricingStrategy veteranStrategy;

    public PricingStrategyFactory(EconomyPricingStrategy economyStrategy,
                                  BusinessPricingStrategy businessStrategy,
                                  FirstClassPricingStrategy firstClassStrategy,
                                  VeteranPricingStrategy veteranStrategy) {
        this.economyStrategy = economyStrategy;
        this.businessStrategy = businessStrategy;
        this.firstClassStrategy = firstClassStrategy;
        this.veteranStrategy = veteranStrategy;
    }

    public PricingStrategy getStrategy(SeatClass seatClass) {
        return switch (seatClass) {
            case ECONOMY     -> economyStrategy;
            case BUSINESS    -> businessStrategy;
            case FIRST_CLASS -> firstClassStrategy;
            case VETERAN     -> veteranStrategy;
        };
    }
}