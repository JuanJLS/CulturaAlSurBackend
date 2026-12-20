package com.culturaalsur.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** How a photo entry shows its photos. */
public record PhotoSettings(
        @NotNull @Pattern(regexp = "ROWS|GRID|COLUMN|SLIDESHOW") String layout,
        boolean captions,
        boolean dark) {
}
