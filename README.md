
# CSCI 602 Semester Project

A fitness-activity tracker with a Spring Boot REST API and a React web client. Users can register and log in, then view their activity history.

## Tech stack

| Layer | Technology |
|---|---|
| Backend | Java 25, Spring Boot 4.1 |
| Frontend | React 19, TypeScript, Vite 8 |
| Database | PostgreSQL, with schema migrations managed by Flyway |
| Authentication | Stateless JWT bearer tokens |
| API documentation | SpringDoc OpenAPI / Swagger UI |
| Tests | JUnit 5, Cucumber, JaCoCo |

## Prerequisites

- Java 25
- PostgreSQL
- Node.js 20.19+ or 22.12+ and npm (for manual frontend startup)

The Maven wrapper (`mvnw` / `mvnw.cmd`) downloads and uses the Maven version configured for this project; a separate Maven installation is not required.

## Run locally

### 1. Start PostgreSQL

The backend's local defaults expect a database named `csci602` on `localhost:5432`, with username and password `postgres`. Create that database and use those credentials, or set `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, and `SPRING_DATASOURCE_PASSWORD` to match your PostgreSQL setup. Flyway applies the database migrations automatically when the backend starts.

### 2. Configure the JWT signing key

The backend requires `JWT_SECRET` to contain at least 32 bytes of random data. Do not commit the key or use a test-only key in a deployed environment.

For a development shell, generate a key with OpenSSL:

```sh
export JWT_SECRET="$(openssl rand -hex 32)"
```

In PowerShell:

```powershell
$env:JWT_SECRET = (openssl rand -hex 32)
```

These settings apply only to the current shell session.

### 3. Start the backend

From the repository root:

```sh
./mvnw spring-boot:run
```

On Windows PowerShell, run `.\mvnw.cmd spring-boot:run`.

The API listens on http://localhost:5001.

Swagger UI is at http://localhost:5001/swagger-ui.html and the OpenAPI document it reads is at http://localhost:5001/v3/api-docs; see [API documentation](#api-documentation) for how to authorize a token there. Health and application information are available at `/health` and `/info`.

### 4. Start the frontend

In a second terminal:

```sh
cd frontend
npm ci
npm run dev
```

