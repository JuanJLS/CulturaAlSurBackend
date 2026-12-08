package com.culturaalsur.controller;

import com.culturaalsur.dto.SiteSectionDto;
import com.culturaalsur.dto.SiteSectionRequest;
import com.culturaalsur.service.SiteSectionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/sections")
@RequiredArgsConstructor
public class SiteSectionController {

    private final SiteSectionService sectionService;

    /** GET /api/sections — public, ordered for display. */
    @GetMapping
    public ResponseEntity<List<SiteSectionDto>> getAll() {
        return ResponseEntity.ok().cacheControl(CacheControl.noCache()).body(sectionService.getAll());
    }

    /** POST /api/sections — add a section at the end; requires ROLE_ADMIN. */
    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<SiteSectionDto> create(@RequestBody @Valid SiteSectionRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(sectionService.create(req));
    }

    /** PUT /api/sections/{id} — rename / change slug; requires ROLE_ADMIN. */
    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<SiteSectionDto> update(@PathVariable Long id,
                                                 @RequestBody @Valid SiteSectionRequest req) {
        return ResponseEntity.ok(sectionService.update(id, req));
    }

    /** PUT /api/sections/order — body is every section id in the new order; requires ROLE_ADMIN. */
    @PutMapping("/order")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<SiteSectionDto>> reorder(
            @RequestBody List<Long> orderedIds) {
        return ResponseEntity.ok(sectionService.reorder(orderedIds));
    }

    /** DELETE /api/sections/{id} — requires ROLE_ADMIN. Posts in it are kept. */
    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        sectionService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
