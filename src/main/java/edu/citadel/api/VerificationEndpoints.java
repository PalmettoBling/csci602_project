package edu.citadel.api;

import edu.citadel.dal.VerificationRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public connectivity check for the React home page, which calls it before
 * anyone has logged in.
 *
 * <p>There is deliberately no {@code @CrossOrigin} here. This route used to
 * carry a hardcoded {@code http://localhost:5173} origin, which bypassed the
 * configurable {@code CorsConfigurationSource} in
 * {@link edu.citadel.config.SecurityConfig} and advertised a localhost origin on
 * the deployed API. CORS for every route now comes from one place:
 * {@code security.cors.allowed-origins}, which the render profile fills from the
 * FRONTEND_ORIGIN environment variable.
 */
@RestController
@Tag(name = "Verification", description = """
        The connectivity check the React home page calls before anyone has \
        logged in. Public, and carries no user data.""")
public class VerificationEndpoints {

    private final VerificationRepository verificationRepository;

    public VerificationEndpoints(VerificationRepository verificationRepository) {
        this.verificationRepository = verificationRepository;
    }

    @Operation(
            summary = "Return the deployment verification code",
            description = """
                    Hands back the first code in the verification table as plain \
                    text, or an empty body when the table holds no rows. The React \
                    home page calls this to prove it can reach the API before a \
                    user has any token, which is why it is public. The code is a \
                    course deployment marker -- it is not a credential and grants \
                    nothing.""")
    @ApiResponses(@ApiResponse(
            responseCode = "200",
            description = """
                    The verification code, or an empty body if none has been \
                    seeded.""",
            content = @Content(
                    mediaType = MediaType.TEXT_PLAIN_VALUE,
                    schema = @Schema(
                            type = "string",
                            description = "The verification code, empty when the table has no rows.",
                            example = "csci602-verified"),
                    examples = {
                            @ExampleObject(name = "seeded", value = "csci602-verified"),
                            @ExampleObject(name = "empty", value = "")
                    })))
    @GetMapping("/verification")
    public String getVerificationCode() {
        return verificationRepository.findAll()
                .stream()
                .findFirst()
                .map(v -> v.getCode())
                .orElse("");
    }
}
