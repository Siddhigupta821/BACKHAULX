package com.backhaulx.load.entity;

/**
 * Supported special handling flags stored as comma-separated values in {@code load_requests.special_handling}.
 */
public enum SpecialHandling {
    COLD_CHAIN,
    FRAGILE,
    KEEP_DRY,
    UPRIGHT,
    TEMPERATURE_SENSITIVE,
    HAZMAT_SEALED
}

