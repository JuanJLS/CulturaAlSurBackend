package com.culturaalsur.service;

import com.culturaalsur.dto.CommentDto;
import com.culturaalsur.dto.CreateCommentRequest;
import com.culturaalsur.entity.AppUser;
import com.culturaalsur.entity.Comment;
import com.culturaalsur.entity.CommentStatus;
import com.culturaalsur.entity.Post;
import com.culturaalsur.repository.AppUserRepository;
import com.culturaalsur.repository.CommentRepository;
import com.culturaalsur.repository.PostRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CommentServiceTest {

    @Mock
    private CommentRepository commentRepository;

    @Mock
    private PostRepository postRepository;

    @Mock
    private AppUserRepository userRepository;

    @InjectMocks
    private CommentService commentService;

    // ── Helpers ──────────────────────────────────────────────────────────────────

    private AppUser author() {
        return AppUser.builder()
                .username("juanjls")
                .email("juan@example.com")
                .password("hashed")
                .build();
    }

    private Post post() {
        return Post.builder().title("A post").author(author())
                .status(com.culturaalsur.entity.PostStatus.PUBLISHED).publishedAt(Instant.now().minusSeconds(60)).build();
    }

    // ── addComment ────────────────────────────────────────────────────────────────

    @Test
    void addComment_validRequest_returnsDto() {
        AppUser author = author();
        Post post = post();
        when(postRepository.findById(1L)).thenReturn(Optional.of(post));
        when(userRepository.findByUsername("juanjls")).thenReturn(Optional.of(author));

        Comment saved = Comment.builder()
                .id(10L)
                .content("Great post!")
                .post(post)
                .author(author)
                .createdAt(Instant.now())
                .build();
        when(commentRepository.save(any(Comment.class))).thenReturn(saved);

        CommentDto dto = commentService.addComment(1L, new CreateCommentRequest("Great post!"), "juanjls");

        assertThat(dto.getId()).isEqualTo(10L);
        assertThat(dto.getContent()).isEqualTo("Great post!");
        assertThat(dto.getAuthorUsername()).isEqualTo("juanjls");
        assertThat(dto.getCreatedAt()).isNotNull();
    }

    @Test
    void addComment_postNotFound_throwsNotFound() {
        when(postRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                commentService.addComment(99L, new CreateCommentRequest("hi"), "juanjls"))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Post not found");
    }

    @Test
    void addComment_userNotFound_throwsUnauthorized() {
        when(postRepository.findById(1L)).thenReturn(Optional.of(post()));
        when(userRepository.findByUsername("ghost")).thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                commentService.addComment(1L, new CreateCommentRequest("hi"), "ghost"))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("User not found");
    }

    @Test
    void addComment_nullAuthorInSaved_showsAnonymous() {
        Post post = post();
        when(postRepository.findById(1L)).thenReturn(Optional.of(post));
        when(userRepository.findByUsername("juanjls")).thenReturn(Optional.of(author()));

        Comment saved = Comment.builder()
                .id(1L).content("Hi").post(post).author(null)
                .createdAt(Instant.now()).build();
        when(commentRepository.save(any(Comment.class))).thenReturn(saved);

        CommentDto dto = commentService.addComment(1L, new CreateCommentRequest("Hi"), "juanjls");

        assertThat(dto.getAuthorUsername()).isEqualTo("Anonymous");
    }

    // ── getCommentsByPost ─────────────────────────────────────────────────────────

    @Test
    void getCommentsByPost_existingPost_returnsCommentList() {
        AppUser author = author();
        Post post = post();
        when(postRepository.findById(1L)).thenReturn(Optional.of(post()));

        Comment c1 = Comment.builder()
                .id(1L).content("First!").post(post).author(author)
                .createdAt(Instant.now()).build();
        Comment c2 = Comment.builder()
                .id(2L).content("Second!").post(post).author(author)
                .createdAt(Instant.now().plusSeconds(5)).build();
        when(commentRepository.findByPostIdAndStatusOrderByCreatedAtAsc(1L, CommentStatus.APPROVED)).thenReturn(List.of(c1, c2));

        List<CommentDto> result = commentService.getCommentsByPost(1L);

        assertThat(result).hasSize(2);
        assertThat(result.get(0).getContent()).isEqualTo("First!");
        assertThat(result.get(1).getContent()).isEqualTo("Second!");
    }

    @Test
    void getCommentsByPost_emptyComments_returnsEmptyList() {
        when(postRepository.findById(1L)).thenReturn(Optional.of(post()));
        when(commentRepository.findByPostIdAndStatusOrderByCreatedAtAsc(1L, CommentStatus.APPROVED)).thenReturn(List.of());

        assertThat(commentService.getCommentsByPost(1L)).isEmpty();
    }

    @Test
    void getCommentsByPost_nonExistingPost_throwsNotFound() {
        when(postRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> commentService.getCommentsByPost(99L))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Post not found");
    }

    @Test
    void getCommentsByPost_draftPost_throwsNotFound() {
        Post draft = post();
        draft.setStatus(com.culturaalsur.entity.PostStatus.DRAFT);
        when(postRepository.findById(1L)).thenReturn(Optional.of(draft));

        assertThatThrownBy(() -> commentService.getCommentsByPost(1L))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Post not found");
    }

    @Test
    void addComment_scheduledPost_throwsNotFound() {
        Post scheduled = post();
        scheduled.setPublishedAt(Instant.now().plusSeconds(3600));
        when(postRepository.findById(1L)).thenReturn(Optional.of(scheduled));

        assertThatThrownBy(() -> commentService.addComment(1L, readerRequest(null), null))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Post not found");
        verify(commentRepository, never()).save(any());
    }

    // ── Readers without an account ───────────────────────────────────────────────

    private CreateCommentRequest readerRequest(String website) {
        return new CreateCommentRequest(" Lovely piece ", " Ana ", "ana@example.com", website);
    }

    @Test
    void addComment_reader_isQueuedAsPendingWithNameAndEmail() {
        when(postRepository.findById(1L)).thenReturn(Optional.of(post()));
        when(commentRepository.save(any(Comment.class))).thenAnswer(inv -> inv.getArgument(0));

        CommentDto dto = commentService.addComment(1L, readerRequest(null), null);

        ArgumentCaptor<Comment> saved = ArgumentCaptor.forClass(Comment.class);
        verify(commentRepository).save(saved.capture());
        assertThat(saved.getValue().getStatus()).isEqualTo(CommentStatus.PENDING);
        assertThat(saved.getValue().getAuthor()).isNull();
        assertThat(saved.getValue().getAuthorName()).isEqualTo("Ana");
        assertThat(saved.getValue().getAuthorEmail()).isEqualTo("ana@example.com");
        assertThat(saved.getValue().getContent()).isEqualTo("Lovely piece");
        assertThat(dto.getStatus()).isEqualTo("PENDING");
        assertThat(dto.getAuthorUsername()).isEqualTo("Ana");
    }

    @Test
    void addComment_loggedInUser_isApprovedAtOnce() {
        when(postRepository.findById(1L)).thenReturn(Optional.of(post()));
        when(userRepository.findByUsername("juanjls")).thenReturn(Optional.of(author()));
        when(commentRepository.save(any(Comment.class))).thenAnswer(inv -> inv.getArgument(0));

        CommentDto dto = commentService.addComment(1L, new CreateCommentRequest("Hi there"), "juanjls");

        assertThat(dto.getStatus()).isEqualTo("APPROVED");
    }

    @Test
    void addComment_readerWithoutName_isRejected() {
        when(postRepository.findById(1L)).thenReturn(Optional.of(post()));

        assertThatThrownBy(() -> commentService.addComment(1L, new CreateCommentRequest("Hi there"), null))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("name is required");
    }

    @Test
    void addComment_honeypotFilled_isDroppedSilently() {
        when(postRepository.findById(1L)).thenReturn(Optional.of(post()));

        CommentDto dto = commentService.addComment(1L, readerRequest("http://spam.example"), null);

        verify(commentRepository, never()).save(any());
        assertThat(dto.getStatus()).isEqualTo("PENDING");
    }

    // ── Moderation ──────────────────────────────────────────────────────────────

    @Test
    void setStatus_approvesComment() {
        Comment pending = Comment.builder().id(5L).content("Hi").post(post())
                .authorName("Ana").createdAt(Instant.now()).build();
        when(commentRepository.findById(5L)).thenReturn(Optional.of(pending));

        var dto = commentService.setStatus(5L, CommentStatus.APPROVED);

        assertThat(pending.getStatus()).isEqualTo(CommentStatus.APPROVED);
        assertThat(dto.status()).isEqualTo("APPROVED");
        assertThat(dto.authorName()).isEqualTo("Ana");
        assertThat(dto.registeredAuthor()).isFalse();
    }

    @Test
    void delete_missingComment_throwsNotFound() {
        when(commentRepository.existsById(7L)).thenReturn(false);

        assertThatThrownBy(() -> commentService.delete(7L))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Comment not found");
    }
}
