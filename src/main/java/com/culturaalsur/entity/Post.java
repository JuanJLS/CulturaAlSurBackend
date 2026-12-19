package com.culturaalsur.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
@Entity
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "post")
public class Post {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 200)
    private String title;

    // URL identifier (/post/{slug}); set once from the title and kept when the
    // title changes, so shared links never break.
    @Column(length = 120, unique = true)
    private String slug;

    @Column(columnDefinition = "TEXT")
    private String body;

    // Optional short summary shown on home cards ("abstract" is a Java keyword).
    @Column(name = "abstract_text", length = 500)
    private String abstractText;

    // Optional image shown on home cards; falls back to the first body image.
    @Column(name = "cover_image_url", columnDefinition = "TEXT")
    private String coverImageUrl;

    @Column(length = 50)
    @Builder.Default
    private String category = "general";

    @Column(length = 50)
    private String tag;

    // Photo entries only (null layout = ordinary article): how the page shows the photos.
    @Column(name = "photo_layout", length = 12)
    private String photoLayout;

    @Column(name = "photo_captions", nullable = false)
    @Builder.Default
    private boolean photoCaptions = true;

    @Column(name = "photo_dark", nullable = false)
    @Builder.Default
    private boolean photoDark = false;

    @Column(name = "created_at", nullable = false)
    @Builder.Default
    private Instant createdAt = Instant.now();

    /** DRAFT, or PUBLISHED: public once {@link #publishedAt} has passed (later = scheduled). */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    @Builder.Default
    private PostStatus status = PostStatus.DRAFT;

    /** When the post goes (or went) public; null for drafts never published. */
    @Column(name = "published_at")
    private Instant publishedAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "author_id")
    private AppUser author;

    @OneToMany(mappedBy = "post", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position ASC")
    @Builder.Default
    private List<PostMedia> media = new ArrayList<>();

    @OneToMany(mappedBy = "post", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<Comment> comments = new ArrayList<>();

    @PrePersist
    @PreUpdate
    void touch() {
        updatedAt = Instant.now();
    }

    /** Readers can see it: published, and its publication time has come. */
    public boolean isPublic(Instant now) {
        return status == PostStatus.PUBLISHED && publishedAt != null && !publishedAt.isAfter(now);
    }
}