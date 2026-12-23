# CampusDash - API Gateway (Member 2)

Port **8080**, HTTPS only: the single entry point. Clients call only the gateway, never a service directly.

## Run

In the project folder:

```
mvnw.cmd spring-boot:run -pl api-gateway
```
Start the services you need too, or everything with `scripts\start-all.ps1`. The gateway has
no Swagger page of its own: use curl, Postman, or the PowerShell examples below.

## Web pages (UC-01)

The gateway also serves the web pages, from `src/main/resources/static`: plain HTML, CSS and JavaScript, no build step. They
need no token; the data they show comes from the API below, with the token of the user who logged in. The token is kept in the
browser tab (`sessionStorage`) and is gone when the tab closes.

| File | Content |
|---|---|
| `js/app.js` | the page for the address and the menu for the role |
| `js/api.js`, `js/ui.js` | calls to the API; forms, tables and dialogs |
| `js/account.js` | login, registration, notifications, profile |
| `js/customer.js`, `js/staff.js`, `js/courier.js`, `js/admin.js` | the pages of each role |

## Routes

| Path | Service |
|---|---|
| `/api/auth/**`, `/api/users/**`, `/api/admin/users/**` | user-service 8081 |
| `/api/restaurants/**`, `/api/menu/**` | restaurant-service 8082 |
| `/api/cart/**`, `/api/orders/**`, `/api/admin/audit/**`, `/api/admin/orders/**` | order-service 8083 |
| `/api/payments/**`, `/api/coupons/**`, `/api/discount-rules/**` | payment-service 8084 |
| `/api/deliveries/**`, `/api/locations/**`, `/api/notifications/**` | delivery-service 8085 |

Each service has its own audit log: `/api/admin/audit/users`, `/restaurants`, `/payments` and `/locations` go to
user-, restaurant-, payment- and delivery-service. Everything else under `/api/admin/audit` is order-service's.

## HTTPS

`campusdash-dev.p12` is a self-signed certificate for localhost, for development only: its key is public. For real use
set `GATEWAY_KEYSTORE` (e.g. `file:/etc/campusdash/gateway.p12`) and `GATEWAY_KEYSTORE_PASSWORD`. The calls between the
gateway and the services stay on this computer and use plain HTTP.

## Token check (FR-05)

1. Identity headers sent by the client (`X-User-Id`, `X-Role`, `X-Restaurant-Id`) are always removed.
2. `/api/auth/**` (register, login) needs no token.
3. Every other request needs `Authorization: Bearer <token>` from `POST /api/auth/login`.
4. The gateway checks the signature, the issuer `campusdash` and the expiry, then sends the user to the service in
   `X-User-Id`, `X-Role` and, for restaurant staff, `X-Restaurant-Id`.

The token alone decides: after an admin deactivates a user or changes a role, a token the user already has stays valid
until it expires (2 hours). The user cannot log in again.

| Situation | Answer |
|---|---|
| no token | `401 MISSING_TOKEN` |
| wrong signature, wrong issuer, expired, or unknown role | `401 INVALID_TOKEN` |
| internal or unknown endpoint | `404 NOT_FOUND` |
| the service behind the gateway is down | `503 SERVICE_UNAVAILABLE` |

The role itself is checked in the services, with `@RequiresRole` from campusdash-common.

## Internal endpoints

Services call these on each other directly, so the gateway answers 404 to outside clients:

- `/api/internal/**` (the user lookup in user-service, the courier's status changes in order-service)
- `POST /api/deliveries`, `GET /api/deliveries/order/{orderId}`, `POST /api/notifications`
- `POST /api/menu/validate`
- `POST /api/payments`, `POST /api/payments/quote`, `POST /api/payments/{orderId}/refund`

## Secret

Same secret as user-service: `campusdash.jwt.secret`, or the environment variable `CAMPUSDASH_JWT_SECRET` for real
use. Service addresses can be changed with `USER_SERVICE_URL`, `ORDER_SERVICE_URL` and so on.

## Try it (PowerShell)

```powershell
'{"campusId":"ADMIN01","password":"admin-change-me"}' | Set-Content login.json
$login = curl.exe -sk https://localhost:8080/api/auth/login -H "Content-Type: application/json" -d "@login.json" | ConvertFrom-Json

curl.exe -k https://localhost:8080/api/users/me -H "Authorization: Bearer $($login.token)"   # works
curl.exe -k https://localhost:8080/api/users/me                                              # 401 MISSING_TOKEN
```
`-k` accepts the self-signed development certificate.

## Limitation

The services trust the identity headers. They only listen on 127.0.0.1, so only this computer can call them directly.
In a real deployment they must only be reachable from the gateway.
