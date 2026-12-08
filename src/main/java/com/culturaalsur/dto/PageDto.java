package com.culturaalsur.dto;

import java.util.List;

/**
 * One page of a list. A plain record rather than Spring's Page, whose JSON shape
 * is not a stable contract.
 */
public record PageDto<T>(List<T> items, int page, int size, long totalItems, int totalPages) {
}
