package com.culturaalsur.service;

import com.culturaalsur.dto.CreatePostRequest;
import com.culturaalsur.dto.PostDetailDto;
import com.culturaalsur.entity.AppUser;
import com.culturaalsur.entity.Post;
import com.culturaalsur.repository.AppUserRepository;
import com.culturaalsur.repository.CommentRepository;
import com.culturaalsur.repository.PostRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class PostSlugTest {

    @Autowired private PostService postService;
    @Autowired private PostRepository postRepository;
    @Autowired private CommentRepository commentRepository;
    @Autowired private AppUserRepository userRepository;
    @Autowired private PostSlugBackfill backfill;

    @BeforeEach
    void setUp() {
        commentRepository.deleteAll();
        postRepository.deleteAll();
        userRepository.save(AppUser.builder().username("slug-author").email("slug@example.com").password("x").build());
    }

    private PostDetailDto create(String title) {
        return postService.createPost(new CreatePostRequest(title, "b", "general", null, null), "slug-author");
    }

    @Test
    void createdPosts_getUniqueSlugs_andCanBeReadBySlug() {
        PostDetailDto first = create("Música del Sur");
        PostDetailDto second = create("Música del sur");

        assertThat(first.getSlug()).isEqualTo("musica-del-sur");
        assertThat(second.getSlug()).isEqualTo("musica-del-sur-2");
        assertThat(postService.getPostBySlug("musica-del-sur-2", true).getId()).isEqualTo(second.getId());
    }

    @Test
    void renamingAPost_keepsItsSlug() {
        PostDetailDto post = create("Título original");

        PostDetailDto renamed = postService.updatePost(post.getId(),
                new CreatePostRequest("Título nuevo", "b", "general", null, null));

        assertThat(renamed.getSlug()).isEqualTo("titulo-original");
    }

    @Test
    void unknownSlug_is404() {
        assertThatThrownBy(() -> postService.getPostBySlug("nope", true))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("404");
    }

    @Test
    void backfill_givesOldPostsASlug() {
        Post old = postRepository.save(Post.builder().title("Entrada antigua").category("x").build());

        backfill.run(null);

        assertThat(postRepository.findById(old.getId()).orElseThrow().getSlug()).isEqualTo("entrada-antigua");
    }
}
