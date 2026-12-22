# Running CampusDash

How to start the services that exist so far and send a full order through them. Written by Member 2.

```
client --> api-gateway 8080 --+--> user-service 8081       (Member 2)
          (checks the token)  +--> restaurant-service 8082 (Member 3, not in the repository yet)
                              +--> order-service 8083      (Member 1)
                              +--> payment-service 8084    (Member 3, not in the repository yet)
                              +--> delivery-service 8085   (Member 4)
```

Clients only call the gateway. It checks the token and tells each service who the user is, in the headers
`X-User-Id`, `X-Role` and `X-Restaurant-Id`.

## Requirements

Java 17 or newer. Maven is downloaded automatically by `mvnw.cmd`.

## Start everything

```powershell
powershell -ExecutionPolicy Bypass -File F:\Aspects\Project1\scripts\start-all.ps1
```

This installs `campusdash-common` the first time, opens one window per service, and waits until all four are
running. Close a window, or press `Ctrl+C` in it, to stop that service. All databases are in memory, so every
restart begins empty.

<details>
<summary>Starting the services by hand instead</summary>

Each command in its own window:
```powershell
cd F:\Aspects\Project1\campusdash-common; .\mvnw.cmd install          # once, and after every change
cd F:\Aspects\Project1\user-service;     .\mvnw.cmd spring-boot:run
cd F:\Aspects\Project1\delivery-service; $env:CAMPUSDASH_MOCK="false"; .\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=h2"
cd F:\Aspects\Project1\order-service;    .\mvnw.cmd spring-boot:run
cd F:\Aspects\Project1\api-gateway;      .\mvnw.cmd spring-boot:run
```
</details>

## Full demo

```powershell
powershell -ExecutionPolicy Bypass -File F:\Aspects\Project1\scripts\demo.ps1
```

Everything goes through the gateway on port 8080:

1. The admin (`ADMIN01` / `admin-change-me`) creates a restaurant staff member and a courier.
2. A student registers, and everyone logs in.
3. Security checks: no token and a fake token get 401, a student calling an admin endpoint gets 403, and an
   internal endpoint gets 404.
4. The student orders 2 chicken sandwiches with coupon `CAMPUS10`.
5. The restaurant staff set the order ACCEPTED, PREPARING, READY. order-service creates the delivery request.
6. The courier accepts it (the order becomes OUT_FOR_DELIVERY) and marks it DELIVERED.
7. The student sees the order DELIVERED and reads the notifications.

Each check prints PASS or FAIL. Run it again as often as you like: it uses new campus IDs every time.

## Swagger pages

| Service | Swagger UI |
|---|---|
| user-service | http://localhost:8081/swagger-ui.html |
| order-service | http://localhost:8083/swagger-ui.html |
| delivery-service | http://localhost:8085/swagger-ui.html |

Calling a service's Swagger page directly skips the gateway, so you type `X-User-Id` and `X-Role` yourself.

## Aspects

| Aspect | Owner | What you see in the demo |
|---|---|---|
| SecurityAspect (`@RequiresRole`) | Member 2 | 403 for the student calling an admin endpoint |
| LoggingAspect | Member 2 | `-->` and `<--` lines in the user-service window, passwords as `***` |
| Exception handling, retry, throttling | Member 4 | the JSON error format; retries if a service is slow |
| Transaction, audit | Member 1 | order changes saved together and recorded in the audit log |

## Not complete yet

- Restaurant and payment (Member 3) are not in the repository. order-service uses its built-in stand-ins
  (`campusdash.mock=true`): restaurant 1 with menu items 101 to 103, and a payment that always succeeds.
- order-service and delivery-service still have their own copies of the shared aspects, so SecurityAspect and
  LoggingAspect only run in user-service until they switch to campusdash-common.
- The services trust the identity headers. user-service and order-service only accept connections from this
  computer; delivery-service accepts them from the network.

## Problems

| Message | Fix |
|---|---|
| `Port 8080 was already in use` (or another port) | an old copy is still running: close its window |
| `Cannot reach http://localhost:8080` in the demo | start the services first and wait for "CampusDash is running" |
| `cannot be loaded because running scripts is disabled` | use `powershell -ExecutionPolicy Bypass -File ...` as shown |
| `Could not find artifact com.example:campusdash-common` | run `.\mvnw.cmd install` in `campusdash-common` |
