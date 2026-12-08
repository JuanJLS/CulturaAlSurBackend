package com.culturaalsur.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Entity
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "comment")
public class Comment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    @Column(name = "created_at", nullable = false)
    @Builder.Default
    private Instant createdAt = Instant.now();

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "post_id", nullable = false)
    private Post post;

    /** Account of a logged-in commenter; null for readers commenting without an account. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "author_id")
    private AppUser author;

    /** Display name given by a reader without an account. */
    @Column(name = "author_name", length = 60)
    private String authorName;

    /** Optional contact email of a reader; shown to the admin only, never published. */
    @Column(name = "author_email", length = 254)
    private String authorEmail;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    @Builder.Default
    private CommentStatus status = CommentStatus.PENDING;

    /** Name shown next to the comment. */
    public String displayName() {
        if (author != null) return author.getUsername();
        return authorName != null && !authorName.isBlank() ? authorName : "Anonymous";
    }
}