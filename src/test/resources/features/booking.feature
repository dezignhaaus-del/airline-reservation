Feature: Booking lifecycle
  Covers the full journey a booking goes through: creation, confirmation, and cancellation.

  Scenario: Creating a booking produces a CONFIRMED status
    Given a flight "BOOK-FL" from "Boston" to "Miami" with base price 200.00 and 10 seats
    When passenger "Alice" books flight "BOOK-FL" in "ECONOMY" class
    Then the booking status is "CONFIRMED"

  Scenario: Cancelling a booking changes its status to CANCELLED
    Given a flight "CANCEL-FL" from "Chicago" to "Dallas" with base price 150.00 and 5 seats
    And passenger "Bob" has already booked flight "CANCEL-FL" in "ECONOMY" class
    When the booking is cancelled
    Then the booking status is "CANCELLED"

  Scenario: Booking a flight with no seats available returns an error
    Given a flight "FULL-FL" from "Seattle" to "Denver" with base price 300.00 and 0 seats
    When passenger "Carol" tries to book flight "FULL-FL" in "ECONOMY" class
    Then the response status is 400
    And the error message contains "No seats available"

  Scenario: Booking a non-existent flight returns an error
    When passenger "Dave" tries to book flight "GHOST-FL" in "ECONOMY" class
    Then the response status is 400
