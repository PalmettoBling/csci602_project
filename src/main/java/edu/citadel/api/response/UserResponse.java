package edu.citadel.api.response;

import edu.citadel.dal.model.User;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Public view of a user. Exists so that no endpoint ever has to serialize the
 * entity -- and therefore the password hash -- back to a client.
 */
@Schema(
        name = "UserResponse",
        description = """
                Public view of a user, returned by registration. Exists so that \
                no endpoint ever has to serialize the entity -- and therefore \
                the password hash -- back to a client.""",
        example = """
                {"id":7,"name":"Avery Shaw","username":"trailrunner42",\
                "email":"avery.shaw@example.com"}""")
public record UserResponse(

        @Schema(description = """
                Database id of the new account. This is the {userId} to use in \
                activity paths once a token has been obtained.""",
                example = "7", requiredMode = Schema.RequiredMode.REQUIRED)
        Long id,

        @Schema(description = "The user's display name, as stored.",
                example = "Avery Shaw", requiredMode = Schema.RequiredMode.REQUIRED)
        String name,

        @Schema(description = "The login name, as stored.",
                example = "trailrunner42", requiredMode = Schema.RequiredMode.REQUIRED)
        String username,

        @Schema(description = "The registered email address.",
                example = "avery.shaw@example.com", format = "email",
                requiredMode = Schema.RequiredMode.REQUIRED)
        String email) {

    public static UserResponse from(User user) {
        return new UserResponse(user.getId(), user.getName(), user.getUsername(), user.getEmail());
    }
}
