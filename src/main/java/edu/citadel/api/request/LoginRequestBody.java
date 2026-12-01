package edu.citadel.api.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * Body of POST /auth/login. Deliberately unvalidated beyond presence: any
 * further rule here would let a caller distinguish "malformed" from "wrong",
 * and every failed login must look identical from the outside.
 */
@Data
@Schema(
        name = "LoginRequestBody",
        description = """
                Body of POST /auth/login. Only presence is validated: any \
                stricter rule here would let a caller tell "malformed" apart \
                from "wrong", and every failed login has to look identical from \
                the outside.""",
        example = """
                {"username":"trailrunner42","password":"correct-horse-battery-staple"}""")
public class LoginRequestBody {

    @Schema(
            description = """
                    The username chosen at registration. Matched without regard \
                    to case, and surrounding whitespace is trimmed before the \
                    lookup.""",
            example = "trailrunner42",
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "username is required")
    private String username;

    @Schema(
            description = """
                    The account password, compared against the stored BCrypt \
                    hash. Never stored or returned in plaintext, and never \
                    echoed back in an error body.""",
            example = "correct-horse-battery-staple",
            format = "password",
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "password is required")
    private String password;
}
