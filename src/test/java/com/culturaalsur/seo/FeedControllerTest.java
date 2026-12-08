package com.culturaalsur.seo;

import com.culturaalsur.entity.Post;
import com.culturaalsur.repository.CommentRepository;
import com.culturaalsur.repository.PostRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "site.url=https://example.org/")
@ActiveProfiles("test")
class FeedControllerTest {

    @Autowired private WebApplicationContext context;
    @Autowired private PostRepository postRepository;
    @Autowired private CommentRepository commentRepository;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        commentRepository.deleteAll();
        postRepository.deleteAll();
        postRepository.save(Post.builder().title("Café & <Letras>").slug("cafe-letras").category("literatura")
                .abstractText("Un resumen con \"comillas\" & símbolos")
                .createdAt(LocalDateTime.of(2026, 3, 4, 10, 0).toInstant(ZoneOffset.UTC)).status(com.culturaalsur.entity.PostStatus.PUBLISHED).publishedAt(LocalDateTime.of(2026, 3, 4, 10, 0).toInstant(ZoneOffset.UTC)).build());
        postRepository.save(Post.builder().title("Sin resumen").slug("sin-resumen").category("cine")
                .body("<p>Texto <b>en</b> negrita</p><figure><img src=\"/media/x.jpg\"><figcaption>pie</figcaption></figure>")
                .createdAt(LocalDateTime.of(2026, 3, 5, 10, 0).toInstant(ZoneOffset.UTC)).status(com.culturaalsur.entity.PostStatus.PUBLISHED).publishedAt(LocalDateTime.of(2026, 3, 5, 10, 0).toInstant(ZoneOffset.UTC)).build());
    }

    @Test
    void draftsAndScheduledPosts_stayOutOfSitemapAndRss() throws Exception {
        postRepository.save(Post.builder().title("Borrador secreto").slug("borrador-secreto").category("cine")
                .status(com.culturaalsur.entity.PostStatus.DRAFT).build());
        postRepository.save(Post.builder().title("Programado secreto").slug("programado-secreto").category("cine")
                .status(com.culturaalsur.entity.PostStatus.PUBLISHED)
                .publishedAt(java.time.Instant.now().plusSeconds(3600)).build());

        String sitemap = mockMvc.perform(get("/sitemap.xml")).andReturn().getResponse().getContentAsString();
        String rss = mockMvc.perform(get("/rss.xml")).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertThat(sitemap).doesNotContain("secreto").contains("cafe-letras");
        assertThat(rss).doesNotContain("secreto").contains("Sin resumen");
    }

    private static void assertWellFormedXml(String xml) throws Exception {
        DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void sitemap_listsHomeSectionsAndPosts_anonymously() throws Exception {
        String xml = mockMvc.perform(get("/sitemap.xml"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("application/xml"))
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("max-age=3600")))
                .andReturn().getResponse().getContentAsString();

        assertWellFormedXml(xml);
        String today = java.time.LocalDate.now(ZoneOffset.UTC).toString();
        assertThat(xml)
                // lastmod = when each post last changed (saved just now in setUp)
                .contains("<loc>https://example.org/</loc><lastmod>" + today + "</lastmod>")
                .contains("<loc>https://example.org/post/cafe-letras</loc><lastmod>" + today + "</lastmod>")
                .contains("<loc>https://example.org/sections</loc>");
    }

    @Test
    void rss_isValidXml_newestFirst_withEscapedTextAndPlainDescriptions() throws Exception {
        String xml = mockMvc.perform(get("/rss.xml"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("application/rss+xml"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertWellFormedXml(xml);
        assertThat(xml.indexOf("Sin resumen")).isLessThan(xml.indexOf("Café"));
        assertThat(xml)
                .contains("<title>Café &amp; &lt;Letras&gt;</title>")
                .contains("<link>https://example.org/post/cafe-letras</link>")
                .contains("<description>Un resumen con &quot;comillas&quot; &amp; símbolos</description>")
                .contains("<description>Texto en negrita</description>")
                .contains("rel=\"self\"");
    }

    @Test
    void robots_pointsToSitemap_andHidesAdmin() throws Exception {
        String txt = mockMvc.perform(get("/robots.txt"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(txt).contains("Disallow: /admin").contains("Sitemap: https://example.org/sitemap.xml");
    }
}
