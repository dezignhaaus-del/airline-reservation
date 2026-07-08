Feature: Flight enquiry
  Passengers can list all available flights or look up a specific flight by ID.
  The three seed flights (FL001, FL002, FL003) are loaded on application startup.

  Scenario: Listing flights returns the seeded flights
    When I request all flights
    Then the response contains at least 1 flight

  Scenario: Getting a specific flight by ID returns its details
    When I request flight "FL001"
    Then the response status is 200
    And the flight origin is "New York"

  Scenario: Requesting a non-existent flight returns 404
    When I request flight "UNKNOWN-FL"
    Then the response status is 404
