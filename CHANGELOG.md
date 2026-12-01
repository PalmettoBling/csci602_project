# Changelog

## Unreleased

- Add user activity history (`GET /users/{userId}/activities`), ordered by descending activity date and ID, for the View Activity History backlog story.
- Add activity search (`GET /users/{userId}/activities/search`) with optional case-insensitive exercise type and inclusive date filters for the Filter Activity History backlog story.
- Add distinct previously recorded exercise types (`GET /users/{userId}/activity-types`) to support the Select Exercise Type backlog story.
- Return HTTP 200 for successful reads, HTTP 400 for invalid inputs, and HTTP 404 for nonexistent users.
- Add PostgreSQL integration and HTTP contract tests, including regression coverage for existing CRUD and verification endpoints.
- Add owner-scoped activity writes for the Add, Edit and Delete Activity backlog stories: `POST /users/{userId}/activities` (201, with a `Location` header), `PUT /users/{userId}/activities/{activityId}` (200) and `DELETE /users/{userId}/activities/{activityId}` (204).
- Derive the owner of an activity from the path `userId` alone. The write request body has no owner field, so a `userId` or `user` supplied in the body is ignored and an edit can never reassign a row to another account.
- Return `404 Activity not found` from `PUT` and `DELETE` both for an unknown activity id and for one owned by another user, so the response cannot be used to discover another account's activity ids.
- Validate write requests with Bean Validation: `activityType` trimmed to 1-100 characters, `durationMinutes` between 1 and 1440, and `activityDate` a `yyyy-MM-dd` value between `1900-01-01` and today. Invalid bodies and malformed JSON return `400` in the existing `ApiError` envelope with per-field messages.
- Answer the write routes with a flat activity DTO (`id`, `activityType`, `durationMinutes`, `activityDate`) instead of the entity, so a response no longer nests the owning user. The existing read routes keep their current shape.
- Add an add/edit/delete activity UI to the React activities page: a validated form reused for both adding and editing, a two-step delete confirmation, in-place list updates without a reload, and loading, empty and error states.
- Add 59 JUnit tests and 12 Cucumber scenarios covering the new routes, including cross-user isolation, 401, 403, and the ignored body-supplied owner id.

### Security hardening

Removed, because every one of these exposed data across account boundaries. All
of them now answer `401` to an anonymous caller and `404` to an authenticated one.

- Remove `POST /account`, `GET /account/{id}` and `GET /account/username/{username}`. These were on the public allowlist, stored the password in plaintext, and returned it in the response body — any anonymous caller could read any account's password by id or username. `POST /auth/register` and `POST /auth/login` replace them. The `Account` entity, `AccountRepository` and `AccountRequestBody` are removed with them.
- Remove `GET /activities`, which served every activity of every user — including each owner's name and email — to any valid token.
- Remove `GET`, `PUT` and `DELETE /activities/{id}`, which performed no ownership check: any valid token could read, edit or delete any user's row.
- Remove `POST /activities`, which took the owner from the request body, letting any token create rows owned by another user. `ActivityRequestBody`, which carried that owner field, is removed with it.
- Remove `GET /users`, which listed every registered user's name, username and email to any valid token, and `POST /users`, which created arbitrary user rows from a raw entity body with no owner concept.
- Remove `/account/**` and `/actuator/health*` from the public allowlist in `SecurityConfig`. Actuator is not web-exposed, so those entries only ever permitted a 404; the deployment liveness probe uses `GET /health`.

Hardened:

- Disable springdoc in the `render` profile (`api-docs` and `swagger-ui`), so the public deployment no longer publishes a map of its own routes. Both stay enabled for local development and CI.
- Pin `server.error.include-message`, `include-stacktrace`, `include-exception` and `include-binding-errors` to `never`/`false` in `application.yaml`, and again in `application-render.yaml`. These were already the effective defaults; pinning them keeps an error body from ever carrying internals.
- Remove the hardcoded `@CrossOrigin("http://localhost:5173")` from `VerificationEndpoints`. It bypassed the configurable CORS source and advertised a localhost origin on the deployed API; CORS now comes only from `security.cors.allowed-origins`.
- Drop `springdoc.show-actuator` from all profiles, so actuator endpoints are not advertised in the API documentation.

Tests:

- Add `RetiredRouteTest`: the 401 matrix, asserting every removed route answers `401` anonymous and `404` authenticated, across GET, POST, PUT and DELETE.
- Add `CrossUserAccessTest`: the cross-user matrix. User A versus user B on every surviving route — `403` on B's path, `404` for B's activity id on A's own path, and a re-read after each denial proving B's row is unchanged and no weather was attached. Includes a positive control so a wholesale breakage cannot pass.
- Add `NoSecretDisclosureTest`: the no-secrets sweep, driving every surviving route and asserting no response body contains `password`, `passwordHash`, `secret`, a BCrypt hash, or the submitted password. A validation `400` is asserted separately — it names the failing field without disclosing a value or a stack trace.
- Replace `account_creation.feature` and `account_retrieval.feature` with `auth_registration.feature` and `auth_login.feature` against `/auth/**`, and add `retired_routes.feature` covering anonymous `401` and authenticated `404` on the removed paths.
- Repoint the token-enforcement probes in `AuthEndpointsTest` from `GET /activities` to the owner-scoped history route, and replace `userListingHidesHashes` (which tested the now-removed `GET /users`) with assertions against the routes that remain.
- Repoint `WeatherStepDefinitions` date-change step from `PUT /activities/{id}` to `PUT /users/{userId}/activities/{activityId}`.

