package edu.citadel.bdd;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.citadel.dal.ActivityRepository;
import edu.citadel.dal.UserRepository;
import io.cucumber.java.After;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * Steps for user_profile.feature -- the read, update and delete thirds of user
 * CRUD, driven end to end through the API.
 *
 * <p>Accounts are created through {@code POST /auth/register} and tokens come
 * from {@code POST /auth/login} rather than being minted directly, so each
 * scenario exercises the same path a real client takes. That is also what makes
 * the "my token stops resolving" scenario meaningful: the token under test is a
 * genuine login token, not one assembled by the test.
 *
 * <p>A separate glue class from {@link StepDefinitions} because cucumber-spring
 * gives each class its own instance and no shared scenario state; everything
 * these steps need is held here.
 *
 * <p>Cleanup removes only the exact ids this class created, looked up by id and
 * skipped when already absent -- the delete scenarios have removed their own
 * fixtures by design. The database is shared with teammates, so nothing is ever
 * deleted by username, email, prefix or pattern.
 */
public class UserProfileStepDefinitions {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired UserRepository users;
    @Autowired ActivityRepository activities;
    @Autowired FilterChainProxy security;
    @Autowired WebApplicationContext context;

    private MockMvc mvc;
    private MvcResult result;

    private Long userId;
    private String username;
    private String email;
    private String password;
    private String token;

    private Long otherUserId;
    private String otherUsersEmail;
    private String otherUsersName;

    private Long activityId;

    /** Exact ids to clean up: activities first, then users. */
    private final List<Long> createdActivityIds = new ArrayList<>();
    private final List<Long> createdUserIds = new ArrayList<>();

    private MockMvc mvc() {
        if (mvc == null) {
            mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(security).build();
        }
        return mvc;
    }

    private MockHttpServletRequestBuilder withToken(MockHttpServletRequestBuilder request) {
        return request.header(AUTHORIZATION, "Bearer " + token);
    }

    private String profileBody(String name, String handle, String address) {
        return """
                {"name":"%s","username":"%s","email":"%s"}"""
                .formatted(name, handle, address);
    }

