package edu.citadel.api;

import edu.citadel.api.request.WeatherRequest;
import edu.citadel.api.response.ApiError;
import edu.citadel.config.OpenApiConfig;
import edu.citadel.dal.ActivityRepository;
import edu.citadel.dal.model.Activity;
import edu.citadel.dal.model.ActivityWeather;
import edu.citadel.weather.HistoricalWeatherClient;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

@RestController
@RequestMapping("/users/{userId}/activities/{activityId}/weather")
@Tag(name = "Activity weather", description = """
        Attaching the historical conditions an activity was performed in. The \
        reading comes from the Open-Meteo archive, is stored on the activity \
        row, and is served from there on later calls with the same coordinates \
        and timestamp. Owner-scoped like every other /users/{userId} route.""")
public class ActivityWeatherEndpoints {
    private final ActivityRepository activities;
    private final HistoricalWeatherClient weatherClient;

    public ActivityWeatherEndpoints(ActivityRepository activities, HistoricalWeatherClient weatherClient) {
        this.activities = activities;
        this.weatherClient = weatherClient;
    }

    @Operation(
            summary = "Attach historical weather to an activity",
            description = """
                    Looks up the conditions at the given coordinates for the UTC \
                    hour containing occurredAt, stores them on the activity, and \
                    returns them.

                    The local date of occurredAt must equal the stored \
                    activityDate -- the reading has to describe the activity it is \
                    attached to, not some other day. occurredAt must also carry a \
                    UTC offset and be in the past, because the archive only holds \
                    completed hours.

                    Repeating the same request does not call the provider again: \
                    when the coordinates, local time and offset all match what is \
                    already stored, the cached reading is returned as-is. Sending \
                    different coordinates or a different time replaces it. \
                    Editing the activity's date clears it.

                    Answers 200 rather than 201 in both cases, because the \
                    activity already existed and no new resource gets a URL of \
                    its own.""")
    @SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME_NAME)
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = """
                            The reading now stored on the activity, whether it was \
                            just fetched or served from the cache.""",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ActivityWeather.class))),
            @ApiResponse(
                    responseCode = "400",
                    description = """
                            An id is not positive, latitude is outside -90..90, \
                            longitude is outside -180..180, occurredAt is missing, \
                            in the future, before 1940, carries no UTC offset, or \
                            its local date does not match the activity date.""",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiError.class),
                            examples = @ExampleObject(name = "dateMismatch", value = """
                                    {"status":400,"error":"Bad Request",\
                                    "message":"The local date of occurredAt must match the activity date.",\
                                    "fields":null}"""))),
            @ApiResponse(
                    responseCode = "401",
                    description = """
                            No bearer token was sent, or the token is expired, \
                            malformed or signed with the wrong key.""",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiError.class))),
            @ApiResponse(
                    responseCode = "403",
                    description = """
                            The token is valid but its subject is a different user \
                            id than the {userId} in the path.""",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiError.class))),
            @ApiResponse(
                    responseCode = "404",
                    description = """
                            No activity with that id belongs to this user. An \
                            unknown id and another account's id answer alike.""",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiError.class),
                            examples = @ExampleObject(name = "notFound", value = """
                                    {"status":404,"error":"Not Found",\
                                    "message":"Activity not found for this user.","fields":null}"""))),
            @ApiResponse(
                    responseCode = "422",
                    description = """
                            The provider answered, but holds no reading for that \
                            location and hour yet. The archive lags real time by \
                            several days, so a recent activity is the usual cause. \
                            Retrying later can succeed with no change to the \
                            request.""",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiError.class),
                            examples = @ExampleObject(name = "notArchivedYet", value = """
                                    {"status":422,"error":"Unprocessable Content",\
                                    "message":"Historical weather is not available for this location and hour yet. \
                                    Recent dates can take several days.","fields":null}"""))),
            @ApiResponse(
                    responseCode = "502",
                    description = """
                            The upstream archive could not be reached, timed out, \
                            or returned something that was not usable weather \
                            data. Nothing is stored on the activity.""",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiError.class),
                            examples = @ExampleObject(name = "providerDown", value = """
                                    {"status":502,"error":"Bad Gateway",\
                                    "message":"Historical weather provider is unavailable. Please try again later.",\
                                    "fields":null}""")))
    })
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ActivityWeather attach(
            @Parameter(description = "Id of the signed-in user; must match the token subject.",
                    example = "7", required = true)
            @PathVariable Long userId,
            @Parameter(description = "Id of the activity to attach the reading to.",
                    example = "41", required = true)
            @PathVariable Long activityId,
            @RequestBody WeatherRequest request) {
        if (userId <= 0 || activityId <= 0) {
            throw badRequest("User and activity IDs must be positive.");
        }
        if (request.latitude() == null || !Double.isFinite(request.latitude())
                || request.latitude() < -90 || request.latitude() > 90
                || request.longitude() == null || !Double.isFinite(request.longitude())
                || request.longitude() < -180 || request.longitude() > 180) {
            throw badRequest("Latitude must be between -90 and 90; longitude must be between -180 and 180.");
        }
        if (request.occurredAt() == null || request.occurredAt().toInstant().isAfter(Instant.now())
                || request.occurredAt().withOffsetSameInstant(ZoneOffset.UTC).toLocalDate()
                .isBefore(LocalDate.of(1940, 1, 1))) {
            throw badRequest("occurredAt must be a completed activity timestamp with a UTC offset, from 1940 onward.");
        }
        Activity activity = activities.findById(activityId)
                .filter(value -> value.getUser().getId().equals(userId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Activity not found for this user."));
        if (!request.occurredAt().toLocalDate().equals(activity.getActivityDate())) {
            throw badRequest("The local date of occurredAt must match the activity date.");
        }
        ActivityWeather cached = activity.getWeather();
        if (cached != null && request.latitude().equals(cached.getLatitude())
                && request.longitude().equals(cached.getLongitude())
                && request.occurredAt().toLocalDateTime().equals(cached.getLocalTime())
                && request.occurredAt().getOffset().toString().equals(cached.getUtcOffset())) {
            return cached;
        }
        ActivityWeather weather = weatherClient.fetch(request);
        activity.setWeather(weather);
        activities.save(activity);
        return weather;
    }

    private ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
