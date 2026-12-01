package edu.citadel.api;

import edu.citadel.api.request.UserProfileRequest;
import edu.citadel.api.response.ApiError;
import edu.citadel.api.response.UserResponse;
import edu.citadel.auth.DuplicateUserException;
import edu.citadel.config.OpenApiConfig;
import edu.citadel.dal.UserRepository;
import edu.citadel.dal.model.User;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Read, update and delete for the signed-in user's own account.
 *
 * <p>Together with {@code POST /auth/register} these complete CRUD on the user
 * entity: register creates, and the three routes here read, replace and remove.
 * Registration stays on {@code /auth} because it is the one user operation that
 * cannot require a token -- there is no account to authenticate as yet.
 *
 * <p>Owner-scoped by exactly the same mechanism as
 * {@link UserActivityEndpoints}, and by the same single rule: SecurityConfig
 * matches {@code /users/{userId}/**}, whose trailing wildcard matches zero
 * segments as well as many, so the bare {@code /users/{userId}} paths here are
 * already covered. A token whose subject is a different id is rejected with 403
 * before the dispatcher is reached, so none of these methods can be entered on
 * behalf of another account and none of them re-checks ownership by hand.
 *
 * <p>Nothing here ever returns the entity. Every response is a
 * {@link UserResponse} built from the saved row, so the password hash has no
 * path out even if a future edit adds a field to {@link User}.
 */
@RestController
@RequestMapping(value = "/users/{userId}", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "User profile", description = """
        Reading, replacing and deleting the signed-in user's own account. \
        Every route needs a bearer token whose subject equals the {userId} in \
        the path, so another account's id answers 403 and never data. \
        Registration lives under Authentication, because creating an account is \
        the one user operation that cannot require a token.""")
public class UserProfileEndpoints {

    // Shared failure wording, held as constants because annotation values have
    // to be compile-time constants and three operations describing the same
    // failure differently would be worse than the small indirection.
    private static final String UNAUTHORIZED = """
            No bearer token was sent, or the token is expired, malformed or \
            signed with the wrong key.""";
    private static final String FORBIDDEN = """
            The token is valid but its subject is a different user id than the \
            {userId} in the path. Rejected in the filter chain, before the \
            handler runs, so no profile data is read.""";
    private static final String USER_NOT_FOUND = """
            No user exists with that id. Also the answer once an account has \
            been deleted: the token stays validly signed for the rest of its \
            hour, so the request authenticates and passes the ownership check, \
            and it is the row that is gone.""";
    private static final String BAD_USER_ID = "userId is zero or negative.";

    private final UserRepository userRepository;

    public UserProfileEndpoints(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Operation(
            summary = "Read the signed-in user's profile",
            description = """
                    Returns the account named in the path as a UserResponse: id, \
                    name, username and email. Never a password or a hash -- the \
                    response is built from the saved row rather than serialized \
                    from the entity.

                    Only the caller's own profile is reachable. A different id is \
                    a 403 from the filter chain, so this route cannot be walked \
                    to enumerate accounts.""")
    @SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME_NAME)
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "The profile of the user named in the path.",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = UserResponse.class))),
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
    @GetMapping
    public UserResponse getProfile(
            @Parameter(description = "Id of the signed-in user; must match the token subject.",
                    example = "7", required = true)
            @PathVariable Long userId) {
        return UserResponse.from(requireUser(userId));
    }

    /**
     * Replaces the editable profile fields.
     *
     * <p>Uniqueness is checked before the save so the ordinary collision is a
     * clean 409, and {@link DataIntegrityViolationException} is still caught
     * underneath it: the check and the write are not one atomic step, so two
     * concurrent edits claiming the same address can both pass the check and
     * leave the unique index to catch the loser. Both paths answer alike.
     *
     * <p>The id is never reassigned and {@code setPasswordHash} is never called,
     * so an edit cannot move the row to another account or change what the
     * account can be logged into with.
     */
    @Operation(
            summary = "Replace the signed-in user's profile",
            description = """
                    Updates name, username and email together -- this is a full \
                    replacement, so all three must be sent. Values are trimmed \
                    before they are validated and stored.

                    Username and email are both unique across accounts, compared \
                    without regard to case; taking one that another account holds \
                    answers 409. Resubmitting the values the account already has \
                    is not a collision and succeeds.

                    The password cannot be changed here. Doing that safely means \
                    proving the caller knows the current password, and there is \
                    no route for that yet, so a stolen token cannot use this one \
                    to lock the real owner out. The id cannot be changed either: \
                    it comes from the path, and the body has no field for it.""")
    @SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME_NAME)
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "The profile as stored after the edit.",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = UserResponse.class))),
            @ApiResponse(
                    responseCode = "400",
                    description = """
                            A required field is missing, the email is malformed, a \
                            value is too long, or the body is not readable JSON. \
                            The fields map names each offending property.""",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiError.class),
                            examples = @ExampleObject(name = "malformedEmail", value = """
                                    {"status":400,"error":"Bad Request",\
                                    "message":"The request body is missing required fields or contains invalid values.",\
                                    "fields":{"email":"email must be a valid address"}}"""))),
            @ApiResponse(responseCode = "401", description = UNAUTHORIZED,
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiError.class))),
            @ApiResponse(responseCode = "403", description = FORBIDDEN,
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiError.class))),
            @ApiResponse(responseCode = "404", description = USER_NOT_FOUND,
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiError.class))),
            @ApiResponse(
                    responseCode = "409",
                    description = """
                            The username or the email address is already held by \
                            another account.""",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiError.class),
                            examples = @ExampleObject(name = "emailTaken", value = """
                                    {"status":409,"error":"Conflict",\
                                    "message":"That email address is already registered.","fields":null}""")))
    })
    @PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public UserResponse updateProfile(
            @Parameter(description = "Id of the signed-in user; must match the token subject.",
                    example = "7", required = true)
            @PathVariable Long userId,
            @Valid @RequestBody UserProfileRequest request) {

        User user = requireUser(userId);

        // Checked up front so the common case is a clean 409 rather than a
        // constraint violation surfacing from the driver. Both exclude this
        // user's own row, so an edit that leaves a value unchanged is not a
        // collision with itself.
        if (userRepository.existsByUsernameIgnoreCaseAndIdNot(request.getUsername(), userId)) {
            throw new DuplicateUserException("That username is already taken.");
        }
        if (userRepository.existsByEmailIgnoreCaseAndIdNot(request.getEmail(), userId)) {
            throw new DuplicateUserException("That email address is already registered.");
        }

        user.setName(request.getName());
        user.setUsername(request.getUsername());
        user.setEmail(request.getEmail());

        try {
            return UserResponse.from(userRepository.saveAndFlush(user));
        } catch (DataIntegrityViolationException duplicateSlippedThrough) {
            // Two concurrent edits claiming the same username or address: both
            // passed the checks above and the unique index caught this one. Same
            // answer as if a check had caught it, so the client sees consistent
            // behaviour either way.
            throw new DuplicateUserException("That username or email is already registered.");
        }
    }

    /**
     * Deletes the account.
     *
     * <p>One statement removes everything. The credentials are columns on the
     * {@code users} row itself -- V4 added them there rather than in a table of
     * their own -- and {@code activities.user_id} has carried
     * {@code ON DELETE CASCADE} since V3, so the activities and the weather
     * embedded in them go with it. There is no {@code @OneToMany} on
     * {@link User} and nothing here deletes activities by hand: the foreign key
     * does it, which is why a row cannot be left orphaned by a half-finished
     * delete.
     *
     * <p>The caller's token is not revoked, because it cannot be -- it is a
     * stateless JWT and nothing server-side tracks it. It stays validly signed
     * until it expires, so a later request with it authenticates and passes the
     * ownership check, and then answers 404 because the row is gone. That is the
     * same 404 an unknown id has always produced, so the behaviour is consistent
     * rather than a special case for deleted accounts.
     */
    @Operation(
            summary = "Delete the signed-in user's account",
            description = """
                    Removes the account, its credentials and every activity it \
                    owns, and answers 204 with no body.

                    One delete does all of it: the credentials are columns on the \
                    user row, and the activities foreign key cascades, so there \
                    is no partial state to recover from if the request fails.

                    The caller's token is not revoked -- a stateless JWT cannot \
                    be -- so it stays validly signed until it expires. Requests \
                    made with it afterwards answer 404, not 401: the token still \
                    authenticates and still passes the ownership check, and it is \
                    the account that no longer exists. Clients should discard the \
                    token and return the user to the login screen. Deleting the \
                    same account twice therefore gives 204 and then 404.""")
    @SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME_NAME)
    @ApiResponses({
            @ApiResponse(responseCode = "204",
                    description = "The account, its credentials and its activities were deleted. No body.",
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
            @ApiResponse(responseCode = "404", description = USER_NOT_FOUND,
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiError.class)))
    })
    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteProfile(
            @Parameter(description = "Id of the signed-in user; must match the token subject.",
                    example = "7", required = true)
            @PathVariable Long userId) {
        userRepository.delete(requireUser(userId));
    }

    /**
     * Loads the user named in the path, or fails with the status the client
     * should see.
     *
     * <p>No ownership check here, and deliberately not: by the time this runs,
     * the filter chain has already established that {@code userId} equals the
     * token subject. Re-checking it would imply the path could be reached
     * otherwise.
     */
    private User requireUser(Long userId) {
        if (userId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "userId must be positive");
        }
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "User not found"));
    }
}
