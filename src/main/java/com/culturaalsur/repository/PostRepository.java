package com.culturaalsur.repository;

import com.culturaalsur.entity.Post;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;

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

    /** Accented letters folded by {@link #search}, and what each becomes (same positions). */
    String ACCENTED = "áàäâãéèëêíìïîóòöôõúùüûñç";
    String FOLDED   = "aaaaaeeeeiiiiooooouuuunc";

    /**
     * Posts whose title or abstract contain the pattern, ignoring case and
     * accents ("imagenes" finds "Imágenes"). {@code pattern} must be lower-case,
     * accent-folded the same way and '!'-escaped (PostService.likePattern).
     */
    @EntityGraph(attributePaths = "author")
    @Query("select p from Post p where"
            + " translate(lower(p.title), '" + ACCENTED + "', '" + FOLDED + "') like :pattern escape '!'"
            + " or translate(lower(p.abstractText), '" + ACCENTED + "', '" + FOLDED + "') like :pattern escape '!'")
    Page<Post> search(@Param("pattern") String pattern, Pageable pageable);

    @EntityGraph(attributePaths = "author")
    List<Post> findByCategoryAndIdNot(String category, Long id, Pageable pageable);

    @EntityGraph(attributePaths = "author")
    List<Post> findByIdNotIn(Collection<Long> ids, Pageable pageable);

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
