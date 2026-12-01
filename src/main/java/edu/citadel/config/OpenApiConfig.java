package edu.citadel.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Iteration 3 -- the OpenAPI document that drives Swagger UI.
 *
 * <p>Only the document's metadata and its one security scheme live here. Paths,
 * operations and schemas are derived by springdoc from the controllers and DTOs
 * themselves, so this class can never drift out of step with the real routes:
 * an endpoint that is added, renamed or removed changes the document without
 * anybody editing this file.
 *
 * <p>The scheme is declared but deliberately not applied globally. Attaching it
 * to every operation would put a padlock on {@code /health}, {@code /info},
 * {@code /verification} and both {@code /auth} routes, which take no token at
 * all -- and a reader who believes those need one cannot get started. Each
 * protected operation carries {@code @SecurityRequirement(name = "bearerAuth")}
 * individually instead, which is also what makes the padlocks in Swagger UI a
 * truthful map of {@link SecurityConfig}.
 */
@Configuration
public class OpenApiConfig {

    /** Matches the name referenced by every {@code @SecurityRequirement} in edu.citadel.api. */
    public static final String BEARER_SCHEME_NAME = "bearerAuth";

    private static final String DESCRIPTION = """
            Fitness activity tracking API for CSCI 602.

            ## Authentication

            Every route under `/users/{userId}` requires a signed JWT, sent as
            `Authorization: Bearer <token>`. To get one:

            1. `POST /auth/register` to create an account (or use an existing one).
            2. `POST /auth/login` with the same credentials. The response carries a
               `token` and the `userId` that token is bound to.
            3. Press **Authorize** above, paste the raw token -- without the word
               `Bearer`, Swagger UI adds it -- and send requests.

            Tokens are HS256-signed and expire one hour after they are issued.

            ## Ownership

            The `{userId}` in a path is the only thing that decides whose data is
            read or written. It must equal the subject of the token, which is
            checked in the security filter chain before any handler runs, so
            asking for another account's activities is a `403` rather than an
            empty result. No request body carries an owner field.

            ## Errors

            Every failure answers with the same JSON envelope -- `status`,
            `error`, `message`, and a `fields` map that is present only when
            request-body validation was what failed.
            """;

    @Bean
    public OpenAPI apiDocumentation(@Value("${info.app.version:1.0.0}") String version) {
        return new OpenAPI()
                .info(new Info()
                        .title("AI Does My Heavy Lifting API")
                        .version(version)
                        .description(DESCRIPTION)
                        .contact(new Contact()
                                .name("CSCI 602 -- AI Does My Heavy Lifting")
                                .url("https://github.com/PalmettoBling/csci602_project"))
                        .license(new License()
                                .name("MIT")
                                .url("https://github.com/PalmettoBling/csci602_project/blob/main/LICENSE.md")))
                .components(new Components()
                        .addSecuritySchemes(BEARER_SCHEME_NAME, new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .name(BEARER_SCHEME_NAME)
                                .description("""
                                        A JWT from POST /auth/login. Paste the raw \
                                        token value only; Swagger UI prefixes it with \
                                        "Bearer " when it sends the header.""")));
    }
}
