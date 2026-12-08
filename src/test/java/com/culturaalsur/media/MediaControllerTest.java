package com.culturaalsur.media;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@ActiveProfiles("test")
class MediaControllerTest {

    @Autowired
    private WebApplicationContext context;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    private static MockMultipartFile png() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(120, 80, BufferedImage.TYPE_INT_RGB), "png", out);
        return new MockMultipartFile("file", "photo.png", "image/png", out.toByteArray());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void admin_uploadsImage_201_andFileIsServedWithLongCache() throws Exception {
        String url = com.jayway.jsonpath.JsonPath.read(
                mockMvc.perform(multipart("/api/media").file(png()))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.url").value(org.hamcrest.Matchers.matchesPattern("/media/[0-9a-f]{32}_120x80\\.jpg")))
                        .andExpect(jsonPath("$.width").value(120))
                        .andExpect(jsonPath("$.height").value(80))
                        .andReturn().getResponse().getContentAsString(), "$.url");

        mockMvc.perform(get(url))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/jpeg"))
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("immutable")));
    }

    @Test
    void anonymous_cannotUpload() throws Exception {
        mockMvc.perform(multipart("/api/media").file(png()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "USER")
    void nonAdmin_cannotUpload() throws Exception {
        mockMvc.perform(multipart("/api/media").file(png()))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void svg_isRejectedWith415() throws Exception {
        MockMultipartFile svg = new MockMultipartFile("file", "x.png", "image/png",
                "<svg xmlns=\"http://www.w3.org/2000/svg\"/>".getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(multipart("/api/media").file(svg))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.detail").exists());
    }

    @Test
    void unknownMediaFile_is404_notAnError() throws Exception {
        mockMvc.perform(get("/media/does-not-exist.jpg"))
                .andExpect(status().isNotFound());
    }
}
