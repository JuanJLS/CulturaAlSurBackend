package com.culturaalsur.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class CreatePostRequest {
    @NotBlank
    @Size(max = 200)
    private String title;

    private String body;

    // Optional — short summary for home cards.
    @Size(max = 500)
    private String abstractText;

    // Optional — image for home cards (uploaded /media/ URL or remote URL).
    @Pattern(regexp = PostMediaDto.SAFE_IMAGE_URL, message = "must be an uploaded image, an http(s) URL or an image data URL")
    private String coverImageUrl;

    // Optional — defaults to "general" in the service if left blank.
    @Size(max = 50)
    private String category;

    // Optional — a post does not need to be tagged at creation time.
    @Size(max = 50)
    private String tag;

    @Valid
    @Size(max = 100)
    private List<PostMediaDto> media;

    // DRAFT or PUBLISHED; omitted = PUBLISHED (what the API did before drafts existed).
    @Pattern(regexp = "DRAFT|PUBLISHED")
    private String status;

    // Optional publication time; in the future = scheduled. Omitted when publishing
    // = now (or the time it was first published, when editing).
    private Instant publishedAt;

    // Present for photo entries only.
    @Valid
    private PhotoSettings photo;

    /** An ordinary article. */
    public CreatePostRequest(String title, String body, String abstractText, String coverImageUrl, String category,
                             String tag, List<PostMediaDto> media, String status, Instant publishedAt) {
        this(title, body, abstractText, coverImageUrl, category, tag, media, status, publishedAt, null);
    }

    /** Convenience constructor for requests without abstract or card image. */
    public CreatePostRequest(String title, String body, String category, String tag,
                             List<PostMediaDto> media) {
        this(title, body, null, null, category, tag, media, null, null);
    }
}
