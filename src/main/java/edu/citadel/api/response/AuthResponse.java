package edu.citadel.api.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Body of a successful POST /auth/login.
 *
 * <p>userId is echoed back so the browser can build user-scoped URLs such as
 * /users/{userId}/activities without having to decode the JWT client-side. It is
 * the same value carried in the token's subject claim, and the server always
 * re-reads the subject from the signed token -- never from the client -- when
 * deciding access.
 */
@Schema(
        name = "AuthResponse",
        description = """
                A successful login. The token is the only thing a client needs \
                to keep; the other fields save it from having to decode the \
                token to find out who it belongs to and how long it lasts.""",
        example = """
                {"token":"eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiI3In0.Nv3xvQ0aXK9mF2pLsR4tYc8uWbE1dZj6hQnK0oTgArM",\
                "tokenType":"Bearer","expiresInSeconds":3600,"userId":7,"username":"trailrunner42"}""")
public record AuthResponse(

        @Schema(
                description = """
                        The signed JWT. Send it as `Authorization: Bearer \
                        <token>`; in Swagger UI, paste this value into Authorize \
                        without the word Bearer. The example is a well-formed but \
                        expired-and-unsigned-for-this-API illustration, not a \
                        usable token.""",
                example = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiI3In0.Nv3xvQ0aXK9mF2pLsR4tYc8uWbE1dZj6hQnK0oTgArM",
                requiredMode = Schema.RequiredMode.REQUIRED)
        String token,

        @Schema(
                description = """
                        The authorization scheme to use with the token. Always \
                        the literal "Bearer".""",
                example = "Bearer",
                requiredMode = Schema.RequiredMode.REQUIRED)
        String tokenType,

        @Schema(
                description = """
                        How long the token stays valid, in seconds from the \
                        moment it was issued. One hour by default.""",
                example = "3600",
                requiredMode = Schema.RequiredMode.REQUIRED)
        long expiresInSeconds,

        @Schema(
                description = """
                        The id this token is bound to, and the one to put in \
                        /users/{userId}/... paths. It is the same value the \
                        token carries as its subject; the server always reads \
                        the subject from the signed token rather than trusting a \
                        client to send the right id.""",
                example = "7",
                requiredMode = Schema.RequiredMode.REQUIRED)
        Long userId,

        @Schema(
                description = "The username that was authenticated.",
                example = "trailrunner42",
                requiredMode = Schema.RequiredMode.REQUIRED)
        String username) {
}
