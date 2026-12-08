package com.culturaalsur.service;

import com.culturaalsur.dto.*;
import com.culturaalsur.entity.AppUser;
import com.culturaalsur.entity.Comment;
import com.culturaalsur.entity.Post;
import com.culturaalsur.entity.PostMedia;
import com.culturaalsur.repository.AppUserRepository;
import com.culturaalsur.repository.CommentRepository;
import com.culturaalsur.repository.PostMediaRepository;
import com.culturaalsur.repository.PostRepository;
import com.culturaalsur.util.Slugs;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class PostService {

    private static final DateTimeFormatter ISO = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    private final PostRepository postRepository;
    private final AppUserRepository userRepository;
    private final PostMediaRepository postMediaRepository;
    private final CommentRepository commentRepository;

    /** Largest page the list endpoint serves, whatever the client asks for. */
    public static final int MAX_PAGE_SIZE = 50;

    private static final Sort NEWEST_FIRST =
            Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

    /**
     * One page of post summaries, newest first, optionally filtered by category
     * or tag (category takes precedence). Runs a fixed number of queries per page
     * — posts+authors, image URLs, comment counts — however many posts it holds.
     */
    @Transactional(readOnly = true)
    public PageDto<PostSummaryDto> getPosts(String category, String tag, int page, int size) {
        Pageable pageable = PageRequest.of(Math.max(page, 0),
                Math.clamp(size, 1, MAX_PAGE_SIZE), NEWEST_FIRST);

        Page<Post> posts;
        if (StringUtils.hasText(category)) {
            posts = postRepository.findByCategory(category, pageable);
        } else if (StringUtils.hasText(tag)) {
            posts = postRepository.findByTag(tag, pageable);
        } else {
            posts = postRepository.findAllBy(pageable);
        }

        List<Long> ids = posts.getContent().stream().map(Post::getId).toList();
        Map<Long, String> firstImages = new HashMap<>();
        Map<Long, Long> commentCounts = new HashMap<>();
        if (!ids.isEmpty()) {
            for (Object[] row : postMediaRepository.findImageUrlsByPostIds(ids)) {
                firstImages.putIfAbsent((Long) row[0], (String) row[1]);
            }
            for (Object[] row : commentRepository.countByPostIds(ids)) {
                commentCounts.put((Long) row[0], (Long) row[1]);
            }
        }

        List<PostSummaryDto> items = posts.getContent().stream()
                .map(p -> toSummary(p, firstImages.get(p.getId()),
                        commentCounts.getOrDefault(p.getId(), 0L).intValue()))
                .toList();
        return new PageDto<>(items, posts.getNumber(), posts.getSize(),
                posts.getTotalElements(), posts.getTotalPages());
    }

    @Transactional(readOnly = true)
    public PostDetailDto getPostBySlug(String slug) {
        Post post = postRepository.findBySlug(slug)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Post not found"));
        return toDetail(post);
    }

    /** A slug for this title that no other post uses ({@code postId} = the post being edited, or null). */
    public String uniqueSlug(String title, Long postId) {
        return Slugs.unique(title, s -> postId == null
                ? postRepository.existsBySlug(s)
                : postRepository.existsBySlugAndIdNot(s, postId));
    }

    @Transactional(readOnly = true)
    public PostDetailDto getPost(Long id) {
        Post post = postRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Post not found with id: " + id));
        return toDetail(post);
    }

    @Transactional
    public PostDetailDto createPost(CreatePostRequest req, String authorUsername) {
        AppUser author = userRepository.findByUsername(authorUsername)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                        "User not found: " + authorUsername));

        Post post = Post.builder()
                .title(req.getTitle())
                .slug(uniqueSlug(req.getTitle(), null))
                .body(req.getBody())
                .abstractText(blankToNull(req.getAbstractText()))
                .coverImageUrl(blankToNull(req.getCoverImageUrl()))
                .category(req.getCategory() != null ? req.getCategory() : "general")
                .tag(req.getTag())
                .author(author)
                .build();

        if (req.getMedia() != null) {
            req.getMedia().forEach(m -> {
                PostMedia media = PostMedia.builder()
                        .post(post)
                        .url(m.getUrl())
                        .mediaType(m.getMediaType())
                        .position(m.getPosition())
                        .sizeHint(m.getSizeHint() != null ? m.getSizeHint() : "large")
                        .align(m.getAlign())
                        .caption(m.getCaption())
                        .build();
                post.getMedia().add(media);
            });
        }

        log.info("Creating post '{}' in category '{}' by {}",
                post.getTitle(), post.getCategory(), authorUsername);

        return toDetail(postRepository.save(post));
    }

    @Transactional
    public PostDetailDto updatePost(Long id, CreatePostRequest req) {
        Post post = postRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Post not found with id: " + id));

        post.setTitle(req.getTitle());
        if (post.getSlug() == null) {
            post.setSlug(uniqueSlug(req.getTitle(), id));
        }
        post.setBody(req.getBody());
        post.setAbstractText(blankToNull(req.getAbstractText()));
        post.setCoverImageUrl(blankToNull(req.getCoverImageUrl()));
        post.setCategory(req.getCategory() != null ? req.getCategory() : "general");
        post.setTag(req.getTag());

        post.getMedia().clear();

        if (req.getMedia() != null) {
            req.getMedia().forEach(m -> {
                PostMedia media = PostMedia.builder()
                        .post(post)
                        .url(m.getUrl())
                        .mediaType(m.getMediaType())
                        .position(m.getPosition())
                        .sizeHint(m.getSizeHint() != null ? m.getSizeHint() : "large")
                        .align(m.getAlign())
                        .caption(m.getCaption())
                        .build();
                post.getMedia().add(media);
            });
        }

        log.info("Updating post '{}' (id={})", post.getTitle(), id);
        return toDetail(postRepository.save(post));
    }

    // ---- Private mapping helpers ----

    private static String blankToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private PostSummaryDto toSummary(Post post, String firstBodyImage, int commentCount) {
        String cardImage = StringUtils.hasText(post.getCoverImageUrl())
                ? post.getCoverImageUrl()
                : firstBodyImage;

        return PostSummaryDto.builder()
                .id(post.getId())
                .slug(post.getSlug())
                .title(post.getTitle())
                .abstractText(post.getAbstractText())
                .category(post.getCategory())
                .tag(post.getTag())
                .createdAt(post.getCreatedAt() != null ? post.getCreatedAt().format(ISO) : null)
                .authorUsername(post.getAuthor() != null
                        ? post.getAuthor().getUsername() : "Anonymous")
                .firstImageUrl(cardImage)
                .commentCount(commentCount)
                .build();
    }

    private PostDetailDto toDetail(Post post) {
        return PostDetailDto.builder()
                .id(post.getId())
                .slug(post.getSlug())
                .title(post.getTitle())
                .body(post.getBody())
                .abstractText(post.getAbstractText())
                .coverImageUrl(post.getCoverImageUrl())
                .category(post.getCategory())
                .tag(post.getTag())
                .createdAt(post.getCreatedAt() != null ? post.getCreatedAt().format(ISO) : null)
                .authorUsername(post.getAuthor() != null
                        ? post.getAuthor().getUsername() : "Anonymous")
                .media(post.getMedia().stream().map(this::toMediaDto).toList())
                .comments(post.getComments().stream().map(this::toCommentDto).toList())
                .build();
    }

    private PostMediaDto toMediaDto(PostMedia m) {
        return PostMediaDto.builder()
                .url(m.getUrl())
                .mediaType(m.getMediaType())
                .position(m.getPosition())
                .sizeHint(m.getSizeHint())
                .align(m.getAlign())
                .caption(m.getCaption())
                .build();
    }

    private CommentDto toCommentDto(Comment c) {
        return CommentDto.builder()
                .id(c.getId())
                .content(c.getContent())
                .createdAt(String.valueOf(c.getCreatedAt()))
                .authorUsername(c.getAuthor() != null
                        ? c.getAuthor().getUsername() : "Anonymous")
                .build();
    }
}
