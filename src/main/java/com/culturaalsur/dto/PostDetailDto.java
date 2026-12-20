package com.culturaalsur.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

// PostDetailDto.java
// Used in the single-post endpoint — every field the detail page needs.
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PostDetailDto {
    private Long id;
    private String slug;             // URL identifier: /post/{slug}
    private String title;
    private String body;
    private String abstractText;
    private String coverImageUrl;
    private String category;
    private String tag;
    private String createdAt;        // ISO-8601 instant (UTC), e.g. 2026-12-08T11:39:11Z
    private String publishedAt;      // when it went (or goes) public; null for unpublished drafts
    private String updatedAt;        // last edit
    private String status;           // DRAFT, PUBLISHED or SCHEDULED (published, in the future)
    private String authorUsername;
    private int readingMinutes;      // estimated reading time
    private List<PostMediaDto> media;
    private PhotoSettings photo;      // photo entries only, else null
    private List<CommentDto> comments;
}
