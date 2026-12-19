package com.culturaalsur.util;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PostHtmlSanitizerTest {

    @Test
    void keepsWhatTheEditorProduces() {
        String figure = "<figure class=\"cas-figure cas-figure--large cas-figure--none\" data-cas-img=\"3\" contenteditable=\"false\">"
                + "<img class=\"cas-figure__img\" src=\"/media/abc_123.jpg\" alt=\"Pie\" />"
                + "<figcaption class=\"cas-figure__caption\">Pie</figcaption></figure>";
        String html = "<h2>Title</h2><p>Some <strong>bold</strong>, <em>italic</em> and <u>underlined</u> text.</p>"
                + "<blockquote>Quote</blockquote><ul><li>One</li></ul>" + figure;

        String clean = PostHtmlSanitizer.clean(html);

        assertThat(clean).contains("<h2>Title</h2>", "<strong>bold</strong>", "<em>italic</em>",
                "<blockquote>Quote</blockquote>", "<li>One</li>",
                "data-cas-img=\"3\"", "contenteditable=\"false\"", "src=\"/media/abc_123.jpg\"",
                "class=\"cas-figure__caption\"", "<figcaption");
    }

    @Test
    void keepsVideoFigures() {
        String clean = PostHtmlSanitizer.clean("<figure class=\"cas-video\" contenteditable=\"false\">"
                + "<a class=\"cas-video__link\" href=\"https://www.youtube.com/watch?v=dQw4w9WgXcQ\" target=\"_blank\""
                + " rel=\"noopener noreferrer\">\u25b6 YouTube</a>"
                + "<figcaption class=\"cas-figure__caption\">Directo</figcaption></figure>");

        assertThat(clean).contains("class=\"cas-video\"", "class=\"cas-video__link\"",
                "youtube.com/watch", "dQw4w9WgXcQ", "Directo</figcaption>");
    }

    @Test
    void removesScriptsHandlersStylesAndDangerousUrls() {
        String clean = PostHtmlSanitizer.clean(
                "<p onclick=\"alert(1)\" style=\"color:red\">Hi<script>alert(1)</script></p>"
                        + "<img src=\"x\" onerror=\"alert(1)\">"
                        + "<a href=\"javascript:alert(1)\">bad</a>"
                        + "<a href=\"data:text/html,<script>alert(1)</script>\">data</a>"
                        + "<iframe src=\"https://evil.example\"></iframe>"
                        + "<svg><script>alert(1)</script></svg>"
                        + "<style>body{}</style>");

        assertThat(clean)
                .doesNotContain("script", "onclick", "onerror", "style", "javascript:", "data:text", "iframe", "svg")
                .contains("<p>Hi</p>", "bad", "data");
    }

    @Test
    void keepsSafeLinks_andAddsNoopenerToNewTabLinks() {
        String clean = PostHtmlSanitizer.clean(
                "<a href=\"https://example.org/x\" target=\"_blank\">ext</a>"
                        + "<a href=\"/post/otro\">int</a><a href=\"mailto:a@b.c\">mail</a>"
                        + "<a href=\"//evil.example/\">proto-relative</a>");

        assertThat(clean)
                .contains("href=\"https://example.org/x\"", "target=\"_blank\"", "noopener", "noreferrer",
                        "href=\"/post/otro\"", "href=\"mailto:a&#64;b.c\"")
                .doesNotContain("evil.example")
                .contains("proto-relative");
    }

    @Test
    void imagesOnlyFromAllowedSources() {
        assertThat(PostHtmlSanitizer.clean("<p>a<img src=\"https://cdn.example/x.jpg\"></p>"))
                .contains("src=\"https://cdn.example/x.jpg\"");
        assertThat(PostHtmlSanitizer.clean("<p>a<img src=\"data:image/png;base64,AAAA\"></p>"))
                .contains("data:image/png;base64,AAAA");
        assertThat(PostHtmlSanitizer.clean("<p>a<img src=\"/etc/passwd\"></p>")).doesNotContain("img");
        assertThat(PostHtmlSanitizer.clean("<p>a<img src=\"data:text/html;base64,AAAA\"></p>")).doesNotContain("img");
    }

    @Test
    void plainTextAndNull_areLeftAlone() {
        assertThat(PostHtmlSanitizer.clean(null)).isNull();
        String legacy = "Line one & two\n[[img:0]]\na < b";
        assertThat(PostHtmlSanitizer.clean(legacy)).isEqualTo(legacy);
    }
}
