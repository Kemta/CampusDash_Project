# CampusDash - User & Authentication Service (Member 2)

Port **8081**. Covers registration, login, profile and user management (FR-01 to FR-04, FR-31, UC-01, UC-14).

## Run

Build `campusdash-common` once first (`mvnw.cmd install -pl campusdash-common` in the project folder), then:

```
mvnw.cmd spring-boot:run -pl user-service
```
Swagger UI: http://localhost:8081/swagger-ui.html

The database is an H2 file (`data/users.mv.db`), so users are still there after a restart.

## API

| Method and path | Needs | Purpose |
|---|---|---|
| `POST /api/auth/register` | nothing | create a customer account |
| `POST /api/auth/login` | nothing | get a token |
| `GET /api/users/me` | identity headers | my profile |
| `PUT /api/users/me` | identity headers | change my name and email |
| `PUT /api/users/me/password` | identity headers | change my password |
| `GET /api/admin/users?role=` | ADMIN | list users, optionally by role |
| `GET /api/admin/users/{id}` | ADMIN | one user |
| `POST /api/admin/users` | ADMIN | create a user with any role |
| `PUT /api/admin/users/{id}/role` | ADMIN | change a role |
| `PUT /api/admin/users/{id}/status` | ADMIN | deactivate or reactivate (`{"active": false}`) |
| `GET /api/admin/audit/users` | ADMIN | who created or changed which account, newest first |
| `GET /api/internal/users/{id}` | other services only | role, status and student status, for the student discount |

The API Gateway sets the identity headers `X-User-Id`, `X-Role` and `X-Restaurant-Id` after checking the token.

Everyone who registers becomes a CUSTOMER. Other roles are given by an admin. The admin endpoints are protected by
`@RequiresRole(Role.ADMIN)` on `AdminUserService`, checked by SecurityAspect from campusdash-common.

A CUSTOMER needs `customerType` (STUDENT or STAFF); RESTAURANT_STAFF needs `restaurantId`. An admin cannot change
their own role or status, so there is always an admin left. A token the user
already has keeps its old role until it expires (2 hours); a deactivated user cannot log in again.

## First admin

At startup, when there is no active admin, the service creates one:

| Campus ID | Password |
|---|---|
| `ADMIN01` | `admin-change-me` |

These are development defaults. Change the password after logging in, or set `CAMPUSDASH_ADMIN_CAMPUS_ID` and
`CAMPUSDASH_ADMIN_PASSWORD` before starting.

| Error code | Status | Meaning |
|---|---|---|
| `VALIDATION_FAILED`, `PASSWORD_TOO_LONG`, `ROLE_DETAILS_MISSING` | 400 | invalid input |
| `WRONG_PASSWORD` | 400 | current password is wrong when changing it |
| `INVALID_CREDENTIALS` | 401 | wrong campus ID or password |
| `MISSING_IDENTITY` | 401 | not logged in |
| `ACCOUNT_DISABLED` | 403 | deactivated account |
| `ROLE_NOT_ALLOWED` | 403 | not an admin |
| `USER_NOT_FOUND` | 404 | the user no longer exists |
| `CAMPUS_ID_TAKEN`, `EMAIL_TAKEN` | 409 | the account already exists |
| `OWN_ACCOUNT` | 409 | an admin tried to change their own role or status |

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
