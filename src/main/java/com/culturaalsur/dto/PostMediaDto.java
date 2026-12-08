package com.culturaalsur.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PostMediaDto {

    /**
     * Only uploaded files (/media/…), http(s) URLs and base64 image data URLs may
     * be stored, so a media URL can never be a javascript:, vbscript: or
     * text/html data: URL. Data URLs are still accepted for older clients, but
     * the 2 MB request limit keeps them small; the editor uploads images instead.
     */
    public static final String SAFE_IMAGE_URL =
            "(?s)(?:/media/[A-Za-z0-9_-]+\\.(?:jpg|png|gif)"
            + "|(?:https?://|data:image/(?:png|jpe?g|gif|webp|avif|bmp|svg\\+xml);base64,).*)";

    @NotBlank
    @Pattern(regexp = SAFE_IMAGE_URL, message = "must be an uploaded image, an http(s) URL or an image data URL")
    private String url;

    @Pattern(regexp = "IMAGE|VIDEO")
    private String mediaType;   // "IMAGE" or "VIDEO"

    private int position;

    @Pattern(regexp = "small|medium|large")
    private String sizeHint;

    @Pattern(regexp = "none|left|right|center")
    private String align;

    @Size(max = 300)
    private String caption;
}
