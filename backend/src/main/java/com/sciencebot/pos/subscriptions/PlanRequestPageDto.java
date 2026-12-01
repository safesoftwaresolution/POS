package com.sciencebot.pos.subscriptions;

import java.util.List;

/**
 * A page of plan requests with the paging fields at the top level ({@code content}, {@code totalElements},
 * {@code totalPages}, {@code number}, {@code size}), the shape the back office screen reads. The application
 * serializes a Spring {@code Page} through its DTO mode, which nests the paging data under {@code page}.
 */
public record PlanRequestPageDto(
        List<PlanRequestDto> content,
        long totalElements,
        int totalPages,
        int number,
        int size
) {}