### API documentation

- Document all **12** endpoints with SpringDoc OpenAPI: `GET /health`, `GET /info`, `GET /verification`, `POST /auth/register`, `POST /auth/login`, `GET`/`POST` `/users/{userId}/activities`, `GET /users/{userId}/activities/search`, `GET /users/{userId}/activity-types`, `PUT`/`DELETE` `/users/{userId}/activities/{activityId}`, and `POST /users/{userId}/activities/{activityId}/weather`. Each carries a summary, a description, and `@ApiResponses` for the statuses it actually returns — including `201` with a `Location` header, `204`, and the `422` and `502` that only the weather route can answer.
- Add an `OpenAPI` bean (`OpenApiConfig`) titled **AI Does My Heavy Lifting API**, versioned from `info.app.version`, describing the auth flow, the ownership model and the shared error envelope, and declaring a `bearerAuth` HTTP bearer scheme with format `JWT` so Swagger UI offers an **Authorize** button.
- Declare `bearerAuth` without applying it globally. The seven `/users/{userId}` operations each carry `@SecurityRequirement(name = "bearerAuth")`; the five public routes deliberately carry none, so a padlock in Swagger UI is a truthful map of `SecurityConfig` rather than a blanket decoration.
- Group the operations under five described tags: Status, Verification, Authentication, Activities and Activity weather.
- Add `@Schema(description, example)` to every field of `ActivityWriteRequest`, `RegisterRequestBody`, `LoginRequestBody`, `WeatherRequest`, `ActivityResponse`, `AuthResponse`, `UserResponse`, the shared `ApiError` envelope (`status`, `error`, `message`, `fields`), and the `ActivityWeather`, `Activity` and `User` payloads the read routes return. Examples are valid against the validation rules — `"Running"`, `45`, `2026-10-15`, `32.78`, `-79.93`, `2026-10-15T07:30:00-04:00` — and no example resembles a real credential.
- Hide `ActivityWriteRequest.activityDateInSupportedRange` from the request schema. It is a Bean Validation assertion method, not a field a client sends, and it was being published as one.
- Enable springdoc in every profile and pin the paths: `/swagger-ui.html` and `/v3/api-docs`, so the path the tests assert, the path `SecurityConfig` permits and the path Swagger UI fetches are one value. Sort operations by method within a tag and tags alphabetically.
- **Re-enable springdoc in the `render` profile**, reversing the Iteration 2 hardening entry above. The deliverable asks for reachable documentation on the deployed API, and the trade is taken knowingly: what is published is a description of the API, not a way into it. Every documented route still requires a valid token and still rejects a `{userId}` that is not the token subject.
- Narrow the documentation entries on the public allowlist in `SecurityConfig` to `/swagger-ui.html`, `/swagger-ui/**`, `/v3/api-docs` and `/v3/api-docs/**`. `/swagger-resources/**` is removed — springdoc 3.x does not serve it, so that entry only ever permitted a 404. No other route's rules changed.

Tests:

- Add `SwaggerDocumentationTest`, 19 tests. Coverage is derived from Spring's own `RequestMappingHandlerMapping` rather than a checked-in list of routes, so a controller method added without documentation fails the build instead of shipping undescribed.
- Assert `/swagger-ui.html`, its redirect target and `/v3/api-docs` (plus the `swagger-config` the UI bootstraps from) all answer without a JWT.
- Assert every mapped endpoint appears in `/v3/api-docs` with a non-empty summary and description and at least one described response, that the document describes nothing that is not mapped, that every operation is filed under a described tag, and that every payload schema field has a description and an example.
- Assert the `bearerAuth` scheme is declared as `http`/`bearer`/`JWT`, and that the document's security requirements match the filter chain in both directions — protected operations declare it, public operations do not.
- Assert publishing the documentation opened nothing else: all seven protected routes still answer `401` without a token, and the removed `/users`, `/activities` and `/account/**` families still do too. A count assertion keeps that matrix honest when a route is added.
- Assert the published document contains no credential — the JWT signing secret, the datasource username, password and URL, BCrypt hash prefixes, JDBC connection strings and the password-hash field name. Failures report the property name and never the value, because this test runs in CI.

### Build

- Change the `spring-boot-maven-plugin` `jvmArguments` from `-Xms2048m -Xmx4096m` to `-Xmx1024m`. This affects `mvn spring-boot:run` only — the container runs `java -jar` with `-XX:MaxRAMPercentage=75` — and stops a local run committing 2 GB of heap up front.
