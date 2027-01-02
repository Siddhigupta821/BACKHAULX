# 7. API Design & OpenAPI Plan

## 7.1 RESTful Conventions

- **Base path:** `/api/v1` (URI versioning allows non-breaking V2 later).
- **Resource naming:** Plural nouns, kebab-case (`load-requests`, `payment-records`), no verbs in CRUD paths — use sub-resource action endpoints for state transitions (`/accept`, `/reject`, `/cancel`, `/pickup`, `/verify-delivery`).
- **Payloads:** JSON (`Content-Type: application/json`), camelCase fields, ISO-8601 UTC timestamps (`2026-12-27T08:30:00Z`).
- **Never expose JPA Entities** directly — every request and response uses typed DTOs (Java `record`s).
- **Pagination:** All list endpoints return a consistent paginated wrapper (`content`, `page`, `size`, `totalElements`, `totalPages`) with default `size=20` and max `size=100` (prevents unbounded SELECT * dumps!).

### Standard HTTP Status Codes
| Code | When Used |
|---|---|
| `200 OK` | Successful read, update, or action transition. |
| `201 Created` | Resource created (`POST`), returning created DTO (+ `Location` header where useful). |
| `204 No Content` | Successful delete with no response body. |
| `400 Bad Request` | Bean Validation failure (`@Valid`), malformed JSON, invalid query param. |
| `401 Unauthorized` | Missing, expired, or invalid JWT token. |
| `403 Forbidden` | Valid JWT, wrong role or attempting to access another user's private resource. |
| `404 Not Found` | Resource ID does not exist. |
| `409 Conflict` | Business-state or concurrency conflict (insufficient capacity, invalid state transition, duplicate email/reg-no, load already reserved). |
| `422 Unprocessable Entity` | Semantically invalid domain input (e.g., `deliveryDeadline <= pickupDeadline`, incompatible cargo). |
| `429 Too Many Requests` | Too many OTP attempts or login rate limit exceeded. |
| `500 Internal Server Error` | Unexpected failure — generic message only (never leak stack traces or SQL!). |

### Standard Error Response Format (`ApiErrorResponse`)
```json
{
  "timestamp": "2026-12-27T10:15:30Z",
  "status": 409,
  "error": "Conflict",
  "code": "INSUFFICIENT_CAPACITY",
  "message": "Trip #42 has only 120.00 kg available; requested booking requires 200.00 kg.",
  "path": "/api/v1/bookings",
  "fieldErrors": []
}
```
*(For `400` validation errors, `fieldErrors` lists `{ "field": "weightKg", "message": "must be greater than 0" }`.)*

---

## 7.2 Endpoint Catalog

### Auth & Users (`/api/v1/auth`, `/api/v1/users`)
| Method | Endpoint | Auth / Role | Purpose |
|---|---|---|---|
| `POST` | `/auth/register` | Public | Register as `SHIPPER` or `TRUCK_OWNER`. |
| `POST` | `/auth/login` | Public | Authenticate & receive JWT access token + basic user summary. |
| `GET` | `/users/me` | Authenticated | View current user profile. |
| `PUT` | `/users/me` | Authenticated | Update own profile fields (cannot change `role` or `status`). |
| `GET` | `/admin/users` | `ADMIN` | List/filter users (paginated). |
| `PATCH` | `/admin/users/{id}/status` | `ADMIN` | Suspend or reactivate a user. |

### Trucks (`/api/v1/trucks`, `/api/v1/admin/trucks`) — *Implemented (Phase 5)*
| Method | Endpoint | Auth / Role | Purpose |
|---|---|---|---|
| `POST` | `/trucks` | `TRUCK_OWNER` | Register a truck (`ownerId` derived from JWT; starts `PENDING`/`AVAILABLE`; unique reg no; validates `CargoCategory` names). |
| `GET` | `/trucks/my` | `TRUCK_OWNER` | Paginated list of authenticated owner's trucks. |
| `GET` | `/trucks/{id}` | Owner / `ADMIN` | View truck details. |
| `PUT` | `/trucks/{id}` | Owner | Update category, capacities, allowed cargo (blocked with `409` if active trips/bookings exist; never modifies owner or verification status). |
| `PATCH` | `/trucks/{id}/availability` | Owner | Set `AVAILABLE` / `IN_MAINTENANCE` / `INACTIVE` (blocked with `409` when leaving `AVAILABLE` with active trips/bookings). |
| `GET` | `/admin/trucks/pending` | `ADMIN` | Paginated list of `PENDING` verification trucks. |
| `PATCH` | `/admin/trucks/{id}/verify` | `ADMIN` | Mark truck `VERIFIED` (`409` if already verified). |
| `PATCH` | `/admin/trucks/{id}/reject` | `ADMIN` | Mark truck `REJECTED` (`409` if already rejected or active trips/bookings exist). |

