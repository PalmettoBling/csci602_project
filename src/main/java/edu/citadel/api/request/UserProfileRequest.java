package edu.citadel.api.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * Body of PUT /users/{userId}.
 *
 * <p>This is {@link RegisterRequestBody} minus the password, and the sizes
 * deliberately match it field for field -- the same columns are being written,
 * so a value that registration would have rejected cannot be smuggled in
 * through an edit instead.
 *
 * <p>There is no {@code id} field and no {@code password} field, so neither can
 * be changed here:
 *
 * <ul>
 *   <li>The id is the {@code userId} in the path, which the filter chain has
 *       already matched against the token subject. A body cannot name a
 *       different account because there is nothing here for one to bind to.</li>
 *   <li>Changing a password safely means proving the caller knows the current
 *       one, and this codebase has no pattern for that yet -- accepting a new
 *       password on a profile edit would let a stolen token lock the real owner
 *       out of their own account. Password changes are deliberately out of
 *       scope until there is a route built for them.</li>
 * </ul>
 *
 * <p>PUT is a full replacement, so every field is required on every call: an
 * omitted name is a 400 rather than a silent no-op. Values are trimmed on the
 * way in, before validation, so {@code @NotBlank} and {@code @Size} both judge
 * the value that will actually be stored.
 */
@Data
@Schema(
        name = "UserProfileRequest",
        description = """
                The editable profile fields. All three are required, because PUT \
                replaces the profile rather than patching it. The account id \
                comes from the path, and the password cannot be changed \
                here.""",
        example = """
                {"name":"Avery Shaw","username":"trailrunner42",\
                "email":"avery.shaw@example.com"}""")
public class UserProfileRequest {

    @Schema(
            description = "The display name to store. Trimmed before validation.",
            example = "Avery Shaw",
            maxLength = 100,
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "name is required")
    @Size(max = 100, message = "name must be at most 100 characters")
    private String name;

    @Schema(
            description = """
                    The login name. Unique across all accounts, compared without \
                    regard to case, so changing it to a name another account \
                    already holds answers 409. Submitting the username the \
                    account already has is not a collision.""",
            example = "trailrunner42",
            maxLength = 50,
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "username is required")
    @Size(max = 50, message = "username must be at most 50 characters")
    private String username;

    @Schema(
            description = """
                    Contact address. Must parse as an email address and is unique \
                    across accounts without regard to case; a duplicate answers \
                    409.""",
            example = "avery.shaw@example.com",
            format = "email",
            maxLength = 255,
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "email is required")
    @Email(message = "email must be a valid address")
    @Size(max = 255, message = "email must be at most 255 characters")
    private String email;

    /**
     * Trimmed on the way in rather than in the controller, so the validation
     * annotations judge the stored value. Lombok skips generating a setter that
     * is already declared.
     */
    public void setName(String name) {
        this.name = name == null ? null : name.trim();
    }

    public void setUsername(String username) {
        this.username = username == null ? null : username.trim();
    }

    public void setEmail(String email) {
        this.email = email == null ? null : email.trim();
    }
}
