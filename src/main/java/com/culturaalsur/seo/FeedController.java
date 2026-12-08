package com.culturaalsur.seo;

import com.culturaalsur.entity.Post;
import com.culturaalsur.entity.SiteSection;
import com.culturaalsur.repository.PostRepository;
import com.culturaalsur.repository.SiteSectionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Files for search engines and feed readers, served at the site root:
 * /sitemap.xml, /rss.xml and /robots.txt. The reverse proxy (and the dev
 * proxy) must route these three paths to this application.
 */
@RestController
@EnableConfigurationProperties(SiteProperties.class)
@RequiredArgsConstructor
public class FeedController {

    static final int FEED_SIZE = 20;
    private static final int DESCRIPTION_LENGTH = 300;
    private static final CacheControl ONE_HOUR = CacheControl.maxAge(Duration.ofHours(1)).cachePublic();
    private static final MediaType RSS = MediaType.parseMediaType("application/rss+xml;charset=UTF-8");
    /** Post dates are stored in the server's local time (LocalDateTime). */
    private static final ZoneId ZONE = ZoneId.systemDefault();

    private final PostRepository postRepository;
    private final SiteSectionRepository sectionRepository;
    private final SiteProperties site;

    @GetMapping(value = "/robots.txt", produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> robots() {
        String body = """
                User-agent: *
                Disallow: /admin
                Disallow: /login
                Disallow: /api/

                Sitemap: %s/sitemap.xml
                """.formatted(site.url());
        return ResponseEntity.ok().cacheControl(ONE_HOUR).body(body);
    }

    @GetMapping(value = "/sitemap.xml", produces = MediaType.APPLICATION_XML_VALUE)
    @Transactional(readOnly = true)
    public ResponseEntity<String> sitemap() {
        StringBuilder xml = new StringBuilder("""
                <?xml version="1.0" encoding="UTF-8"?>
                <urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">
                """);
        List<Object[]> posts = postRepository.findSitemapEntries();
        String newest = posts.isEmpty() ? null : date((LocalDateTime) posts.getFirst()[1]);

        url(xml, "/", newest);
        url(xml, "/sections", null);
        for (SiteSection s : sectionRepository.findAllByOrderByPositionAscIdAsc()) {
            url(xml, "/section/" + s.getSlug(), null);
        }
        for (Object[] row : posts) {
            url(xml, "/post/" + row[0], date((LocalDateTime) row[1]));
        }
        xml.append("</urlset>\n");
        return ResponseEntity.ok().cacheControl(ONE_HOUR).body(xml.toString());
    }

    @GetMapping(value = "/rss.xml")
    @Transactional(readOnly = true)
    public ResponseEntity<String> rss() {
        List<Post> posts = postRepository.findAllBy(PageRequest.of(0, FEED_SIZE,
                Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")))).getContent();

        StringBuilder xml = new StringBuilder()
                .append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
                .append("<rss version=\"2.0\" xmlns:atom=\"http://www.w3.org/2005/Atom\">\n<channel>\n")
                .append("  <title>").append(esc(site.name())).append("</title>\n")
                .append("  <link>").append(esc(site.url())).append("/</link>\n")
                .append("  <description>").append(esc(site.description())).append("</description>\n")
                .append("  <language>es</language>\n")
                .append("  <atom:link href=\"").append(esc(site.url()))
                .append("/rss.xml\" rel=\"self\" type=\"application/rss+xml\"/>\n");
        if (!posts.isEmpty()) {
            xml.append("  <lastBuildDate>").append(rfc1123(posts.getFirst().getCreatedAt())).append("</lastBuildDate>\n");
        }
        for (Post p : posts) {
            if (p.getSlug() == null) continue;
            String link = site.url() + "/post/" + p.getSlug();
            xml.append("  <item>\n")
               .append("    <title>").append(esc(p.getTitle())).append("</title>\n")
               .append("    <link>").append(esc(link)).append("</link>\n")
               .append("    <guid isPermaLink=\"true\">").append(esc(link)).append("</guid>\n")
               .append("    <pubDate>").append(rfc1123(p.getCreatedAt())).append("</pubDate>\n");
            if (StringUtils.hasText(p.getCategory())) {
                xml.append("    <category>").append(esc(p.getCategory())).append("</category>\n");
            }
            xml.append("    <description>").append(esc(description(p))).append("</description>\n")
               .append("  </item>\n");
        }
        xml.append("</channel>\n</rss>\n");
        return ResponseEntity.ok().contentType(RSS).cacheControl(ONE_HOUR).body(xml.toString());
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private void url(StringBuilder xml, String path, String lastmod) {
        xml.append("  <url><loc>").append(esc(site.url() + path)).append("</loc>");
        if (lastmod != null) xml.append("<lastmod>").append(lastmod).append("</lastmod>");
        xml.append("</url>\n");
    }

    private static String date(LocalDateTime t) {
        return t == null ? null : t.toLocalDate().toString();
    }

    private static String rfc1123(LocalDateTime t) {
        return t == null ? "" : DateTimeFormatter.RFC_1123_DATE_TIME.format(t.atZone(ZONE));
    }

    /** The abstract, or the start of the body as plain text. */
    static String description(Post p) {
        String text = StringUtils.hasText(p.getAbstractText()) ? p.getAbstractText() : plainText(p.getBody());
        if (text.length() <= DESCRIPTION_LENGTH) return text;
        String cut = text.substring(0, DESCRIPTION_LENGTH);
        int space = cut.lastIndexOf(' ');
        return (space > DESCRIPTION_LENGTH / 2 ? cut.substring(0, space) : cut) + "…";
    }

    /** Strips tags and legacy [[img:N]] markers from a stored post body. */
    static String plainText(String html) {
        if (html == null) return "";
        return html.replaceAll("(?s)<figure.*?</figure>", " ")
                .replaceAll("<[^>]+>", " ")
                .replaceAll("\\[\\[img:\\d+]]", " ")
                .replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&#39;", "'").replace("&amp;", "&")
                .replaceAll("\\s+", " ").trim();
    }

    /** Escapes text for XML content and attribute values; drops characters XML 1.0 forbids. */
    static String esc(String s) {
        if (s == null) return "";
        StringBuilder out = new StringBuilder(s.length());
        s.codePoints().forEach(c -> {
            switch (c) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '"' -> out.append("&quot;");
                case '\'' -> out.append("&apos;");
                default -> {
                    if (c == 0x9 || c == 0xA || c == 0xD || (c >= 0x20 && c <= 0xD7FF)
                            || (c >= 0xE000 && c <= 0xFFFD) || c >= 0x10000) {
                        out.appendCodePoint(c);
                    }
                }
            }
        });
        return out.toString();
    }
}
