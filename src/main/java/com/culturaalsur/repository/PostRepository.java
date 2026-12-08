package com.culturaalsur.repository;

import com.culturaalsur.entity.Post;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface PostRepository extends JpaRepository<Post, Long> {

    // Summaries for the list endpoint: author fetched in the same query; media and
    // comment counts are loaded for the whole page in one query each (PostService).
    @EntityGraph(attributePaths = "author")
    Page<Post> findAllBy(Pageable pageable);

    @EntityGraph(attributePaths = "author")
    Page<Post> findByCategory(String category, Pageable pageable);

    @EntityGraph(attributePaths = "author")
    Page<Post> findByTag(String tag, Pageable pageable);

    Optional<Post> findBySlug(String slug);

    /** (slug, createdAt) of every post with a slug, newest first — for the sitemap. */
    @Query("select p.slug, p.createdAt from Post p where p.slug is not null order by p.createdAt desc")
    List<Object[]> findSitemapEntries();

    boolean existsBySlug(String slug);

    boolean existsBySlugAndIdNot(String slug, Long id);

    List<Post> findBySlugIsNull();

    /** Posts that still hold an inline data URL in the body or cover (for the one-off migration). */
    @Query("select p.id from Post p where p.body like '%data:image/%' or p.coverImageUrl like 'data:image/%'")
    List<Long> findIdsWithDataUrls();
}
