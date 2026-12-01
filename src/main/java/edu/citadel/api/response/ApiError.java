package edu.citadel.api.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.Map;

/**
 * Error body shared by the auth endpoints. The same shape is produced by the
 * security filter chain for 401/403 responses, so a client can parse one
 * structure regardless of where the failure happened.
 */
@Schema(
        name = "ApiError",
        description = """
                The error body every failing route answers with. One shape for \
                all of them -- the controller advices and the security filter \
                chain produce the same four fields -- so a client can parse a \
                failure without knowing where in the stack it happened.

                No internal detail ever reaches it: there is no stack trace, no \
                exception class and no echoed request value. Every message is \
                text written in this codebase.""",
        example = """
                {"status":400,"error":"Bad Request",\
                "message":"The request body is missing required fields or contains invalid values.",\
                "fields":{"durationMinutes":"durationMinutes must be at least 1"}}""")
public record ApiError(

        @Schema(description = "The HTTP status code, repeated in the body so a logged response is self-describing.",
                example = "400", requiredMode = Schema.RequiredMode.REQUIRED)
        int status,

        @Schema(description = "The standard reason phrase for that status.",
                example = "Bad Request", requiredMode = Schema.RequiredMode.REQUIRED)
        String error,

        @Schema(description = """
                What went wrong, in one sentence meant for a developer. Safe to \
                display: it never contains a credential, a stored value, or \
                anything echoed from the request.""",
                example = "The request body is missing required fields or contains invalid values.",
                requiredMode = Schema.RequiredMode.REQUIRED)
        String message,

        @Schema(description = """
                Per-field validation messages, keyed by the name of the request \
                property that failed. Present only when request-body validation \
                was the failure; null for every other error, including 401, 403 \
                and 404. The keys are request field names -- so "password" can \
                appear as a key -- but a value is never echoed back.""",
                example = "{\"durationMinutes\":\"durationMinutes must be at least 1\"}",
                nullable = true)
        Map<String, String> fields) {

    public ApiError(int status, String error, String message) {
        this(status, error, message, null);
    }
}
