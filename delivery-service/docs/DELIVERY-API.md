# Delivery & Notification Service API (port 8085)

All bodies are JSON. Endpoints marked with a role need the headers set by the API Gateway:
`X-User-Id` (number), `X-Role` (`CUSTOMER`, `RESTAURANT_STAFF`, `COURIER`, `ADMIN`) and, for restaurant
staff, `X-Restaurant-Id`. Endpoints marked *internal* are called by order-service and should not be routed
from outside by the gateway.

## Deliveries

| Method and path | Who | Requirement |
|---|---|---|
| `POST /api/deliveries` | internal | FR-25: create the request of a READY order |
| `GET /api/deliveries/available` | COURIER, ADMIN | FR-26: requests waiting for a courier, oldest first |
| `POST /api/deliveries/{id}/accept` | COURIER | FR-27, UC-12: take the request; order becomes OUT_FOR_DELIVERY |
| `PUT /api/deliveries/{id}/status` | assigned COURIER | FR-28, UC-13: `{"status":"DELIVERED"}`; order becomes DELIVERED |
| `GET /api/deliveries/order/{orderId}` | internal | order-service checks the assigned courier |

Create request (repeating it for the same order returns the existing delivery):
```json
{"orderId": 100, "customerId": 1, "restaurantId": 2, "locationId": 3, "scheduledTime": "2026-12-13T13:30:00"}
```
Delivery response:
```json
{"id": 7, "orderId": 100, "customerId": 1, "restaurantId": 2,
 "location": {"id": 3, "name": "Central Library", "type": "LIBRARY", "active": true},
 "courierId": 30, "status": "ASSIGNED", "scheduledTime": "2026-12-13T13:30:00",
 "createdAt": "...", "assignedAt": "...", "deliveredAt": null}
```
Status flow: `PENDING` → `ASSIGNED` → `DELIVERED`. Accepting first commits the assignment, then calls
`PUT /api/orders/{id}/status` on order-service as the courier. If order-service still fails after the retries, the
assignment is undone and the courier gets the error.

## Campus locations (FR-29)

| Method and path | Who |
|---|---|
| `GET /api/locations` | anyone: all locations by name, with `active` |
| `GET /api/locations/{id}` | anyone (order-service validates an order's location) |
| `POST /api/locations` | ADMIN, returns 201 |
| `PUT /api/locations/{id}` | ADMIN |

Body: `{"name": "Lecture Hall A", "type": "LECTURE_HALL", "active": true}`. Types: `FACULTY_BUILDING`,
`LECTURE_HALL`, `LIBRARY`, `DORMITORY`, `OTHER`. `active` may be omitted (true). Locations are deactivated
(`"active": false`) instead of deleted, because deliveries refer to them. Names are unique.

## Notifications (FR-28, FR-30, UC-17)

| Method and path | Who |
|---|---|
| `POST /api/notifications` | internal: order-service reports an order status change |
| `GET /api/notifications` | any user: own notifications, newest first; restaurant staff also see their restaurant's |

Notice: `{"orderId": 100, "customerId": 1, "restaurantId": 2, "courierId": 30, "status": "OUT_FOR_DELIVERY"}`
(`courierId` optional). The customer, the restaurant and the courier each get one notification. The same order
status is notified only once, so order-service and this service may both report it. Returns the notifications
created (an empty list if already notified).

## Errors

Every error has the same body:
```json
{"timestamp": "...", "status": 409, "error": "Conflict", "code": "DELIVERY_ALREADY_ASSIGNED",
 "message": "Delivery 7 is no longer available: another courier accepted it first.",
 "path": "/api/deliveries/7/accept"}
```
Validation errors (`VALIDATION_FAILED`) also contain `"fieldErrors": [{"field": "...", "message": "..."}]`.

| Status | Code | When |
|---|---|---|
| 400 | `VALIDATION_FAILED`, `MALFORMED_REQUEST`, `INVALID_PARAMETER` | invalid request |
| 400 | `LOCATION_INACTIVE`, `UNSUPPORTED_STATUS_UPDATE` | business rule |
| 401 | `MISSING_IDENTITY` | identity headers missing or invalid |
| 403 | `ROLE_NOT_ALLOWED`, `NOT_ASSIGNED_COURIER` | not allowed |
| 404 | `DELIVERY_NOT_FOUND`, `LOCATION_NOT_FOUND`, `NOT_FOUND` | unknown resource or endpoint |
| 409 | `DELIVERY_ALREADY_ASSIGNED`, `INVALID_DELIVERY_STATUS`, `CONFLICT` | state conflict, duplicate name |
| 4xx | `UPSTREAM_REJECTED` | order-service rejected the change (its status and message are passed on) |
| 503 | `SERVICE_UNAVAILABLE` | order-service unreachable after the retries |
| 500 | `INTERNAL_ERROR` | unexpected error (details only in the log) |
