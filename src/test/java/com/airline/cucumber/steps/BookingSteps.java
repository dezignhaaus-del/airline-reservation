package com.airline.cucumber.steps;

import com.airline.cucumber.ScenarioState;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@Component
@SuppressWarnings({"rawtypes", "unchecked"})
public class BookingSteps {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private ScenarioState state;

    @When("passenger {string} books flight {string} in {string} class")
    public void passengerBooksFlightInClass(String name, String flightId, String seatClass) {
        doBook(name, flightId, seatClass);
    }

    // Same implementation as books — the step wording signals we expect a failure.
    @When("passenger {string} tries to book flight {string} in {string} class")
    public void passengerTriesToBookFlightInClass(String name, String flightId, String seatClass) {
        doBook(name, flightId, seatClass);
    }

    // Used in Given clauses to establish a booking before the main action.
    @Given("passenger {string} has already booked flight {string} in {string} class")
    public void passengerHasAlreadyBooked(String name, String flightId, String seatClass) {
        doBook(name, flightId, seatClass);
    }

    @When("the booking is cancelled")
    public void theBookingIsCancelled() {
        assertNotNull(state.lastBookingId, "No booking ID found — ensure a booking was created earlier in this scenario");
        ResponseEntity<Map> response = restTemplate.exchange(
                "/api/bookings/" + state.lastBookingId,
                HttpMethod.DELETE,
                null,
                Map.class
        );
        state.lastStatus = response.getStatusCode().value();
        state.lastBody = response.getBody();
    }

    @Then("the booking status is {string}")
    public void theBookingStatusIs(String expectedStatus) {
        assertNotNull(state.lastBody, "Booking response body was null");
        assertEquals(expectedStatus, state.lastBody.get("status"));
    }

    @Then("the total price is {double}")
    public void theTotalPriceIs(double expectedPrice) {
        assertNotNull(state.lastBody, "Booking response body was null");
        double actual = ((Number) state.lastBody.get("totalPrice")).doubleValue();
        assertEquals(expectedPrice, actual, 0.001,
                "Expected total price " + expectedPrice + " but got " + actual);
    }

    private void doBook(String name, String flightId, String seatClass) {
        Map<String, Object> body = new HashMap<>();
        body.put("flightId", flightId);
        body.put("passengerName", name);
        body.put("seatClass", seatClass);
        ResponseEntity<Map> response = restTemplate.postForEntity("/api/bookings", body, Map.class);
        state.lastStatus = response.getStatusCode().value();
        state.lastBody = response.getBody();
        if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
            state.lastBookingId = (String) response.getBody().get("id");
        }
    }
}
