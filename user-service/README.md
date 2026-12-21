# CampusDash - User & Authentication Service (Member 2)

Port **8081**. Covers registration, login and profile (FR-01 to FR-04, UC-01).

## Run

Build `campusdash-common` once first (`mvnw.cmd install` in that folder), then:

```
mvnw.cmd spring-boot:run
```
Swagger UI: http://localhost:8081/swagger-ui.html

The database is H2 in memory, so users are gone after a restart.

## API

| Method and path | Needs | Purpose |
|---|---|---|
| `POST /api/auth/register` | nothing | create a customer account |
| `POST /api/auth/login` | nothing | get a token |
| `GET /api/users/me` | identity headers | my profile |
| `PUT /api/users/me` | identity headers | change my name and email |

The API Gateway sets the identity headers `X-User-Id`, `X-Role` and `X-Restaurant-Id` after checking the token.

Everyone who registers becomes a CUSTOMER. Other roles are given by an admin.

| Error code | Status | Meaning |
|---|---|---|
| `VALIDATION_FAILED`, `PASSWORD_TOO_LONG` | 400 | invalid input |
| `INVALID_CREDENTIALS` | 401 | wrong campus ID or password |
| `MISSING_IDENTITY` | 401 | not logged in |
| `ACCOUNT_DISABLED` | 403 | deactivated account |
| `USER_NOT_FOUND` | 404 | the user no longer exists |
| `CAMPUS_ID_TAKEN`, `EMAIL_TAKEN` | 409 | the account already exists |

## Token

A JWT signed with HS256, valid for 2 hours.

| Claim | Content |
|---|---|
| `iss` | `campusdash` |
| `sub` | user id |
| `campusId` | campus ID |
| `role` | CUSTOMER, RESTAURANT_STAFF, COURIER or ADMIN |
| `restaurantId` | only for restaurant staff |

The secret is `campusdash.jwt.secret`. For real use, set the environment variable `CAMPUSDASH_JWT_SECRET` (32
characters or more) to the same value for this service and the API Gateway.
