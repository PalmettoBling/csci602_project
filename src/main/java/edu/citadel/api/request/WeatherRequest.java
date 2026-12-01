package edu.citadel.api.request;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;

/**
 * Body of POST /users/{userId}/activities/{activityId}/weather.
 *
 * <p>All three components are validated in the controller rather than with Bean
 * Validation annotations, because two of the rules -- occurredAt not being in
 * the future, and its local date matching the stored activity date -- depend on
 * the clock and on the activity row, neither of which a constraint annotation
 * can see. The bounds documented here are the ones the controller enforces.
 */
@Schema(
        name = "WeatherRequest",
        description = """
                Where and when the activity happened, which is what the \
                historical archive is queried with. The local date of occurredAt \
                must equal the activity's stored activityDate.""",
        example = """
                {"latitude":32.78,"longitude":-79.93,"occurredAt":"2026-10-15T07:30:00-04:00"}""")
public record WeatherRequest(

        @Schema(
                description = """
                        Latitude of the activity in decimal degrees, -90 to 90. \
                        The example is Charleston, South Carolina.""",
                example = "32.78",
                minimum = "-90",
                maximum = "90",
                requiredMode = Schema.RequiredMode.REQUIRED)
        Double latitude,

        @Schema(
                description = """
                        Longitude of the activity in decimal degrees, -180 to \
                        180. Negative is west of Greenwich.""",
                example = "-79.93",
                minimum = "-180",
                maximum = "180",
                requiredMode = Schema.RequiredMode.REQUIRED)
        Double longitude,

        @Schema(
                description = """
                        When the activity happened, as an ISO-8601 timestamp that \
                        carries a UTC offset -- the offset is what makes the \
                        archive lookup unambiguous across time zones and daylight \
                        saving changes, so a bare local time is rejected. Must be \
                        in the past, from 1940 onward, and its local date must \
                        match the activity's activityDate.""",
                example = "2026-10-15T07:30:00-04:00",
                format = "date-time",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @JsonFormat(without = JsonFormat.Feature.ADJUST_DATES_TO_CONTEXT_TIME_ZONE)
        OffsetDateTime occurredAt) {
}
