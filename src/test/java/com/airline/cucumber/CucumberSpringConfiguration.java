package com.airline.cucumber;

import io.cucumber.spring.CucumberContextConfiguration;
import org.springframework.boot.test.context.SpringBootTest;

// Bridges Cucumber and Spring Boot.
// @CucumberContextConfiguration marks this as the class that owns the Spring context.
// RANDOM_PORT boots the full server so steps can make real HTTP calls via TestRestTemplate.
@CucumberContextConfiguration
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public class CucumberSpringConfiguration {}
