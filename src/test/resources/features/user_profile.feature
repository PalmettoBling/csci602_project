Feature: User Profile CRUD
  As a signed-in user
  I want to read, update and delete my own account through /users/{userId}
  So that the API offers full CRUD on users without exposing anyone else's data

  Scenario: Reading my own profile
    Given I have registered and logged in
    When I request my own profile
    Then the profile response status should be 200
    And the profile response should show my registered username and email
    And the profile response should not expose any password or hash

  Scenario: Updating my own profile
    Given I have registered and logged in
    When I update my profile name to "Updated Profile Name"
    Then the profile response status should be 200
    And the profile response should show the name "Updated Profile Name"
    And the profile response should not expose any password or hash
    And reading my profile again should show the name "Updated Profile Name"

  Scenario: Updating my profile to an email another account already holds
    Given another user has already registered
    And I have registered and logged in
    When I update my profile email to the other account's email
    Then the profile response status should be 409
    And the profile response should not expose any password or hash
    And reading my profile again should show my original email

  Scenario: Updating my profile with an invalid email is rejected
    Given I have registered and logged in
    When I update my profile email to "not-an-email"
    Then the profile response status should be 400
    And the profile response should name "email" as an invalid field
    And the profile response should not expose any password or hash

  Scenario: Updating my profile without a name is rejected
    Given I have registered and logged in
    When I update my profile with no name
    Then the profile response status should be 400
    And the profile response should name "name" as an invalid field

  Scenario: Reading another account's profile is forbidden
    Given another user has already registered
    And I have registered and logged in
    When I request the other account's profile
    Then the profile response status should be 403
    And the profile response should not contain the other account's email

  Scenario: Updating another account's profile is forbidden
    Given another user has already registered
    And I have registered and logged in
    When I update the other account's profile
    Then the profile response status should be 403
    And the other account should be unchanged

  Scenario: Deleting another account is forbidden
    Given another user has already registered
    And I have registered and logged in
    When I delete the other account
    Then the profile response status should be 403
    And the other account should still exist

  Scenario: Reading a profile without a token is rejected
    Given I have registered and logged in
    When I request my own profile without a token
    Then the profile response status should be 401

  Scenario: Reading a profile that does not exist
    Given I hold a token for an account that does not exist
    When I request my own profile
    Then the profile response status should be 404

  Scenario: Deleting my account also deletes my activities
    Given I have registered and logged in
    And I have recorded an activity
    When I delete my own account
    Then the profile response status should be 204
    And my account should no longer exist
    And my recorded activity should no longer exist

  Scenario: My token stops resolving once my account is deleted
    Given I have registered and logged in
    When I delete my own account
    And I request my own profile
    Then the profile response status should be 404
