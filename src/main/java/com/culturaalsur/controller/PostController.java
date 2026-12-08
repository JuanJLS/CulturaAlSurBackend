package com.culturaalsur.controller;

import com.culturaalsur.dto.*;
import com.culturaalsur.service.CommentService;
import com.culturaalsur.service.PostService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.List;

@RestController
@RequestMapping("/api/posts")
@RequiredArgsConstructor
public class PostController {

    private final PostService postService;
    private final CommentService commentService;

    /**
     * Public reads may be stored but must be revalidated on every use; the ETag
     * filter (CachingConfig) then answers unchanged content with an empty 304.
     */
    private static final CacheControl REVALIDATE = CacheControl.noCache();

    // ── Public read endpoints ──────────────────────────────────────────────────

    /**
     * GET /api/posts?page=0&size=12
     * GET /api/posts?category=music
     * GET /api/posts?tag=featured
     *
     * One page of post summaries, newest first. Only one filter is applied at a
     * time (category takes precedence). {@code size} is capped at
     * {@link PostService#MAX_PAGE_SIZE}.
     */
    @GetMapping
    public ResponseEntity<PageDto<PostSummaryDto>> getPosts(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String tag,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "12") int size) {
        return ResponseEntity.ok()
                .cacheControl(REVALIDATE)
                .body(postService.getPosts(category, tag, page, size));
    }

    /** GET /api/posts/slug/{slug} — full post by its URL slug. */
    @GetMapping("/slug/{slug}")
    public ResponseEntity<PostDetailDto> getPostBySlug(@PathVariable String slug) {
        return ResponseEntity.ok().cacheControl(REVALIDATE).body(postService.getPostBySlug(slug));
    }

    /** GET /api/posts/{id} — full post with body, media and comments. */
    @GetMapping("/{id}")
    public ResponseEntity<PostDetailDto> getPost(@PathVariable Long id) {
        return ResponseEntity.ok().cacheControl(REVALIDATE).body(postService.getPost(id));
    }

    /**
     * GET /api/posts/{id}/comments — paginated-ready comment list for a post.
     * Public so Angular can display comments without requiring login.
     */
    @GetMapping("/{id}/comments")
    public ResponseEntity<List<CommentDto>> getComments(@PathVariable Long id) {
        return ResponseEntity.ok(commentService.getCommentsByPost(id));
    }

    // ── Authenticated endpoints ────────────────────────────────────────────────

    /** POST /api/posts/{id}/comments — add a comment; requires a valid JWT. */
    @PostMapping("/{id}/comments")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<CommentDto> addComment(
            @PathVariable Long id,
            @RequestBody @Valid CreateCommentRequest req,
            Principal principal) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(commentService.addComment(id, req, principal.getName()));
    }

    // ── Admin-only endpoints ───────────────────────────────────────────────────

    /** POST /api/posts — create a post; requires ROLE_ADMIN. */
    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<PostDetailDto> createPost(
            @RequestBody @Valid CreatePostRequest req,
            Principal principal) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(postService.createPost(req, principal.getName()));
    }

    /** PUT /api/posts/{id} — edit a post; requires ROLE_ADMIN. */
    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<PostDetailDto> updatePost(
            @PathVariable Long id,
            @RequestBody @Valid CreatePostRequest req) {
        return ResponseEntity.ok(postService.updatePost(id, req));
    }
}
