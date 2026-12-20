package com.culturaalsur.service;

import com.culturaalsur.dto.*;
import com.culturaalsur.entity.AppUser;
import com.culturaalsur.entity.Comment;
import com.culturaalsur.entity.CommentStatus;
import com.culturaalsur.entity.Post;
import com.culturaalsur.entity.PostMedia;
import com.culturaalsur.entity.PostStatus;
import com.culturaalsur.repository.AppUserRepository;
import com.culturaalsur.repository.CommentRepository;
import com.culturaalsur.repository.PostMediaRepository;
import com.culturaalsur.repository.PostRepository;
import com.culturaalsur.repository.SiteSectionRepository;
import com.culturaalsur.util.PlainText;
import com.culturaalsur.util.PostHtmlSanitizer;
import com.culturaalsur.util.PostPhotos;
import com.culturaalsur.util.SearchRanker;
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

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class PostService {

    private final PostRepository postRepository;
    private final AppUserRepository userRepository;
    private final PostMediaRepository postMediaRepository;
    private final CommentRepository commentRepository;
    private final SiteSectionRepository sectionRepository;

    /** Largest page the list endpoint serves, whatever the client asks for. */
    public static final int MAX_PAGE_SIZE = 50;

    /** Reader-facing order: most recently published first. */
    private static final Sort NEWEST_FIRST =
            Sort.by(Sort.Order.desc("publishedAt"), Sort.Order.desc("id"));

    /** Admin list order: most recently created first, whatever the status. */
    private static final Sort NEWEST_CREATED_FIRST =
            Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

    /**
     * One page of post summaries, newest first, optionally filtered by category
     * or tag (category takes precedence). Runs a fixed number of queries per page
     * — posts+authors, image URLs, comment counts — however many posts it holds.
     */
    @Transactional(readOnly = true)
    public PageDto<PostSummaryDto> getPosts(String category, String tag, int page, int size) {
        return getPosts(category, tag, null, page, size);
    }

    /**
     * As {@link #getPosts(String, String, int, int)}, or, when {@code query} has
     * text, the posts that match it, most relevant first (see {@link SearchRanker});
     * when none does, the latest posts, marked as suggestions. A search ignores
     * the category and tag filters.
     */
    @Transactional(readOnly = true)
    public PageDto<PostSummaryDto> getPosts(String category, String tag, String query, int page, int size) {
        Pageable pageable = PageRequest.of(Math.max(page, 0),
                Math.clamp(size, 1, MAX_PAGE_SIZE), NEWEST_FIRST);

        Instant now = Instant.now();
        Page<Post> posts;
        if (StringUtils.hasText(query)) {
            return search(query, now, pageable);
        } else if (StringUtils.hasText(category)) {
            posts = postRepository.findPublicByCategory(category, now, pageable);
        } else if (StringUtils.hasText(tag)) {
            posts = postRepository.findPublicByTag(tag, now, pageable);
        } else {
            posts = postRepository.findPublic(now, pageable);
        }
        return toPage(posts);
    }

    /**
     * The photos of a section's public posts, newest post first. Pages count
     * posts, not photos: {@code size} posts give all their photos.
     */
    @Transactional(readOnly = true)
    public PageDto<PhotoDto> getPhotos(String category, int page, int size) {
        Page<Post> posts = postRepository.findPublicByCategory(category, Instant.now(),
                PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, MAX_PAGE_SIZE), NEWEST_FIRST));
        List<PhotoDto> photos = posts.getContent().stream()
                .flatMap(post -> PostPhotos.of(post).entrySet().stream().map(photo -> new PhotoDto(
                        photo.getKey(), photo.getValue(), post.getId(), post.getSlug(), post.getTitle())))
                .toList();
        return new PageDto<>(photos, posts.getNumber(), posts.getSize(),
                posts.getTotalElements(), posts.getTotalPages());
    }

    /** Admin list: every post including drafts and scheduled ones, newest created first. */
    @Transactional(readOnly = true)
    public PageDto<PostSummaryDto> getAllPostsForAdmin(int page, int size) {
        return toPage(postRepository.findAllBy(PageRequest.of(Math.max(page, 0),
                Math.clamp(size, 1, MAX_PAGE_SIZE), NEWEST_CREATED_FIRST)));
    }

    private PageDto<PostSummaryDto> toPage(Page<Post> posts) {
        return new PageDto<>(toSummaries(posts.getContent()), posts.getNumber(), posts.getSize(),
                posts.getTotalElements(), posts.getTotalPages());
    }

    private PageDto<PostSummaryDto> search(String query, Instant now, Pageable pageable) {
        SearchRanker ranker = new SearchRanker(query);
        Map<String, String> sectionNames = sectionRepository.findAll().stream().collect(Collectors.toMap(
                s -> s.getSlug(), s -> s.getSlug() + " " + s.getNameEs() + " " + s.getNameEn()));

        record Hit(Long id, int score) {
        }
        // The sort is stable, so equally relevant posts stay newest first.
        List<Long> ids = postRepository.findSearchCandidates(now).stream()
                .map(c -> new Hit(c.id(), ranker.score(c.title(), c.tag(),
                        sectionNames.getOrDefault(c.category(), c.category()), c.abstractText(), c.body())))
                .filter(h -> h.score() > 0)
                .sorted(Comparator.comparingInt(Hit::score).reversed())
                .map(Hit::id)
                .toList();

        if (ids.isEmpty()) {
            Page<Post> latest = postRepository.findPublic(now, PageRequest.of(0, pageable.getPageSize(), NEWEST_FIRST));
            return new PageDto<>(toSummaries(latest.getContent()), 0, pageable.getPageSize(),
                    latest.getNumberOfElements(), latest.hasContent() ? 1 : 0, true);
        }

        int from = (int) Math.min(pageable.getOffset(), ids.size());
        List<Long> pageIds = ids.subList(from, Math.min(from + pageable.getPageSize(), ids.size()));
        Map<Long, Post> byId = postRepository.findByIdIn(pageIds).stream()
                .collect(Collectors.toMap(Post::getId, Function.identity()));
        return new PageDto<>(toSummaries(pageIds.stream().map(byId::get).toList()),
                pageable.getPageNumber(), pageable.getPageSize(), ids.size(),
                (int) Math.ceil((double) ids.size() / pageable.getPageSize()));
    }

    /**
     * Up to {@code limit} other posts to read next: the newest in the same
     * section, topped up with the newest posts overall when the section is small.
     */
    @Transactional(readOnly = true)
    public List<PostSummaryDto> getRelated(Long postId, int limit) {
        Instant now = Instant.now();
        Post post = postRepository.findById(postId)
                .filter(p -> p.isPublic(now))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Post not found"));
        int max = Math.clamp(limit, 1, 6);
        List<Post> related = new ArrayList<>(postRepository.findPublicByCategoryAndIdNot(
                post.getCategory(), postId, now, PageRequest.of(0, max, NEWEST_FIRST)));
        if (related.size() < max) {
            List<Long> exclude = new ArrayList<>(related.stream().map(Post::getId).toList());
            exclude.add(postId);
            related.addAll(postRepository.findPublicByIdNotIn(exclude, now,
                    PageRequest.of(0, max - related.size(), NEWEST_FIRST)));
        }
        return toSummaries(related);
    }

    /** Summaries of these posts, with first images and comment counts loaded in one query each. */
    private List<PostSummaryDto> toSummaries(List<Post> posts) {
        List<Long> ids = posts.stream().map(Post::getId).toList();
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
        return posts.stream()
                .map(p -> toSummary(p, firstImages.get(p.getId()),
                        commentCounts.getOrDefault(p.getId(), 0L).intValue()))
                .toList();
    }

    /**
     * The post at this slug. Drafts and scheduled posts are found only when
     * {@code includeUnpublished} (an admin previewing); for everyone else they
     * do not exist (404).
     */
    @Transactional(readOnly = true)
    public PostDetailDto getPostBySlug(String slug, boolean includeUnpublished) {
        Post post = postRepository.findBySlug(slug)
                .filter(p -> includeUnpublished || p.isPublic(Instant.now()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Post not found"));
        return toDetail(post);
    }

    /** A slug for this title that no other post uses ({@code postId} = the post being edited, or null). */
    public String uniqueSlug(String title, Long postId) {
        return Slugs.unique(title, s -> postId == null
                ? postRepository.existsBySlug(s)
                : postRepository.existsBySlugAndIdNot(s, postId));
    }

    /** As {@link #getPostBySlug(String, boolean)}, by id. */
    @Transactional(readOnly = true)
    public PostDetailDto getPost(Long id, boolean includeUnpublished) {
        Post post = postRepository.findById(id)
                .filter(p -> includeUnpublished || p.isPublic(Instant.now()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Post not found with id: " + id));
        return toDetail(post);
    }

    @Transactional
    public PostDetailDto createPost(CreatePostRequest req, String authorUsername) {
        AppUser author = userRepository.findByUsername(authorUsername)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User not found"));

        Post post = Post.builder()
                .title(req.getTitle())
                .slug(uniqueSlug(req.getTitle(), null))
                .body(PostHtmlSanitizer.clean(req.getBody()))
                .abstractText(blankToNull(req.getAbstractText()))
                .coverImageUrl(blankToNull(req.getCoverImageUrl()))
                .category(req.getCategory() != null ? req.getCategory() : "general")
                .tag(req.getTag())
                .author(author)
                .build();
        applyPublication(post, req);
        applyPhotoSettings(post, req);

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
        post.setBody(PostHtmlSanitizer.clean(req.getBody()));
        applyPublication(post, req);
        post.setAbstractText(blankToNull(req.getAbstractText()));
        post.setCoverImageUrl(blankToNull(req.getCoverImageUrl()));
        post.setCategory(req.getCategory() != null ? req.getCategory() : "general");
        post.setTag(req.getTag());
        applyPhotoSettings(post, req);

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

    /** Deletes a post with its comments and image records (the image files stay on disk). */
    @Transactional
    public void deletePost(Long id) {
        Post post = postRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Post not found with id: " + id));
        postRepository.delete(post);
        log.info("Deleted post '{}' (id={})", post.getTitle(), id);
    }

    /**
     * Status and publication time from the request. Publishing without a time
     * keeps the post's first publication time, or uses now; a time in the
     * future schedules the post. A draft keeps its earlier time, if it had one,
     * so republishing it does not move it to the top of the list.
     */
    private static void applyPublication(Post post, CreatePostRequest req) {
        PostStatus status = "DRAFT".equals(req.getStatus()) ? PostStatus.DRAFT : PostStatus.PUBLISHED;
        post.setStatus(status);
        if (req.getPublishedAt() != null) {
            post.setPublishedAt(req.getPublishedAt());
        } else if (status == PostStatus.PUBLISHED && post.getPublishedAt() == null) {
            post.setPublishedAt(Instant.now());
        }
    }

    /** A request without photo settings is an ordinary article. */
    private static void applyPhotoSettings(Post post, CreatePostRequest req) {
        PhotoSettings photo = req.getPhoto();
        post.setPhotoLayout(photo != null ? photo.layout() : null);
        post.setPhotoCaptions(photo == null || photo.captions());
        post.setPhotoDark(photo != null && photo.dark());
    }

    // ---- Private mapping helpers ----

    private static String blankToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private static String iso(Instant t) {
        return t != null ? t.toString() : null;
    }

    /** DRAFT, PUBLISHED, or SCHEDULED for a published post whose time has not come. */
    static String displayStatus(Post post) {
        if (post.getStatus() == PostStatus.DRAFT) return "DRAFT";
        return post.isPublic(Instant.now()) ? "PUBLISHED" : "SCHEDULED";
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
                .createdAt(iso(post.getCreatedAt()))
                .publishedAt(iso(post.getPublishedAt()))
                .updatedAt(iso(post.getUpdatedAt()))
                .status(displayStatus(post))
                .authorUsername(post.getAuthor() != null
                        ? post.getAuthor().getUsername() : "Anonymous")
                .firstImageUrl(cardImage)
                .commentCount(commentCount)
                .readingMinutes(PlainText.readingMinutes(post.getBody()))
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
                .createdAt(iso(post.getCreatedAt()))
                .publishedAt(iso(post.getPublishedAt()))
                .updatedAt(iso(post.getUpdatedAt()))
                .status(displayStatus(post))
                .authorUsername(post.getAuthor() != null
                        ? post.getAuthor().getUsername() : "Anonymous")
                .media(post.getMedia().stream().map(this::toMediaDto).toList())
                .photo(post.getPhotoLayout() == null ? null
                        : new PhotoSettings(post.getPhotoLayout(), post.isPhotoCaptions(), post.isPhotoDark()))
                .readingMinutes(PlainText.readingMinutes(post.getBody()))
                .comments(post.getComments().stream()
                        .filter(c -> c.getStatus() == CommentStatus.APPROVED)
                        .sorted(Comparator.comparing(Comment::getCreatedAt,
                                Comparator.nullsLast(Comparator.naturalOrder())))
                        .map(this::toCommentDto).toList())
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
                .createdAt(iso(c.getCreatedAt()))
                .authorUsername(c.displayName())
                .status(c.getStatus().name())
                .build();
    }
}
