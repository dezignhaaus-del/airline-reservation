Feature: Seat class pricing
  Each seat class applies a different multiplier to the flight's base price.
  The Strategy pattern means adding a new class never changes BookingService.

  Background:
    Given a flight "PRICE-FL" from "New York" to "London" with base price 100.00 and 50 seats

  Scenario: Economy pays the full base price
    When passenger "Alice" books flight "PRICE-FL" in "ECONOMY" class
    Then the total price is 100.00

  Scenario: Business class costs 1.8 times the base price
    When passenger "Bob" books flight "PRICE-FL" in "BUSINESS" class
    Then the total price is 180.00

  Scenario: First class costs 2.5 times the base price
    When passenger "Carol" books flight "PRICE-FL" in "FIRST_CLASS" class
    Then the total price is 250.00

  Scenario: Veterans receive a 25 percent discount off the base price
    When passenger "Dave" books flight "PRICE-FL" in "VETERAN" class
    Then the total price is 75.00
