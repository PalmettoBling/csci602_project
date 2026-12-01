package edu.citadel.api.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * Body of POST /auth/register. Every field is required -- the users table has
 * had name and email NOT NULL since V3, so a registration that omits either
 * could not be persisted anyway. Sizes mirror the column widths so an oversized
 * value is a 400 rather than a database error.
 */
@Data
@Schema(
        name = "RegisterRequestBody",
        description = """
                Body of POST /auth/register. Every field is required, and the \
                size limits mirror the column widths so an oversized value is a \
                400 rather than a database error.""",
        example = """
                {"name":"Avery Shaw","username":"trailrunner42",\
                "email":"avery.shaw@example.com","password":"correct-horse-battery-staple"}""")
public class RegisterRequestBody {

    @Schema(
            description = "The user's display name. Trimmed before it is stored.",
            example = "Avery Shaw",
            maxLength = 100,
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "name is required")
    @Size(max = 100, message = "name must be at most 100 characters")
    private String name;

    @Schema(
            description = """
                    The login name. Unique across all accounts, compared without \
                    regard to case, so "TrailRunner42" collides with \
                    "trailrunner42" and answers 409.""",
            example = "trailrunner42",
            maxLength = 50,
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "username is required")
    @Size(max = 50, message = "username must be at most 50 characters")
    private String username;

    @Schema(
            description = """
                    Contact address. Must parse as an email address, and is \
                    unique across accounts without regard to case.""",
            example = "avery.shaw@example.com",
            format = "email",
            maxLength = 255,
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "email is required")
    @Email(message = "email must be a valid address")
    @Size(max = 255, message = "email must be at most 255 characters")
    private String email;

    @Schema(
            description = """
                    The password to set, 8 to 72 characters. The upper bound is \
                    BCrypt's own input limit, not an arbitrary choice. Stored \
                    only as a BCrypt hash -- no route ever returns it or the \
                    hash.""",
            example = "correct-horse-battery-staple",
            format = "password",
            minLength = 8,
            maxLength = 72,
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "password is required")
    @Size(min = 8, max = 72, message = "password must be between 8 and 72 characters")
    private String password;
}
