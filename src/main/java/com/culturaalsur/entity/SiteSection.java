package com.culturaalsur.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * A top-level section of the site (e.g. Filosofía, Fotografía). Its slug is the
 * value stored in {@link Post#getCategory()} for the posts that belong to it.
 */
@Getter
@Setter
@Entity
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "site_section")
public class SiteSection {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 50)
    private String slug;

    @Column(name = "name_es", nullable = false, length = 80)
    private String nameEs;

    @Column(name = "name_en", nullable = false, length = 80)
    private String nameEn;

    /** Short card phrases, one per line. */
    @Column(name = "phrases_es", columnDefinition = "TEXT")
    private String phrasesEs;

    @Column(name = "phrases_en", columnDefinition = "TEXT")
    private String phrasesEn;

    @Column(nullable = false)
    @Builder.Default
    private int position = 0;

    @Column(name = "created_at", nullable = false)
    @Builder.Default
    private LocalDateTime createdAt = LocalDateTime.now();
}
