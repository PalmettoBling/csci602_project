package edu.citadel.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.citadel.config.JwtProperties;
import edu.citadel.main.RestApiApplication;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.http.MediaType;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Iteration 3 -- asserts the OpenAPI document actually describes this API.
 *
 * <p>The coverage check does not compare against a hand-written list of routes.
 * It asks Spring's own {@link RequestMappingHandlerMapping} what is mapped, so a
 * controller method added without documentation fails this test rather than
 * quietly shipping an undescribed endpoint. A checked-in list would just go
 * stale alongside the thing it was meant to police.
 *
 * <p>Two things are proved here, and the second matters more than the first: the
 * documentation is reachable without a token, and making it reachable did not
 * open anything else. Every protected route is re-checked for its 401, and the
 * published document is swept for credentials -- it is now served anonymously on
 * the public deployment as well, so what it contains is a security question and
 * not only a documentation one.
 *
 * <p>No fixtures and no writes, so there is nothing to clean up.
 */
@SpringBootTest(classes = RestApiApplication.class)
@TestPropertySource(locations = "classpath:jwt-test.properties")
class SwaggerDocumentationTest {

    /** The path springdoc is configured to publish the document on. */
    private static final String API_DOCS = "/v3/api-docs";

    /** The configured Swagger UI entry point. */
    private static final String SWAGGER_UI = "/swagger-ui.html";

    /** Controllers in this package are the API; springdoc and Boot own the rest. */
    private static final String API_PACKAGE = "edu.citadel.api";

    /**
     * The number of operations this iteration documents. Pinned so the count
     * quoted in the README and the CHANGELOG cannot drift from the code without
     * a test saying so.
     */
    private static final int DOCUMENTED_OPERATION_COUNT = 15;

    /**
     * The ten user-scoped operations, which is every protected one: seven on
     * the activity routes and the three profile routes added with user CRUD.
     */
    private static final int PROTECTED_OPERATION_COUNT = 10;

    /** Properties whose values must never appear in the published document. */
    private static final List<String> SECRET_PROPERTIES = List.of(
            "security.jwt.secret",
            "spring.datasource.password",
            "spring.datasource.username",
            "spring.datasource.url");

