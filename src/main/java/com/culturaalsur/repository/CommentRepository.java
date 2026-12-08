package com.culturaalsur.repository;

import com.culturaalsur.entity.Comment;
import com.culturaalsur.entity.CommentStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface CommentRepository extends JpaRepository<Comment, Long> {

    @EntityGraph(attributePaths = "author")
    List<Comment> findByPostIdAndStatusOrderByCreatedAtAsc(Long postId, CommentStatus status);

    /** Approved-comment counts of the given posts as (postId, count); posts without any are absent. */
    @Query("select c.post.id, count(c) from Comment c where c.post.id in :postIds"
            + " and c.status = com.culturaalsur.entity.CommentStatus.APPROVED group by c.post.id")
    List<Object[]> countByPostIds(@Param("postIds") Collection<Long> postIds);

    /** Moderation queue / history, with post and author loaded in the same query. */
    @EntityGraph(attributePaths = {"post", "author"})
    Page<Comment> findByStatus(CommentStatus status, Pageable pageable);

    long countByStatus(CommentStatus status);
}
