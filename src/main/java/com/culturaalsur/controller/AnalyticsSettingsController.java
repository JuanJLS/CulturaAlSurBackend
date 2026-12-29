package com.culturaalsur.controller;

import com.culturaalsur.dto.AnalyticsSettingsDto;
import com.culturaalsur.entity.SiteSetting;
import com.culturaalsur.repository.SiteSettingRepository;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/settings/analytics")
@RequiredArgsConstructor
public class AnalyticsSettingsController {

    static final String KEY = "analytics.measurement-id";

    private final SiteSettingRepository settings;

    /** Public: the ID is visible to every visitor who accepts analytics anyway. */
    @GetMapping
    public ResponseEntity<AnalyticsSettingsDto> get() {
        String id = settings.findById(KEY).map(SiteSetting::getValue).orElse("");
        return ResponseEntity.ok().cacheControl(CacheControl.noCache()).body(new AnalyticsSettingsDto(id));
    }

    /** Sets or, with an empty ID, removes it; requires ROLE_ADMIN. */
    @PutMapping
    @PreAuthorize("hasRole('ADMIN')")
    public AnalyticsSettingsDto update(@RequestBody @Valid AnalyticsSettingsDto req) {
        settings.save(new SiteSetting(KEY, req.measurementId()));
        return req;
    }
}
