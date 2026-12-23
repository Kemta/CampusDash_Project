# CampusDash – Payment & Promotion Service (Member 3)

Port **8084**. Covers FR-20 to FR-24. Java 17, Spring Boot 4.2.0, Spring Cloud 2026.0.0, H2 in memory.

## Run
In IntelliJ run `PaymentServiceApplication`. Swagger UI: http://localhost:8084/swagger-ui.html

Sample data at startup: coupon CAMPUS10 (10%).

## Endpoints
| Method | Path | Who |
|---|---|---|
| POST | /api/payments/quote | order-service |
| POST | /api/payments | order-service (mock payment: PAID or FAILED) |
| POST | /api/payments/{orderId}/refund | order-service |
| GET | /api/payments/{orderId}/receipt | anyone |
| POST, GET | /api/coupons | ADMIN |
| PATCH | /api/coupons/{code}/activate and /expire | ADMIN |
| GET | /api/coupons/{code}/validate | anyone |

Coupon endpoints read the headers X-User-Id and X-Role (set by the API Gateway).

## Rules
- Mock payment: customer 99 always FAILS (`campusdash.payment.fail-customer-id`). Paying an order twice never charges twice.
- Quote = subtotal, minus discount, plus delivery fee. The discount and fee are added by DiscountAspect.
- Student discount: 10% for the customer ids in `campusdash.discount.student-customer-ids` (default 1, no user service yet).
- Coupon: its own percent; an invalid or expired coupon is ignored with a message.
- Student discount and coupon are added, and never exceed the subtotal. Delivery fee: 10.00.

## Aspects
- DiscountAspect (Member 3, @Around PaymentService.calculateQuote): student discount, coupon and delivery fee.
- PerformanceAspect (Member 3): logs a WARN `SLOW CALL ...` at `campusdash.performance.slow-threshold-ms` (default 1000 ms).
- ExceptionHandlingAspect / GlobalExceptionHandler (shared, Member 4): one error format for all services.

## Run together with order-service
Start restaurant-service (8082), payment-service (8084), then order-service (8083) with the program arguments
`--campusdash.mock=false --campusdash.mock.delivery=true` (delivery-service is optional).

## Tests
Run `src/test/java` in IntelliJ, or `mvnw test`.