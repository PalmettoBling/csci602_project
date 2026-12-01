package edu.citadel.api.response;

import edu.citadel.dal.model.Activity;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;

/**
 * An activity as returned by the write routes on /users/{userId}/activities.
 *
 * <p>Flat on purpose: serializing the {@link Activity} entity would nest the
 * whole owning {@code User} (name and email) inside the response, and a caller
 * that just created or edited its own row has no use for that. The existing GET
 * routes still serialize the entity directly -- changing their shape would break
 * clients built against them, so they are left alone.
 */
@Schema(
        name = "ActivityResponse",
        description = """
                One activity as returned by the write routes. Flat on purpose: \
                the owning user is not nested, because a caller that just \
                created or edited its own row has no use for its own name and \
                email. The GET routes still return the entity, which does nest \
                the owner -- changing their shape would break existing \
                clients.""",
        example = """
                {"id":41,"activityType":"Running","durationMinutes":45,"activityDate":"2026-10-15"}""")
public record ActivityResponse(

        @Schema(description = "Database id of the activity, assigned on create.",
                example = "41", requiredMode = Schema.RequiredMode.REQUIRED)
        Long id,

        @Schema(description = "The activity type as stored, with whitespace trimmed.",
                example = "Running", requiredMode = Schema.RequiredMode.REQUIRED)
        String activityType,

        @Schema(description = "Duration in whole minutes.",
                example = "45", requiredMode = Schema.RequiredMode.REQUIRED)
        Integer durationMinutes,

        @Schema(description = "The day the activity happened, as yyyy-MM-dd.",
                example = "2026-10-15", format = "date",
                requiredMode = Schema.RequiredMode.REQUIRED)
        LocalDate activityDate) {

    public static ActivityResponse from(Activity activity) {
        return new ActivityResponse(
                activity.getId(),
                activity.getActivityType(),
                activity.getDurationMinutes(),
                activity.getActivityDate());
    }
}
