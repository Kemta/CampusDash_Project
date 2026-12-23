# CampusDash

Campus food ordering and delivery: students and staff order from campus restaurants, and couriers bring the food to a campus
location. Built as Spring Boot microservices with aspect-oriented programming (CSE447/CSE434).

## Run it

You need **Windows**, **Java 17 or newer** (`java -version`), and internet for the first build. Maven is downloaded
automatically. No database server and no Docker are needed.

1. Get the project, or download and **extract** the ZIP, and open its folder in IntelliJ or a terminal:

   ```powershell
   git clone https://github.com/Kemta/CampusDash_Project.git
   cd CampusDash_Project
   ```

2. Build and start everything (in IntelliJ: `Alt+F12` opens the terminal). The first build takes a few minutes.

   ```powershell
   powershell -ExecutionPolicy Bypass -File scripts\start-all.ps1 -GatewayPort 8443
   ```

   Six windows open, one per service. Keep them open and wait for `CampusDash is running`.

3. Open **https://localhost:8443**. The browser warns about the development certificate: choose **Advanced**, then continue.

4. To stop, close the six windows. The data is kept. Next time, add `-SkipBuild` to start faster if the code has not changed.

## Try it

Each browser tab has its own login, so use one tab per user.

1. **Admin**: log in with `ADMIN01` / `admin-change-me`. Under **Users**, add a user with the role Restaurant staff (Campus
   Cafeteria) and one with the role Courier.
2. **Customer**: choose **Create an account** and "a student". Add a Chicken Sandwich to the cart, apply the coupon `CAMPUS10`,
   choose a place and pay. The total is 58.00: 60.00, minus 12.00 discount, plus 10.00 delivery.
3. **Restaurant staff**: Accept, Start preparing, Mark as ready.
4. **Courier**: Accept delivery, Mark as delivered. The customer's page follows within about 10 seconds.
5. **Admin**: see the order under **Reports** and every status change under **Audit log**.

Or let a script do all of this and check each step. It ends with `ALL CHECKS PASSED`:

```powershell
powershell -ExecutionPolicy Bypass -File scripts\demo.ps1 -Gateway https://localhost:8443
```

## Tests

```powershell
.\mvnw.cmd test
```

## If it does not start

| Problem | Solution |
|---|---|
| `Port ... is already in use` | close the old service windows; for the gateway, choose another `-GatewayPort` |
| `java` or `JAVA_HOME` is not found | install Java 17 or newer and open a new terminal |
| the build stops while downloading | check the internet connection and run the same command again |
| nothing can be added to the cart | the restaurant is closed: log in as its staff and choose **Open restaurant** |

More in [RUNNING.md](RUNNING.md): starting services one by one, Swagger pages, settings for real use.

## Architecture

```
browser --HTTPS--> api-gateway --+--> user-service
                   (web pages,   +--> restaurant-service
                    token check) +--> order-service ----> restaurant-, payment- and delivery-service
                                 +--> payment-service --> user-service
                                 +--> delivery-service -> order-service
```

| Folder | Port | Owner | Purpose |
|---|---|---|---|
| [api-gateway](api-gateway/README.md) | 8080, or `-GatewayPort` | Member 2 | single entry point, token check, web pages |
| [user-service](user-service/README.md) | 8081 | Member 2 | accounts, login, roles |
| [restaurant-service](restaurant-service/README.md) | 8082 | Member 3 | restaurants and menus |
| [order-service](order-service) | 8083 | Member 1 | cart, orders, order audit, reports |
| [payment-service](payment-service/README.md) | 8084 | Member 3 | prices, discounts, coupons, mock payment |
| [delivery-service](delivery-service/README.md) | 8085 | Mohamed Amir | deliveries, locations, notifications |
| [campusdash-common](campusdash-common/README.md) | - | Member 2 | the shared aspects of all members |

Each service has its own database, an H2 file in its `data` folder. delivery-service can also use SQL Server.

## Aspects

| Aspect | What it does | Owner |
|---|---|---|
| Security, Logging | role check with `@RequiresRole`; calls of the services in the log | Member 2 |
| Transaction, Audit | `@Atomic` changes; who changed what, and when | Member 1 |
| Discount, Performance | student discount and coupon; warning for slow calls | Member 3 |
| Retry, Throttling, Exception handling | failed calls to other services are repeated; rush-hour order limit; one error format | Mohamed Amir |

DiscountAspect is in payment-service, all others are in campusdash-common.

## Other files

| File or folder | Content |
|---|---|
| [docs](docs) | requirements, proposal, work division, original integration contracts, [delivery API](docs/DELIVERY-API.md) |
| [database](database) | optional SQL Server setup for delivery-service |
| [scripts](scripts) | `start-all.ps1` and `demo.ps1` |
| [PHASE2-REPORT.md](PHASE2-REPORT.md) | what was tested, and what is still open |

Known gaps: the speed target of NFR-01 (95% of requests under 2 seconds with 100 users) was not reached on one laptop, and there
is no load balancer for running several copies of a service.

The JWT secret, the admin password and the HTTPS certificate in this repository are public and for development only. See
[RUNNING.md](RUNNING.md#settings-for-real-use) before real use.
