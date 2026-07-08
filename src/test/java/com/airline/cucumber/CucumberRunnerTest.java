package com.airline.cucumber;

import io.cucumber.junit.platform.engine.Constants;
import org.junit.platform.suite.api.ConfigurationParameter;
import org.junit.platform.suite.api.IncludeEngines;
import org.junit.platform.suite.api.SelectClasspathResource;
import org.junit.platform.suite.api.Suite;

// Entry point for all Cucumber scenarios.
// @Suite delegates to the JUnit Platform Suite engine, which launches the Cucumber engine.
// GLUE_PROPERTY_NAME tells Cucumber where to find step definitions and Spring configuration.
@Suite
@IncludeEngines("cucumber")
@SelectClasspathResource("features")
@ConfigurationParameter(key = Constants.GLUE_PROPERTY_NAME, value = "com.airline.cucumber")
public class CucumberRunnerTest {}
