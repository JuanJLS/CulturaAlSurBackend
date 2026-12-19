package com.culturaalsur.service;

import com.culturaalsur.dto.PageDto;
import com.culturaalsur.dto.PhotoDto;
import com.culturaalsur.dto.PostSummaryDto;
import com.culturaalsur.entity.AppUser;
import com.culturaalsur.entity.Comment;
import com.culturaalsur.entity.CommentStatus;
import com.culturaalsur.entity.Post;
import com.culturaalsur.entity.PostStatus;
import com.culturaalsur.entity.SiteSection;
import com.culturaalsur.repository.SiteSectionRepository;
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
import java.util.List;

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
    @Autowired private SiteSectionRepository sectionRepository;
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

    private List<String> found(String query) {
        return postService.getPosts(null, null, query, 0, 12).items().stream()
                .map(PostSummaryDto::getTitle).toList();
    }

    @Test
    void search_coversTitleTagSectionAbstractAndBody_byRelevance() {
        sectionRepository.deleteAll();
        sectionRepository.save(SiteSection.builder().slug("film").nameEs("Cine").nameEn("Film").build());
        post("Cine de verano", "music", 1);
        post("Por etiqueta", "music", 2).setTag("cine");
        post("Por sección", "film", 3);
        post("Por resumen", "music", 4).setAbstractText("Un repaso al CINE independiente");
        post("Por cuerpo", "music", 5).setBody("<p>Fui al <em>cine</em></p>");
        post("Nada que ver", "music", 6);
        flushAndClear();

        assertThat(found("cine")).containsExactly(
                "Cine de verano", "Por etiqueta", "Por sección", "Por resumen", "Por cuerpo");
    }

    @Test
    void search_ignoresAccents_typos_andWordOrder() {
        post("Test Imágenes", "x", 1);
        post("Canción de cuna", "x", 2);
        flushAndClear();

        assertThat(found("imagenes")).containsExactly("Test Imágenes");
        assertThat(found("CANCION")).containsExactly("Canción de cuna");
        assertThat(found("imgaenes")).containsExactly("Test Imágenes");
        assertThat(found("cuna inexistente cancion")).containsExactly("Canción de cuna");
    }

    @Test
    void search_withoutMatches_suggestsLatestPosts() {
        post("Uno", "x", 1);
        post("Dos", "x", 2);
        flushAndClear();

        var result = postService.getPosts(null, null, "zzzzzz", 3, 12);

        assertThat(result.suggestions()).isTrue();
        assertThat(result.page()).isZero();
        assertThat(result.items()).extracting(PostSummaryDto::getTitle).containsExactly("Dos", "Uno");
        assertThat(postService.getPosts(null, null, "uno", 0, 12).suggestions()).isFalse();
    }

    @Test
    void search_paginatesInRelevanceOrder() {
        post("Disco uno", "x", 1);
        post("Disco dos", "x", 2);
        post("Otro", "x", 3).setTag("disco");
        flushAndClear();

        var second = postService.getPosts(null, null, "disco", 1, 2);

        assertThat(second.items()).extracting(PostSummaryDto::getTitle).containsExactly("Otro");
        assertThat(second.totalItems()).isEqualTo(3);
        assertThat(second.totalPages()).isEqualTo(2);
    }

    @Test
    void photos_comeFromPublicPostsOfTheSection_withCaptions() {
        Post p = post("Álbum", "fotografia", 2);
        p.setBody("<figure class=\"cas-figure\"><img src=\"/media/a.jpg\"><figcaption>Mar &amp; cielo</figcaption></figure>"
                + "<p>x<img src=\"https://e.org/b.jpg?w&#61;1\"><img src=\"data:image/png;base64,AAAA\"></p>");
        p.setCoverImageUrl("/media/cover.jpg");
        image(p, "/media/a.jpg", 0);
        p.getMedia().add(PostMedia.builder().post(p).url("/media/c.jpg").mediaType("IMAGE").position(-1).build());
        post("Solo portada", "fotografia", 1).setCoverImageUrl("/media/solo.jpg");
        post("Otra sección", "music", 3).setCoverImageUrl("/media/no.jpg");
        postRepository.save(Post.builder().title("Borrador").category("fotografia").coverImageUrl("/media/draft.jpg")
                .status(PostStatus.DRAFT).build());
        flushAndClear();

        var result = postService.getPhotos("fotografia", 0, 12);

        assertThat(result.items()).extracting(PhotoDto::url).containsExactly(
                "/media/a.jpg", "https://e.org/b.jpg?w=1", "/media/c.jpg", "/media/solo.jpg");
        assertThat(result.items().get(0).caption()).isEqualTo("Mar & cielo");
        assertThat(result.totalItems()).isEqualTo(2);
    }

    @Test
    void photoEntry_keepsItsSettingsAndPhotos_andCanBeEdited() {
        var photos = List.of(
                com.culturaalsur.dto.PostMediaDto.builder().url("/media/b.jpg").mediaType("IMAGE").position(1).caption("Dos").build(),
                com.culturaalsur.dto.PostMediaDto.builder().url("/media/a.jpg").mediaType("IMAGE").position(0).build());
        var created = postService.createPost(new com.culturaalsur.dto.CreatePostRequest("Álbum", "Intro", null, null,
                "fotografia", null, photos, "PUBLISHED", null,
                new com.culturaalsur.dto.PhotoSettings("GRID", false, true)), author.getUsername());
        flushAndClear();

        assertThat(postService.getPost(created.getId(), false).getPhoto())
                .isEqualTo(new com.culturaalsur.dto.PhotoSettings("GRID", false, true));
        assertThat(postService.getPhotos("fotografia", 0, 12).items()).extracting(PhotoDto::url)
                .containsExactlyInAnyOrder("/media/a.jpg", "/media/b.jpg");

        var article = postService.updatePost(created.getId(), new com.culturaalsur.dto.CreatePostRequest(
                "Álbum", "Intro", null, null, "fotografia", null, photos, "PUBLISHED", null));
        assertThat(article.getPhoto()).isNull();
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
        assertThat(found("draft scheduled")).containsExactly("Live");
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
