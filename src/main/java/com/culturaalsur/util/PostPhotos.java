package com.culturaalsur.util;

import com.culturaalsur.entity.Post;
import com.culturaalsur.entity.PostMedia;
import org.springframework.web.util.HtmlUtils;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The photos a reader sees in a post. */
public final class PostPhotos {

    private PostPhotos() {
    }

    /** A whole figure (so its caption goes with its image), or an image on its own. */
    private static final Pattern FIGURE_OR_IMG =
            Pattern.compile("(?is)<figure\\b[^>]*>.*?</figure>|<img\\b[^>]*>");
    private static final Pattern SRC = Pattern.compile("(?is)<img\\b[^>]*?\\ssrc=\"([^\"]*)\"");
    private static final Pattern CAPTION = Pattern.compile("(?is)<figcaption\\b[^>]*>(.*?)</figcaption>");

    /**
     * Image address to caption (may be null), in reading order: those in the
     * body, then those attached without being placed in it; the cover only
     * when there is nothing else. Inline data URLs are left out (too heavy to list).
     */
    public static Map<String, String> of(Post post) {
        Map<String, String> photos = new LinkedHashMap<>();
        String body = post.getBody() == null ? "" : post.getBody();

        Matcher block = FIGURE_OR_IMG.matcher(body);
        while (block.find()) {
            Matcher src = SRC.matcher(block.group());
            if (!src.find()) continue;
            Matcher caption = CAPTION.matcher(block.group());
            add(photos, HtmlUtils.htmlUnescape(src.group(1)),
                    caption.find() ? HtmlUtils.htmlUnescape(caption.group(1).replaceAll("<[^>]+>", "")) : null);
        }

        // Plain-text bodies from before the editor place their images with [[img:N]].
        // Photo entries have no images in the body: their photos are all media.
        boolean legacy = body.contains("[[img:") || post.getPhotoLayout() != null;
        for (PostMedia m : post.getMedia()) {
            if ("IMAGE".equals(m.getMediaType()) && (legacy || m.getPosition() < 0)) {
                add(photos, m.getUrl(), m.getCaption());
            }
        }

        if (photos.isEmpty()) add(photos, post.getCoverImageUrl(), null);
        return photos;
    }

    private static void add(Map<String, String> photos, String url, String caption) {
        if (url == null || url.isBlank() || url.startsWith("data:")) return;
        photos.putIfAbsent(url, caption == null || caption.isBlank() ? null : caption.trim());
    }
}
