package com.culturaalsur.dto;

/** A comment as the moderation screen sees it: with the reader's email and the post it belongs to. */
public record AdminCommentDto(
        Long id,
        String content,
        String createdAt,
        String authorName,
        String authorEmail,
        boolean registeredAuthor,
        String status,
        Long postId,
        String postTitle,
        String postSlug) {
}