### Trips (`/api/v1/trips`) — *Implemented (Phase 5)*
| Method | Endpoint | Auth / Role | Purpose |
|---|---|---|---|
| `POST` | `/trips` | `TRUCK_OWNER` | Publish trip for own `AVAILABLE` (and `VERIFIED`, configurable) truck; validates schedule & capacity `<= truck`; computes `baseDistanceKm` server-side via `RoutingPort` (`HAVERSINE_FALLBACK` until Phase 12 OSRM). |
| `GET` | `/trips/my` | `TRUCK_OWNER` | Paginated list of owner's trips (optional `status` filter). |
| `GET` | `/trips/available` | Authenticated | DB-side paginated search (`origin`, `destination`, `departureDate`, `vehicleCategory`, `minAvailableWeight`, `minAvailableVolume`, `status`). |
| `GET` | `/trips/{id}` | Authenticated | View safe trip details (no owner email/phone/PII). |
| `PUT` | `/trips/{id}` | Owner | Update schedule/deviation/capacity/notes (checks optional `version` + `@Version` optimistic lock → `409 CONCURRENT_MODIFICATION`; never edits `reserved_*` or generated columns). |
| `PATCH` | `/trips/{id}/cancel` | Owner / `ADMIN` | Cancel trip (`409` if `IN_PROGRESS`, `COMPLETED`, `CANCELLED`, or active bookings exist); preserves row history. |
| `PATCH` | `/trips/{id}/start` | Owner | *(Planned Phase 10)* Transition trip to `IN_PROGRESS`. |
| `PATCH` | `/trips/{id}/complete` | Owner | *(Planned Phase 10)* Complete trip once all bookings are terminal. |

### Load Requests (`/api/v1/load-requests`)
| Method | Endpoint | Auth / Role | Purpose |
|---|---|---|---|
| `POST` | `/load-requests` | `SHIPPER` | Create a new load request. |
| `GET` | `/load-requests/my` | `SHIPPER` | List shipper's own loads. |
| `GET` | `/load-requests` | `TRUCK_OWNER` / `ADMIN` | Discover `OPEN` loads (area/weight/perishable filters; street addresses masked!). |
| `GET` | `/load-requests/{id}` | Owner / Matched participant / `ADMIN` | View load details (full street address only once booked/confirmed). |
| `PUT` | `/load-requests/{id}` | Owner | Update load (only when `OPEN`). |
| `POST` | `/load-requests/{id}/cancel` | Owner / `ADMIN` | Cancel load (only when `OPEN`). |

### Matching (`/api/v1/matching`)
| Method | Endpoint | Auth / Role | Purpose |
|---|---|---|---|
| `POST` | `/matching/load-requests/{loadId}/run` | `SHIPPER` (owner) / `ADMIN` | Evaluate & rank compatible trips for a load (returns top K + factor scores + reasons). |
| `POST` | `/matching/trips/{tripId}/run` | `TRUCK_OWNER` (owner) / `ADMIN` | Evaluate & rank compatible open loads for a trip. |
| `GET` | `/matching/load-requests/{loadId}` | `SHIPPER` (owner) / `ADMIN` | Fetch latest stored match results for a load. |
| `GET` | `/matching/trips/{tripId}` | `TRUCK_OWNER` (owner) / `ADMIN` | Fetch latest stored match results for a trip. |

### Pricing (`/api/v1/pricing`)
| Method | Endpoint | Auth / Role | Purpose |
|---|---|---|---|
| `POST` | `/pricing/estimate` | Authenticated | Get itemized, explainable quote for `{ tripId, loadRequestId }` + price range + historical comparison. |

