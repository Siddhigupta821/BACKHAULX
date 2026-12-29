# 6. Pricing Engine

## 6.1 Goals of the Pricing Engine

1. **Explainable:** Every rupee in a quote must trace back to a named component (no hidden fees, no black-box ML).
2. **Fair to Both Sides:** Affordable for farmers/shopkeepers (much cheaper than chartering a dedicated truck), yet profitable for truck owners (covers marginal fuel, detour, and handling effort).
3. **Configurable:** Rates live in `application.yml` (`@ConfigurationProperties`) so business rates change without recompiling Java code.
4. **Accurate Arithmetic:** Uses `BigDecimal` with `RoundingMode.HALF_UP` to 2 decimal places (`INR`) — **never `double`!**
5. **Immutable After Booking:** Quote breakdown JSON is snapshotted into `booking_items.price_breakdown_json` at booking time.

---

## 6.2 Pricing Formula Breakdown

For a shipment on a compatible `(Trip, LoadRequest)` pair:

Let:
- $d_{\text{load}}$ = load pickup-to-drop road distance (km)
- $w$ = load weight (kg)
- $d_{\text{detour}}$ = extra detour km added to the truck's route

### Individual Components (Configurable Defaults — INR)

| Component | Formula | Default Rate | Purpose |
|---|---|---|---|
| **1. Base Handling Fee** | `baseFee` | `₹ 100.00` | Covers pickup/drop coordination, documentation, and stop overhead. |
| **2. Weight × Distance Charge** | $w \times d_{\text{load}} \times r_{\text{kgkm}}$ | `₹ 0.0040 / kg·km` | Fair shared-capacity rate (e.g., 200 kg × 550 km × 0.004 = ₹ 440). |
| **3. Detour Surcharge** | $d_{\text{detour}} \times r_{\text{detour}}$ | `₹ 12.00 / km` | Compensates owner for extra diesel/tolls when deviating off main corridor. |
| **4. Urgency Factor** | Multiplier on `(1 + 2)` based on time slack to `delivery_deadline` | `1.00×` (≥ 24h slack), `1.10×` (12–24h), `1.20×` (< 12h) | Rewards drivers taking tight-deadline shipments. |
| **5. Handling / Perishable Factor** | Multiplier on `(1 + 2)` for special handling | `+0.00` standard, `+0.10` `PERISHABLE`/`FRAGILE`, `+0.25` `COLD_CHAIN` (additive) | Reflects extra care, cooling fuel, or faster transit. |
| **6. Platform Minimum Floor** | `max(subtotal, minCharge)` | `₹ 150.00` | Prevents uneconomical ₹ 20 trips for tiny loads. |

### Total Recommended Price

```text
coreCharge     = baseFee + (weightKg * loadDistanceKm * ratePerKgKm)
urgencyAmount  = coreCharge * (urgencyMultiplier - 1.00)
handlingAmount = coreCharge * handlingAddOnRate
detourAmount   = detourKm * detourRatePerKm
rawTotal       = coreCharge + urgencyAmount + handlingAmount + detourAmount
recommended    = max(rawTotal, minimumChargeInr).setScale(2, HALF_UP)
```

> **Note:** Check that the example matches the formula!
> For **200 kg potatoes, Lucknow → Delhi (550 km), detour 12 km, perishable, ≥ 24h slack**:
> - `baseFee` = `₹ 100.00`
> - `weightDistance` = `200 × 550 × 0.004` = `₹ 440.00`
> - `coreCharge` = `₹ 540.00`
> - `urgencyAmount` = `₹ 0.00` (comfortable slack)
> - `handlingAmount` = `540 × 0.10` = `₹ 54.00` (perishable)
> - `detourAmount` = `12 × 12` = `₹ 144.00`
> - **`recommended` = `₹ 738.00`**

*(Compare against hiring a dedicated mini-truck/LCV for 550 km at ~₹ 14/km ≈ ₹ 7,700 — the farmer saves dramatically by sharing a backhaul truck!)*

