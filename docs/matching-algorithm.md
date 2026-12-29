# 5. Intelligent Matching Algorithm

## 5.1 Design Philosophy

The Matching Engine is **100% deterministic Java business logic**:
- Given the same inputs `(Trip, LoadRequest, config weights, existing trip cargo)`, it **always** returns the exact same score and reasons.
- **Zero AI/LLM involvement** in eligibility checks, scoring math, or ranking.
- **Explainable by construction:** Every pass/fail check and every factor score records a human-readable reason string.

---

## 5.2 Two-Stage Pipeline

```mermaid
flowchart LR
    A["Candidate Pool\n(DB pre-filter: status, date, weight)"] --> B["Stage 1: Hard Eligibility Filters\n(Pass / Fail — any failure = REJECTED)"]
    B -->|Eligible| C["Stage 2: Weighted Scoring\n(0–100 normalized score)"]
    B -->|Ineligible| D["Rejected Result\n(score = 0, rejection reasons)"]
    C --> E["Sort DESC by totalScore\n(Tie-breaker: perishable, lower detour, earlier departure)"]
    E --> F["Persist MatchResult snapshot\n+ Return top-K ranked list"]
```

---

## 5.3 Stage 1 — Hard Eligibility Filters (All Must Pass)

If **any** check fails, the match is marked `eligible = false`, `totalScore = 0.00`, and **all** failing reasons are collected (don't short-circuit silently on the UI — tell the user *every* reason it failed, so they can fix their request!).

| # | Check | Rule | Example Rejection Reason |
|---|---|---|---|
| **H1** | Status Check | Trip ∈ `{SCHEDULED, PARTIALLY_BOOKED}`; Load = `OPEN`; Truck = `AVAILABLE`; Owner & Shipper = `ACTIVE`. | `"Trip is no longer open for booking (status: IN_PROGRESS)."` |
| **H2** | Self-Match Check | `trip.truck.owner.id != load.shipper.id`. | `"Truck owner cannot book their own trip."` |
| **H3** | Weight Capacity | `load.weight_kg <= trip.available_weight_kg`. | `"Load weight (350 kg) exceeds available capacity (200 kg)."` |
| **H4** | Volume Capacity | If both `trip.available_volume_m3` and `load.volume_m3` are present, `load.volume_m3 <= trip.available_volume_m3`. | `"Load volume (2.4 m³) exceeds available volume (1.5 m³)."` |
| **H5** | Truck Cargo Compatibility | `load.product_category` ∈ `truck.allowed_cargo_categories`, AND if `COLD_CHAIN` required then truck category == `REFRIGERATED`. | `"Load requires COLD_CHAIN refrigeration, but truck is OPEN_BODY."` |
| **H6** | Shared-Cargo Compatibility | For every active `BookingItem` already on the trip, `CargoCompatibilityMatrix.areCompatible(existingCat, load.product_category) == true`. | `"Vegetables cannot share a trip with Chemicals already booked on this trip."` |
| **H7** | Route Direction & Detour | Compute extra detour km (see §5.4). Must satisfy `detour_km <= min(trip.max_deviation_km, globalMaxDeviationKm)` AND `trip.cumulative_detour_km + detour_km <= trip.max_deviation_km * 1.5`. Also ensure **forward direction**: pickup projects *before* drop along the trip corridor! | `"Pickup/drop adds 142 km detour, exceeding trip limit of 80 km."` |
| **H8** | Time Window Feasibility | `trip.departure_time <= load.pickup_deadline`, `estimated_pickup_time <= load.pickup_deadline`, and `estimated_drop_time <= load.delivery_deadline`. | `"Estimated delivery (18 Dec 22:00) misses deadline (18 Dec 16:00)."` |
| **H9** | Perishable Shelf-Life | If `load.is_perishable && load.max_transit_hours != null`, then `estimated_transit_hours <= load.max_transit_hours`. | `"Estimated transit (26 h) exceeds perishable shelf-life limit (18 h)."` |

### Cargo Compatibility Matrix (V1 Example)

| Existing \ New | PRODUCE (`VEGETABLES`, `FRUITS`, `GRAINS`, `DAIRY`, `PACKAGED_FOOD`) | NON_FOOD (`TEXTILES`, `FURNITURE`, `HARDWARE`, `ELECTRONICS`, `OTHER`) | `CHEMICALS` |
|---|---|---|---|
| **PRODUCE** | ✅ Compatible | ⚠️ Compatible if sealed/dry | ❌ Incompatible |
| **NON_FOOD** | ⚠️ Compatible if sealed/dry | ✅ Compatible | ⚠️ Only if sealed & no `KEEP_DRY` conflict |
| **CHEMICALS** | ❌ Incompatible | ⚠️ Only if sealed | ✅ Compatible |

*(Implemented cleanly as an immutable `EnumMap` rule table in `common/cargo/CargoCompatibilityMatrix.java` — zero messy `if-else` chains!)*

---

## 5.4 Detour Distance & Direction Math (Beginner-Friendly!)

Suppose a trip goes from **O** (Lucknow) to **D** (Delhi):
- Base route distance: `d_base = dist(O, D)` (e.g., 550 km).
- A load wants pickup at **P** (Kanpur) and drop at **Q** (Ghaziabad).
- Combined route distance: `d_with_load = dist(O, P) + dist(P, Q) + dist(Q, D)`.
- **Additional detour distance:**
  $$\text{detour\_km} = \max\left(0,\; d_{\text{with\_load}} - d_{\text{base}}\right)$$

### Forward-Direction Sanity Check
If a truck is going Lucknow → Delhi and a load wants Delhi → Lucknow (opposite direction!), `d_with_load` is roughly `3 × d_base`, so detour automatically explodes (~1,100 km) and fails **H7**. Still, checking `dist(O, P) < dist(O, Q)` prevents weird edge cases where a pickup and drop are swapped right next to the destination.

### How `dist(A, B)` Is Calculated (Two-Stage for Speed)
1. **Haversine Formula** (in-memory great-circle distance on Earth's sphere, $O(1)$ math, ~microseconds):
   ```text
   a = sin²(Δlat/2) + cos(lat1) · cos(lat2) · sin²(Δlng/2)
   c = 2 · atan2(√a, √(1 - a))
   d_air = 6371.0 · c   (km)
   ```
   Used for **fast Stage 1 pre-filtering** (multiplied by road circuity factor `1.28`).
2. **Cached / OSRM Road Distance** (optional network call, cached in `route_cache`):
   Used for **shortlisted candidates** (e.g., top 20 after Haversine pre-filter) and at **booking quote time** for accurate road distance and transit duration.

### Estimating Pickup & Delivery Times
Using `avgSpeedKmph` (default `50 km/h`, or OSRM duration if available) + loading buffer (`30 min`):
```text
estimated_pickup_time = trip.departure_time + travelTime(O → P)
estimated_drop_time   = estimated_pickup_time + 30 min + travelTime(P → Q)
estimated_transit_hrs = hoursBetween(estimated_pickup_time, estimated_drop_time)
```

---

## 5.5 Stage 2 — Configurable Weighted Scoring (0 to 100)

Each factor produces a **normalized score in `[0.0, 1.0]`**. The overall score is:

$$\text{TotalScore} = 100 \times \sum_{i=1}^{6} w_i \cdot s_i$$

All weights are configured in `application.yml` and **validated at Spring Boot startup** so $\sum w_i = 1.00$ (fail fast if misconfigured!).

| Factor ($i$) | Weight ($w_i$) | Formula for Normalized Score $s_i \in [0, 1]$ | What It Rewards |
|---|---|---|---|
| **Route & Detour** | `0.30` | `1.0 - (detour_km / maxAllowedDetour_km)` clamped to `[0, 1]` | Loads directly along the return corridor with minimal extra fuel/time. |
| **Capacity Fit** | `0.20` | Let `fill = load.weight_kg / trip.available_weight_kg`. Reward sweet spot (`0.3` to `1.0`) linearly up to `1.0`, small loads still get partial score (`0.5 + 0.5 * fill` — wait: let's keep it crystal clear: **`0.4 + 0.6 * fill`** clamped to `[0, 1]`). | High truck utilization without penalizing a farmer with a 200 kg load too harshly! |
| **Time Window Fit** | `0.20` | `0.5 * pickupSlackScore + 0.5 * deliverySlackScore` where buffer ≥ 4h scores `1.0`, shrinking linearly toward `0.3` at 0h buffer (still valid, just tight!). | Comfortable arrival buffers that reduce missed deadlines. |
| **Shipment Compatibility** | `0.10` | `1.0` if ideal match (e.g., `REFRIGERATED` truck + `COLD_CHAIN`, or same category family as existing cargo); `0.7` if compatible with minor separation note (`PRODUCE` + sealed `NON_FOOD`). | Cleaner, safer consolidation. |
| **Perishability / Urgency** | `0.10` | `1.0` if perishable AND `transit_hrs <= 0.7 * max_transit_hours`; `0.75` if perishable and tight but safe; `0.60` if non-perishable. | Prioritizes perishable farm produce onto fast, compatible return trucks! |
| **Return Utilization & Trust** | `0.10` | `0.6 * (isReturnTrip ? 1.0 : 0.5) + 0.4 * (counterpartyRating / 5.0)` (new users with 0 ratings default to `3.5 / 5.0 = 0.70` so they aren't unfairly buried!). | Rewards actual backhaul trips and reliable participants without cold-start bias. |

**Weight sum check:** `0.30 + 0.20 + 0.20 + 0.10 + 0.10 + 0.10 = 1.00` ✅

---

## 5.6 Worked Example: Lucknow → Delhi Return Trip

- **Trip:** Lucknow → Delhi (`550 km`), `LCV`, `max_deviation = 60 km`, `available = 1,000 kg`, `isReturnTrip = true`, owner rating `4.5/5`.
- **Load:** Farmer in Lucknow → Delhi, `200 kg` potatoes (`VEGETABLES`, `isPerishable = true`, `max_transit_hours = 24`), generous pickup/delivery deadlines (6h+ buffer), no conflicting cargo on truck.
- **Estimated detour:** `12 km`, **estimated transit:** `11.5 h`.

| Factor | Raw Normalized $s_i$ | Weight $w_i$ | Weighted Contribution |
|---|---|---|---|
| Route & Detour | `1 - (12/60) = 0.80` | `0.30` | `24.0` |
| Capacity Fit | `0.4 + 0.6*(200/1000) = 0.52` | `0.20` | `10.4` |
| Time Window Fit | `1.00` | `0.20` | `20.0` |
| Compatibility | `1.00` | `0.10` | `10.0` |
| Perishability | `1.00` (`11.5 <= 0.7*24=16.8`) | `0.10` | `10.0` |
| Return & Trust | `0.6*1.0 + 0.4*0.9 = 0.96` | `0.10` | `9.6` |
| **Total Match Score** | | **`1.00`** | **`84.0 / 100`** |

Sample API output snippet:
```json
{
  "tripId": 42,
  "loadRequestId": 101,
  "eligible": true,
  "totalScore": 84.00,
  "factorScores": {
    "routeDetour": 80.00,
    "capacityFit": 52.00,
    "timeWindowFit": 100.00,
    "compatibility": 100.00,
    "perishability": 100.00,
    "returnAndTrust": 96.00
  },
  "reasons": [
    "Low detour: adds only 12.0 km (limit: 60.0 km).",
    "Good fit: uses 20.0% of remaining 1000.0 kg capacity.",
    "Comfortable time buffer on pickup and delivery deadlines.",
    "Perishable produce prioritized: 11.5 h transit fits 24 h shelf life."
  ],
  "estimatedDetourKm": 12.00,
  "estimatedPriceInr": 738.00
}
```

### Tie-Breaking Order (Deterministic!)
When two candidates have the exact same `totalScore`:
1. Perishable load first (`isPerishable = true`).
2. Lower `estimatedDetourKm`.
3. Earlier `departureTime` (for trips) or earlier `deliveryDeadline` (for loads).
4. Lower entity `id` (guarantees 100% reproducible order).

---

## 5.7 Time & Space Complexity Analysis

Let:
- $N$ = number of candidate trips (or loads) passing the SQL pre-filter (indexed on `status`, `departure_time`, `available_weight_kg`).
- $C$ = number of existing active `booking_items` on a trip (typically small, e.g., $1\text{–}10$).
- $K$ = top matches returned (e.g., $K = 20$).

| Step | Time Complexity | Space Complexity |
|---|---|---|
| SQL pre-filter | $O(\log M + N)$ using B-tree index ($M$ = total rows) | $O(N)$ |
| Stage 1 Eligibility (incl. checking existing cargo) | $O(N \cdot C)$ — or $O(N)$ if unique cargo categories per trip are pre-grouped into a `Set<CargoCategory>`! | $O(N)$ |
| Stage 2 Scoring (Haversine) | $O(N)$ | $O(N)$ |
| Sorting / Top-K selection | $O(N \log N)$ full sort, or $O(N \log K)$ with a min-heap (`PriorityQueue`) | $O(K)$ |
| Stage 2 OSRM refinement (only top $K$) | $O(K)$ cached/external lookups | $O(K)$ |

> **Interview Tip:** Mentioning that you pre-group active cargo categories per trip (avoiding an N+1 query inside the loop!) and can use a **min-heap of size K** when $N \gg K$ shows genuine algorithmic maturity.