On Windows PowerShell, the same commands work. Open the Vite development URL printed in the terminal (normally http://localhost:5173). The Vite server proxies API requests to `http://localhost:5001`, so run the backend as well.

For a frontend build served from a different host, set `VITE_API_BASE_URL` at build time to the API's base URL; the local development proxy is not included in production builds.

Signed-in users get two pages, both gated by `RequireAuth` and both linked from
the nav bar: **Activities** for the activity history and its add/edit/delete
form, and **Profile** for viewing and editing the account (name, username,
email) and deleting it behind a two-step confirmation. Deleting the account
clears the stored token, which sends the user back to `/login` — the redirect
falls out of the session state change rather than being pushed, the same way
logging out works.

### 5. Windows Local Launcher (Alternative)

If you have the ignored `run-local.local.ps1` helper and `src/main/resources/application-local.yaml` configured with your PostgreSQL credentials, run this from PowerShell:

```powershell
.\run-local.local.ps1
```

The helper supplies the local Spring profile and JWT secret, then invokes the Maven wrapper with the Windows `local-run` Maven profile:

```powershell
.\mvnw.cmd -Plocal-run clean verify exec:exec@frontend-dev spring-boot:run
```

Maven installs its own Node/npm under `target/frontend-tools`, restores frontend dependencies, runs frontend lint/build and all backend tests, then runs Vite and the API in the same terminal. No system Node/npm or extra terminal is needed.

Open http://localhost:5173 after both servers report ready. Ctrl+C stops both. Ports 5001 and 5173 must be free.

The configured PostgreSQL database must be reachable; neither Maven nor the helper provisions it. There is no frontend unit-test script, so frontend checks are lint and build. The Maven profile includes the main application configuration for tests, avoiding the minimal test configuration hiding required settings.

Additional launcher commands:

```powershell
.\run-local.local.ps1 -TestOnly       # Checks only; do not start servers
.\run-local.local.ps1 -MavenGoal test # Backend tests only
```

The launcher activates the local Spring profile and generates a temporary JWT secret if none is provided. Use a persistent `JWT_SECRET` environment variable to keep login tokens valid across restarts.

Keep the launcher and local database profile untracked; neither should contain committed credentials.

## Application features and API

- `POST /auth/register` creates an account; `POST /auth/login` returns a JWT.
- `GET /users/{userId}` returns the signed-in user's profile; `PUT` replaces it; `DELETE` removes the account. See [User CRUD](#user-crud).
- `GET /users/{userId}/activities` lists a user's activities, newest first.
- `GET /users/{userId}/activities/search` accepts optional `type`, `from`, and `to` filters. Dates use `yyyy-MM-dd` and are inclusive.
- `GET /users/{userId}/activity-types` returns the activity types recorded for that user.
- `/users/{userId}/**` requires a bearer JWT for that same user. Every other route except the public ones listed under [Security model](#security-model) requires a valid bearer token.

For example, `GET /users/42/activities/search?type=Running&from=2026-10-01&to=2026-10-10` filters user 42's history by activity type and date range.

### User CRUD

`/users/{userId}` completes CRUD on the user entity. Create lives on
`/auth/register`, because it is the one user operation that cannot require a
token — there is no account to authenticate as yet. The other three are
owner-scoped.

| Operation | Route | Success | Notes |
|---|---|---|---|
| Create | `POST /auth/register` | `201` `UserResponse` | Public. Hashes the password with BCrypt. |
| Read | `GET /users/{userId}` | `200` `UserResponse` | Returns `id`, `name`, `username`, `email` — never a password or hash. |
| Update | `PUT /users/{userId}` | `200` `UserResponse` | Full replacement of `name`, `username`, `email`. |
| Delete | `DELETE /users/{userId}` | `204` no body | Removes the account, its credentials, and all of its activities. |

Ownership is enforced by exactly one rule, the same one that covers the activity
routes: `SecurityConfig` matches `/users/{userId}/**` and requires the path id to
equal the token subject. The trailing `/**` matches zero segments as well as
many — Spring Security 7 uses `PathPattern`, not `AntPathMatcher` — so the bare
`/users/{userId}` paths are already covered and adding them required no security
change. Another account's id answers `403` before any handler runs, so these
routes never return another user's data and cannot be walked to enumerate
accounts.

**What `PUT` can and cannot change.** All three fields are required on every
call, because this is a replacement rather than a patch; values are trimmed
before they are validated and stored. `username` and `email` are each unique
across accounts, compared without regard to case, and taking one another account
holds answers `409` in the shared error envelope. Resubmitting the values the
account already has is not a conflict.

The `id` cannot be changed — it comes from the path and the body has no field for
it. The **password cannot be changed here either**: doing that safely means
proving the caller knows the current password, and there is no route for that
yet, so accepting a new password on a profile edit would let a stolen token lock
the real owner out of their own account. A `PUT` leaves `password_hash`
untouched, which `UserProfileEndpointsTest` asserts by logging in again
afterwards with the original password.

**What `DELETE` removes, and why one statement is enough.** The credentials are
columns on the `users` row itself — `V4` added `username` and `password_hash`
there rather than in a table of their own — and `activities.user_id` has carried
`ON DELETE CASCADE` since `V3`. So deleting the user row takes the credentials
and every activity (including the weather embedded in each activity row) with it.
There is no `@OneToMany` on `User` and nothing deletes activities by hand: the
foreign key does it, which is why a half-finished delete cannot leave orphaned
rows. **No migration was needed for this** — the cascade already existed.

**A token outlives the account it belonged to.** The API keeps no server-side
session, so a JWT cannot be revoked; it stays validly signed until it expires.
A request made with a deleted account's token therefore answers **`404`, not
`401`**: the token still authenticates and still passes the ownership check, and
it is the row that is gone. That is the same `404` an unknown id has always
produced, so the behaviour is consistent across every route rather than a special
case. Deleting the same account twice gives `204` and then `404`. Clients should
discard the token on a successful delete — the React app clears the session,
which sends the user to `/login`.

Error responses use the same envelope as every other route:

| Status | When |
|---|---|
| `400` | A required field is missing, the email is malformed, a value is too long, `userId` is not positive, or the body is not readable JSON. The `fields` map names each offending property. |
| `401` | No token, or an expired, malformed or wrongly signed one. |
| `403` | The token is valid but its subject is a different id than `{userId}`. |
| `404` | No user with that id — including an account that has been deleted. |
| `409` | The username or email is already held by another account. |

### Activity CRUD

`/users/{userId}/activities` is the **owner-scoped** route set: the `{userId}` in the
path is the only thing that decides whose data is read or written, and it is checked
against the token subject before the request reaches a controller. A request body
cannot name an owner, so one user can never read or change another user's activities.

These are the only activity routes. The unscoped `/activities/**` routes have been
removed — see [Security model](#security-model).

| Method | Path | Body | Success | Errors |
| --- | --- | --- | --- | --- |
| `GET` | `/users/{userId}/activities` | — | `200` + array, newest first | `400` invalid `userId`, `401`, `403`, `404` unknown user |
| `POST` | `/users/{userId}/activities` | activity | `201` + activity, `Location` header | `400` invalid body, `401`, `403`, `404` unknown user |
| `PUT` | `/users/{userId}/activities/{activityId}` | activity | `200` + updated activity | `400` invalid body, `401`, `403`, `404` unknown activity |
| `DELETE` | `/users/{userId}/activities/{activityId}` | — | `204`, empty body | `401`, `403`, `404` unknown activity |

Request body for `POST` and `PUT`:

| Field | Type | Required | Rules |
| --- | --- | --- | --- |
| `activityType` | string | yes | trimmed, 1–100 characters |
| `durationMinutes` | integer | yes | 1–1440 |
| `activityDate` | string | yes | `yyyy-MM-dd`, from `1900-01-01` up to and including today |

There is no owner field. A `userId` or `user` sent in the body is ignored.

```sh
# Create
curl -i -X POST http://localhost:5001/users/42/activities \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"activityType":"Running","durationMinutes":30,"activityDate":"2026-10-26"}'
# HTTP/1.1 201
# Location: /users/42/activities/7
# {"id":7,"activityType":"Running","durationMinutes":30,"activityDate":"2026-10-26"}

# Update
curl -X PUT http://localhost:5001/users/42/activities/7 \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"activityType":"Hiking","durationMinutes":95,"activityDate":"2026-10-27"}'
# {"id":7,"activityType":"Hiking","durationMinutes":95,"activityDate":"2026-10-27"}

# Delete
curl -i -X DELETE http://localhost:5001/users/42/activities/7 \
  -H "Authorization: Bearer $TOKEN"
# HTTP/1.1 204
```

`PUT` and `DELETE` answer `404 Activity not found` both for an id that does not exist
and for one that belongs to somebody else — the response deliberately does not reveal
which, so it cannot be used to discover another account's activity ids.

Validation failures and malformed JSON return `400` in the shared error envelope:

```json
{
  "status": 400,
  "error": "Bad Request",
  "message": "The request body is missing required fields or contains invalid values.",
  "fields": { "durationMinutes": "durationMinutes must be at least 1" }
}
```

## API documentation

Every endpoint is described by an OpenAPI 3 document generated from the
controllers and DTOs themselves, so the documentation cannot drift away from the
code: a route that is added, renamed or removed changes the document with no
separate file to maintain. `SwaggerDocumentationTest` asks Spring what is mapped
and fails the build if any endpoint is missing a summary, a description or a
documented response.

**15 operations** are documented, across six tags:

| Tag | Operations |
|---|---|
| Status | `GET /health`, `GET /info` |
| Verification | `GET /verification` |
| Authentication | `POST /auth/register`, `POST /auth/login` |
| User profile | `GET`, `PUT`, `DELETE` `/users/{userId}` |
| Activities | `GET`, `POST` `/users/{userId}/activities`; `GET /users/{userId}/activities/search`; `GET /users/{userId}/activity-types`; `PUT`, `DELETE` `/users/{userId}/activities/{activityId}` |
| Activity weather | `POST /users/{userId}/activities/{activityId}/weather` |

### Opening Swagger UI

**Locally**, start the backend and open:

- Swagger UI — <http://localhost:5001/swagger-ui.html>
- OpenAPI JSON — <http://localhost:5001/v3/api-docs>

**On Render**, the same two paths hang off the Web Service origin:

- `https://<your-api-service>.onrender.com/swagger-ui.html`
- `https://<your-api-service>.onrender.com/v3/api-docs`

Substitute the Web Service origin Render assigned (the same value
`VITE_API_BASE_URL` points at). Both paths are enabled in every profile,
including `render`.

### Authorizing with a token

The five public routes — `/health`, `/info`, `/verification` and both
`/auth/**` routes — answer straight from **Try it out**. The seven routes under
`/users/{userId}` need a token first:

1. Expand **POST /auth/login**, press **Try it out**, and send a username and
   password. Register first with **POST /auth/register** if there is no account
   yet.
2. Copy the `token` from the response, and note the `userId` beside it.
3. Press the **Authorize** button at the top right, paste the token into the
   `bearerAuth` field, and press **Authorize**, then **Close**. Paste the raw
   token only — Swagger UI adds the `Bearer ` prefix itself, and including it
   produces a `401`.
4. Use that `userId` as the `{userId}` path parameter. A token is only valid for
   its own user: asking for a different id answers `403`, not an empty list.

Tokens expire one hour after they are issued, so a long session eventually needs
step 1 again. A padlock on an operation means it requires `bearerAuth`; the
public five deliberately show no padlock.

## Security model

The API is deployed publicly, so every route is either on a short public
allowlist or requires a bearer JWT, and user data is reachable only through the
owner's own path.

**Public, no token.** `POST /auth/register`, `POST /auth/login`, `GET /health`,
`GET /info`, `GET /verification`, the springdoc paths (development and CI only —
see below), and Boot's internal `/error` forward. Everything else is deny by
default: a new controller is protected unless somebody explicitly adds it to
`PUBLIC_PATHS` in `SecurityConfig`.

**Owner-scoped.** `/users/{userId}/**` is authorized by comparing `{userId}`
against the token's subject claim, which is the user id. That happens in
`AuthorizationFilter`, before the dispatcher, so it applies to every present and
future route under that prefix:

| Situation | Status | Where it comes from |
| --- | --- | --- |
| No token, or a malformed, expired or forged one | `401` | filter chain, JSON body |
| Valid token, but `{userId}` is somebody else | `403` | filter chain, JSON body |
| Own path, but the activity id belongs to another user | `404` | repository lookup by id **and** owner |
| Own path, activity id does not exist | `404` | identical body to the line above |

The last two are deliberately indistinguishable: a different answer would let a
caller discover which activity ids exist on other accounts. Request bodies never
name an owner, so a `userId` or `user` field in a body is ignored rather than
honoured, and an edit can never reassign a row to a different account.

**Credentials.** Passwords are hashed with BCrypt at registration and are never
returned by any route. `User.passwordHash` carries `@JsonIgnore`, no endpoint
serializes the entity where a hash could escape, and `NoSecretDisclosureTest`
drives every surviving route asserting no response body contains a password
field, a hash, or the submitted password. A user row with no hash — one created
before the `V4` migration — cannot be logged into; a null hash is never treated
as a match. Failed logins answer identically whether the username is unknown or
the password is wrong, and both cost the same BCrypt work, so the endpoint cannot
be used to enumerate accounts.

**Errors.** `server.error.include-message`, `include-stacktrace`,
`include-exception` and `include-binding-errors` are all pinned to `never`/`false`
in `application.yaml`, and again in `application-render.yaml`. Error bodies carry
only messages written in this codebase; the `fields` map of a `400` names the
request fields that failed validation and never their values.

**API documentation.** springdoc is enabled in every profile, the public
deployment included, and exactly three paths are on the public allowlist:
`/swagger-ui.html`, `/swagger-ui/**` and `/v3/api-docs/**`. Swagger UI has to
fetch the document before anyone holds a token, so those cannot require one.

This reverses the Iteration 2 hardening decision, which switched both flags off
in the `render` profile so the deployment would not publish a map of its own
routes. The trade is deliberate, and the documentation is a description of the
API rather than a way into it: every documented route still demands a valid
token and still rejects a `{userId}` that is not the token subject.
`SwaggerDocumentationTest` asserts that directly — all seven protected routes
are re-checked for their `401`, the removed `/users`, `/activities` and
`/account/**` families are re-checked for theirs, and the published document is
swept for the JWT signing secret, the datasource credentials, BCrypt hashes and
JDBC connection strings. The document is generated from annotations, so no
configuration value is reachable by it in the first place.

**CORS.** One source of truth: `security.cors.allowed-origins`, which the
`render` profile fills from the `FRONTEND_ORIGIN` environment variable. No route
declares its own `@CrossOrigin`. Credentials are not allowed — the browser client
sends a bearer token in a header, so no cookie crosses the origin boundary.

**Actuator** is not web-exposed: `management.endpoints.enabled-by-default` is
`false` and the exposure list does not name `health`. The deployment liveness
probe uses the application's own `GET /health`.

### Removed routes

These existed in earlier iterations and have been deleted. All of them now answer
`401` to an anonymous caller and `404` to an authenticated one.

| Route | Why it was removed |
| --- | --- |
| `POST /account` | Stored the password in plaintext and returned it in the response. |
| `GET /account/{id}`, `GET /account/username/{username}` | Public — any anonymous caller could read any account's plaintext password by id or username. |
| `GET /activities` | Served every activity of every user, including each owner's name and email, to any valid token. |
| `GET`, `PUT`, `DELETE /activities/{id}` | No ownership check at all: any valid token could read, edit or delete any user's row. |
| `POST /activities` | Took the owner from the request body, so any token could create rows owned by anyone. |
| `GET /users` | Listed every registered user's name, username and email to any valid token. |
| `POST /users` | Created arbitrary user rows from a raw entity body, with no owner concept. |

`POST /auth/register` and `POST /auth/login` replace the `/account` routes;
`/users/{userId}/activities` replaces the `/activities` routes. The `accounts`
table from `V1` is left in place — no migration was changed — but nothing reads
or writes it any more.

## Build and test

From the repository root:

```sh
./mvnw clean compile
./mvnw test
```

On Windows, replace `./mvnw` with `.\mvnw.cmd`.

The integration tests use PostgreSQL; the default Spring configuration connects to `localhost:5432/csci602`, while the `ghci` profile uses `localhost:5433/testdb` (username/password `admin`/`admin`).

Set `SPRING_PROFILES_ACTIVE=ghci` when running the full test suite against that profile's database.

A database-independent activity HTTP contract test can be run with:

```sh
./mvnw -Dtest=UserActivityEndpointsUnitTest test
```

The OpenAPI document can be checked on its own with:

```sh
./mvnw -Dtest=SwaggerDocumentationTest test
```

That one asserts the document is reachable without a token, that every mapped
endpoint appears in it with a summary and documented responses, that the
`bearerAuth` scheme is declared, and that publishing it did not make any other
route public or disclose a credential.

The user CRUD routes have their own suite:

```sh
./mvnw -Dtest=UserProfileEndpointsTest test
```

It covers the happy paths plus wrong user (`403`), missing token (`401`),
unknown id (`404`), invalid body (`400`), duplicate email and username (`409`),
and asserts no response from any of the three routes carries a password or a
hash. It is deliberately not `@Transactional`: the delete cases have to prove
the row really left the database and that the foreign key cascade took the
user's activities with it, neither of which a rolled-back transaction could
show. Cleanup removes only the exact ids it created.

JaCoCo writes its report to `target/site/jacoco/index.html`.

Frontend checks:

```sh
cd frontend
npm run lint
npm run build
```

## Project layout

```text
src/main/java/edu/citadel/       Spring Boot API, security, and persistence
src/main/resources/db/migration/ Flyway SQL migrations
src/test/                        JUnit tests and Cucumber feature tests
frontend/                        React/Vite application
render.yaml                      Render deployment blueprint
pom.xml                          Maven build and backend dependencies
```

## Deployment

`render.yaml` describes the Render services for the Spring Boot API, static frontend, and PostgreSQL database. Configure a strong `JWT_SECRET` for the API service in the deployment environment.

For database-independent HTTP contract checks, run `./mvnw -Dtest=UserActivityEndpointsUnitTest test`. To run the JUnit integration tests without Cucumber discovery, use `./mvnw -Dsurefire.excludeJUnit5Engines=cucumber test`; PostgreSQL must be available at the datasource configured for the active profile.

## Iteration 2: Historical Activity Weather

Completed activities can be associated with **hourly historical estimates** from
[Open-Meteo](https://open-meteo.com/en/docs/historical-weather-api). These are
gridded reanalysis estimates, not exact minute-by-minute on-site observations.
No provider API key is required for the non-commercial educational use described
by this project; review the provider's terms before commercial deployment.

On **Your Activities**, choose **Attach historical weather**, then enter the
activity's local time, the UTC offset in effect at that location/date (including
daylight-saving time), latitude, and longitude. The browser does not call the
weather provider or request geolocation permission. Existing date-only activities
remain supported and display "No weather attached" until details are supplied.

### API contract

`POST /users/{userId}/activities/{activityId}/weather` requires a bearer JWT for
the path's user and an activity owned by that user:

```json
{
  "latitude": 32.78,
  "longitude": -79.93,
  "occurredAt": "2026-10-01T14:35:00-04:00"
}
```

The local date must equal the saved activity date. Future timestamps and dates
before the archive begins in 1940 are rejected. The backend converts the timestamp
to UTC and selects the hourly sample containing that instant (18:00 UTC in this
example). Explicit Celsius, millimeter, and km/h units are used.

A successful `200` response contains coordinates, `localTime`, `utcOffset`,
`sampledAt` (UTC), `temperatureC`, `precipitationMm`, `windSpeedKmh`,
`weatherCode` (WMO), and `fetchedAt` (UTC). Flyway migration V5 adds a nullable
embedded snapshot to the activity row. Activity history and existing activity
responses include that snapshot as `weather`; rendering history does not make
another provider call. Repeating the same attachment reuses the stored result.
Changing the supplied time/location replaces it only after a successful lookup.
Changing the activity date through the update endpoint clears stale weather.

Errors use the shared `{status, error, message, fields}` shape:

| Status | Meaning |
|---|---|
| `400` | Missing/invalid coordinates, timestamp, IDs, or mismatched activity date |
| `401` / `403` | Missing/invalid JWT or JWT belonging to another path user |
| `404` | Activity missing or not owned by the path user |
| `422` | No historical sample available; recent dates may take several days |
| `502` | Provider failure, timeout, or malformed response |

Missing measurements are never substituted with zero. Failed lookups preserve any
previous snapshot. The HTTP client uses a 3-second connection timeout and
8-second read timeout. `weather.archive-url` may override the provider origin
(tests point it to an in-process HTTP fixture).

### Tests and coverage

JUnit tests cover provider HTTP behavior, UTC conversion/date boundaries, malformed
and missing data, validation, caching, failures, and date-change invalidation.
Cucumber scenarios exercise real PostgreSQL persistence, history serialization,
cache reuse, JWT access rules, and invalidation without live provider requests.

Run the complete suite against PostgreSQL:

```powershell
.\mvnw.cmd test "-Dspring.profiles.active=ghci"
```

The `ghci` profile expects `testdb` on localhost:5433 with test-only credentials
`admin`/`admin`. To use a dedicated local database on a different port:

```powershell
.\mvnw.cmd test "-Dspring.profiles.active=ghci" "-Dspring.datasource.url=jdbc:postgresql://localhost:55433/testdb" "-Dspring.datasource.username=admin" "-Dspring.datasource.password=admin"
```

`mvnw test` generates `target/site/jacoco/index.html` and enforces **80% overall
JaCoCo instruction coverage** (JaCoCo's bytecode-level statement coverage metric).
No application packages are excluded from this threshold. GitHub Actions runs
JUnit/Cucumber against its PostgreSQL service, uploads the HTML/XML/CSV coverage
artifact, and builds/lints the frontend. A deliberately partial test run can skip
the aggregate coverage gate with `-Djacoco.skip=true`.

### Render deployment

The Blueprint defines a Docker-based Spring Boot Web Service, a Vite Static Site,
and PostgreSQL, with both services auto-deploying from **main**. Render does not
provide a native Java runtime; `Dockerfile` builds and runs Java 25. Local app
development does not require Docker when PostgreSQL is otherwise available.

1. In Render, create a Blueprint from this GitHub repository and review the
   resources and pricing. The Blueprint declares the two web services only --
   the free PostgreSQL instance it used to declare expired, and the deployment
   now uses the project's own paid database, configured in step 3.
2. Supply `FRONTEND_ORIGIN` on the backend (the actual Static Site HTTPS origin,
   no trailing slash) and `VITE_API_BASE_URL` on the frontend (the actual Web
   Service HTTPS origin, no trailing slash). Update them if Render assigns names
   with suffixes or a custom domain is used, then redeploy both services.
3. The Blueprint generates `JWT_SECRET`, but it no longer provisions a database.
   The deployment points at the project's own paid PostgreSQL instance, so supply
   `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME` and
   `SPRING_DATASOURCE_PASSWORD` on the backend service. All three are declared
   `sync: false`, so Render prompts for them and no connection detail is ever
   committed. The URL is a full JDBC string --
   `jdbc:postgresql://HOST:PORT/DATABASE?sslmode=require` -- rather than Render's
   non-JDBC connection URI, and a managed instance normally requires that
   `sslmode`. The `render` profile declares the same three keys with no defaults,
   so a missing one fails startup instead of quietly falling back to the
   localhost defaults in `application.yaml`. If a deploy logs
   `IllegalArgumentException: 'url' must start with "jdbc"`, that is the symptom
   of an unset or misspelled `SPRING_DATASOURCE_URL` -- not a malformed value.
   The profile still binds to Render's `PORT`. Do not enable the test/ghci
   profiles in production or replace the generated JWT secret with the public
   test keys.
4. Check `/health`, register/login through the public frontend, and attach weather
   to an older completed activity. Reload history to confirm persistence. Use a
   reviewed pull request into main to trigger subsequent automatic deployments.

These files prepare deployment; they do not create Render resources or establish
a public URL by themselves. Record the actual deployed URLs in the scrum report
after configuring Render. The retrospective, Project board, code review, scrum
report, and peer evaluations remain team deliverables.

For deployment and hosting configuration, see the [Render documentation](https://render.com/docs).