---

## 6.3 Suggested Price Range

To support transparent expectations (and future negotiation in V2), return a range around `recommended`:

```text
minSuggested = recommended * 0.90   (floor at minimumChargeInr)
recommended  = recommended
maxSuggested = recommended * 1.15
```

- **Default booking price (V1):** Uses `recommended` directly so checkout is simple and dispute-free.
- **V2 option:** Allow shipper to propose a price inside `[minSuggested, maxSuggested]`.

---

## 6.4 Dedicated-Trip Baseline & Estimated Savings

To power the *"Estimated Savings"* analytics dashboard:

```text
dedicatedEstimate = dedicatedBaseFee (₹ 500) + loadDistanceKm * dedicatedPerKmRate (₹ 14.00/km)
estimatedSavings  = max(0, dedicatedEstimate - agreedSharedPrice)
```

*(Example: ₹ 8,200 dedicated vs ₹ 738 shared → `₹ 7,462.00` estimated savings!)*

> **Honest Mentor Note:** Be transparent in interviews and UI copy — label this clearly as **"Estimated savings vs. dedicated full-truck hire"**, computed from a configurable benchmark rate, not a fabricated guarantee. For very large loads close to full-truck capacity, savings naturally shrink.

---

## 6.5 Historical Price Analysis (Zero ML Needed)

As bookings reach `DELIVERED`, the `HistoricalPricingService` queries `booking_items` joined with `bookings` and `load_requests` for comparable completed shipments:
- Same `product_category` (or any category if sample size < 5).
- Distance band: `[0.8 × d_load, 1.2 × d_load]`.
- Completed in the last 90 days.

It computes in SQL (fast aggregation!):
- `sampleCount`
- `avgPricePerKgKm`
- `minTotalPriceInr`, `avgTotalPriceInr`, `maxTotalPriceInr`

**Sample Response:**
```json
{
  "currency": "INR",
  "baseFee": 100.00,
  "weightDistanceCharge": 440.00,
  "detourSurcharge": 144.00,
  "urgencySurcharge": 0.00,
  "handlingSurcharge": 54.00,
  "recommendedPrice": 738.00,
  "minSuggestedPrice": 664.20,
  "maxSuggestedPrice": 848.70,
  "estimatedDedicatedPrice": 8200.00,
  "estimatedSavings": 7462.00,
  "historicalComparison": {
    "sampleCount": 14,
    "avgPricePerKgKm": 0.0061,
    "avgTotalPrice": 695.40,
    "note": "Based on 14 delivered VEGETABLES shipments (440–660 km) in the last 90 days."
  },
  "explanation": [
    "Base coordination fee: INR 100.00",
    "Weight-distance (200 kg × 550 km × INR 0.0040): INR 440.00",
    "Route detour (12 km × INR 12.00): INR 144.00",
    "Perishable handling (+10% on core charge): INR 54.00"
  ]
}
```

If `sampleCount < 3`, return `"historicalComparison": null` with a note `"Insufficient historical data yet"` instead of misleading statistics.

---

## 6.6 Edge Cases to Test

- **Tiny weight / short distance** (e.g., 5 kg, 2 km) → hits `minimumChargeInr` (`₹ 150.00`).
- **Zero detour** (pickup & drop exactly on route) → `detourSurcharge = 0.00`.
- **Negative detour from floating-point/rounding** → clamped to `0.00` before pricing.
- **Multiple handling flags** (`PERISHABLE` + `FRAGILE` + `COLD_CHAIN`) → cap total handling multiplier (e.g., max `+0.40`) so charges never explode unreasonably.
- **Multi-item booking discount (future option):** Wait — in V1, sum individual item prices cleanly so `SUM(booking_items.agreed_price_inr) == bookings.total_price_inr` invariant holds!
- **Price changes after quote:** `POST /bookings` recalculates the authoritative price *inside the service* from live DB inputs (never trusting a `price` sent from the React client — prevents tampering!).

