package com.culturaalsur.util;

import com.culturaalsur.dto.PostMediaDto;
import org.owasp.html.HtmlPolicyBuilder;
import org.owasp.html.PolicyFactory;

import java.util.regex.Pattern;

/**
 * Cleans post bodies on the server with an allowlist, so whatever reaches the
 * API (the admin editor, a script, a stolen session) can never store markup
 * that runs script for readers, RSS readers or any other client.
 *
 * The allowlist mirrors the frontend's {@code post-body.util.ts}
 * (sanitizeRichHtml): the elements the rich-text editor produces, {@code class}
 * on any of them, safe link targets, and images only from the sources the API
 * accepts for media ({@link PostMediaDto#SAFE_IMAGE_URL}). Everything else is
 * removed: unknown elements keep their text, script-like elements disappear
 * with their content, and event-handler and style attributes are dropped.
 */
public final class PostHtmlSanitizer {

    private PostHtmlSanitizer() {}

    /** Any tag at all; bodies without one are legacy plain text and stored as typed. */
    private static final Pattern HTML_TAG = Pattern.compile("</?[a-zA-Z][\\s\\S]*?>");

    private static final Pattern SAFE_IMAGE = Pattern.compile(PostMediaDto.SAFE_IMAGE_URL);
    /** http(s), mailto, a same-site path (not protocol-relative //host) or a fragment. */
    private static final Pattern SAFE_LINK = Pattern.compile("(?i)(?:https?:|mailto:|/(?!/)|#).*", Pattern.DOTALL);
    private static final Pattern CLASS_LIST = Pattern.compile("[A-Za-z0-9_\\- ]{0,200}");

    private static final PolicyFactory POLICY = new HtmlPolicyBuilder()
            .allowElements("p", "br", "div", "span", "b", "strong", "i", "em", "u", "s", "strike", "del",
                    "h2", "h3", "blockquote", "ul", "ol", "li", "a", "figure", "figcaption", "img")
            .allowAttributes("class").matching(CLASS_LIST).globally()
            .allowUrlProtocols("http", "https", "mailto", "data")
            .allowAttributes("href").matching(SAFE_LINK).onElements("a")
            .allowAttributes("title").onElements("a")
            .allowAttributes("target").matching(true, "_blank", "_self").onElements("a")
            .requireRelsOnLinks("noopener", "noreferrer")
            .allowAttributes("src").matching(SAFE_IMAGE).onElements("img")
            .allowAttributes("alt").onElements("img")
            .allowAttributes("data-cas-img").matching(Pattern.compile("[A-Za-z0-9_-]{1,40}")).onElements("figure")
            .allowAttributes("contenteditable").matching(true, "false").onElements("figure")
            // An <img> left without a usable src is removed rather than kept empty.
            .allowWithoutAttributes("span", "div")
            .toFactory();

    /**
     * The body with everything outside the allowlist removed. Null stays null;
     * plain-text bodies (no tags: posts from before the rich-text editor, with
     * [[img:N]] placeholders) are returned unchanged, since readers' browsers
     * show them as text.
     */
    public static String clean(String body) {
        if (body == null || !HTML_TAG.matcher(body).find()) return body;
        return POLICY.sanitize(body);
    }
}
