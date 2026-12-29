package com.backhaulx.common.dto;

import java.time.Instant;
import java.util.List;

/**
 * Standard error response contract across all BackhaulX REST endpoints
 * (see {@code docs/api-design.md} section 7.1).
 */
public record ApiErrorResponse(
        Instant timestamp,
        int status,
        String error,
        String code,
        String message,
        String path,
        List<FieldErrorDetail> fieldErrors
) {
    public record FieldErrorDetail(String field, String message) {
    }
}

