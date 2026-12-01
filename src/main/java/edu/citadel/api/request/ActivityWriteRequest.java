package edu.citadel.api.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;

/**
 * Body of POST and PUT /users/{userId}/activities.
 *
 * <p>There is deliberately no owner field. The owner is the {@code userId} in the
 * path, which SecurityConfig has already checked against the token subject, so a
 * body that carries a {@code userId} or a {@code user} object cannot influence
 * who the row belongs to -- Jackson ignores unknown properties and there is
 * nothing here for them to bind to. The retired {@code ActivityRequestBody} did
 * carry a {@code userId}, which is exactly why the unscoped /activities routes
 * built on it let one caller create rows owned by somebody else.
 *
 * <p>Bounds mirror the V3 columns so an oversized value is a 400 rather than a
 * database error, and keep obvious nonsense out of the table.
 */
@Data
@Schema(
        name = "ActivityWriteRequest",
        description = """
                Body of POST and PUT /users/{userId}/activities. There is no \
                owner field: the activity belongs to the {userId} in the path, \
                which the filter chain has already matched against the token \
                subject. PUT replaces all three fields, so all three are \
                required on an edit as well as on a create.""",
        example = """
                {"activityType":"Running","durationMinutes":45,"activityDate":"2026-10-15"}""")
public class ActivityWriteRequest {

    /** Activities before this were not recorded with a fitness app. */
    private static final LocalDate EARLIEST_ACTIVITY_DATE = LocalDate.of(1900, 1, 1);

    /** 24 hours. Long enough for an ultramarathon, short enough to catch a typo. */
    private static final int MAX_DURATION_MINUTES = 1440;

    @Schema(
            description = """
                    What the user did. Free text rather than a fixed vocabulary, \
                    surrounding whitespace trimmed before it is validated and \
                    stored. Matching in the search route is case-insensitive, so \
                    "Running" and "running" are the same type.""",
            example = "Running",
            maxLength = 100,
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "activityType is required")
    @Size(max = 100, message = "activityType must be at most 100 characters")
    private String activityType;

    @Schema(
            description = """
                    How long the activity lasted, in whole minutes. Capped at \
                    1440 -- a full day -- which is long enough for an \
                    ultramarathon and short enough to catch a typo.""",
            example = "45",
            minimum = "1",
            maximum = "1440",
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = "durationMinutes is required")
    @Min(value = 1, message = "durationMinutes must be at least 1")
    @Max(value = MAX_DURATION_MINUTES,
            message = "durationMinutes must be at most " + MAX_DURATION_MINUTES)
    private Integer durationMinutes;

    @Schema(
            description = """
                    The day the activity happened, as yyyy-MM-dd. Must be today \
                    or earlier and on or after 1900-01-01. Changing it on an edit \
                    clears any weather cached on the row.""",
            example = "2026-10-15",
            format = "date",
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = "activityDate is required")
    @PastOrPresent(message = "activityDate must not be in the future")
    private LocalDate activityDate;

    /**
     * Trims on the way in rather than in the controller, so {@code @NotBlank} and
     * {@code @Size} both judge the value that will actually be stored. Lombok
     * skips generating a setter that is already declared.
     */
    public void setActivityType(String activityType) {
        this.activityType = activityType == null ? null : activityType.trim();
    }

    /**
     * Lower bound on the date. Expressed as an assertion because Bean Validation
     * has no date equivalent of {@code @Min}; {@code @PastOrPresent} covers the
     * upper bound. Reported under the property name
     * {@code activityDateInSupportedRange}.
     */
    @Schema(hidden = true)
    @AssertTrue(message = "activityDate must be on or after 1900-01-01")
    public boolean isActivityDateInSupportedRange() {
        // A null date is @NotNull's complaint to make, not this one's.
        return activityDate == null || !activityDate.isBefore(EARLIEST_ACTIVITY_DATE);
    }
}
