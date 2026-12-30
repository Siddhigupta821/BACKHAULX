# 8. Security Design

## 8.1 Security Principles

1. **Defense in Depth:** Security is enforced at the Spring Security filter chain, controller role annotations (`@PreAuthorize`), service-layer ownership checks, DTO validation, and database constraints.
2. **Default Deny:** Every endpoint requires authentication unless explicitly allow-listed (`/api/v1/auth/**`, `/swagger-ui/**`, `/v3/api-docs/**` in dev).
3. **Least Privilege:** Roles grant only what is needed; `ADMIN` cannot be self-registered.
4. **Never Trust Client Input:** Ignore client-sent prices, roles, user IDs, statuses, or match scores. Derive `currentUserId` from the verified JWT, never from the request body!

---

## 8.2 Authentication Flow (Stateless JWT)

```mermaid
sequenceDiagram
    participant U as React Client
    participant A as AuthController
    participant AM as AuthenticationManager
    participant DB as MySQL (users)
    participant JWT as JwtService

    U->>A: POST /api/v1/auth/login { email, password }
    A->>AM: authenticate(email, password)
    AM->>DB: Load user by email (BCrypt hash)
    AM->>AM: BCryptPasswordEncoder.matches()
    AM-->>A: Authenticated principal (id, role, status)
    A->>JWT: generateAccessToken(userId, email, role)
    JWT-->>A: Signed HS256 JWT (exp: 60 min)
    A-->>U: 200 OK { accessToken, expiresAt, user }
```

