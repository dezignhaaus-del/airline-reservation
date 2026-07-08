package com.airline.cucumber.steps;

import com.airline.cucumber.ScenarioState;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@Component
@SuppressWarnings({"rawtypes", "unchecked"})
public class UserSteps {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private ScenarioState state;

    @When("I create a user with name {string} and email {string}")
    public void iCreateAUser(String name, String email) {
        doCreateUser(name, email);
    }

    @Given("a user profile exists with name {string} and email {string}")
    public void aUserProfileExists(String name, String email) {
        doCreateUser(name, email);
    }

    @When("I retrieve the user profile")
    public void iRetrieveTheUserProfile() {
        assertNotNull(state.lastUserId, "No user ID found — ensure a user was created earlier in this scenario");
        ResponseEntity<Map> response = restTemplate.getForEntity("/api/users/" + state.lastUserId, Map.class);
        state.lastStatus = response.getStatusCode().value();
        state.lastBody = response.getBody();
    }

    @Then("the user name is {string}")
    public void theUserNameIs(String expectedName) {
        assertNotNull(state.lastBody, "User response body was null");
        assertEquals(expectedName, state.lastBody.get("name"));
    }

    @Then("the user email is {string}")
    public void theUserEmailIs(String expectedEmail) {
        assertNotNull(state.lastBody, "User response body was null");
        assertEquals(expectedEmail, state.lastBody.get("email"));
    }

    private void doCreateUser(String name, String email) {
        Map<String, Object> body = new HashMap<>();
        body.put("name", name);
        body.put("email", email);
        ResponseEntity<Map> response = restTemplate.postForEntity("/api/users", body, Map.class);
        state.lastStatus = response.getStatusCode().value();
        state.lastBody = response.getBody();
        if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
            state.lastUserId = (String) response.getBody().get("id");
        }
    }
}
