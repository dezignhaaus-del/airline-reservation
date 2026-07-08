package com.airline.cucumber.steps;

import com.airline.cucumber.ScenarioState;
import io.cucumber.java.en.Then;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import static org.junit.jupiter.api.Assertions.*;

// Steps shared across all feature files.
// Centralised here so there is exactly one definition for each generic assertion.
@Component
@SuppressWarnings({"rawtypes", "unchecked"})
public class CommonSteps {

    @Autowired
    private ScenarioState state;

    @Then("the response status is {int}")
    public void theResponseStatusIs(int expectedStatus) {
        assertEquals(expectedStatus, state.lastStatus);
    }

    @Then("the error message contains {string}")
    public void theErrorMessageContains(String fragment) {
        assertNotNull(state.lastBody, "Response body is null — cannot check error message");
        String message = (String) state.lastBody.get("message");
        assertNotNull(message, "No 'message' field in response body: " + state.lastBody);
        assertTrue(message.contains(fragment),
                "Expected message to contain '" + fragment + "' but was: " + message);
    }
}
