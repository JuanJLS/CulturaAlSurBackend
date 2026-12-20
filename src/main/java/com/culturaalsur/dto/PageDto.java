package com.culturaalsur.dto;

import java.util.List;

/**
 * One page of a list. A plain record rather than Spring's Page, whose JSON shape
 * is not a stable contract.
 * {@code suggestions} is true when a search matched nothing and the items are
 * the latest posts instead.
 */
public record PageDto<T>(List<T> items, int page, int size, long totalItems, int totalPages, boolean suggestions) {

    public PageDto(List<T> items, int page, int size, long totalItems, int totalPages) {
        this(items, page, size, totalItems, totalPages, false);
    }
}