### Bookings & Payments (`/api/v1/bookings`)
| Method | Endpoint | Auth / Role | Purpose |
|---|---|---|---|
| `POST` | `/bookings` | `SHIPPER` | Request booking `{ tripId, loadRequestIds: [101, 102] }` (locks trip, reserves capacity, snapshots price). |
| `GET` | `/bookings/my` | `SHIPPER` | List shipper's bookings. |
| `GET` | `/bookings/trip/{tripId}` | Trip Owner / `ADMIN` | List all bookings on a trip. |
| `GET` | `/bookings/{id}` | Shipper / Trip Owner / `ADMIN` | View booking, items, pricing breakdown, timeline summary. |
| `POST` | `/bookings/{id}/accept` | Trip Owner | Accept `PENDING_APPROVAL` → `CONFIRMED` (+ creates `PaymentRecord`). |
| `POST` | `/bookings/{id}/reject` | Trip Owner | Reject `PENDING_APPROVAL` → `REJECTED` (releases capacity). |
| `POST` | `/bookings/{id}/cancel` | Shipper / Trip Owner / `ADMIN` | Cancel booking before pickup (releases capacity; flags late cancel if < 12h). |
| `POST` | `/bookings/{id}/payments` | Shipper / Trip Owner / `ADMIN` | Record manual/simulated payment settlement (`PAID`, `REFUNDED`). |

### Delivery & OTP (`/api/v1/bookings/{id}/delivery` or `/delivery-events`)
| Method | Endpoint | Auth / Role | Purpose |
|---|---|---|---|
| `POST` | `/bookings/{id}/pickup` | Trip Owner | Mark `PICKED_UP` and generate hashed 6-digit Delivery OTP. |
| `POST` | `/bookings/{id}/in-transit` | Trip Owner | Mark `IN_TRANSIT` (optional note/coordinates). |
| `GET` | `/bookings/{id}/otp` | **Shipper ONLY** | View OTP delivery status (expiry, attempts left, resend eligibility); plaintext OTP is sent/shown on generation or regenerate per security Option A — never returned to truck owner! |
| `POST` | `/bookings/{id}/otp/regenerate` | Shipper | Regenerate OTP (cooldown 60s, max 3 resends). |
| `POST` | `/bookings/{id}/verify-delivery` | Trip Owner | Submit `{ otp, lat, lng, remarks }` → transitions to `DELIVERED` if valid. |
| `GET` | `/bookings/{id}/events` | Shipper / Trip Owner / `ADMIN` | View append-only `DeliveryEvent` audit timeline. |
| `POST` | `/bookings/{id}/dispute` | Shipper / Trip Owner | Flag `DISPUTED` with reason. |
| `POST` | `/admin/bookings/{id}/resolve` | `ADMIN` | Resolve disputed booking with mandatory remark & explicit capacity-release flag. |

### Ratings & Analytics (`/api/v1/ratings`, `/api/v1/analytics`)
| Method | Endpoint | Auth / Role | Purpose |
|---|---|---|---|
| `POST` | `/ratings` | Shipper / Trip Owner | Submit 1–5 rating for a `DELIVERED` booking. |
| `GET` | `/users/{userId}/ratings` | Authenticated | View ratings summary + recent reviews for a user. |
| `GET` | `/analytics/shipper/summary` | `SHIPPER` | Total shipments, kg shipped, total spent, estimated savings. |
| `GET` | `/analytics/owner/summary` | `TRUCK_OWNER` | Completed trips, avg weight utilization %, total kg carried, earnings. |
| `GET` | `/analytics/admin/overview` | `ADMIN` | Platform-wide KPIs, cancellation rate, top corridors. |

### Optional AI Helper (`/api/v1/ai`, Phase 12 — behind feature flag)
| Method | Endpoint | Auth / Role | Purpose |
|---|---|---|---|
| `POST` | `/ai/explain-match` | Participant | Plain-language explanation of an existing `MatchResult` (strictly read-only). |
| `POST` | `/ai/draft-load` | `SHIPPER` | Convert free text into a *draft* DTO preview — user must review & submit via `/load-requests`! |

---

## 7.3 OpenAPI / Swagger & Postman Plan

- Add **`springdoc-openapi-starter-webmvc-ui`** in Phase 3.
- Expose interactive docs at `/swagger-ui.html` (with JWT Bearer Auth button configured!).
- Annotate every controller with `@Tag`, `@Operation`, and `@ApiResponse` status codes (200/201/400/401/403/404/409).
- Maintain a **Postman Collection** committed under `docs/postman/BackhaulX.postman_collection.json` using environment variables (`{{baseUrl}}`, `{{shipperToken}}`, `{{ownerToken}}`, `{{tripId}}`, `{{loadId}}`) so end-to-end flows can be tested in seconds.
