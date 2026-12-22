# CampusDash - API Gateway (Member 2)

Port **8080**: the single entry point. Clients call only the gateway, never a service directly.

## Run

```
mvnw.cmd spring-boot:run
```
Start the services you need too (user-service 8081, order-service 8083, delivery-service 8085). The gateway has
no Swagger page of its own: use curl, Postman, or the PowerShell examples below.

## Routes

| Path | Service |
|---|---|
| `/api/auth/**`, `/api/users/**`, `/api/admin/users/**` | user-service 8081 |
| `/api/restaurants/**`, `/api/menu/**` | restaurant-service 8082 |
| `/api/cart/**`, `/api/orders/**`, `/api/admin/audit/**`, `/api/admin/orders/**` | order-service 8083 |
| `/api/payments/**`, `/api/coupons/**` | payment-service 8084 |
| `/api/deliveries/**`, `/api/locations/**`, `/api/notifications/**` | delivery-service 8085 |

Member 3: if your paths differ, change the routes in `ApiGatewayApplication`.

## Token check (FR-05)

1. Identity headers sent by the client (`X-User-Id`, `X-Role`, `X-Restaurant-Id`) are always removed.
2. `/api/auth/**` (register, login) needs no token.
3. Every other request needs `Authorization: Bearer <token>` from `POST /api/auth/login`.
4. The gateway checks the signature, the issuer `campusdash` and the expiry, then sends the user to the service in
   `X-User-Id`, `X-Role` and, for restaurant staff, `X-Restaurant-Id`.

| Situation | Answer |
|---|---|
| no token | `401 MISSING_TOKEN` |
| wrong signature, wrong issuer, expired, or unknown role | `401 INVALID_TOKEN` |
| internal endpoint | `404 NOT_FOUND` |

The role itself is checked in the services, with `@RequiresRole` from campusdash-common.

## Internal endpoints

Services call these on each other directly, so the gateway answers 404 to outside clients:

- `/api/internal/**` (e.g. the student check in user-service)
- `POST /api/deliveries`, `GET /api/deliveries/order/{orderId}`, `POST /api/notifications`
- `POST /api/menu/validate`
- `POST /api/payments`, `POST /api/payments/quote`, `POST /api/payments/{orderId}/refund`

## Secret

Same secret as user-service: `campusdash.jwt.secret`, or the environment variable `CAMPUSDASH_JWT_SECRET` for real
use. Service addresses can be changed with `USER_SERVICE_URL`, `ORDER_SERVICE_URL` and so on.

## Try it (PowerShell)

```powershell
$login = Invoke-RestMethod http://localhost:8080/api/auth/login -Method Post -ContentType "application/json" `
  -Body '{"campusId":"ADMIN01","password":"admin-change-me"}'
$auth = @{ Authorization = "Bearer " + $login.token }

Invoke-RestMethod http://localhost:8080/api/users/me -Headers $auth      # works
Invoke-RestMethod http://localhost:8080/api/users/me                     # 401 MISSING_TOKEN
```

## Limitation

The services trust the identity headers. user-service only listens on 127.0.0.1, so only this computer can call
it directly. order-service and delivery-service listen on all network addresses; in a real deployment they
should also only be reachable from the gateway.
