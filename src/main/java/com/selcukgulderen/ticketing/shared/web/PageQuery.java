package com.selcukgulderen.ticketing.shared.web;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/** Paging for list endpoints. The order is fixed by each endpoint, with id as a tie-breaker. */
public record PageQuery(@Min(0) Integer page, @Min(1) @Max(100) Integer size) {

    private static final int DEFAULT_SIZE = 20;

    public Pageable sortedBy(String property) {
        return PageRequest.of(page == null ? 0 : page, size == null ? DEFAULT_SIZE : size,
                Sort.by(property, "id"));
    }
}
