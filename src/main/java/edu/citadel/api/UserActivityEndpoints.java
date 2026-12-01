package edu.citadel.api;

import edu.citadel.api.request.ActivityWriteRequest;
import edu.citadel.api.response.ActivityResponse;
import edu.citadel.api.response.ApiError;
import edu.citadel.config.OpenApiConfig;
import edu.citadel.dal.ActivityRepository;
import edu.citadel.dal.UserRepository;
import edu.citadel.dal.model.Activity;
import edu.citadel.dal.model.User;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;

/**
 * User-scoped activity reads and writes.
 *
 * <p>Every route here is owner-scoped by construction. The {@code {userId}} in
 * the path is the only thing that decides whose data is touched, and
 * SecurityConfig's {@code /users/{userId}/**} rule has already rejected a token
 * whose subject is a different id with a 403 before the dispatcher is reached.
 * Nothing in a request body can name an owner, so there is no path by which one
 * user reads or changes another user's rows.
 */
@RestController
@RequestMapping(value = "/users/{userId}", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Activities", description = """
        Reading and writing one user's own activities. Every route needs a \
        bearer token, and the {userId} in the path must equal that token's \
        subject -- the filter chain answers 403 before any handler runs \
        otherwise, so these routes cannot read or change another account's \
        rows. No request body carries an owner field.""")
public class UserActivityEndpoints {

    // The four failures every route here shares. Held as constants so one
    // wording change cannot leave five of six operations describing the old
    // behaviour -- annotation values have to be compile-time constants, which is
    // the only reason these are not just repeated strings.
    private static final String UNAUTHORIZED = """
            No bearer token was sent, or the token is expired, malformed or \
            signed with the wrong key.""";
    private static final String FORBIDDEN = """
            The token is valid but its subject is a different user id than the \
            {userId} in the path. Rejected in the filter chain, before the \
            handler runs.""";
    private static final String USER_NOT_FOUND = "No user exists with that id.";
    private static final String BAD_USER_ID = "userId is zero or negative.";

    private final ActivityRepository activityRepository;
    private final UserRepository userRepository;

    public UserActivityEndpoints(ActivityRepository activityRepository, UserRepository userRepository) {
        this.activityRepository = activityRepository;
        this.userRepository = userRepository;
    }

    @Operation(
            summary = "List the user's activity history",
            description = """
                    Returns every activity belonging to this user, newest first, \
                    ties broken by descending id so the order is stable across \
                    calls. Each entry carries its cached weather when one has been \
                    attached, and null weather otherwise. An account with no \
                    activities yet gets an empty array, not a 404.""")
    @SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME_NAME)
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "The user's activities, newest first.",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            array = @ArraySchema(schema = @Schema(implementation = Activity.class)),
                            examples = @ExampleObject(name = "twoActivities", value = """
                                    [{"id":41,"activityType":"Running","durationMinutes":45,\
                                    "activityDate":"2026-10-15","weather":null},\
                                    {"id":37,"activityType":"Cycling","durationMinutes":90,\
                                    "activityDate":"2026-10-12","weather":null}]"""))),
            @ApiResponse(responseCode = "400", description = BAD_USER_ID,
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiError.class))),
            @ApiResponse(responseCode = "401", description = UNAUTHORIZED,
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiError.class))),
            @ApiResponse(responseCode = "403", description = FORBIDDEN,
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiError.class))),
            @ApiResponse(responseCode = "404", description = USER_NOT_FOUND,
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiError.class)))
    })
    @GetMapping("/activities")
    public List<Activity> getHistory(
            @Parameter(description = "Id of the signed-in user; must match the token subject.",
                    example = "7", required = true)
            @PathVariable Long userId) {
        requireUser(userId);
        return activityRepository.findByUserIdOrderByActivityDateDescIdDesc(userId);
    }

    @Operation(
            summary = "Search the user's activities by type and date range",
            description = """
                    Filters the same history by any combination of the three \
                    parameters; omitting all of them returns the full history. \
                    Type matching is case-insensitive and exact -- "running" \
                    matches "Running" but not "Trail Running". Both dates are \
                    inclusive.

                    Every filter narrows a query that already starts from this \
                    user, so no combination of parameters can widen the result \
                    past the account named in the path.""")
    @SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME_NAME)
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = """
                            The matching activities, newest first. An empty array \
                            when nothing matched.""",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            array = @ArraySchema(schema = @Schema(implementation = Activity.class)),
                            examples = @ExampleObject(name = "oneMatch", value = """
                                    [{"id":41,"activityType":"Running","durationMinutes":45,\
                                    "activityDate":"2026-10-15","weather":null}]"""))),
            @ApiResponse(
                    responseCode = "400",
                    description = """
                            type is blank or longer than 100 characters, a date is \
                            not a valid yyyy-MM-dd value, from is after to, or \
                            userId is not positive.""",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiError.class),
                            examples = @ExampleObject(name = "invertedRange", value = """
                                    {"status":400,"error":"Bad Request",\
                                    "message":"from must be on or before to","fields":null}"""))),
            @ApiResponse(responseCode = "401", description = UNAUTHORIZED,
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiError.class))),
            @ApiResponse(responseCode = "403", description = FORBIDDEN,
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiError.class))),
            @ApiResponse(responseCode = "404", description = USER_NOT_FOUND,
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiError.class)))
    })
    @GetMapping("/activities/search")
    public List<Activity> search(
            @Parameter(description = "Id of the signed-in user; must match the token subject.",
                    example = "7", required = true)
            @PathVariable Long userId,
            @Parameter(description = """
                    Exact activity type to match, compared without regard to \
                    case. Omit to match every type.""",
                    example = "Running")
            @RequestParam(required = false) String type,
            @Parameter(description = """
                    Earliest activity date to include, inclusive, as yyyy-MM-dd. \
                    Omit for no lower bound.""",
                    example = "2026-10-01")
            @RequestParam(required = false) String from,
            @Parameter(description = """
                    Latest activity date to include, inclusive, as yyyy-MM-dd. \
                    Omit for no upper bound.""",
                    example = "2026-10-31")
            @RequestParam(required = false) String to) {
        if (type != null && (type.isBlank() || type.trim().length() > 100)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "type must contain 1 to 100 characters");
        }
        LocalDate start = parseDate(from);
        LocalDate end = parseDate(to);
        if (start != null && end != null && start.isAfter(end)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "from must be on or before to");
        }
        requireUser(userId);
        // Every specification starts with the user constraint; filters cannot broaden its scope.
        Specification<Activity> filter = (root, query, builder) -> builder.equal(root.get("user").get("id"), userId);
        if (type != null) {
            filter = filter.and((root, query, builder) -> builder.equal(builder.lower(root.get("activityType")), type.trim().toLowerCase(java.util.Locale.ROOT)));
        }
        if (start != null) {
            filter = filter.and((root, query, builder) -> builder.greaterThanOrEqualTo(root.get("activityDate"), start));
        }
        if (end != null) {
            filter = filter.and((root, query, builder) -> builder.lessThanOrEqualTo(root.get("activityDate"), end));
        }
        return activityRepository.findAll(filter, Sort.by(Sort.Direction.DESC, "activityDate", "id"));
    }

    @Operation(
            summary = "List the distinct activity types this user has recorded",
            description = """
                    Returns the set of type values present in this user's own \
                    rows, which is what the frontend fills its filter dropdown \
                    from. There is no fixed vocabulary of types -- the list grows \
                    as the user records new kinds of activity, and an account with \
                    no activities gets an empty array.""")
    @SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME_NAME)
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "The distinct types this user has recorded.",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            array = @ArraySchema(schema = @Schema(
                                    type = "string",
                                    description = "An activity type the user has recorded.",
                                    example = "Running")),
                            examples = @ExampleObject(name = "threeTypes",
                                    value = "[\"Cycling\",\"Running\",\"Swimming\"]"))),
            @ApiResponse(responseCode = "400", description = BAD_USER_ID,
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiError.class))),
            @ApiResponse(responseCode = "401", description = UNAUTHORIZED,
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiError.class))),
            @ApiResponse(responseCode = "403", description = FORBIDDEN,
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiError.class))),
            @ApiResponse(responseCode = "404", description = USER_NOT_FOUND,
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiError.class)))
    })
    @GetMapping("/activity-types")
    public List<String> getActivityTypes(
            @Parameter(description = "Id of the signed-in user; must match the token subject.",
                    example = "7", required = true)
            @PathVariable Long userId) {
        requireUser(userId);
        return activityRepository.findDistinctActivityTypesByUserId(userId);
    }

    /**
     * Records a new activity for the user named in the path.
     *
     * <p>The owner comes from {@code userId} and nowhere else:
     * {@link ActivityWriteRequest} has no owner field, so a body carrying a
     * {@code userId} or {@code user} is ignored rather than honoured.
     */
    @Operation(
            summary = "Record a new activity",
            description = """
                    Creates an activity owned by the user named in the path and \
                    answers 201 with a Location header pointing at the new row. \
                    The owner comes from {userId} and nowhere else: the request \
                    body has no owner field, so a body carrying a userId or a user \
                    object is ignored rather than honoured.

                    The response is flat -- id, type, duration and date -- and \
                    deliberately does not nest the owning user the way the GET \
                    routes do.""")
    @SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME_NAME)
    @ApiResponses({
            @ApiResponse(
                    responseCode = "201",
                    description = "The activity was created. Location carries its URL.",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ActivityResponse.class))),
            @ApiResponse(
                    responseCode = "400",
                    description = """
                            A required field is missing, activityType is blank or \
                            over 100 characters, durationMinutes is outside 1-1440, \
                            activityDate is in the future or before 1900-01-01, or \
                            the body is not readable JSON.""",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiError.class),
                            examples = @ExampleObject(name = "durationTooLong", value = """
                                    {"status":400,"error":"Bad Request",\
                                    "message":"The request body is missing required fields or contains invalid values.",\
                                    "fields":{"durationMinutes":"durationMinutes must be at most 1440"}}"""))),
            @ApiResponse(responseCode = "401", description = UNAUTHORIZED,
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiError.class))),
            @ApiResponse(responseCode = "403", description = FORBIDDEN,
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiError.class))),
            @ApiResponse(responseCode = "404", description = USER_NOT_FOUND,
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiError.class)))
    })
    @PostMapping(value = "/activities", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ActivityResponse> createActivity(
            @Parameter(description = "Id of the signed-in user; must match the token subject.",
                    example = "7", required = true)
            @PathVariable Long userId,
            @Valid @RequestBody ActivityWriteRequest request) {
        User owner = requireUserEntity(userId);

        Activity activity = new Activity(owner, request.getActivityType(),
                request.getDurationMinutes(), request.getActivityDate());
        Activity saved = activityRepository.save(activity);

        return ResponseEntity
                .created(URI.create("/users/" + userId + "/activities/" + saved.getId()))
                .body(ActivityResponse.from(saved));
    }

    /**
     * Replaces the editable fields of one of the user's own activities.
     *
     * <p>The owner is never reassigned -- {@code setUser} is not called -- so a
     * successful edit cannot move a row to another account.
     */
    @Operation(
            summary = "Replace one of the user's activities",
            description = """
                    Overwrites all three editable fields of an activity the user \
                    owns; this is a full replacement, so every field must be sent. \
                    The owner is never reassigned, so a successful edit cannot \
                    move a row to another account.

                    Changing activityDate clears any weather cached on the row, \
                    because a reading taken for the old date no longer describes \
                    the activity. Re-attach it with the weather route if it is \
                    still wanted.""")
    @SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME_NAME)
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "The activity as stored after the edit.",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ActivityResponse.class))),
            @ApiResponse(
                    responseCode = "400",
                    description = """
                            A required field is missing or a value is out of range \
                            -- the same rules POST applies -- or the body is not \
                            readable JSON.""",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiError.class))),
            @ApiResponse(responseCode = "401", description = UNAUTHORIZED,
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiError.class))),
            @ApiResponse(responseCode = "403", description = FORBIDDEN,
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiError.class))),
            @ApiResponse(
                    responseCode = "404",
                    description = """
                            No user with that id, or no activity with that id \
                            belonging to this user. An unknown activity id and one \
                            owned by another account answer identically, so the \
                            route cannot be used to confirm that an id exists \
                            elsewhere.""",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiError.class),
                            examples = @ExampleObject(name = "notFound", value = """
                                    {"status":404,"error":"Not Found",\
                                    "message":"Activity not found","fields":null}""")))
    })
    @PutMapping(value = "/activities/{activityId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ActivityResponse updateActivity(
            @Parameter(description = "Id of the signed-in user; must match the token subject.",
                    example = "7", required = true)
            @PathVariable Long userId,
            @Parameter(description = "Id of the activity to replace. Must belong to this user.",
                    example = "41", required = true)
            @PathVariable Long activityId,
            @Valid @RequestBody ActivityWriteRequest request) {
        requireUser(userId);
        Activity activity = requireOwnedActivity(userId, activityId);

        activity.setActivityType(request.getActivityType());
        activity.setDurationMinutes(request.getDurationMinutes());
        activity.setActivityDate(request.getActivityDate());

        return ActivityResponse.from(activityRepository.save(activity));
    }

    /** Deletes one of the user's own activities. */
    @Operation(
            summary = "Delete one of the user's activities",
            description = """
                    Removes an activity the user owns, along with any weather \
                    cached on it, and answers 204 with no body. The status is not \
                    idempotent: deleting the same id twice gives 204 and then 404, \
                    because the row is already gone the second time.""")
    @SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME_NAME)
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "The activity was deleted. No body.",
                    content = @Content),
            @ApiResponse(responseCode = "400", description = BAD_USER_ID,
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiError.class))),
            @ApiResponse(responseCode = "401", description = UNAUTHORIZED,
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiError.class))),
            @ApiResponse(responseCode = "403", description = FORBIDDEN,
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiError.class))),
            @ApiResponse(
                    responseCode = "404",
                    description = """
                            No user with that id, or no activity with that id \
                            belonging to this user -- the same answer for an \
                            unknown id and for one owned by another account.""",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiError.class)))
    })
    @DeleteMapping("/activities/{activityId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteActivity(
            @Parameter(description = "Id of the signed-in user; must match the token subject.",
                    example = "7", required = true)
            @PathVariable Long userId,
            @Parameter(description = "Id of the activity to delete. Must belong to this user.",
                    example = "41", required = true)
            @PathVariable Long activityId) {
        requireUser(userId);
        activityRepository.delete(requireOwnedActivity(userId, activityId));
    }

    /**
     * Fetches an activity that belongs to this user.
     *
     * <p>An id that does not exist and an id owned by somebody else both produce
     * the same 404 with the same message. Distinguishing them would confirm to a
     * caller that a given activity id exists on another account.
     */
    private Activity requireOwnedActivity(Long userId, Long activityId) {
        return activityRepository.findByIdAndUserId(activityId, userId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Activity not found"));
    }

    private void requireUser(Long userId) {
        requirePositiveUserId(userId);
        if (!userRepository.existsById(userId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found");
        }
    }

    /** Same checks as {@link #requireUser}, but hands back the row POST has to reference. */
    private User requireUserEntity(Long userId) {
        requirePositiveUserId(userId);
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "User not found"));
    }

    private void requirePositiveUserId(Long userId) {
        if (userId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "userId must be positive");
        }
    }

    private LocalDate parseDate(String value) {
        if (value == null) {
            return null;
        }
        try {
            if (!value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) {
                throw new DateTimeParseException("Invalid date format", value, 0);
            }
            return LocalDate.parse(value);
        } catch (DateTimeParseException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Dates must be valid yyyy-MM-dd values");
        }
    }
}
