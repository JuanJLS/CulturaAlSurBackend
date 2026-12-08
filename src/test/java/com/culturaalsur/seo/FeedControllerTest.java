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
import java.time.LocalDateTime;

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
                .createdAt(LocalDateTime.of(2026, 3, 4, 10, 0)).build());
        postRepository.save(Post.builder().title("Sin resumen").slug("sin-resumen").category("cine")
                .body("<p>Texto <b>en</b> negrita</p><figure><img src=\"/media/x.jpg\"><figcaption>pie</figcaption></figure>")
                .createdAt(LocalDateTime.of(2026, 3, 5, 10, 0)).build());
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
        assertThat(xml)
                .contains("<loc>https://example.org/</loc><lastmod>2026-03-05</lastmod>")
                .contains("<loc>https://example.org/post/cafe-letras</loc><lastmod>2026-03-04</lastmod>")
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
