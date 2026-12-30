package com.backhaulx.common.geo;

import java.math.BigDecimal;

/** Immutable geographic coordinate pair (WGS84 decimal degrees). */
public record GeoPoint(BigDecimal lat, BigDecimal lng) {
}

