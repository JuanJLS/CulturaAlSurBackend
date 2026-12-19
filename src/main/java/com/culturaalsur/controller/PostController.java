package com.culturaalsur.controller;

import com.culturaalsur.dto.*;
import com.culturaalsur.service.CommentRateLimiter;
import com.culturaalsur.service.CommentService;
import com.culturaalsur.service.PostService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.List;

@RestController
@RequestMapping("/api/posts")
@RequiredArgsConstructor
public class PostController {

    private final PostService postService;
    private final CommentService commentService;
    private final CommentRateLimiter commentRateLimiter;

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
     * GET /api/posts?q=cine
     *
     * One page of post summaries, newest first. Only one filter is applied at a
     * time: a search first ({@code q}: title, tag, section, abstract and body, by
     * relevance), then category, then tag. {@code size} is capped at
     * {@link PostService#MAX_PAGE_SIZE}.
     */
    @GetMapping
    public ResponseEntity<PageDto<PostSummaryDto>> getPosts(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String tag,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "12") int size) {
        return ResponseEntity.ok()
                .cacheControl(REVALIDATE)
                .body(postService.getPosts(category, tag, q, page, size));
    }

    /** GET /api/posts/photos?category=fotografia&page=0 — the photos of a section's posts. */
    @GetMapping("/photos")
    public ResponseEntity<PageDto<PhotoDto>> getPhotos(
            @RequestParam String category,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "12") int size) {
        return ResponseEntity.ok().cacheControl(REVALIDATE).body(postService.getPhotos(category, page, size));
    }

    /**
     * GET /api/posts/slug/{slug} — full post by its URL slug. Drafts and
     * scheduled posts answer 404, except to an admin.
     */
    @GetMapping("/slug/{slug}")
    public ResponseEntity<PostDetailDto> getPostBySlug(@PathVariable String slug, Authentication auth) {
        boolean admin = isAdmin(auth);
        return ResponseEntity.ok().cacheControl(admin ? CacheControl.noStore() : REVALIDATE)
                .body(postService.getPostBySlug(slug, admin));
    }

    /** GET /api/posts/{id} — full post with body, media and comments (drafts: admin only). */
    @GetMapping("/{id}")
    public ResponseEntity<PostDetailDto> getPost(@PathVariable Long id, Authentication auth) {
        boolean admin = isAdmin(auth);
        return ResponseEntity.ok().cacheControl(admin ? CacheControl.noStore() : REVALIDATE)
                .body(postService.getPost(id, admin));
    }

    /** GET /api/posts/{id}/related?limit=3 — other posts to read next (same section first). */
    @GetMapping("/{id}/related")
    public ResponseEntity<List<PostSummaryDto>> getRelated(
            @PathVariable Long id,
            @RequestParam(defaultValue = "3") int limit) {
        return ResponseEntity.ok().cacheControl(REVALIDATE).body(postService.getRelated(id, limit));
    }

    /**
     * GET /api/posts/{id}/comments — the approved comments of a post.
     * Public so Angular can display comments without requiring login.
     */
    @GetMapping("/{id}/comments")
    public ResponseEntity<List<CommentDto>> getComments(@PathVariable Long id) {
        return ResponseEntity.ok(commentService.getCommentsByPost(id));
    }

    /**
     * POST /api/posts/{id}/comments — add a comment. Open to everyone: a
     * logged-in user's comment is published at once; a reader without an account
     * gives a name and the comment waits for moderation (status PENDING).
     * Readers are limited per IP address (429 when over the limit).
     */
    @PostMapping("/{id}/comments")
    public ResponseEntity<CommentDto> addComment(
            @PathVariable Long id,
            @RequestBody @Valid CreateCommentRequest req,
            Principal principal,
            HttpServletRequest request) {
        if (principal == null && !commentRateLimiter.tryAcquire(request.getRemoteAddr())) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).build();
        }
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(commentService.addComment(id, req, principal != null ? principal.getName() : null));
    }

    // ── Admin-only endpoints ───────────────────────────────────────────────────

    /** GET /api/posts/admin?page=0&size=50 — every post, drafts and scheduled included. */
    @GetMapping("/admin")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<PageDto<PostSummaryDto>> getAllPostsForAdmin(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(postService.getAllPostsForAdmin(page, size));
    }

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

    /** DELETE /api/posts/{id} — delete a post and its comments; requires ROLE_ADMIN. */
    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> deletePost(@PathVariable Long id) {
        postService.deletePost(id);
        return ResponseEntity.noContent().build();
    }

    private static boolean isAdmin(Authentication auth) {
        return auth != null && auth.isAuthenticated() && auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }
}
