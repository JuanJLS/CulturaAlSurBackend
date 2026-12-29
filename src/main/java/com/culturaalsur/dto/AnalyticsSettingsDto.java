package com.culturaalsur.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** The Google Analytics 4 measurement ID; empty means analytics is off. */
public record AnalyticsSettingsDto(
        @NotNull @Pattern(regexp = "^(G-[A-Z0-9]{4,20})?$") String measurementId) {
}
