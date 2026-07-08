Feature: User profile management
  Passengers can create a profile and retrieve it later by ID.

  Scenario: Creating a user profile returns 201 with the profile data
    When I create a user with name "Alice Smith" and email "alice@example.com"
    Then the response status is 201
    And the user name is "Alice Smith"
    And the user email is "alice@example.com"

  Scenario: Getting a user by ID returns their profile
    Given a user profile exists with name "Bob Jones" and email "bob@example.com"
    When I retrieve the user profile
    Then the response status is 200
    And the user name is "Bob Jones"
