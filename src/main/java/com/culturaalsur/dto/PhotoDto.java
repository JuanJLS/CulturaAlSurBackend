package com.culturaalsur.dto;

/** One photo of a public post, for a section's gallery. */
public record PhotoDto(String url, String caption, Long postId, String postSlug, String postTitle) {
}