    /** Registers an account through the API and returns its id. */
    private long register(String name, String handle, String address, String secret)
            throws Exception {
        String body = mvc().perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"%s","username":"%s","email":"%s","password":"%s"}"""
                                .formatted(name, handle, address, secret)))
                .andReturn().getResponse().getContentAsString();

        long id = JSON.readTree(body).get("id").asLong();
        createdUserIds.add(id);
        return id;
    }

    // --------------------------------------------------------------- givens

    @Given("I have registered and logged in")
    public void registeredAndLoggedIn() throws Exception {
        String unique = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        username = "profile_" + unique;
        email = username + "@example.test";
        password = "profile-scenario-" + unique;

        userId = register("Profile Scenario", username, email, password);

        String loginBody = mvc().perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"%s","password":"%s"}"""
                                .formatted(username, password)))
                .andReturn().getResponse().getContentAsString();

        token = JSON.readTree(loginBody).get("token").asText();
    }

    @Given("another user has already registered")
    public void anotherUserHasRegistered() throws Exception {
        String unique = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        otherUsersName = "Other Scenario";
        otherUsersEmail = "other_" + unique + "@example.test";
        otherUserId = register(otherUsersName, "other_" + unique, otherUsersEmail,
                "other-scenario-" + unique);
    }

    @Given("I hold a token for an account that does not exist")
    public void tokenForAMissingAccount() throws Exception {
        // Register, log in, then delete the row directly so the token outlives
        // it. The token is genuine and still signed; only the account is gone.
        registeredAndLoggedIn();
        users.findById(userId).ifPresent(users::delete);
    }

    @Given("I have recorded an activity")
    public void recordedAnActivity() throws Exception {
        String body = mvc().perform(withToken(post("/users/" + userId + "/activities")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"activityType":"Running","durationMinutes":30,"activityDate":"%s"}"""
                                .formatted(LocalDate.now().minusDays(1))))).
                andReturn().getResponse().getContentAsString();

        activityId = JSON.readTree(body).get("id").asLong();
        createdActivityIds.add(activityId);
    }

    // ---------------------------------------------------------------- whens

    @When("I request my own profile")
    public void requestMyProfile() throws Exception {
        result = mvc().perform(withToken(get("/users/" + userId))).andReturn();
    }

    @When("I request my own profile without a token")
    public void requestMyProfileAnonymously() throws Exception {
        result = mvc().perform(get("/users/" + userId)).andReturn();
    }

    @When("I request the other account's profile")
    public void requestTheOtherProfile() throws Exception {
        result = mvc().perform(withToken(get("/users/" + otherUserId))).andReturn();
    }

    @When("I update my profile name to {string}")
    public void updateMyName(String newName) throws Exception {
        result = mvc().perform(withToken(put("/users/" + userId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(profileBody(newName, username, email)))).andReturn();
    }

    @When("I update my profile email to {string}")
    public void updateMyEmail(String newEmail) throws Exception {
        result = mvc().perform(withToken(put("/users/" + userId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(profileBody("Profile Scenario", username, newEmail)))).andReturn();
    }

    @When("I update my profile email to the other account's email")
    public void updateMyEmailToTheOtherAccounts() throws Exception {
        updateMyEmail(otherUsersEmail);
    }

    @When("I update my profile with no name")
    public void updateWithNoName() throws Exception {
        result = mvc().perform(withToken(put("/users/" + userId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"username":"%s","email":"%s"}""".formatted(username, email)))).andReturn();
    }

    @When("I update the other account's profile")
    public void updateTheOtherProfile() throws Exception {
        result = mvc().perform(withToken(put("/users/" + otherUserId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(profileBody("Hijacked", "hijacked_" + UUID.randomUUID()
                        .toString().substring(0, 8), "hijacked@example.test")))).andReturn();
    }

    @When("I delete my own account")
    public void deleteMyAccount() throws Exception {
        result = mvc().perform(withToken(delete("/users/" + userId))).andReturn();
    }

    @When("I delete the other account")
    public void deleteTheOtherAccount() throws Exception {
        result = mvc().perform(withToken(delete("/users/" + otherUserId))).andReturn();
    }

    // ---------------------------------------------------------------- thens

    @Then("the profile response status should be {int}")
    public void checkStatus(int expected) {
        assertEquals(expected, result.getResponse().getStatus(),
                "unexpected status for the last profile request");
    }

    @Then("the profile response should show my registered username and email")
    public void checkProfileIdentity() throws Exception {
        JsonNode profile = JSON.readTree(result.getResponse().getContentAsString());
        assertEquals(username, profile.path("username").asText());
        assertEquals(email, profile.path("email").asText());
        assertEquals(userId, profile.path("id").asLong());
    }

    @Then("the profile response should show the name {string}")
    public void checkProfileName(String expected) throws Exception {
        assertEquals(expected,
                JSON.readTree(result.getResponse().getContentAsString()).path("name").asText());
    }

    @Then("reading my profile again should show the name {string}")
    public void rereadShowsName(String expected) throws Exception {
        requestMyProfile();
        checkStatus(200);
        checkProfileName(expected);
    }

    @Then("reading my profile again should show my original email")
    public void rereadShowsOriginalEmail() throws Exception {
        requestMyProfile();
        checkStatus(200);
        assertEquals(email,
                JSON.readTree(result.getResponse().getContentAsString()).path("email").asText(),
                "a rejected edit must not have been partially applied");
    }

    @Then("the profile response should name {string} as an invalid field")
    public void checkInvalidField(String field) throws Exception {
        JsonNode error = JSON.readTree(result.getResponse().getContentAsString());
        assertEquals(400, error.path("status").asInt());
        assertTrue(error.path("fields").has(field),
                "the 400 should name " + field + " in its fields map: " + error);
    }

    @Then("the profile response should not expose any password or hash")
    public void checkNoCredential() throws Exception {
        String body = result.getResponse().getContentAsString();
        for (String prefix : List.of("$2a$", "$2b$", "$2y$")) {
            assertFalse(body.contains(prefix), "response contains a BCrypt hash: " + body);
        }
        assertFalse(body.contains(password), "response echoes the account password: " + body);
        assertFalse(body.toLowerCase().contains("passwordhash"),
                "response names the password hash field: " + body);
    }

    @Then("the profile response should not contain the other account's email")
    public void checkNoOtherEmail() throws Exception {
        assertFalse(result.getResponse().getContentAsString().contains(otherUsersEmail),
                "a refusal must not disclose the other account's email");
    }

    @Then("the other account should be unchanged")
    public void otherAccountUnchanged() {
        assertEquals(otherUsersName, users.findById(otherUserId).orElseThrow().getName(),
                "a forbidden edit must not have modified the other account");
    }

    @Then("the other account should still exist")
    public void otherAccountStillExists() {
        assertTrue(users.findById(otherUserId).isPresent(),
                "a forbidden delete must not have removed the other account");
    }

    @Then("my account should no longer exist")
    public void myAccountIsGone() {
        assertTrue(users.findById(userId).isEmpty(), "the account should have been deleted");
    }

    @Then("my recorded activity should no longer exist")
    public void myActivityIsGone() {
        assertTrue(activities.findById(activityId).isEmpty(),
                "the foreign key cascade should have removed the activity with the account");
    }

    @After
    public void cleanUp() {
        for (Long id : createdActivityIds) {
            activities.findById(id).ifPresent(activities::delete);
        }
        for (Long id : createdUserIds) {
            users.findById(id).ifPresent(users::delete);
        }
        createdActivityIds.clear();
        createdUserIds.clear();
    }
}
