package edu.citadel.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.citadel.auth.JwtTestSupport;
import edu.citadel.config.JwtProperties;
import edu.citadel.dal.ActivityRepository;
import edu.citadel.dal.UserRepository;
import edu.citadel.dal.model.Activity;
import edu.citadel.dal.model.User;
import edu.citadel.main.RestApiApplication;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * GET, PUT and DELETE on /users/{userId} -- the read, update and delete thirds
 * of user CRUD.
 *
 * <p>Deliberately <strong>not</strong> {@code @Transactional}, unlike the
 * activity write tests. The delete cases have to prove that a real
 * {@code DELETE} reached the database and that the foreign key cascade removed
 * the user's activities, and a rolled-back transaction would prove neither --
 * the cascade fires in the database, so the row has to actually be committed and
 * actually be gone.
 *
 * <p>That makes cleanup this class's own responsibility. {@link #cleanUp()}
 * removes only the exact ids this class created, looked up by id and skipped
 * when already absent, because a successful delete test has removed its own
 * fixture. The database is shared, so there is no delete-by-prefix, no
 * delete-by-pattern and no {@code deleteAll} anywhere here.
 */
@SpringBootTest(classes = RestApiApplication.class)
@TestPropertySource(locations = "classpath:jwt-test.properties")
class UserProfileEndpointsTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    /** Every BCrypt variant prefix; none may appear in any response. */
    private static final List<String> HASH_PREFIXES = List.of("$2a$", "$2b$", "$2y$");

    @Autowired UserRepository users;
    @Autowired ActivityRepository activities;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired JwtEncoder jwtEncoder;
    @Autowired JwtProperties jwtProperties;
    @Autowired FilterChainProxy springSecurityFilterChain;
    @Autowired WebApplicationContext context;

    private MockMvc mvc;

    private User owner;
    private User other;
    private String password;
    private String base;

    /** Exact ids to clean up, in deletion order (activities before users). */
    private final List<Long> createdActivityIds = new ArrayList<>();
    private final List<Long> createdUserIds = new ArrayList<>();

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(springSecurityFilterChain)
                .build();

        String unique = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        password = "profile-test-" + unique;

        owner = newUser("Profile Owner", "owner_" + unique);
        other = newUser("Profile Other", "other_" + unique);

        base = "/users/" + owner.getId();
    }

    /**
     * A user with real credentials, so a response that leaked the hash would be
     * caught. Registration is not used here because these tests need the id
     * before the request, and the hashing path is covered by AuthEndpointsTest.
     */
    private User newUser(String name, String handle) {
        User user = new User(name, handle + "@example.test");
        user.setUsername(handle);
        user.setPasswordHash(passwordEncoder.encode(password));
        User saved = users.saveAndFlush(user);
        createdUserIds.add(saved.getId());
        return saved;
    }

    private Activity newActivity(User user, String type, int minutes) {
        Activity saved = activities.saveAndFlush(
                new Activity(user, type, minutes, LocalDate.now().minusDays(1)));
        createdActivityIds.add(saved.getId());
        return saved;
    }

    @AfterEach
    void cleanUp() {
        // Only the exact ids created above, and only if still present: a passing
        // delete test has already removed its own user and cascaded its
        // activities. Nothing here matches on a name, a prefix or an email.
        for (Long activityId : createdActivityIds) {
            activities.findById(activityId).ifPresent(activities::delete);
        }
        for (Long userId : createdUserIds) {
            users.findById(userId).ifPresent(users::delete);
        }
        createdActivityIds.clear();
        createdUserIds.clear();
    }

    private MockHttpServletRequestBuilder asOwner(MockHttpServletRequestBuilder request) {
        return JwtTestSupport.asUser(request, jwtEncoder, jwtProperties, owner.getId().toString());
    }

    private MockHttpServletRequestBuilder asOther(MockHttpServletRequestBuilder request) {
        return JwtTestSupport.asUser(request, jwtEncoder, jwtProperties, other.getId().toString());
    }

    private String profileBody(String name, String username, String email) {
        return """
                {"name":"%s","username":"%s","email":"%s"}""".formatted(name, username, email);
    }

    // ------------------------------------------------------------------ read

    @Test
    @DisplayName("GET returns the caller's own profile")
    void getReturnsOwnProfile() throws Exception {
        mvc.perform(asOwner(get(base)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(owner.getId()))
                .andExpect(jsonPath("$.name").value("Profile Owner"))
                .andExpect(jsonPath("$.username").value(owner.getUsername()))
                .andExpect(jsonPath("$.email").value(owner.getEmail()));
    }

    @Test
    @DisplayName("GET never discloses a password or a hash")
    void getDisclosesNoCredential() throws Exception {
        String body = mvc.perform(asOwner(get(base)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertNoCredential("GET " + base, body);

        // Structural, not just a substring sweep: the response must carry the
        // four UserResponse fields and nothing else at all.
        JsonNode profile = JSON.readTree(body);
        List<String> unexpected = new ArrayList<>();
        profile.fieldNames().forEachRemaining(field -> {
            if (!List.of("id", "name", "username", "email").contains(field)) {
                unexpected.add(field);
            }
        });
        assertTrue(unexpected.isEmpty(),
                "the profile should carry only UserResponse fields but also had " + unexpected);
    }

    // ---------------------------------------------------------------- update

    @Test
    @DisplayName("PUT replaces name, username and email")
    void putReplacesTheProfile() throws Exception {
        String newHandle = "renamed_" + UUID.randomUUID().toString().substring(0, 8);

        mvc.perform(asOwner(put(base).contentType(MediaType.APPLICATION_JSON)
                        .content(profileBody("Renamed Owner", newHandle, newHandle + "@example.test"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(owner.getId()))
                .andExpect(jsonPath("$.name").value("Renamed Owner"))
                .andExpect(jsonPath("$.username").value(newHandle))
                .andExpect(jsonPath("$.email").value(newHandle + "@example.test"));

        User reloaded = users.findById(owner.getId()).orElseThrow();
        assertEquals("Renamed Owner", reloaded.getName(), "the edit should be persisted");
        assertEquals(newHandle, reloaded.getUsername());
        assertEquals(newHandle + "@example.test", reloaded.getEmail());
    }

    @Test
    @DisplayName("PUT trims surrounding whitespace before storing")
    void putTrimsValues() throws Exception {
        String newHandle = "trimmed_" + UUID.randomUUID().toString().substring(0, 8);

        mvc.perform(asOwner(put(base).contentType(MediaType.APPLICATION_JSON)
                        .content(profileBody("  Spaced Name  ", "  " + newHandle + "  ",
                                "  " + newHandle + "@example.test  "))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Spaced Name"))
                .andExpect(jsonPath("$.username").value(newHandle))
                .andExpect(jsonPath("$.email").value(newHandle + "@example.test"));
    }

    @Test
    @DisplayName("PUT leaves the password hash untouched, so login still works")
    void putDoesNotDisturbCredentials() throws Exception {
        String storedHashBefore = users.findById(owner.getId()).orElseThrow().getPasswordHash();
        String newHandle = "stillme_" + UUID.randomUUID().toString().substring(0, 8);

        mvc.perform(asOwner(put(base).contentType(MediaType.APPLICATION_JSON)
                        .content(profileBody("Still Me", newHandle, newHandle + "@example.test"))))
                .andExpect(status().isOk());

        assertEquals(storedHashBefore,
                users.findById(owner.getId()).orElseThrow().getPasswordHash(),
                "a profile edit must not change the stored password hash");

        // The real proof: the original password still authenticates under the
        // new username, so the edit moved the login name without breaking it.
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"%s","password":"%s"}"""
                                .formatted(newHandle, password)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(owner.getId()));
    }

    @Test
    @DisplayName("PUT resubmitting the account's own values is not a conflict")
    void putWithUnchangedValuesSucceeds() throws Exception {
        // The IdNot clause in the uniqueness checks is what makes this pass; a
        // naive exists() check would have the user collide with their own row.
        mvc.perform(asOwner(put(base).contentType(MediaType.APPLICATION_JSON)
                        .content(profileBody("Profile Owner", owner.getUsername(), owner.getEmail()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(owner.getUsername()));
    }

    @Test
    @DisplayName("PUT answers 409 for an email another account already holds")
    void putDuplicateEmailIsAConflict() throws Exception {
        mvc.perform(asOwner(put(base).contentType(MediaType.APPLICATION_JSON)
                        .content(profileBody("Profile Owner", owner.getUsername(), other.getEmail()))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"))
                .andExpect(jsonPath("$.message").value("That email address is already registered."));

        assertEquals(owner.getEmail(), users.findById(owner.getId()).orElseThrow().getEmail(),
                "a rejected edit must not have been partially applied");
    }

    @Test
    @DisplayName("PUT answers 409 for an email another account holds in a different case")
    void putDuplicateEmailIsCaseInsensitive() throws Exception {
        mvc.perform(asOwner(put(base).contentType(MediaType.APPLICATION_JSON)
                        .content(profileBody("Profile Owner", owner.getUsername(),
                                other.getEmail().toUpperCase()))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("That email address is already registered."));
    }

    @Test
    @DisplayName("PUT answers 409 for a username another account already holds")
    void putDuplicateUsernameIsAConflict() throws Exception {
        mvc.perform(asOwner(put(base).contentType(MediaType.APPLICATION_JSON)
                        .content(profileBody("Profile Owner", other.getUsername(), owner.getEmail()))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("That username is already taken."));

        assertEquals(owner.getUsername(), users.findById(owner.getId()).orElseThrow().getUsername(),
                "a rejected edit must not have been partially applied");
    }

    @ParameterizedTest(name = "PUT rejects {0} with 400 naming {1}")
    @CsvSource({
            "'{\"username\":\"someone\",\"email\":\"a@example.test\"}',                     name",
            "'{\"name\":\"\",\"username\":\"someone\",\"email\":\"a@example.test\"}',       name",
            "'{\"name\":\"   \",\"username\":\"someone\",\"email\":\"a@example.test\"}',    name",
            "'{\"name\":\"A\",\"email\":\"a@example.test\"}',                               username",
            "'{\"name\":\"A\",\"username\":\"\",\"email\":\"a@example.test\"}',             username",
            "'{\"name\":\"A\",\"username\":\"someone\"}',                                   email",
            "'{\"name\":\"A\",\"username\":\"someone\",\"email\":\"not-an-email\"}',        email",
            "'{\"name\":\"A\",\"username\":\"someone\",\"email\":\"\"}',                    email"
    })
    @DisplayName("PUT validates the body and names the offending field")
    void putRejectsInvalidBodies(String body, String expectedField) throws Exception {
        mvc.perform(asOwner(put(base).contentType(MediaType.APPLICATION_JSON).content(body)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.fields." + expectedField).exists());
    }

    @Test
    @DisplayName("PUT rejects an over-long name and over-long username")
    void putRejectsOverLongValues() throws Exception {
        mvc.perform(asOwner(put(base).contentType(MediaType.APPLICATION_JSON)
                        .content(profileBody("N".repeat(101), owner.getUsername(), owner.getEmail()))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.name").exists());

        mvc.perform(asOwner(put(base).contentType(MediaType.APPLICATION_JSON)
                        .content(profileBody("Fine", "u".repeat(51), owner.getEmail()))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.username").exists());
    }

    @Test
    @DisplayName("PUT rejects a missing or unreadable body with the shared envelope")
    void putRejectsUnreadableBody() throws Exception {
        mvc.perform(asOwner(put(base).contentType(MediaType.APPLICATION_JSON).content("{ not json")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("A JSON request body is required."));
    }

    @Test
    @DisplayName("a rejected PUT never echoes a password or a hash")
    void putErrorsDiscloseNoCredential() throws Exception {
        String conflict = mvc.perform(asOwner(put(base).contentType(MediaType.APPLICATION_JSON)
                        .content(profileBody("Profile Owner", other.getUsername(), owner.getEmail()))))
                .andReturn().getResponse().getContentAsString();
        assertNoCredential("PUT conflict", conflict);

        String validation = mvc.perform(asOwner(put(base)
                        .contentType(MediaType.APPLICATION_JSON).content("{}")))
                .andReturn().getResponse().getContentAsString();
        assertNoCredential("PUT validation", validation);
    }

    // ---------------------------------------------------------------- delete

    @Test
    @DisplayName("DELETE removes the account, its credentials and its activities")
    void deleteRemovesAccountAndActivities() throws Exception {
        Activity ownActivity = newActivity(owner, "Running", 45);
        Activity otherUsersActivity = newActivity(other, "Cycling", 30);

        mvc.perform(asOwner(delete(base)))
                .andExpect(status().isNoContent())
                .andExpect(result ->
                        assertEquals("", result.getResponse().getContentAsString(),
                                "204 must carry no body"));

        assertTrue(users.findById(owner.getId()).isEmpty(), "the user row should be gone");
        assertTrue(activities.findById(ownActivity.getId()).isEmpty(),
                "the foreign key cascade should have removed the user's activity");

        // The blast radius check: the cascade must stop at this user's rows.
        assertTrue(activities.findById(otherUsersActivity.getId()).isPresent(),
                "another user's activity must survive");
        assertTrue(users.findById(other.getId()).isPresent(), "another user must survive");
    }

    @Test
    @DisplayName("after DELETE the same token answers 404, not 401 or data")
    void tokenForADeletedAccountNoLongerResolves() throws Exception {
        mvc.perform(asOwner(delete(base))).andExpect(status().isNoContent());

        // The token is still validly signed, so it still authenticates and still
        // passes the ownership check; it is the row that is gone. 404 is the
        // documented, consistent answer -- the same one an unknown id gives.
        mvc.perform(asOwner(get(base)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));

        mvc.perform(asOwner(delete(base)))
                .andExpect(status().isNotFound());

        mvc.perform(asOwner(put(base).contentType(MediaType.APPLICATION_JSON)
                        .content(profileBody("Ghost", "ghost", "ghost@example.test"))))
                .andExpect(status().isNotFound());

        // The activity routes agree, so the behaviour does not depend on which
        // route a stale token happens to hit next.
        mvc.perform(asOwner(get(base + "/activities")))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("DELETE discloses nothing in its response")
    void deleteDisclosesNoCredential() throws Exception {
        String body = mvc.perform(asOwner(delete(base)))
                .andExpect(status().isNoContent())
                .andReturn().getResponse().getContentAsString();

        assertNoCredential("DELETE " + base, body);
    }

    // ------------------------------------------------------- authorization

    @ParameterizedTest(name = "{0} /users/'{'otherId'}' answers 403")
    @ValueSource(strings = {"GET", "PUT", "DELETE"})
    @DisplayName("another user's id answers 403 and never that user's data")
    void anotherUsersProfileIsForbidden(String method) throws Exception {
        String otherBase = "/users/" + other.getId();

        var request = switch (method) {
            case "GET" -> get(otherBase);
            case "PUT" -> put(otherBase).contentType(MediaType.APPLICATION_JSON)
                    .content(profileBody("Hijacked", "hijacked", "hijacked@example.test"));
            case "DELETE" -> delete(otherBase);
            default -> throw new IllegalArgumentException("unhandled method " + method);
        };

        String body = mvc.perform(asOwner(request))
                .andExpect(status().isForbidden())
                .andReturn().getResponse().getContentAsString();

        // A 403 that still returned the profile would be the real bug.
        assertFalse(body.contains(other.getEmail()),
                "a 403 must not disclose the other account's email");
        assertFalse(body.contains(other.getUsername()),
                "a 403 must not disclose the other account's username");
        assertNoCredential(method + " " + otherBase, body);

        // And nothing was written or removed on the way to the refusal.
        User untouched = users.findById(other.getId()).orElseThrow();
        assertEquals("Profile Other", untouched.getName(),
                "a forbidden request must not have modified the other account");
        assertNotNull(untouched.getPasswordHash(),
                "a forbidden request must not have cleared the other account's credentials");
    }

    @ParameterizedTest(name = "{0} without a token answers 401")
    @ValueSource(strings = {"GET", "PUT", "DELETE"})
    @DisplayName("every profile route requires a token")
    void missingTokenIsUnauthorized(String method) throws Exception {
        var request = switch (method) {
            case "GET" -> get(base);
            case "PUT" -> put(base).contentType(MediaType.APPLICATION_JSON)
                    .content(profileBody("Anonymous", "anonymous", "anonymous@example.test"));
            case "DELETE" -> delete(base);
            default -> throw new IllegalArgumentException("unhandled method " + method);
        };

        mvc.perform(request)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        assertTrue(users.findById(owner.getId()).isPresent(),
                "an unauthenticated request must not have deleted the account");
    }

    @ParameterizedTest(name = "{0} for an unknown id answers 404")
    @ValueSource(strings = {"GET", "PUT", "DELETE"})
    @DisplayName("an id that does not exist answers 404 for its own token")
    void unknownUserIsNotFound(String method) throws Exception {
        // A token whose subject is an id with no row: the ownership check passes
        // because subject and path agree, so the 404 comes from the handler.
        String missingBase = "/users/" + Long.MAX_VALUE;
        var request = switch (method) {
            case "GET" -> get(missingBase);
            case "PUT" -> put(missingBase).contentType(MediaType.APPLICATION_JSON)
                    .content(profileBody("Nobody", "nobody", "nobody@example.test"));
            case "DELETE" -> delete(missingBase);
            default -> throw new IllegalArgumentException("unhandled method " + method);
        };

        mvc.perform(JwtTestSupport.asUser(request, jwtEncoder, jwtProperties,
                        String.valueOf(Long.MAX_VALUE)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("User not found"));
    }

    @ParameterizedTest(name = "{0} for a non-positive id answers 400")
    @ValueSource(strings = {"GET", "PUT", "DELETE"})
    @DisplayName("a zero or negative id answers 400")
    void nonPositiveIdIsRejected(String method) throws Exception {
        var request = switch (method) {
            case "GET" -> get("/users/0");
            case "PUT" -> put("/users/0").contentType(MediaType.APPLICATION_JSON)
                    .content(profileBody("Zero", "zero", "zero@example.test"));
            case "DELETE" -> delete("/users/0");
            default -> throw new IllegalArgumentException("unhandled method " + method);
        };

        mvc.perform(JwtTestSupport.asUser(request, jwtEncoder, jwtProperties, "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("userId must be positive"));
    }

    @Test
    @DisplayName("the removed user listing route has not come back")
    void theUserListingRouteIsStillGone() throws Exception {
        // /users/{userId} is one segment longer than /users, so adding these
        // routes must not have made the retired listing reachable.
        mvc.perform(get("/users")).andExpect(status().isUnauthorized());
        mvc.perform(asOwner(get("/users"))).andExpect(status().isNotFound());
    }

    // -------------------------------------------------------------- helpers

    /** Fails if {@code body} carries a hash or the password this test set. */
    private void assertNoCredential(String route, String body) {
        for (String prefix : HASH_PREFIXES) {
            assertFalse(body.contains(prefix), route + " must not contain a BCrypt hash: " + body);
        }
        assertFalse(body.contains(password),
                route + " must not echo the account password: " + body);
        assertFalse(body.toLowerCase().contains("passwordhash"),
                route + " must not name the password hash field: " + body);
    }
}
