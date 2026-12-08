package com.culturaalsur.media;

import com.culturaalsur.entity.Post;
import com.culturaalsur.entity.PostMedia;
import com.culturaalsur.repository.PostMediaRepository;
import com.culturaalsur.repository.PostRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One-off conversion of images stored inline as base64 data URLs into files
 * under /media. Rewrites {@code post.cover_image_url}, {@code post_media.url}
 * and every {@code <img src="data:…">} in {@code post.body}.
 *
 * Runs at startup only when {@code MEDIA_MIGRATE_DATA_URLS=true}. Safe to run
 * again: it only touches values that are still data URLs, and storing the same
 * image twice reuses the same file. An image that cannot be converted (corrupt,
 * SVG, too large) is left as it is and logged. Back up the database first.
 */
@Component
@ConditionalOnProperty(name = "media.migrate-data-urls", havingValue = "true")
@RequiredArgsConstructor
@Slf4j
public class DataUrlMigration implements ApplicationRunner {

    /** A data URL as a whole value (cover, media row). */
    static final Pattern DATA_URL =
            Pattern.compile("^data:image/[a-z0-9.+-]+;base64,([A-Za-z0-9+/=\\s]+)$", Pattern.CASE_INSENSITIVE);

    /** A data URL inside an src="…" attribute of stored HTML. */
    static final Pattern SRC_DATA_URL =
            Pattern.compile("src=\"(data:image/[a-z0-9.+-]+;base64,[A-Za-z0-9+/=\\s]+)\"", Pattern.CASE_INSENSITIVE);

    private final PostRepository postRepository;
    private final PostMediaRepository mediaRepository;
    private final ImageStorageService storage;
    private final TransactionTemplate tx;

    @Override
    public void run(ApplicationArguments args) {
        log.info("Data URL migration: starting");
        int[] converted = {0};
        int[] failed = {0};

        for (Long postId : postRepository.findIdsWithDataUrls()) {
            tx.executeWithoutResult(status -> {
                Post post = postRepository.findById(postId).orElseThrow();
                String cover = post.getCoverImageUrl();
                if (cover != null && cover.startsWith("data:")) {
                    convert(cover).ifPresentOrElse(url -> { post.setCoverImageUrl(url); converted[0]++; },
                            () -> failed[0]++);
                }
                if (post.getBody() != null && post.getBody().contains("data:image/")) {
                    post.setBody(rewriteBody(post.getBody(), converted, failed));
                }
            });
            log.info("Data URL migration: post {} done", postId);
        }

        tx.executeWithoutResult(status -> {
            List<PostMedia> media = mediaRepository.findByUrlStartingWith("data:");
            for (PostMedia m : media) {
                convert(m.getUrl()).ifPresentOrElse(url -> { m.setUrl(url); converted[0]++; },
                        () -> failed[0]++);
            }
        });

        log.info("Data URL migration: finished — {} images converted, {} left unchanged", converted[0], failed[0]);
        if (failed[0] > 0) {
            log.warn("Data URL migration: some images could not be converted; see the warnings above");
        }
    }

    private String rewriteBody(String body, int[] converted, int[] failed) {
        Matcher m = SRC_DATA_URL.matcher(body);
        StringBuilder out = new StringBuilder(body.length() / 4);
        while (m.find()) {
            Optional<String> url = convert(m.group(1));
            if (url.isPresent()) {
                converted[0]++;
                m.appendReplacement(out, Matcher.quoteReplacement("src=\"" + url.get() + "\""));
            } else {
                failed[0]++;
                m.appendReplacement(out, Matcher.quoteReplacement(m.group()));
            }
        }
        m.appendTail(out);
        return out.toString();
    }

    /** Stores the image of a data URL and returns its /media URL, or empty if it cannot be. */
    Optional<String> convert(String dataUrl) {
        Matcher m = DATA_URL.matcher(dataUrl);
        if (!m.matches()) {
            log.warn("Data URL migration: not a base64 image data URL, skipped");
            return Optional.empty();
        }
        try {
            byte[] bytes = Base64.getMimeDecoder().decode(m.group(1));
            return Optional.of(storage.store(bytes).url());
        } catch (RuntimeException e) {
            log.warn("Data URL migration: image skipped ({})", e.getMessage());
            return Optional.empty();
        }
    }
}