### Key JWT Security Details
- **Password hashing:** `BCryptPasswordEncoder` (configurable strength via `backhaulx.security.bcrypt-strength`, default `10`, per-user random salt, deliberately slow against brute force).
- **Password strength policy (`PasswordPolicy`):** 8–72 characters (capped at 72 to stay within BCrypt's input limit), requiring at least 1 uppercase letter, 1 lowercase letter, 1 digit, and 1 special character. Phone numbers require 10–15 digits (optional leading `+`).
- **Signing algorithm:** HMAC-SHA256 (`HS256`, via maintained `jjwt 0.12.6`) using a **≥ 256-bit (32+ byte) cryptographically random secret** loaded from `JWT_SECRET` — **never hardcoded in Git!** Expiration defaults to `JWT_EXPIRATION_MS=3600000` (60 min).
- **Claims stored:** `sub` (userId), `email`, `role`, `iat`, `exp`. **Never put passwords, phone numbers, or sensitive PII inside a JWT** (JWTs are base64-encoded, *not encrypted*!).
- **Stateless session policy:** `SessionCreationPolicy.STATELESS` (no HTTP session state on server).
- **Account suspension check:** `JwtAuthenticationFilter` checks `user.status == ACTIVE` and matching `role` in MySQL so suspended users are blocked **immediately** rather than waiting for token expiry. On login, suspension is checked *after* password verification so wrong guesses never leak account existence or status.
- **Admin account protection:** Public registration rejects `ADMIN` with `403 Forbidden`; admins must be created via a controlled administrative process, and cannot suspend their own account.
- **CSRF:** Disabled cleanly *only* because this is a stateless Bearer-token REST API (not cookie-based sessions).
- **CORS:** Explicitly allow only the React dev origin (`http://localhost:5173` / configured production domain) — never `*` with credentials!

---

## 8.3 Authorization: RBAC + Resource Ownership (IDOR Defense)

> **What is IDOR?** *Insecure Direct Object Reference* — one of the most common API vulnerabilities (OWASP API1). Even if a user is logged in as `SHIPPER`, what stops them from calling `GET /api/v1/bookings/99` to spy on *another* farmer's booking? **Ownership checks in the service layer!**

### Access Matrix
| Resource / Action | `SHIPPER` | `TRUCK_OWNER` | `ADMIN` |
|---|---|---|---|
| Edit own profile | ✅ | ✅ | ✅ |
| Register / edit truck | ❌ | ✅ (own only) | View / Verify |
| Publish / start / complete / cancel trip | ❌ | ✅ (own trucks only) | View / Cancel |
| Browse open trips (city-level) | ✅ | ✅ | ✅ |
| Create / edit / cancel load request | ✅ (own only) | ❌ | View / Cancel |
| Browse open loads (masked street address) | ❌ | ✅ | ✅ |
| Request booking | ✅ | ❌ | ❌ |
| Accept / reject / pickup / verify delivery | ❌ | ✅ (own trip only) | Resolve dispute |
| View booking & delivery events | ✅ (own booking) | ✅ (own trip) | ✅ |
| View Delivery OTP | ✅ (own booking **only**) | ❌ **NEVER!** | ❌ (audit metadata only) |
| Record ratings | ✅ (participant) | ✅ (participant) | ❌ |
| Admin overview / suspend users | ❌ | ❌ | ✅ |

---

## 8.4 Delivery OTP Security Design

A weak OTP implementation is easy to abuse. Our design handles every attack vector:

1. **Generation:** `java.security.SecureRandom` (never `Math.random()` or `java.util.Random`!) generating a 6-digit zero-padded numeric string (`000000`–`999999`).
2. **Storage:** Store **only a keyed HMAC-SHA256 hash** (or BCrypt hash) in `delivery_otps.otp_hash`. Even if someone dumps the database, they cannot read active OTPs!
3. **Comparison:** Use constant-time comparison (`MessageDigest.isEqual`) to prevent timing attacks (if using HMAC).
4. **Exposure:**
   - Returned **only** to the booking's `SHIPPER` via `GET /api/v1/bookings/{id}/otp` (or in a simulated SMS log *outside* production logs).
   - **Never** logged at `INFO`/`DEBUG`, never included in `BookingResponseDto` for truck owners.
   - Wait — **important design detail for hashed OTP retrieval!** If we hash the OTP and don't keep plaintext anywhere, how can `GET /bookings/{id}/otp` return it to the shipper if they forgot?
     - **Option A (Industry standard):** Send the OTP *once* via SMS/notification channel on pickup (and allow **regenerate** if lost, returning the new OTP once). Store only the hash!
     - **Option B (Demo-friendly hybrid):** Encrypt the OTP at rest with **AES-GCM** using a separate server key so only the shipper's endpoint can decrypt it, *while* still verifying expiry/attempts/resend rules — OR stick to **Option A** and show the simulated SMS notification inside the shipper's React dashboard/notification table (still never exposing it to the owner!).
     - **Recommended V1 choice:** **Option A (hash-only + simulated `notifications` message or regenerate-on-demand)** — wait, keeping `delivery_otps.otp_hash` strictly hashed and displaying the freshly generated OTP inside the shipper's UI response / regenerated view is super clean and teaches real cryptographic hygiene without introducing a second encryption key! Let's decide clearly during Phase 10 before coding.
5. **Rate Limiting & Expiry:**
   - `expires_at = now + 24 hours`.
   - `max_attempts = 5`: each wrong guess increments `attempt_count` in DB (committed even when throwing `422`/`429`! — watch out for `@Transactional` rollback trapping `attempt_count`! We must use `REQUIRES_NEW` or update without rolling back!).
   - Once `attempt_count >= 5`, OTP is locked until shipper regenerates (max 3 regenerations, 60-second cooldown).

> **Mentor Goldmine (Interview Question!):** *"If you verify an OTP inside `@Transactional`, increment `attempt_count`, and throw `InvalidOtpException`, what happens to `attempt_count`?"* — Spring **rolls back** unchecked exceptions by default, resetting `attempt_count` back to `0` and allowing **infinite brute-force!** We'll handle that explicitly with `noRollbackFor = InvalidOtpException.class` or a separate transaction!

---

## 8.5 Input Validation & Safe Coding Checklist

- **Bean Validation (`jakarta.validation`):** `@NotBlank`, `@NotNull`, `@Email`, `@Size`, `@Positive`, `@DecimalMin`, `@DecimalMax`, `@Future` on every request DTO.
- **SQL Injection prevention:** Use Spring Data JPA parameterized queries / named parameters (`:param`) everywhere. **Never** concatenate user input into JPQL/native SQL strings.
- **Mass Assignment prevention:** Use dedicated `record` DTOs (`UpdateProfileRequest` has no `role`/`status` field).
- **Secrets management:** Store `DB_PASSWORD`, `JWT_SECRET`, `GEMINI_API_KEY` in environment variables or untracked `.env` / local profile (`application-local.yml` listed in `.gitignore`).
- **Error leakage prevention:** `GlobalExceptionHandler` logs full stack trace server-side (with correlation/request ID) and returns a safe generic message to clients.
- **Gemini prompt-injection hygiene (Phase 12):** Treat user load descriptions as untrusted text; never execute tool calls or DB updates directly from LLM output; validate any AI-drafted DTO with standard Bean Validation and require explicit user confirmation.

