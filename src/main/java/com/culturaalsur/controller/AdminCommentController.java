package com.culturaalsur.controller;

import com.culturaalsur.dto.AdminCommentDto;
import com.culturaalsur.dto.CommentStatusRequest;
import com.culturaalsur.dto.PageDto;
import com.culturaalsur.entity.CommentStatus;
import com.culturaalsur.service.CommentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** Comment moderation; every endpoint requires ROLE_ADMIN. */
@RestController
@RequestMapping("/api/admin/comments")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminCommentController {

    private final CommentService commentService;

    /** GET /api/admin/comments?status=PENDING&page=0 — pending comments oldest first, others newest first. */
    @GetMapping
    public PageDto<AdminCommentDto> list(
            @RequestParam(defaultValue = "PENDING") CommentStatus status,
            @RequestParam(defaultValue = "0") int page) {
        return commentService.getForModeration(status, page);
    }

    /** GET /api/admin/comments/pending-count — for the badge in the admin panel. */
    @GetMapping("/pending-count")
    public Map<String, Long> pendingCount() {
        return Map.of("count", commentService.countPending());
    }

    /** PUT /api/admin/comments/{id}/status — approve, reject or send back to pending. */
    @PutMapping("/{id}/status")
    public AdminCommentDto setStatus(@PathVariable Long id, @RequestBody @Valid CommentStatusRequest req) {
        return commentService.setStatus(id, req.status());
    }

    /** DELETE /api/admin/comments/{id} — remove a comment for good. */
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        commentService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
