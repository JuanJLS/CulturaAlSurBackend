package com.culturaalsur.util;

/** Plain-text helpers for stored post bodies (rich-text HTML or legacy text). */
public final class PlainText {

    /** Average adult silent reading speed, in words per minute. */
    static final int WORDS_PER_MINUTE = 200;

    private PlainText() {
    }

    /** Strips tags, figures (images and captions) and legacy [[img:N]] markers. */
    public static String of(String html) {
        if (html == null) return "";
        return html.replaceAll("(?s)<figure.*?</figure>", " ")
                .replaceAll("<[^>]+>", " ")
                .replaceAll("\\[\\[img:\\d+]]", " ")
                .replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&#39;", "'").replace("&amp;", "&")
                .replaceAll("\\s+", " ").trim();
    }

    /** Estimated reading time of a post body in whole minutes, at least 1. */
    public static int readingMinutes(String html) {
        String text = of(html);
        if (text.isEmpty()) return 1;
        int words = text.split(" ").length;
        return Math.max(1, Math.round(words / (float) WORDS_PER_MINUTE));
    }
}
