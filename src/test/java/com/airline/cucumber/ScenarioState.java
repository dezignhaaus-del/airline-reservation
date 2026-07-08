package com.airline.cucumber;

import io.cucumber.spring.ScenarioScope;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

// Holds data that must survive across step definitions within a single scenario.
// @ScenarioScope creates a fresh instance for every scenario, preventing cross-scenario contamination.
// Step classes are singletons that inject this via a Spring scoped proxy.
@Component
@ScenarioScope
@SuppressWarnings("rawtypes")
public class ScenarioState {
    public int lastStatus;
    public Map lastBody;        // single-entity responses (booking, flight, user, error)
    public List lastListBody;   // array responses (list of flights, etc.)
    public String lastBookingId;
    public String lastUserId;
}
