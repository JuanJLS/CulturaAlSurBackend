package com.culturaalsur.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class CreatePostRequest {
    @NotBlank
    private String title;

    private String body;

    // Optional — short summary for home cards.
    @Size(max = 500)
    private String abstractText;

    // Optional — image for home cards (data URL or remote URL).
    private String coverImageUrl;

    // Optional — defaults to "general" in the service if left blank.
    private String category;

    // Optional — a post does not need to be tagged at creation time.
    private String tag;

    private List<PostMediaDto> media;

    /** Convenience constructor for requests without abstract or card image. */
    public CreatePostRequest(String title, String body, String category, String tag,
                             List<PostMediaDto> media) {
        this(title, body, null, null, category, tag, media);
    }
}
