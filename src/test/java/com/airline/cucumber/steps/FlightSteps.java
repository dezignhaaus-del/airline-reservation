package com.airline.cucumber.steps;

import com.airline.cucumber.ScenarioState;
import com.airline.model.Flight;
import com.airline.repository.FlightRepository;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@Component
@SuppressWarnings({"rawtypes", "unchecked"})
public class FlightSteps {

    @Autowired
    private FlightRepository flightRepository;

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private ScenarioState state;

    // Saves a flight directly into the repository so scenarios control base price and seat count.
    // Using the repository (not the HTTP API) is intentional — there is no POST /api/flights endpoint.
    @Given("a flight {string} from {string} to {string} with base price {double} and {int} seats")
    public void aFlightExists(String id, String origin, String destination, double basePrice, int seats) {
        Flight flight = Flight.builder()
                .id(id)
                .origin(origin)
                .destination(destination)
                .departureTime(LocalDateTime.now().plusDays(1))
                .availableSeats(seats)
                .basePrice(basePrice)
                .build();
        flightRepository.save(flight);
    }

    @When("I request all flights")
    public void iRequestAllFlights() {
        ResponseEntity<List> response = restTemplate.getForEntity("/api/flights", List.class);
        state.lastStatus = response.getStatusCode().value();
        state.lastListBody = response.getBody();
    }

    @When("I request flight {string}")
    public void iRequestFlight(String id) {
        ResponseEntity<Map> response = restTemplate.getForEntity("/api/flights/" + id, Map.class);
        state.lastStatus = response.getStatusCode().value();
        state.lastBody = response.getBody();
    }

    @Then("the response contains at least 1 flight")
    public void theResponseContainsAtLeast1Flight() {
        assertNotNull(state.lastListBody, "Flight list response body was null");
        assertTrue(state.lastListBody.size() >= 1,
                "Expected at least 1 flight but response contained " + state.lastListBody.size());
    }

    @Then("the flight origin is {string}")
    public void theFlightOriginIs(String expectedOrigin) {
        assertNotNull(state.lastBody, "Flight response body was null");
        assertEquals(expectedOrigin, state.lastBody.get("origin"));
    }
}
