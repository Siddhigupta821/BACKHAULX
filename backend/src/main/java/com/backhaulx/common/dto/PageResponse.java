package com.backhaulx.common.dto;

import java.util.List;
import org.springframework.data.domain.Page;

/**
 * Standard paginated response wrapper matching {@code docs/api-design.md} section 7.1.
 */
public record PageResponse<T>(
        List<T> content,
        int page,
        int size,
        long totalElements,
        int totalPages
) {
    public static <T> PageResponse<T> from(Page<T> springPage) {
        return new PageResponse<>(
                springPage.getContent(),
                springPage.getNumber(),
                springPage.getSize(),
                springPage.getTotalElements(),
                springPage.getTotalPages()
        );
    }
}

