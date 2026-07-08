package com.airline;

import com.airline.model.Flight;
import com.airline.repository.FlightRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

import java.time.LocalDateTime;
import java.util.List;

@SpringBootApplication
public class AirlineReservationApplication {

    public static void main(String[] args) {
        SpringApplication.run(AirlineReservationApplication.class, args);
    }

    // Seed three flights so the API has data immediately on startup.
    // Uses the Builder pattern — notice how readable it is with many fields.
    @Bean
    CommandLineRunner seedFlights(FlightRepository flightRepository) {
        return args -> {
            List<Flight> flights = List.of(
                    Flight.builder()
                            .id("FL001")
                            .origin("New York")
                            .destination("London")
                            .departureTime(LocalDateTime.now().plusDays(3))
                            .availableSeats(120)
                            .basePrice(450.00)
                            .build(),
                    Flight.builder()
                            .id("FL002")
                            .origin("London")
                            .destination("Paris")
                            .departureTime(LocalDateTime.now().plusDays(5))
                            .availableSeats(80)
                            .basePrice(120.00)
                            .build(),
                    Flight.builder()
                            .id("FL003")
                            .origin("New York")
                            .destination("Tokyo")
                            .departureTime(LocalDateTime.now().plusDays(7))
                            .availableSeats(200)
                            .basePrice(900.00)
                            .build()
            );
            flights.forEach(flightRepository::save);
        };
    }
}