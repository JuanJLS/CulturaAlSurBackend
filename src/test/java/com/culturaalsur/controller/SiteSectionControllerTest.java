package com.culturaalsur.controller;

import com.culturaalsur.dto.SiteSectionDto;
import com.culturaalsur.service.SiteSectionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(webEnvironment = WebEnvironment.MOCK)
@ActiveProfiles("test")
class SiteSectionControllerTest {

    @Autowired
    private WebApplicationContext context;

    @MockitoBean
    private SiteSectionService sectionService;

    private MockMvc mockMvc;

    private final SiteSectionDto dto = SiteSectionDto.builder()
            .id(1L).slug("filosofia").nameEs("Filosofía").nameEn("Philosophy").position(0).build();

    private static final String BODY = "{\"slug\":\"filosofia\",\"nameEs\":\"Filosofía\",\"nameEn\":\"Philosophy\"}";

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void getAll_isPublic() throws Exception {
        when(sectionService.getAll()).thenReturn(List.of(dto));

        mockMvc.perform(get("/api/sections"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].slug").value("filosofia"))
                .andExpect(jsonPath("$[0].nameEn").value("Philosophy"));
    }

    @Test
    void create_withoutToken_returns401() throws Exception {
        mockMvc.perform(post("/api/sections").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "USER")
    void create_asUser_returns403() throws Exception {
        mockMvc.perform(post("/api/sections").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void create_asAdmin_returns201() throws Exception {
        when(sectionService.create(any())).thenReturn(dto);

        mockMvc.perform(post("/api/sections").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void create_invalidSlug_returns400() throws Exception {
        mockMvc.perform(post("/api/sections").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"slug\":\"Bad Slug!\",\"nameEs\":\"x\",\"nameEn\":\"x\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void create_phraseTooLong_returns400() throws Exception {
        String longPhrase = "x".repeat(161);
        mockMvc.perform(post("/api/sections").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"slug\":\"cine\",\"nameEs\":\"Cine\",\"nameEn\":\"Cinema\",\"phrasesEs\":[\"" + longPhrase + "\"]}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void delete_asAdmin_returns204() throws Exception {
        mockMvc.perform(delete("/api/sections/1"))
                .andExpect(status().isNoContent());
        verify(sectionService).delete(1L);
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void reorder_asAdmin_returns200() throws Exception {
        when(sectionService.reorder(List.of(1L))).thenReturn(List.of(dto));

        mockMvc.perform(put("/api/sections/order").contentType(MediaType.APPLICATION_JSON).content("[1]"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].slug").value("filosofia"));
    }
}
