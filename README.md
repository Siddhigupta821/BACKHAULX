# BackhaulX

> **Turning Empty Miles into Smart Deliveries.**

BackhaulX is an intelligent, freight-matching backend platform built as a **Modular Monolith** using **Java 21**, **Spring Boot 3**, **MySQL 8**, and **React**. It connects commercial trucks that have unused return-trip (backhaul) capacity with farmers, small businesses, and shopkeepers who need affordable partial-load transportation.

---

## Project Status

**Current Phase:** Phase 5 completed — Database layer (`V1`–`V3`), Authentication & User Management (JWT/RBAC), and Truck & Trip Management APIs implemented and verified (`39/39` tests passing). Next phase: Load Request Management.

---

## Core Problem

After delivering cargo (for example, Delhi → Lucknow), many trucks return empty or partially loaded. Meanwhile, farmers and small shopkeepers along or near that return corridor struggle to ship smaller loads (for example, 200 kg of potatoes from Lucknow → Delhi) because hiring a full truck is prohibitively expensive.

BackhaulX matches multiple small, compatible shipments onto a single truck's return journey while guaranteeing:
- No weight (or volume) overbooking, even under concurrent booking requests.
- Explainable, deterministic match scoring (no black-box AI decisions).
- Transparent, itemized pricing estimates.
- Role-based access control and OTP-verified delivery handoffs.

---

## Technology Stack

| Layer | Choice | Why |
|---|---|---|
| Language & Runtime | Java 21 (LTS) | Modern language features (records, pattern matching, switch expressions), strong typing, industry standard for backend SDE roles. |
| Framework | Spring Boot 3 (Web, Data JPA, Security, Validation) | Mature ecosystem, rapid REST API development, declarative transactions (`@Transactional`). |
| ORM & Persistence | Hibernate / Spring Data JPA + MySQL 8 | ACID transactions, row-level locking, foreign keys, check constraints, generated columns, strong relational modeling. |
| Auth | Spring Security + JWT (stateless) | Industry-standard API authentication with role-based access control (RBAC). |
| Build | Maven | Predictable lifecycle, dependency management, wide enterprise adoption. |
| Frontend | React + JavaScript + HTML5 + CSS3 | Component-based responsive dashboard UI. |
| External (Optional) | OpenStreetMap / OSRM, Gemini API | Road-distance estimation (with Haversine fallback) and optional natural-language assistance (never authoritative for decisions). |
| Testing | JUnit 5, Mockito, Spring Boot Test | Fast unit tests plus real database integration & concurrency tests. |
| Docs & Tooling | Swagger/OpenAPI (springdoc), Postman, Git/GitHub | Interactive API docs and reproducible manual testing. |

> **Architectural Discipline:** No microservices, Kafka, Redis, Kubernetes, or paid cloud infrastructure in V1. A well-structured Modular Monolith handles this domain cleanly and avoids premature operational complexity.

---

## Architecture Snapshot

```mermaid
flowchart LR
    UI["React Dashboard"] -->|REST + JWT| API["Spring Boot 3 Modular Monolith"]
    API --> DB[("MySQL 8")]
    API -.->|Optional, timeout + fallback| OSRM["OSRM / OpenStreetMap"]
    API -.->|Optional, non-authoritative| GEMINI["Gemini API"]
```

---

## Design Documentation Index

Read in this order for the smoothest learning curve:

1. [problem-statement.md](docs/problem-statement.md) — The real-world problem, users, goals, and non-goals.
2. [business-requirements.md](docs/business-requirements.md) — Functional requirements, business rules, state machines, and uncovered edge cases.
3. [system-architecture.md](docs/system-architecture.md) — Modular monolith architecture, package layout, request lifecycle, concurrency strategy, and technical risks.
4. [database-design.md](docs/database-design.md) — Normalized MySQL 8 schema, ER diagram, capacity accounting, locking, indexes, and sample SQL DDL.
   - [database-setup.md](docs/database-setup.md) — Local MySQL 8 setup, Flyway migrations, verification queries, DB tests, and troubleshooting.
5. [matching-algorithm.md](docs/matching-algorithm.md) — Deterministic filtering, scoring formula, normalization, weights, explainability, and time complexity.
6. [pricing-engine.md](docs/pricing-engine.md) — Transparent pricing formula, price ranges, surcharge logic, and historical price analytics.
7. [api-design.md](docs/api-design.md) — RESTful endpoint catalog, DTO conventions, error format, pagination, and OpenAPI plan.
8. [security-design.md](docs/security-design.md) — Authentication, JWT flow, RBAC, resource ownership (IDOR defense), OTP security, and threat model.
9. [testing-strategy.md](docs/testing-strategy.md) — Test pyramid, unit/integration/concurrency test plans, and debugging tips.
10. [development-roadmap.md](docs/development-roadmap.md) — 14-phase execution plan, learning checkpoints, interview topics, and hands-on tasks.

---

## Planned Repository Structure (After Approval)

```text
BACKHAULX/
├── README.md
├── docs/                  # Design docs (created in Phase 1)
├── backend/               # Spring Boot 3 + Maven (starting Phase 3)
└── frontend/              # React app (starting Phase 11)
```

---

## Learning Approach

Every phase pairs working code with:
1. Concept explanation *before* coding.
2. Why each technology/pattern was chosen.
3. Business logic, algorithms, and complexity analysis.
4. Database queries, locks, and transaction boundaries.
5. Edge cases, tests, and debugging guides.
6. Backend/SDE interview questions with model answers.
7. One small, self-contained task for you to implement yourself.

