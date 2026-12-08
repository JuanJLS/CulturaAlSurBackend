package com.culturaalsur.repository;

import com.culturaalsur.entity.PostMedia;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface PostMediaRepository extends JpaRepository<PostMedia, Long> {

    /** Image URLs of the given posts as (postId, url), in each post's display order. */
    @Query("select m.post.id, m.url from PostMedia m where m.post.id in :postIds and m.mediaType = 'IMAGE' "
            + "order by m.post.id, m.position, m.id")
    List<Object[]> findImageUrlsByPostIds(@Param("postIds") Collection<Long> postIds);

    /** Media rows whose URL is still an inline data URL (for the one-off migration). */
    List<PostMedia> findByUrlStartingWith(String prefix);
}
