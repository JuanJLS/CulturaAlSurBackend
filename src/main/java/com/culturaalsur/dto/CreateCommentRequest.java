package com.culturaalsur.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class CreateCommentRequest {
    @NotBlank
    @Size(max = 2000)
    private String content;

    /** Display name; required when commenting without an account (checked in CommentService). */
    @Size(max = 60)
    private String authorName;

    /** Optional, for the admin to reply privately; never published. */
    @Email
    @Size(max = 254)
    private String authorEmail;

    /**
     * Honeypot: a form field hidden from people. Bots that fill in every field
     * give themselves away; their comment is silently dropped.
     */
    @Size(max = 500)
    private String website;

    public CreateCommentRequest(String content) {
        this.content = content;
    }
}
