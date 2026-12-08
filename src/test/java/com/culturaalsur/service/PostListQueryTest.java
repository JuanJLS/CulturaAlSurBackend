package com.culturaalsur.service;

import com.culturaalsur.dto.PageDto;
import com.culturaalsur.dto.PostSummaryDto;
import com.culturaalsur.entity.AppUser;
import com.culturaalsur.entity.Comment;
import com.culturaalsur.entity.CommentStatus;
import com.culturaalsur.entity.Post;
import com.culturaalsur.entity.PostStatus;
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

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
                .createdAt(at(minutes)).status(PostStatus.PUBLISHED).publishedAt(at(minutes)).build());
    }

    private Instant at(int minutes) {
        return base.plusMinutes(minutes).toInstant(ZoneOffset.UTC);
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
        commentRepository.save(Comment.builder().content("a").post(commented).author(author).status(CommentStatus.APPROVED).build());
        commentRepository.save(Comment.builder().content("b").post(commented).author(author).status(CommentStatus.APPROVED).build());
        // Awaiting moderation: not counted
        commentRepository.save(Comment.builder().content("p").post(commented).authorName("Ana").build());
        postRepository.save(Post.builder().title("Anon").category("x").createdAt(at(0)).status(PostStatus.PUBLISHED).publishedAt(at(0)).build());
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
            commentRepository.save(Comment.builder().content("c").post(p).author(author).status(CommentStatus.APPROVED).build());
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

    // ── Search and related posts ─────────────────────────────────────────────────

    @Test
    void search_matchesTitleOrAbstract_caseInsensitive() {
        post("Cine de verano", "film", 1);
        Post p = post("Otra cosa", "music", 2);
        p.setAbstractText("Un repaso al CINE independiente");
        postRepository.save(p);
        post("Nada que ver", "music", 3);
        flushAndClear();

        PageDto<PostSummaryDto> result = postService.getPosts(null, null, "cine", 0, 12);

        assertThat(result.items()).extracting(PostSummaryDto::getTitle)
                .containsExactly("Otra cosa", "Cine de verano");
    }

    @Test
    void search_ignoresAccents_bothWays() {
        post("Test Imágenes", "film", 1);
        post("Cancion de cuna", "music", 2);
        flushAndClear();

        assertThat(postService.getPosts(null, null, "imagenes", 0, 12).items())
                .extracting(PostSummaryDto::getTitle).containsExactly("Test Imágenes");
        assertThat(postService.getPosts(null, null, "CANCIÓN", 0, 12).items())
                .extracting(PostSummaryDto::getTitle).containsExactly("Cancion de cuna");
    }

    @Test
    void search_treatsLikeWildcardsLiterally() {
        post("100% vinilo", "music", 1);
        post("1000 discos", "music", 2);
        flushAndClear();

        assertThat(postService.getPosts(null, null, "100%", 0, 12).items())
                .extracting(PostSummaryDto::getTitle).containsExactly("100% vinilo");
        assertThat(postService.getPosts(null, null, "_", 0, 12).items()).isEmpty();
    }

    @Test
    void related_prefersSameSection_thenNewestOverall() {
        Post current = post("Current", "music", 1);
        post("Music old", "music", 2);
        post("Music new", "music", 3);
        post("Film newest", "film", 9);
        post("Film older", "film", 8);
        flushAndClear();

        assertThat(postService.getRelated(current.getId(), 3)).extracting(PostSummaryDto::getTitle)
                .containsExactly("Music new", "Music old", "Film newest");
    }

    // ── Drafts and scheduled posts ───────────────────────────────────────────────

    @Test
    void draftsAndScheduledPosts_areHiddenFromReaders_butListedForAdmin() {
        Post live = post("Live", "music", 1);
        postRepository.save(Post.builder().title("Draft").category("music").author(author)
                .slug("draft").status(PostStatus.DRAFT).build());
        postRepository.save(Post.builder().title("Scheduled").category("music").author(author)
                .slug("scheduled").status(PostStatus.PUBLISHED)
                .publishedAt(Instant.now().plusSeconds(3600)).build());
        flushAndClear();

        assertThat(postService.getPosts(null, null, 0, 10).items()).extracting(PostSummaryDto::getTitle)
                .containsExactly("Live");
        assertThat(postService.getPosts("music", null, 0, 10).items()).hasSize(1);
        assertThat(postService.getPosts(null, null, "d", 0, 10).items()).isEmpty();
        assertThat(postService.getRelated(live.getId(), 3)).isEmpty();
        assertThatThrownBy(() -> postService.getPostBySlug("draft", false))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
        assertThatThrownBy(() -> postService.getPostBySlug("scheduled", false))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class);

        assertThat(postService.getPostBySlug("draft", true).getStatus()).isEqualTo("DRAFT");
        assertThat(postService.getPostBySlug("scheduled", true).getStatus()).isEqualTo("SCHEDULED");
        assertThat(postService.getAllPostsForAdmin(0, 10).items()).extracting(PostSummaryDto::getStatus)
                .containsExactlyInAnyOrder("PUBLISHED", "DRAFT", "SCHEDULED");
    }

    @Test
    void createAndUpdate_setPublication_andSanitizeBody() {
        var draft = postService.createPost(new com.culturaalsur.dto.CreatePostRequest(
                "Mi borrador", "<p onclick=\"x()\">Hola<script>alert(1)</script></p>", null, null,
                "music", null, null, "DRAFT", null), author.getUsername());
        assertThat(draft.getStatus()).isEqualTo("DRAFT");
        assertThat(draft.getPublishedAt()).isNull();
        assertThat(draft.getBody()).isEqualTo("<p>Hola</p>");

        var published = postService.updatePost(draft.getId(), new com.culturaalsur.dto.CreatePostRequest(
                "Mi borrador", "<p>Hola</p>", null, null, "music", null, null, "PUBLISHED", null));
        assertThat(published.getStatus()).isEqualTo("PUBLISHED");
        assertThat(published.getPublishedAt()).isNotNull();

        Instant later = Instant.now().plusSeconds(86_400);
        var scheduled = postService.updatePost(draft.getId(), new com.culturaalsur.dto.CreatePostRequest(
                "Mi borrador", "<p>Hola</p>", null, null, "music", null, null, "PUBLISHED", later));
        assertThat(scheduled.getStatus()).isEqualTo("SCHEDULED");
        assertThat(scheduled.getPublishedAt()).isEqualTo(later.toString());
    }

    @Test
    void deletePost_removesItWithItsComments() {
        Post p = post("To delete", "x", 1);
        commentRepository.save(Comment.builder().content("c").post(p).author(author).status(CommentStatus.APPROVED).build());
        flushAndClear();

        postService.deletePost(p.getId());
        flushAndClear();

        assertThat(postRepository.existsById(p.getId())).isFalse();
        assertThat(commentRepository.count()).isZero();
    }
}
