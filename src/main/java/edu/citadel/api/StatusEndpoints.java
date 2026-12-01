package edu.citadel.api;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectWriter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;

/**
 * Endpoint for determining the status and API information.
 */
@RestController
@RequestMapping("/")
@Tag(name = "Status", description = """
        Unauthenticated liveness and build information. Both routes are on the \
        public allowlist in SecurityConfig, and /health is the health check \
        Render polls.""")
public class StatusEndpoints {

    @Value("${info.app.name}")
    private String applicationName;

    @Value("${info.app.description}")
    private String applicationDescription;

    @Value("${info.app.version}")
    private String applicationVersion;

    private final ObjectWriter objectWriter = new ObjectMapper().writer().withDefaultPrettyPrinter();

    @Operation(
            summary = "Report that the API is up",
            description = """
                    Answers a fixed body as soon as the application context is \
                    serving requests. Takes no token, touches no database, and \
                    cannot fail with anything other than a transport error, which \
                    is what makes it usable as the Render health check -- a probe \
                    that queried Postgres would report the API down whenever the \
                    database was merely slow.""")
    @ApiResponses(@ApiResponse(
            responseCode = "200",
            description = "The API is serving requests.",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(
                            description = "A single status field, always the literal \"ok\".",
                            example = "{\"status\":\"ok\"}"),
                    examples = @ExampleObject(name = "up", value = "{\"status\":\"ok\"}"))))
    @GetMapping(value = "health", produces = MediaType.APPLICATION_JSON_VALUE)
    public String health() throws JsonProcessingException {
        Map<String, String> healthStatus = new HashMap<>();
        healthStatus.put("status", "ok");
        return objectWriter.writeValueAsString(healthStatus);
    }

    @Operation(
            summary = "Report the application name, version and description",
            description = """
                    Echoes the three static info.app.* values from the active \
                    profile's configuration. Useful for confirming which build a \
                    deployment is running. Only these three keys are returned -- \
                    no other configuration value is reachable through this route, \
                    so it cannot disclose a datasource URL or a signing key.""")
    @ApiResponses(@ApiResponse(
            responseCode = "200",
            description = "Build information for the running application.",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(
                            description = "The configured application name, version and description.",
                            example = """
                                    {"name":"csci-602","version":"1.0.0",\
                                    "description":"Template Spring Boot API for use of CSCI 602"}"""),
                    examples = @ExampleObject(name = "info", value = """
                            {"name":"csci-602","version":"1.0.0",\
                            "description":"Template Spring Boot API for use of CSCI 602"}"""))))
    @GetMapping(value = "info", produces = MediaType.APPLICATION_JSON_VALUE)
    public String info() throws JsonProcessingException {
        Map<String, String> info = new HashMap<>();
        info.put("name", applicationName);
        info.put("version", applicationVersion);
        info.put("description", applicationDescription);
        return objectWriter.writeValueAsString(info);
    }
}


