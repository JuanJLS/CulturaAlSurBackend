package com.culturaalsur.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/** Body of POST/PUT /api/sections. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SiteSectionRequest {

    /**
     * URL-safe identifier, also used as post.category. Lowercase letters (accents
     * allowed, to match legacy categories such as "música"), digits and single hyphens.
     */
    @NotBlank
    @Size(max = 50)
    @Pattern(regexp = "^[\\p{Ll}\\p{Nd}]+(?:-[\\p{Ll}\\p{Nd}]+)*$",
            message = "must be lowercase letters, digits and single hyphens")
    private String slug;

    @NotBlank
    @Size(max = 80)
    private String nameEs;

    @NotBlank
    @Size(max = 80)
    private String nameEn;

    /** Optional short phrases for the section card; blank entries are dropped. */
    @Size(max = 20)
    private List<@Size(max = 160) String> phrasesEs;

    @Size(max = 20)
    private List<@Size(max = 160) String> phrasesEn;

    /** Convenience constructor for requests without phrases. */
    public SiteSectionRequest(String slug, String nameEs, String nameEn) {
        this(slug, nameEs, nameEn, null, null);
    }
}
