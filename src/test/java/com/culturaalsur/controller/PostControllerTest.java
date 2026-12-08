package com.culturaalsur.controller;

import com.culturaalsur.dto.*;
import com.culturaalsur.entity.CommentStatus;
import com.culturaalsur.service.CommentRateLimiter;
import com.culturaalsur.service.CommentService;
import com.culturaalsur.service.PostService;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.filter.ShallowEtagHeaderFilter;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.http.HttpStatus.NOT_FOUND;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(webEnvironment = WebEnvironment.MOCK)
@ActiveProfiles("test")
class PostControllerTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private PostService postService;

    @MockitoBean
    private CommentService commentService;

    @MockitoBean
    private CommentRateLimiter commentRateLimiter;

    @Autowired
    private FilterRegistrationBean<ShallowEtagHeaderFilter> etagFilter;

    private MockMvc mockMvc;

    // ── Sample DTOs ──────────────────────────────────────────────────────────────

    private final PostSummaryDto summaryDto = PostSummaryDto.builder()
            .id(1L).title("Music Review").category("music").tag("featured")
            .createdAt("2024-01-15T10:00:00").authorUsername("juanjls")
            .commentCount(0).build();

    private final PostDetailDto detailDto = PostDetailDto.builder()
            .id(1L).title("Music Review").body("Great album").category("music")
            .tag("featured").createdAt("2024-01-15T10:00:00").authorUsername("juanjls")
            .media(List.of()).comments(List.of()).build();

    private final CommentDto commentDto = CommentDto.builder()
            .id(5L).content("Nice post!").authorUsername("juanjls")
            .createdAt("2024-01-16T08:00:00").build();

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();
    }

    // ── GET /api/posts ────────────────────────────────────────────────────────────

    private static PageDto<PostSummaryDto> page(List<PostSummaryDto> items) {
        return new PageDto<>(items, 0, 12, items.size(), items.isEmpty() ? 0 : 1);
    }

    @Test
    void getPosts_noFilter_returns200WithPage() throws Exception {
        when(postService.getPosts(isNull(), isNull(), isNull(), eq(0), eq(12))).thenReturn(page(List.of(summaryDto)));

        mockMvc.perform(get("/api/posts"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.items[0].title").value("Music Review"))
                .andExpect(jsonPath("$.items[0].category").value("music"))
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.page").value(0));
    }

    @Test
    void getPosts_passesPageAndSize() throws Exception {
        when(postService.getPosts(isNull(), isNull(), isNull(), eq(2), eq(5))).thenReturn(page(List.of()));

        mockMvc.perform(get("/api/posts").param("page", "2").param("size", "5"))
                .andExpect(status().isOk());
    }

    @Test
    void getPosts_filterByCategory_returns200() throws Exception {
        when(postService.getPosts(eq("music"), isNull(), isNull(), eq(0), eq(12))).thenReturn(page(List.of(summaryDto)));

        mockMvc.perform(get("/api/posts").param("category", "music"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].category").value("music"));
    }

    @Test
    void getPosts_filterByTag_returns200() throws Exception {
        when(postService.getPosts(isNull(), eq("featured"), isNull(), eq(0), eq(12))).thenReturn(page(List.of(summaryDto)));

        mockMvc.perform(get("/api/posts").param("tag", "featured"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].tag").value("featured"));
    }

    @Test
    void getPosts_empty_returns200WithEmptyItems() throws Exception {
        when(postService.getPosts(isNull(), isNull(), isNull(), eq(0), eq(12))).thenReturn(page(List.of()));

        mockMvc.perform(get("/api/posts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());
    }

    @Test
    void getPosts_isRevalidatedWithEtag_and304WhenUnchanged() throws Exception {
        when(postService.getPosts(isNull(), isNull(), isNull(), eq(0), eq(12))).thenReturn(page(List.of(summaryDto)));

        // MockMvc only runs servlet filters it is given: add the app's ETag filter.
        MockMvc withEtags = MockMvcBuilders.webAppContextSetup(context)
                .addFilter(etagFilter.getFilter(), "/api/posts")
                .apply(springSecurity())
                .build();

        String etag = withEtags.perform(get("/api/posts"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-cache"))
                .andExpect(header().exists("ETag"))
                .andReturn().getResponse().getHeader("ETag");

        withEtags.perform(get("/api/posts").header("If-None-Match", etag))
                .andExpect(status().isNotModified());
    }

    // ── GET /api/posts/{id} ───────────────────────────────────────────────────────

    @Test
    void getPost_existingId_returns200WithDetail() throws Exception {
        when(postService.getPost(1L, false)).thenReturn(detailDto);

        mockMvc.perform(get("/api/posts/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.title").value("Music Review"))
                .andExpect(jsonPath("$.body").value("Great album"));
    }

    @Test
    void getPost_nonExistingId_returns404() throws Exception {
        when(postService.getPost(99L, false))
                .thenThrow(new ResponseStatusException(NOT_FOUND, "Post not found"));

        mockMvc.perform(get("/api/posts/99"))
                .andExpect(status().isNotFound());
    }

    // ── GET /api/posts/{id}/comments ─────────────────────────────────────────────

    @Test
    void getComments_existingPost_returns200WithList() throws Exception {
        when(commentService.getCommentsByPost(1L)).thenReturn(List.of(commentDto));

        mockMvc.perform(get("/api/posts/1/comments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].content").value("Nice post!"))
                .andExpect(jsonPath("$[0].authorUsername").value("juanjls"));
    }

    @Test
    void getComments_nonExistingPost_returns404() throws Exception {
        when(commentService.getCommentsByPost(99L))
                .thenThrow(new ResponseStatusException(NOT_FOUND, "Post not found"));

        mockMvc.perform(get("/api/posts/99/comments"))
                .andExpect(status().isNotFound());
    }

    // ── POST /api/posts/{id}/comments ────────────────────────────────────────────

    @Test
    void addComment_reader_returns201AndPassesNoUsername() throws Exception {
        when(commentRateLimiter.tryAcquire(anyString())).thenReturn(true);
        when(commentService.addComment(eq(1L), any(CreateCommentRequest.class), isNull()))
                .thenReturn(commentDto);
        String body = objectMapper.writeValueAsString(
                new CreateCommentRequest("Hello", "Ana", null, null));

        mockMvc.perform(post("/api/posts/1/comments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated());
    }

    @Test
    void addComment_readerOverRateLimit_returns429() throws Exception {
        when(commentRateLimiter.tryAcquire(anyString())).thenReturn(false);
        String body = objectMapper.writeValueAsString(
                new CreateCommentRequest("Hello", "Ana", null, null));

        mockMvc.perform(post("/api/posts/1/comments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void addComment_invalidEmail_returns400() throws Exception {
        when(commentRateLimiter.tryAcquire(anyString())).thenReturn(true);
        String body = objectMapper.writeValueAsString(
                new CreateCommentRequest("Hello", "Ana", "not-an-email", null));

        mockMvc.perform(post("/api/posts/1/comments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());
    }

    @Test
    void getPosts_search_passesQuery() throws Exception {
        when(postService.getPosts(isNull(), isNull(), eq("cine"), eq(0), eq(12))).thenReturn(page(List.of(summaryDto)));

        mockMvc.perform(get("/api/posts").param("q", "cine"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(1));
    }

    @Test
    void getRelated_returns200() throws Exception {
        when(postService.getRelated(1L, 3)).thenReturn(List.of(summaryDto));

        mockMvc.perform(get("/api/posts/1/related"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(1));
    }

    // ── /api/admin/comments ─────────────────────────────────────────────────────

    @Test
    void moderation_anonymous_returns401() throws Exception {
        mockMvc.perform(get("/api/admin/comments")).andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(username = "juanjls")
    void moderation_nonAdmin_returns403() throws Exception {
        mockMvc.perform(get("/api/admin/comments")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void moderation_admin_canApprove() throws Exception {
        when(commentService.setStatus(5L, CommentStatus.APPROVED)).thenReturn(new AdminCommentDto(
                5L, "Hi", null, "Ana", null, false, "APPROVED", 1L, "A post", "a-post"));

        mockMvc.perform(put("/api/admin/comments/5/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"APPROVED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));
    }

    @Test
    @WithMockUser(username = "juanjls")
    void addComment_authenticated_returns201() throws Exception {
        when(commentService.addComment(eq(1L), any(CreateCommentRequest.class), eq("juanjls")))
                .thenReturn(commentDto);

        String body = objectMapper.writeValueAsString(new CreateCommentRequest("Nice post!"));

        mockMvc.perform(post("/api/posts/1/comments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.content").value("Nice post!"));
    }

    @Test
    @WithMockUser(username = "juanjls")
    void addComment_blankContent_returns400() throws Exception {
        String body = objectMapper.writeValueAsString(new CreateCommentRequest(""));

        mockMvc.perform(post("/api/posts/1/comments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());
    }

    // ── POST /api/posts ───────────────────────────────────────────────────────────

    @Test
    void createPost_notAuthenticated_returns4xx() throws Exception {
        String body = objectMapper.writeValueAsString(
                new CreatePostRequest("Title", "Body", "music", null, null));

        mockMvc.perform(post("/api/posts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().is4xxClientError());
    }

    @Test
    @WithMockUser(username = "juanjls", roles = "USER")
    void createPost_notAdmin_returns403() throws Exception {
        String body = objectMapper.writeValueAsString(
                new CreatePostRequest("Title", "Body", "music", null, null));

        mockMvc.perform(post("/api/posts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void createPost_asAdmin_returns201() throws Exception {
        when(postService.createPost(any(CreatePostRequest.class), eq("admin")))
                .thenReturn(detailDto);

        String body = objectMapper.writeValueAsString(
                new CreatePostRequest("Music Review", "Great album", "music", "featured", null));

        mockMvc.perform(post("/api/posts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("Music Review"));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void createPost_blankTitle_returns400() throws Exception {
        String body = objectMapper.writeValueAsString(
                new CreatePostRequest("", "Body", "music", null, null));

        mockMvc.perform(post("/api/posts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());
    }

    // ── PUT /api/posts/{id} ──────────────────────────────────────────────────────

    @Test
    void updatePost_notAuthenticated_returns401() throws Exception {
        String body = objectMapper.writeValueAsString(
                new CreatePostRequest("Updated", "Body", "music", null, null));

        mockMvc.perform(put("/api/posts/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(username = "juanjls", roles = "USER")
    void updatePost_notAdmin_returns403() throws Exception {
        String body = objectMapper.writeValueAsString(
                new CreatePostRequest("Updated", "Body", "music", null, null));

        mockMvc.perform(put("/api/posts/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void updatePost_asAdmin_returns200() throws Exception {
        PostDetailDto updated = PostDetailDto.builder()
                .id(1L).title("Updated Title").body("Updated body").category("music")
                .tag("featured").createdAt("2024-01-15T10:00:00").authorUsername("admin")
                .media(List.of()).comments(List.of()).build();
        when(postService.updatePost(eq(1L), any(CreatePostRequest.class))).thenReturn(updated);

        String body = objectMapper.writeValueAsString(
                new CreatePostRequest("Updated Title", "Updated body", "music", "featured", null));

        mockMvc.perform(put("/api/posts/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Updated Title"))
                .andExpect(jsonPath("$.body").value("Updated body"));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void updatePost_blankTitle_returns400() throws Exception {
        String body = objectMapper.writeValueAsString(
                new CreatePostRequest("", "Body", "music", null, null));

        mockMvc.perform(put("/api/posts/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void updatePost_nonExistingId_returns404() throws Exception {
        when(postService.updatePost(eq(99L), any(CreatePostRequest.class)))
                .thenThrow(new ResponseStatusException(NOT_FOUND, "Post not found"));

        String body = objectMapper.writeValueAsString(
                new CreatePostRequest("Title", "Body", "music", null, null));

        mockMvc.perform(put("/api/posts/99")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isNotFound());
    }

    // ── Drafts, admin list, delete ───────────────────────────────────────────────

    @Test
    void getPost_anonymous_neverAsksForUnpublished() throws Exception {
        when(postService.getPost(1L, false)).thenReturn(detailDto);
        mockMvc.perform(get("/api/posts/1")).andExpect(status().isOk());
        verify(postService).getPost(1L, false);
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void getPost_admin_seesUnpublished_notCached() throws Exception {
        when(postService.getPost(1L, true)).thenReturn(detailDto);
        mockMvc.perform(get("/api/posts/1"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"));
    }

    @Test
    void adminList_anonymous_returns401() throws Exception {
        mockMvc.perform(get("/api/posts/admin")).andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(username = "juanjls")
    void adminList_nonAdmin_returns403() throws Exception {
        mockMvc.perform(get("/api/posts/admin")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void adminList_admin_returns200() throws Exception {
        when(postService.getAllPostsForAdmin(0, 50)).thenReturn(new PageDto<>(List.of(), 0, 50, 0, 0));
        mockMvc.perform(get("/api/posts/admin")).andExpect(status().isOk());
    }

    @Test
    void deletePost_anonymous_returns401() throws Exception {
        mockMvc.perform(delete("/api/posts/1")).andExpect(status().isUnauthorized());
        verify(postService, never()).deletePost(any());
    }

    @Test
    @WithMockUser(username = "juanjls")
    void deletePost_nonAdmin_returns403() throws Exception {
        mockMvc.perform(delete("/api/posts/1")).andExpect(status().isForbidden());
        verify(postService, never()).deletePost(any());
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void deletePost_admin_returns204() throws Exception {
        mockMvc.perform(delete("/api/posts/1")).andExpect(status().isNoContent());
        verify(postService).deletePost(1L);
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void deletePost_missing_returnsProblemDetail404() throws Exception {
        org.mockito.Mockito.doThrow(new ResponseStatusException(NOT_FOUND, "Post not found"))
                .when(postService).deletePost(99L);
        mockMvc.perform(delete("/api/posts/99"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.detail").value("Post not found"));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void unexpectedError_returnsGeneric500_withoutInternals() throws Exception {
        when(postService.getPost(1L, true)).thenThrow(new IllegalStateException("secret SQL detail"));
        mockMvc.perform(get("/api/posts/1"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.detail").value("Something went wrong on our side."))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("secret"))));
    }
}
