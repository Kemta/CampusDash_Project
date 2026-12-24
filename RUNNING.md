# Running CampusDash

How to start all services and send a full order through them. Written by Member 2.

```
client --HTTPS--> api-gateway 8080 --+--> user-service 8081       (Member 2)
                  (checks the token) +--> restaurant-service 8082 (Member 3)
                                     +--> order-service 8083      (Member 1)
                                     +--> payment-service 8084    (Member 3)
                                     +--> delivery-service 8085   (Mohamed Amir)
```

Clients only call the gateway. It checks the token and tells each service who the user is, in the headers
`X-User-Id`, `X-Role` and `X-Restaurant-Id`. The services call each other directly: order-service calls restaurant-,
payment- and delivery-service, payment-service calls user-service (is this customer a student?), and
delivery-service calls order-service.

## Requirements

Java 17 or newer. Maven is downloaded automatically by `mvnw.cmd`. No database server is needed.

## Start everything

From the project folder:

```powershell
powershell -ExecutionPolicy Bypass -File scripts\start-all.ps1
```

This builds everything, opens one window per service and waits until all six are running. Close a window, or press
`Ctrl+C` in it, to stop that service.

Each service keeps its data in an H2 file in its own `data` folder (for example `order-service\data`), so a service can be
restarted alone and nothing is lost. To begin empty again, stop **all** services and delete the `data` folders of all of
them. Do not include those folders when you submit the project.

| Option | Meaning |
|---|---|
| `-SkipBuild` | start the jars of the last build |
| `-GatewayPort 8443` | use another port when 8080 is taken by another program |

<details>
<summary>Starting the services by hand instead</summary>

In the project folder, first run `.\mvnw.cmd install -pl campusdash-common` (again after every change there). Then start each
service in its own window, for example `.\mvnw.cmd spring-boot:run -pl user-service`. The order does not matter.

In IntelliJ, open the project folder and load the Maven project. All modules appear; run the `...Application` class of each.
</details>

## Web pages

Open `https://localhost:8080` (or your `-GatewayPort`). The browser warns about the self-signed development certificate:
choose Advanced and continue. Everyone logs in on the same page and arrives at the page for their role:

| Role | Pages | Account |
|---|---|---|
| Customer | restaurants, menu, cart, orders | "Create an account" on the login page |
| Restaurant staff | orders, menu, open or close the restaurant | created by the admin under Users |
| Courier | deliveries | created by the admin under Users |
| Admin | reports, users, restaurants, locations, coupons, audit log | `ADMIN01` / `admin-change-me` |

Everyone also has notifications and a profile. To show several roles at once, use one browser tab per user: each tab has its
own login. Orders and deliveries are updated every 10 seconds.

## Full demo

```powershell
powershell -ExecutionPolicy Bypass -File scripts\demo.ps1
```

Everything goes through the gateway (`-Gateway https://localhost:8443` for another port):

1. The admin (`ADMIN01` / `admin-change-me`) creates a restaurant staff member and a courier.
2. A student registers, and everyone logs in.
3. Security checks: no token and a fake token get 401, a student calling an admin endpoint gets 403, and an
   internal endpoint gets 404.
4. The student searches the menu, sees the total with coupon `CAMPUS10`, orders, and gets the receipt.
5. The restaurant staff set the order ACCEPTED, PREPARING, READY. order-service creates the delivery request,
   and the couriers are notified.
6. The courier accepts it (the order becomes OUT_FOR_DELIVERY) and marks it DELIVERED.
7. The student sees the order DELIVERED and reads the notifications.
8. The admin sees the reports, the discount rules and the audit logs.

Each check prints PASS or FAIL. Run it again as often as you like: it uses new campus IDs every time.

## Tests

`.\mvnw.cmd test` in the project folder runs the tests of all modules. For one module:
`.\mvnw.cmd test -pl order-service -am`.

## Swagger pages

| Service | Swagger UI |
|---|---|
| user-service | http://localhost:8081/swagger-ui.html |
| restaurant-service | http://localhost:8082/swagger-ui.html |
| order-service | http://localhost:8083/swagger-ui.html |
| payment-service | http://localhost:8084/swagger-ui.html |
| delivery-service | http://localhost:8085/swagger-ui.html |

Calling a service's Swagger page directly skips the gateway, so you type `X-User-Id` and `X-Role` yourself.

## Aspects

| Aspect | Owner | What you see in the demo |
|---|---|---|
| SecurityAspect (`@RequiresRole`) | Member 2 | 403 for the student calling an admin endpoint |
| LoggingAspect | Member 2 | `-->` and `<--` lines in the user-service window, passwords as `***` |
| Exception handling, retry, throttling | Mohamed Amir | the JSON error format; retries if a service is down; `429` at rush hour |
| Transaction, audit | Member 1 | changes saved together and recorded in the audit logs |
| Discount, performance | Member 3 | the student discount and coupon in the total; `SLOW CALL` warnings |

## Settings for real use

Everything below has a development default that is public in this repository. Set these before real use:

| Variable | For |
|---|---|
| `CAMPUSDASH_JWT_SECRET` | user-service and api-gateway: the same secret, 32 characters or more |
| `CAMPUSDASH_ADMIN_CAMPUS_ID`, `CAMPUSDASH_ADMIN_PASSWORD` | user-service: the first admin |
| `GATEWAY_KEYSTORE`, `GATEWAY_KEYSTORE_PASSWORD` | api-gateway: a real HTTPS certificate |

The services trust the identity headers, so they only accept connections from this computer. In containers, set
`SERVER_ADDRESS=0.0.0.0` and keep their ports off the public network.

`CAMPUSDASH_MOCK=true` lets order-service or delivery-service run alone, with built-in answers instead of the other
services. It is off by default.

## Messages that could not be sent

order-service saves every refund, delivery request and notification together with the order's new status, and sends it right
after. If the other service does not answer, it tries again: at most 10 attempts, the waits growing from 5 seconds to 5
minutes (about 20 minutes in total; `campusdash.messages.*` in its `application.properties`). After the last attempt, or when
the other service rejects the message, it stops. Such a message is

- logged as an ERROR that starts with `PERMANENTLY FAILED`, and
- kept in the table `outgoing_messages` with `failed = true` and the last error.

Sending the same cancellation or status change again gives the failed messages of that order a new chance.

## Problems

| Message | Fix |
|---|---|
| `Port 8080 ... is already in use` | close the window of the old copy, or use `-GatewayPort 8443` if it is another program |
| the browser or `curl` warns about the certificate | the development certificate is self-signed: accept it, or use `curl -k` |
| `Cannot reach https://localhost:8080` in the demo | start the services first and wait for "CampusDash is running" |
| `cannot be loaded because running scripts is disabled` | use `powershell -ExecutionPolicy Bypass -File ...` as shown |
| `Could not find artifact com.example:campusdash-common` | run `.\mvnw.cmd install -pl campusdash-common` in the project folder |
