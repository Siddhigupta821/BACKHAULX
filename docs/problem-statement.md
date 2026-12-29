# 1. Problem Statement

## 1.1 Background

In India's road-freight ecosystem, small and medium trucking operators carry a large share of agricultural produce and retail goods. A major operational inefficiency is the **empty backhaul** ("empty miles"):

- A truck hauls commercial goods from **City A (Delhi)** to **City B (Lucknow)**.
- After unloading, the truck returns from **Lucknow to Delhi** completely empty — or only 20% full — still burning fuel, incurring toll charges, driver wages, and vehicle wear.
- At the same time, a **farmer in Lucknow** wants to transport **200 kg of potatoes** to Delhi, and a **shopkeeper near Kanpur** (along the way) wants to send **150 kg of packaged spices** to Delhi.
- Neither shipper can afford to charter a full 10-ton truck, and coordinating informally over phone calls with brokers is slow, opaque, and unreliable.

## 1.2 Core Problem

There is a **two-sided coordination and trust gap**:
1. **Truck owners** have perishable capacity — once a return trip departs, an empty kilogram can never be sold again.
2. **Small shippers (farmers, MSMEs, shopkeepers)** have fragmented, price-sensitive, and sometimes perishable loads that require shared-truck capacity.
3. **Manual matching** fails to safely validate route compatibility, weight/volume limits, time windows, cargo compatibility (e.g., fresh produce vs hazardous chemicals), fair pricing, and concurrent double-booking.

## 1.3 Solution: BackhaulX

BackhaulX is a **shared backhaul freight-matching platform** that:
- Lets truck owners publish planned return trips with available capacity, route, and schedule.
- Lets shippers post load requests with pickup/drop locations, weight, dimensions, category, perishability, and deadlines.
- Runs a **deterministic, explainable Matching Engine** to rank compatible `(Trip, LoadRequest)` pairs and tell users *why* a match scored the way it did — or *why* it was rejected.
- Runs a **transactional Capacity Allocation Engine** that allows multiple small shipments to share one truck safely without ever exceeding capacity, even when multiple users click "Book" at the exact same millisecond.
- Runs an **explainable Pricing Engine** that estimates fair shared-freight charges based on distance, weight, route detour, urgency, and handling.
- Tracks bookings through pickup, **OTP-verified delivery**, cancellations (with automatic capacity release), ratings, and utilization analytics.

## 1.4 Target Users & Personas

| Persona | Role in System | Primary Goal | Key Pain Point |
|---|---|---|---|
| **Farmer / Shipper** | `SHIPPER` | Ship 50–2,000 kg affordably and before produce spoils. | Cannot afford full-truck rates; lacks price transparency and delivery trust. |
| **Truck Owner / Fleet Operator** | `TRUCK_OWNER` | Monetize empty return capacity safely without large detours. | Empty return miles hurt margins; manual booking wastes time and causes disputes. |
| **Platform Administrator** | `ADMIN` | Maintain platform trust, resolve disputes, monitor utilization and cargo safety. | Needs audit logs, user/truck verification, and visibility into cancellations/abuse. |

> **Design Note:** Notice we keep `SHIPPER` (covers farmers, small businesses, and shopkeepers) as one role with optional shipper type/business profile fields rather than splitting into three identical auth roles. That simplifies RBAC while keeping business data expressive.

## 1.5 Project Objectives

### Business / Product Objectives
1. Increase truck return-trip weight utilization (aiming for multi-load consolidation).
2. Reduce shipper transport cost compared to hiring a dedicated vehicle (tracked via estimated savings).
3. Eliminate capacity overbooking and incompatible cargo mixing through enforced backend invariants.
4. Provide complete transparency on match scoring, pricing breakdowns, and delivery status.

### Personal Engineering & Learning Objectives (B.Tech IT / SDE Prep)
1. Master **relational database design** (normalization, constraints, indexes, generated columns, transactions, locking).
2. Build **clean layered architecture** in Java 21 + Spring Boot 3 following SOLID principles.
3. Implement **real concurrency control** (preventing lost updates / race conditions during booking).
4. Design **deterministic algorithms** with clear time/space complexity analysis.
5. Apply **Spring Security + JWT + RBAC + OWASP-aligned API practices** (ownership checks, hashed OTPs, validation).
6. Write meaningful **unit, integration, and concurrency tests**.
7. Articulate trade-offs confidently in Java Backend / SDE interviews.

## 1.6 Scope & Non-Goals (V1)

### In Scope (V1)
- User registration/login (JWT) for `SHIPPER`, `TRUCK_OWNER`, `ADMIN`.
- Truck registration and return-trip publishing.
- Load request creation, editing, cancellation.
- Deterministic matching engine with explainable factor breakdown.
- Multi-shipment transactional capacity allocation and cancellation release.
- Explainable pricing estimate and historical average comparison.
- Booking lifecycle with truck owner approval, pickup, OTP delivery verification, and ratings.
- Basic analytics (utilization, completed trips, estimated savings).
- React responsive dashboard.
- Optional OSRM route-distance lookup (with offline fallback) and optional Gemini helper (strictly non-authoritative).

### Explicitly Out of Scope (V1 — Non-Goals)
- **Live GPS telemetry / WebSocket tracking maps** (requires mobile driver app & streaming infra; V1 tracks discrete delivery events with optional coordinates).
- **Real payment gateway settlement / escrow / GST invoicing** (V1 records `PaymentRecord` entries with simulated/manual status to keep focus on core backend engineering without legal/PCI complexity).
- **Full 3D bin-packing optimization** (NP-hard; V1 enforces weight capacity and optional volume/cubic-meter bounds cleanly).
- **Microservices, Kafka, Redis, Kubernetes** (unjustified complexity for a single-student modular monolith).
- **Automated AI booking approval or dynamic surge-pricing ML** (violates transparency and safety rules).

## 1.7 Success Metrics

| Metric | How It Is Measured |
|---|---|
| Zero over-allocation | Concurrent booking tests show `reserved_weight_kg <= max_weight_kg` 100% of the time. |
| Match explainability | 100% of match results return individual factor scores and human-readable reasons. |
| Pricing transparency | Every booking stores a full itemized pricing breakdown snapshot. |
| Return utilization % | `SUM(delivered_weight_kg) / SUM(trip_max_weight_kg) * 100` across completed trips. |
| Estimated shipper savings | Comparison of shared-freight price vs baseline dedicated-trip estimate. |

