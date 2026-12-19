package com.culturaalsur.repository;

import com.culturaalsur.entity.Post;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Posts. The reader-facing queries (those taking {@code now}) return only
 * public posts: PUBLISHED with a publication time that has passed. Drafts and
 * scheduled posts are reached only through the admin queries and findById.
 */
public interface PostRepository extends JpaRepository<Post, Long> {

    /** JPQL condition for "readers can see p" ({@code :now} = the current instant). */
    String PUBLIC = " p.status = com.culturaalsur.entity.PostStatus.PUBLISHED"
            + " and p.publishedAt is not null and p.publishedAt <= :now ";

    // Summaries for the list endpoint: author fetched in the same query; media and
    // comment counts are loaded for the whole page in one query each (PostService).
    @EntityGraph(attributePaths = "author")
    @Query("select p from Post p where" + PUBLIC)
    Page<Post> findPublic(@Param("now") Instant now, Pageable pageable);

    @EntityGraph(attributePaths = "author")
    @Query("select p from Post p where" + PUBLIC + "and p.category = :category")
    Page<Post> findPublicByCategory(@Param("category") String category, @Param("now") Instant now, Pageable pageable);

    @EntityGraph(attributePaths = "author")
    @Query("select p from Post p where" + PUBLIC + "and p.tag = :tag")
    Page<Post> findPublicByTag(@Param("tag") String tag, @Param("now") Instant now, Pageable pageable);

    /** Every post whatever its status, for the admin list. */
    @EntityGraph(attributePaths = "author")
    Page<Post> findAllBy(Pageable pageable);

    /** The text of a post that a search looks at. */
    record SearchCandidate(Long id, String title, String tag, String category, String abstractText, String body) {
    }

    /** Every public post's searchable text, newest first (ranked by SearchRanker). */
    @Query("select new com.culturaalsur.repository.PostRepository$SearchCandidate("
            + "p.id, p.title, p.tag, p.category, p.abstractText, p.body) from Post p where" + PUBLIC
            + "order by p.publishedAt desc, p.id desc")
    List<SearchCandidate> findSearchCandidates(@Param("now") Instant now);

    @EntityGraph(attributePaths = "author")
    List<Post> findByIdIn(Collection<Long> ids);

    @EntityGraph(attributePaths = "author")
    @Query("select p from Post p where" + PUBLIC + "and p.category = :category and p.id <> :id")
    List<Post> findPublicByCategoryAndIdNot(@Param("category") String category, @Param("id") Long id,
                                            @Param("now") Instant now, Pageable pageable);

    @EntityGraph(attributePaths = "author")
    @Query("select p from Post p where" + PUBLIC + "and p.id not in :ids")
    List<Post> findPublicByIdNotIn(@Param("ids") Collection<Long> ids, @Param("now") Instant now, Pageable pageable);

    Optional<Post> findBySlug(String slug);

    /** (slug, last change) of every public post with a slug, newest first — for the sitemap. */
    @Query("select p.slug, coalesce(p.updatedAt, p.publishedAt) from Post p where" + PUBLIC
            + "and p.slug is not null order by p.publishedAt desc")
    List<Object[]> findSitemapEntries(@Param("now") Instant now);

    boolean existsBySlug(String slug);

    boolean existsBySlugAndIdNot(String slug, Long id);

    List<Post> findBySlugIsNull();

    /** Posts that still hold an inline data URL in the body or cover (for the one-off migration). */
    @Query("select p.id from Post p where p.body like '%data:image/%' or p.coverImageUrl like 'data:image/%'")
    List<Long> findIdsWithDataUrls();
}
