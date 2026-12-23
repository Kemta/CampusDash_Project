# CampusDash – Payment & Promotion Service (Member 3)

Port **8084**. Covers FR-20 to FR-24. Java 17, Spring Boot 4.2.0, Spring Cloud 2026.0.0, H2 (file `data/payments.mv.db`).

## Run
Build campusdash-common once first (`mvnw install -pl campusdash-common` in the project folder).

In IntelliJ run `PaymentServiceApplication`. Swagger UI: http://localhost:8084/swagger-ui.html

Sample data at startup: coupon CAMPUS10 (10%).

## Endpoints
| Method | Path | Who |
|---|---|---|
| POST | /api/payments/quote | order-service |
| POST | /api/payments | order-service (mock payment: PAID or FAILED) |
| POST | /api/payments/{orderId}/refund?reference= | order-service |
| GET | /api/payments/{orderId}/receipt | the customer who paid, ADMIN |
| POST, GET | /api/coupons | ADMIN |
| PATCH | /api/coupons/{code}/activate and /expire | ADMIN |
| GET | /api/coupons/{code}/validate | anyone |
| GET, PUT | /api/discount-rules | ADMIN: student discount percentage and delivery fee |
| GET | /api/admin/audit/payments | ADMIN: who changed which coupon or rule |

The protected endpoints read the headers X-User-Id and X-Role (set by the API Gateway).

## Rules
- Mock payment: declined above `campusdash.payment.decline-above` (default 5000.00).
  Paying an order twice never charges twice. The payment belongs to the order's unique `orderReference`; a request for that
  reference with another order, customer or amount gets `409 PAYMENT_MISMATCH`.
- Quote = subtotal, minus discount, plus delivery fee. The discount and fee are added by DiscountAspect.
- Student discount: for customers registered as STUDENT, asked from user-service. If user-service cannot answer, the quote
  gives 503, because a student would otherwise pay too much.
- The percentage (default 10) and the delivery fee (default 10.00) are in the database; the admin changes them.
- Coupon: its own percent; an invalid or expired coupon is ignored with a message.
- Student discount and coupon are added, and never exceed the subtotal.

## Aspects
- DiscountAspect (Member 3, @Around PaymentService.calculateQuote): student discount, coupon and delivery fee.
- PerformanceAspect (Member 3): logs a WARN `SLOW CALL ...` at `campusdash.performance.slow-threshold-ms` (default 1000 ms).
- ExceptionHandlingAspect / GlobalExceptionHandler (shared, Mohamed Amir): one error format for all services.

## Run together with the other services
`scripts\start-all.ps1`, see [RUNNING.md](../RUNNING.md). user-service must run for quotes.

## Tests
Run `src/test/java` in IntelliJ, or `mvnw test -pl payment-service -am` in the project folder.