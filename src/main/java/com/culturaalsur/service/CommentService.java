package com.culturaalsur.service;

import com.culturaalsur.dto.AdminCommentDto;
import com.culturaalsur.dto.CommentDto;
import com.culturaalsur.dto.CreateCommentRequest;
import com.culturaalsur.dto.PageDto;
import com.culturaalsur.entity.AppUser;
import com.culturaalsur.entity.Comment;
import com.culturaalsur.entity.CommentStatus;
import com.culturaalsur.entity.Post;
import com.culturaalsur.repository.AppUserRepository;
import com.culturaalsur.repository.CommentRepository;
import com.culturaalsur.repository.PostRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Comments: logged-in users' comments are published at once; readers without
 * an account give a name and their comment waits for the admin's approval.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class CommentService {

    private static final DateTimeFormatter ISO = DateTimeFormatter.ISO_LOCAL_DATE_TIME;
    private static final int MODERATION_PAGE_SIZE = 20;

    private final CommentRepository commentRepository;
    private final PostRepository postRepository;
    private final AppUserRepository userRepository;

    /**
     * Adds a comment to a post.
     *
     * @param authorUsername the logged-in user, or null for a reader without an account
     */
    @Transactional
    public CommentDto addComment(Long postId, CreateCommentRequest req, String authorUsername) {
        Post post = postRepository.findById(postId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Post not found with id: " + postId));

        Comment.CommentBuilder comment = Comment.builder()
                .content(req.getContent().trim())
                .post(post);

        if (authorUsername != null) {
            AppUser author = userRepository.findByUsername(authorUsername)
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.UNAUTHORIZED, "User not found: " + authorUsername));
            comment.author(author).status(CommentStatus.APPROVED);
            log.info("User '{}' commenting on post {}", authorUsername, postId);
        } else {
            if (!StringUtils.hasText(req.getAuthorName())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A name is required");
            }
            // A filled-in honeypot means a bot: answer as if it worked, store nothing.
            if (StringUtils.hasText(req.getWebsite())) {
                log.info("Dropped a comment on post {} that filled in the honeypot field", postId);
                return CommentDto.builder()
                        .content(req.getContent())
                        .createdAt(LocalDateTime.now().format(ISO))
                        .authorUsername(req.getAuthorName().trim())
                        .status(CommentStatus.PENDING.name())
                        .build();
            }
            comment.authorName(req.getAuthorName().trim())
                    .authorEmail(StringUtils.hasText(req.getAuthorEmail()) ? req.getAuthorEmail().trim() : null)
                    .status(CommentStatus.PENDING);
            log.info("Reader comment on post {} queued for moderation", postId);
        }

        return toDto(commentRepository.save(comment.build()));
    }

    /** The approved comments of a post, oldest first. */
    @Transactional(readOnly = true)
    public List<CommentDto> getCommentsByPost(Long postId) {
        if (!postRepository.existsById(postId)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND, "Post not found with id: " + postId);
        }
        return commentRepository.findByPostIdAndStatusOrderByCreatedAtAsc(postId, CommentStatus.APPROVED)
                .stream()
                .map(this::toDto)
                .toList();
    }

    // ── Moderation (admin) ─────────────────────────────────────────────────────

    /** One page of comments in the given state: pending ones oldest first (a queue), others newest first. */
    @Transactional(readOnly = true)
    public PageDto<AdminCommentDto> getForModeration(CommentStatus status, int page) {
        Sort sort = status == CommentStatus.PENDING
                ? Sort.by("createdAt", "id")
                : Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));
        Page<Comment> comments = commentRepository.findByStatus(status,
                PageRequest.of(Math.max(page, 0), MODERATION_PAGE_SIZE, sort));
        return new PageDto<>(comments.getContent().stream().map(this::toAdminDto).toList(),
                comments.getNumber(), comments.getSize(),
                comments.getTotalElements(), comments.getTotalPages());
    }

    @Transactional(readOnly = true)
    public long countPending() {
        return commentRepository.countByStatus(CommentStatus.PENDING);
    }

    @Transactional
    public AdminCommentDto setStatus(Long commentId, CommentStatus status) {
        Comment comment = commentRepository.findById(commentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Comment not found"));
        comment.setStatus(status);
        log.info("Comment {} set to {}", commentId, status);
        return toAdminDto(comment);
    }

    @Transactional
    public void delete(Long commentId) {
        if (!commentRepository.existsById(commentId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Comment not found");
        }
        commentRepository.deleteById(commentId);
        log.info("Comment {} deleted", commentId);
    }

    // ── Mapping ────────────────────────────────────────────────────────────────

    public CommentDto toDto(Comment comment) {
        return CommentDto.builder()
                .id(comment.getId())
                .content(comment.getContent())
                .createdAt(comment.getCreatedAt() != null
                        ? comment.getCreatedAt().format(ISO) : null)
                .authorUsername(comment.displayName())
                .status(comment.getStatus() != null ? comment.getStatus().name() : null)
                .build();
    }

    private AdminCommentDto toAdminDto(Comment c) {
        Post post = c.getPost();
        return new AdminCommentDto(
                c.getId(),
                c.getContent(),
                c.getCreatedAt() != null ? c.getCreatedAt().format(ISO) : null,
                c.displayName(),
                c.getAuthorEmail(),
                c.getAuthor() != null,
                c.getStatus().name(),
                post.getId(),
                post.getTitle(),
                post.getSlug());
    }
}
