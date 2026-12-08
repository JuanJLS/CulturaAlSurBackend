package com.culturaalsur.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

// PostSummaryDto.java
// Used in the list endpoint — only the fields needed for a card thumbnail.
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PostSummaryDto {
    private Long id;
    private String slug;             // URL identifier: /post/{slug}
    private String title;
    private String abstractText;
    private String category;         // drives ngClass on the Angular card
    private String tag;
    private String createdAt;        // ISO-8601 instant (UTC), e.g. 2026-12-08T11:39:11Z
    private String publishedAt;      // when it went (or goes) public; null for unpublished drafts
    private String updatedAt;        // last edit
    private String status;           // DRAFT, PUBLISHED or SCHEDULED (published, in the future)
    private String authorUsername;
    private String firstImageUrl;    // cover image if set, else first body image
    private int commentCount;
    private int readingMinutes;      // estimated reading time
}