    @Autowired WebApplicationContext context;
    @Autowired FilterChainProxy springSecurityFilterChain;
    @Autowired ObjectMapper objectMapper;
    // Qualified by name: actuator contributes a second
    // RequestMappingHandlerMapping, and the one wanted here is the MVC
    // dispatcher mapping that holds the application controllers.
    @Autowired @Qualifier("requestMappingHandlerMapping")
    RequestMappingHandlerMapping handlerMapping;
    @Autowired JwtProperties jwtProperties;
    @Autowired Environment environment;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(springSecurityFilterChain)
                .build();
    }

    // ------------------------------------------------------------- reachable

    @Test
    @DisplayName("the OpenAPI document is served without a token")
    void apiDocsIsPublic() throws Exception {
        MvcResult result = mvc.perform(get(API_DOCS))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode document = objectMapper.readTree(result.getResponse().getContentAsString());

        assertTrue(document.hasNonNull("openapi"),
                "the response should be an OpenAPI document: " + summarize(document));
        assertEquals("AI Does My Heavy Lifting API", document.path("info").path("title").asText(),
                "the configured title should reach the document");
        assertFalse(document.path("info").path("version").asText().isBlank(),
                "the document should carry a version");
        assertFalse(document.path("info").path("description").asText().isBlank(),
                "the document should carry a description");
    }

    @Test
    @DisplayName("the Swagger UI entry point is reachable without a token")
    void swaggerUiIsPublic() throws Exception {
        MvcResult result = mvc.perform(get(SWAGGER_UI)).andReturn();
        int status = result.getResponse().getStatus();

        // springdoc answers the configured path with a redirect to the bundled
        // index page. Either is a pass; a 401 or 403 is the failure this guards.
        assertTrue(status == 200 || (status >= 300 && status < 400),
                SWAGGER_UI + " should be reachable anonymously but answered " + status);

        if (status >= 300) {
            String location = result.getResponse().getRedirectedUrl();
            assertTrue(location != null && location.contains("swagger-ui"),
                    SWAGGER_UI + " should redirect into the UI but pointed at " + location);
            assertTrue(mvc.perform(get(location)).andReturn().getResponse().getStatus() < 400,
                    "the UI page at " + location + " should be reachable anonymously");
        }
    }

    @Test
    @DisplayName("the config the UI bootstraps from is also anonymous")
    void swaggerConfigIsPublic() throws Exception {
        // The UI fetches this before it fetches the document itself, so a 401
        // here leaves the page rendering an error instead of the API.
        mvc.perform(get(API_DOCS + "/swagger-config")).andExpect(status().isOk());
    }

    // ------------------------------------------------------------- coverage

    @Test
    @DisplayName("every mapped endpoint appears in the document with a summary and a response")
    void everyEndpointIsDocumented() throws Exception {
        JsonNode paths = fetchDocument().path("paths");
        Set<String> mapped = mappedOperations();

        List<String> missing = new ArrayList<>();
        List<String> undescribed = new ArrayList<>();

        for (String operation : mapped) {
            String[] parts = operation.split(" ", 2);
            String method = parts[0].toLowerCase();
            String path = parts[1];

            JsonNode documented = paths.path(path).path(method);
            if (documented.isMissingNode() || documented.isNull()) {
                missing.add(operation);
                continue;
            }
            if (documented.path("summary").asText("").isBlank()) {
                undescribed.add(operation + " has no summary");
            }
            if (documented.path("description").asText("").isBlank()) {
                undescribed.add(operation + " has no description");
            }

            JsonNode responses = documented.path("responses");
            if (!responses.isObject() || responses.isEmpty()) {
                undescribed.add(operation + " documents no responses");
                continue;
            }
            responses.fieldNames().forEachRemaining(code -> {
                if (responses.path(code).path("description").asText("").isBlank()) {
                    undescribed.add(operation + " response " + code + " has no description");
                }
            });
        }

        assertTrue(missing.isEmpty(),
                "endpoints missing from " + API_DOCS + ":\n" + String.join("\n", missing));
        assertTrue(undescribed.isEmpty(),
                "endpoints documented without detail:\n" + String.join("\n", undescribed));
        assertEquals(DOCUMENTED_OPERATION_COUNT, mapped.size(),
                "the endpoint count changed; update the README, the CHANGELOG and "
                        + "DOCUMENTED_OPERATION_COUNT together. Mapped:\n"
                        + String.join("\n", mapped));
    }

    @Test
    @DisplayName("the document describes nothing that is not actually mapped")
    void documentHasNoPhantomEndpoints() throws Exception {
        JsonNode paths = fetchDocument().path("paths");
        Set<String> mapped = mappedOperations();
        List<String> phantom = new ArrayList<>();

        paths.fieldNames().forEachRemaining(path ->
                paths.path(path).fieldNames().forEachRemaining(method -> {
                    String candidate = method.toUpperCase() + " " + path;
                    if (!mapped.contains(candidate)) {
                        phantom.add(candidate);
                    }
                }));

        assertTrue(phantom.isEmpty(),
                "the document describes routes that do not exist:\n" + String.join("\n", phantom));
    }

    @Test
    @DisplayName("every operation is filed under a tag that has a description")
    void everyOperationIsTagged() throws Exception {
        JsonNode document = fetchDocument();

        Set<String> describedTags = new LinkedHashSet<>();
        document.path("tags").forEach(tag -> {
            if (!tag.path("description").asText("").isBlank()) {
                describedTags.add(tag.path("name").asText());
            }
        });

        JsonNode paths = document.path("paths");
        List<String> untagged = new ArrayList<>();

        paths.fieldNames().forEachRemaining(path ->
                paths.path(path).fieldNames().forEachRemaining(method -> {
                    JsonNode tags = paths.path(path).path(method).path("tags");
                    String name = method.toUpperCase() + " " + path;
                    if (!tags.isArray() || tags.isEmpty()) {
                        untagged.add(name + " carries no tag");
                    } else if (!describedTags.contains(tags.get(0).asText())) {
                        untagged.add(name + " is tagged \"" + tags.get(0).asText()
                                + "\", which has no description");
                    }
                }));

        assertTrue(untagged.isEmpty(), String.join("\n", untagged));
    }

    @Test
    @DisplayName("request and response schemas describe their fields with examples")
    void schemasDocumentTheirFields() throws Exception {
        JsonNode schemas = fetchDocument().path("components").path("schemas");

        // The payloads a client actually writes or reads. Named explicitly
        // because their field documentation is the deliverable.
        List<String> payloads = List.of("ActivityWriteRequest", "ActivityResponse",
                "RegisterRequestBody", "LoginRequestBody", "AuthResponse", "UserResponse",
                "UserProfileRequest", "WeatherRequest", "ActivityWeather", "ApiError",
                "Activity", "User");

        List<String> gaps = new ArrayList<>();

        for (String name : payloads) {
            JsonNode schema = schemas.path(name);
            if (schema.isMissingNode()) {
                gaps.add(name + " is not in the document at all");
                continue;
            }
            if (schema.path("description").asText("").isBlank()) {
                gaps.add(name + " has no description");
            }

            JsonNode properties = schema.path("properties");
            if (!properties.isObject() || properties.isEmpty()) {
                gaps.add(name + " declares no properties");
                continue;
            }
            properties.fieldNames().forEachRemaining(property -> {
                JsonNode field = properties.path(property);
                if (field.path("description").asText("").isBlank()) {
                    gaps.add(name + "." + property + " has no description");
                }
                // A reference carries its example on the schema it points at, and
                // that schema is checked when its own turn comes, so only leaf
                // fields need an example here.
                boolean isReference = field.has("$ref") || field.has("allOf")
                        || "object".equals(field.path("type").asText());
                if (!isReference && !field.has("example") && !field.has("examples")) {
                    gaps.add(name + "." + property + " has no example value");
                }
            });
        }

        assertTrue(gaps.isEmpty(), "schema documentation gaps:\n" + String.join("\n", gaps));
    }

    // ------------------------------------------------------------- security

    @Test
    @DisplayName("the bearerAuth JWT security scheme is declared")
    void bearerSchemeIsDeclared() throws Exception {
        JsonNode scheme = fetchDocument()
                .path("components").path("securitySchemes").path("bearerAuth");

        assertFalse(scheme.isMissingNode(),
                "components.securitySchemes.bearerAuth is what gives Swagger UI its "
                        + "Authorize button, and it is missing");
        assertEquals("http", scheme.path("type").asText(), "the scheme should be HTTP auth");
        assertEquals("bearer", scheme.path("scheme").asText(), "the scheme should be bearer");
        assertEquals("JWT", scheme.path("bearerFormat").asText(),
                "the bearer format should name JWT");
        assertFalse(scheme.path("description").asText("").isBlank(),
                "the scheme should say where a token comes from");
    }

    @Test
    @DisplayName("every protected operation requires bearerAuth, and no public one does")
    void securityRequirementsMatchTheFilterChain() throws Exception {
        JsonNode paths = fetchDocument().path("paths");
        List<String> wrong = new ArrayList<>();

        paths.fieldNames().forEachRemaining(path ->
                paths.path(path).fieldNames().forEachRemaining(method -> {
                    String name = method.toUpperCase() + " " + path;
                    boolean declaresBearer = paths.path(path).path(method).path("security")
                            .toString().contains("bearerAuth");
                    // The filter chain protects exactly the user-scoped routes and
                    // the rest are on the public allowlist. The padlocks in Swagger
                    // UI have to say the same thing, or the document misleads
                    // whoever reads it.
                    boolean shouldBeProtected = path.startsWith("/users/");

                    if (shouldBeProtected && !declaresBearer) {
                        wrong.add(name + " is protected but does not declare bearerAuth");
                    }
                    if (!shouldBeProtected && declaresBearer) {
                        wrong.add(name + " is public but is documented as needing a token");
                    }
                }));

        assertTrue(wrong.isEmpty(), String.join("\n", wrong));
    }

    @ParameterizedTest(name = "{0} {1} still answers 401 without a token")
    @CsvSource({
            "GET,    /users/7/activities",
            "GET,    /users/7/activities/search",
            "GET,    /users/7/activity-types",
            "POST,   /users/7/activities",
            "PUT,    /users/7/activities/41",
            "DELETE, /users/7/activities/41",
            "POST,   /users/7/activities/41/weather",
            "GET,    /users/7",
            "PUT,    /users/7",
            "DELETE, /users/7"
    })
    @DisplayName("publishing the documentation did not make any route public")
    void protectedRoutesStillRequireAToken(String method, String path) throws Exception {
        var request = switch (method) {
            case "GET" -> get(path);
            case "POST" -> post(path).contentType(MediaType.APPLICATION_JSON).content("{}");
            case "PUT" -> put(path).contentType(MediaType.APPLICATION_JSON).content("{}");
            case "DELETE" -> delete(path);
            default -> throw new IllegalArgumentException("unhandled method " + method);
        };

        mvc.perform(request).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("the 401 matrix covers every protected operation")
    void everyProtectedOperationIsCoveredByA401Check() {
        long protectedOperations = mappedOperations().stream()
                .filter(operation -> operation.contains(" /users/"))
                .count();

        // Keeps the CsvSource above honest: a new user-scoped route has to be
        // added to it rather than silently going unchecked.
        assertEquals(PROTECTED_OPERATION_COUNT, protectedOperations,
                "the number of protected routes changed; add the new one to "
                        + "protectedRoutesStillRequireAToken");
    }

    @Test
    @DisplayName("the documentation paths are the only ones that were made public")
    void onlyDocumentationPathsWereOpened() throws Exception {
        // The security hardening pass removed these three families outright.
        // Permitting the springdoc paths must not have brought any of them back.
        for (String retired : List.of("/users", "/activities", "/activities/1", "/account/1")) {
            assertEquals(401, mvc.perform(get(retired)).andReturn().getResponse().getStatus(),
                    retired + " should still demand a token");
        }
    }

    @Test
    @DisplayName("the published document contains no credential")
    void documentDisclosesNoSecret() throws Exception {
        String document = mvc.perform(get(API_DOCS))
                .andReturn().getResponse().getContentAsString();

        List<String> failures = new ArrayList<>();

        // Compared by value, reported by name. The message must never carry the
        // secret itself -- this test runs in CI, and a build log is not a safe
        // place to print one.
        //
        // A plain substring sweep, deliberately: a credential could reach the
        // document embedded in a longer string, not just as a whole field value.
        // It caught a real overlap when an example username happened to contain
        // the local datasource username, which is exactly the kind of accident
        // worth failing on -- example values are published verbatim, so they
        // should not resemble real credentials in the first place.
        for (String property : SECRET_PROPERTIES) {
            String value = environment.getProperty(property);
            if (value != null && !value.isBlank() && document.contains(value)) {
                failures.add("the value of " + property + " appears in " + API_DOCS);
            }
        }
        if (jwtProperties.getSecret() != null && document.contains(jwtProperties.getSecret())) {
            failures.add("the JWT signing secret appears in " + API_DOCS);
        }

        // Shapes rather than values: a hash, the stored credential field, or a
        // connection string would each be a disclosure however it got there.
        Map<String, String> forbiddenShapes = new LinkedHashMap<>();
        forbiddenShapes.put("a BCrypt 2a hash", "$2a$");
        forbiddenShapes.put("a BCrypt 2b hash", "$2b$");
        forbiddenShapes.put("a BCrypt 2y hash", "$2y$");
        forbiddenShapes.put("a JDBC connection string", "jdbc:postgresql");
        forbiddenShapes.put("the password hash property", "passwordHash");
        forbiddenShapes.put("the password hash column", "password_hash");

        forbiddenShapes.forEach((label, needle) -> {
            if (document.contains(needle)) {
                failures.add(label + " appears in " + API_DOCS);
            }
        });

        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    // -------------------------------------------------------------- helpers

    private JsonNode fetchDocument() throws Exception {
        return objectMapper.readTree(mvc.perform(get(API_DOCS))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
    }

    /**
     * Every "METHOD /path" this application maps from a controller in
     * {@value #API_PACKAGE}.
     *
     * <p>Springdoc's own document and UI controllers, and Boot's error
     * controller, live in other packages and are excluded: they are plumbing,
     * not part of the API being described.
     */
    private Set<String> mappedOperations() {
        Set<String> operations = new TreeSet<>();

        for (Map.Entry<RequestMappingInfo, HandlerMethod> mapping
                : handlerMapping.getHandlerMethods().entrySet()) {

            if (!mapping.getValue().getBeanType().getPackageName().startsWith(API_PACKAGE)) {
                continue;
            }

            Set<String> patterns = mapping.getKey().getPathPatternsCondition() == null
                    ? Set.of()
                    : mapping.getKey().getPathPatternsCondition().getPatternValues();
            Set<RequestMethod> methods = mapping.getKey().getMethodsCondition().getMethods();

            for (String pattern : patterns) {
                for (RequestMethod method : methods) {
                    operations.add(method.name() + " " + pattern);
                }
            }
        }
        return operations;
    }

    private String summarize(JsonNode document) {
        String rendered = document.toString();
        return rendered.length() > 400 ? rendered.substring(0, 400) + "..." : rendered;
    }
}
