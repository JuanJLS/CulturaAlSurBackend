package com.culturaalsur.service;

import com.culturaalsur.dto.PageDto;
import com.culturaalsur.dto.PostSummaryDto;
import com.culturaalsur.entity.AppUser;
import com.culturaalsur.entity.Comment;
import com.culturaalsur.entity.Post;
import com.culturaalsur.entity.PostMedia;
import com.culturaalsur.repository.AppUserRepository;
import com.culturaalsur.repository.CommentRepository;
import com.culturaalsur.repository.PostRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/** The paginated post list against a real (H2) database, including how many queries it runs. */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class PostListQueryTest {

    @Autowired private PostService postService;
    @Autowired private PostRepository postRepository;
    @Autowired private AppUserRepository userRepository;
    @Autowired private CommentRepository commentRepository;
    @Autowired private EntityManager em;
    @Autowired private EntityManagerFactory emf;

    private AppUser author;
    private final LocalDateTime base = LocalDateTime.of(2026, 1, 1, 12, 0);

    @BeforeEach
    void setUp() {
        commentRepository.deleteAll();
        postRepository.deleteAll();
        author = userRepository.save(AppUser.builder()
                .username("list-author").email("list@example.com").password("x").build());
    }

    private Post post(String title, String category, int minutes) {
        return postRepository.save(Post.builder()
                .title(title).body("b").category(category).author(author)
                .createdAt(base.plusMinutes(minutes)).build());
    }

    private void image(Post post, String url, int position) {
        post.getMedia().add(PostMedia.builder().post(post).url(url).mediaType("IMAGE").position(position).build());
        postRepository.save(post);
    }

    private void flushAndClear() {
        em.flush();
        em.clear();
    }

    @Test
    void newestFirst_paginated_withTotals() {
        for (int i = 0; i < 5; i++) post("P" + i, "music", i);
        flushAndClear();

        PageDto<PostSummaryDto> first = postService.getPosts(null, null, 0, 2);
        PageDto<PostSummaryDto> last = postService.getPosts(null, null, 2, 2);

        assertThat(first.items()).extracting(PostSummaryDto::getTitle).containsExactly("P4", "P3");
        assertThat(first.totalItems()).isEqualTo(5);
        assertThat(first.totalPages()).isEqualTo(3);
        assertThat(last.items()).extracting(PostSummaryDto::getTitle).containsExactly("P0");
    }

    @Test
    void sizeIsClampedAndNegativePageIsFirst() {
        post("Only", "music", 0);
        flushAndClear();

        PageDto<PostSummaryDto> page = postService.getPosts(null, null, -3, 10_000);

        assertThat(page.page()).isZero();
        assertThat(page.size()).isEqualTo(PostService.MAX_PAGE_SIZE);
    }

    @Test
    void filterByCategory_thenTag_categoryWins() {
        Post music = post("Music", "music", 0);
        music.setTag("featured");
        post("Books", "books", 1);
        Post other = post("Other", "books", 2);
        other.setTag("featured");
        flushAndClear();

        assertThat(postService.getPosts("music", null, 0, 10).items())
                .extracting(PostSummaryDto::getTitle).containsExactly("Music");
        assertThat(postService.getPosts(null, "featured", 0, 10).items())
                .extracting(PostSummaryDto::getTitle).containsExactly("Other", "Music");
        assertThat(postService.getPosts("music", "featured", 0, 10).items())
                .extracting(PostSummaryDto::getTitle).containsExactly("Music");
    }

    @Test
    void cardImage_coverFirst_elseFirstBodyImage_videosIgnored() {
        Post withCover = post("Cover", "x", 0);
        withCover.setCoverImageUrl("/media/cover.jpg");
        image(withCover, "/media/body.jpg", 0);

        Post bodyOnly = post("Body", "x", 1);
        image(bodyOnly, "/media/second.jpg", 2);
        image(bodyOnly, "/media/first.jpg", 1);
        bodyOnly.getMedia().add(PostMedia.builder().post(bodyOnly).url("https://v/clip.mp4").mediaType("VIDEO").position(0).build());

        Post videoOnly = post("Video", "x", 2);
        videoOnly.getMedia().add(PostMedia.builder().post(videoOnly).url("https://v/clip.mp4").mediaType("VIDEO").position(0).build());
        flushAndClear();

        var items = postService.getPosts(null, null, 0, 10).items();

        assertThat(items).extracting(PostSummaryDto::getTitle, PostSummaryDto::getFirstImageUrl).containsExactly(
                org.assertj.core.groups.Tuple.tuple("Video", null),
                org.assertj.core.groups.Tuple.tuple("Body", "/media/first.jpg"),
                org.assertj.core.groups.Tuple.tuple("Cover", "/media/cover.jpg"));
    }

    @Test
    void commentCounts_andAnonymousAuthor() {
        Post commented = post("Commented", "x", 1);
        commentRepository.save(Comment.builder().content("a").post(commented).author(author).build());
        commentRepository.save(Comment.builder().content("b").post(commented).author(author).build());
        postRepository.save(Post.builder().title("Anon").category("x").createdAt(base).build());
        flushAndClear();

        var items = postService.getPosts(null, null, 0, 10).items();

        assertThat(items.get(0).getCommentCount()).isEqualTo(2);
        assertThat(items.get(1).getCommentCount()).isZero();
        assertThat(items.get(1).getAuthorUsername()).isEqualTo("Anonymous");
    }

    @Test
    void fixedNumberOfQueries_noMatterHowManyPosts() {
        for (int i = 0; i < 8; i++) {
            Post p = post("P" + i, "music", i);
            image(p, "/media/p" + i + ".jpg", 0);
            commentRepository.save(Comment.builder().content("c").post(p).author(author).build());
        }
        flushAndClear();

        Statistics stats = emf.unwrap(SessionFactory.class).getStatistics();
        stats.setStatisticsEnabled(true);
        stats.clear();

        postService.getPosts(null, null, 0, 8);

        // posts+authors, count, image URLs, comment counts
        assertThat(stats.getPrepareStatementCount()).isLessThanOrEqualTo(4);
        stats.setStatisticsEnabled(false);
    }
}
