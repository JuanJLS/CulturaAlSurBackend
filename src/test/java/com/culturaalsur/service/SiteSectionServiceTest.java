package com.culturaalsur.service;

import com.culturaalsur.dto.SiteSectionDto;
import com.culturaalsur.dto.SiteSectionRequest;
import com.culturaalsur.entity.SiteSection;
import com.culturaalsur.repository.SiteSectionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SiteSectionServiceTest {

    @Mock
    private SiteSectionRepository repository;

    @InjectMocks
    private SiteSectionService service;

    private SiteSection section(long id, String slug, int position) {
        return SiteSection.builder().id(id).slug(slug).nameEs(slug).nameEn(slug).position(position).build();
    }

    @Test
    void create_appendsAtEndAndTrimsNames() {
        when(repository.existsBySlug("cine")).thenReturn(false);
        when(repository.findMaxPosition()).thenReturn(3);
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        SiteSectionDto dto = service.create(new SiteSectionRequest("cine", " Cine ", "Cinema "));

        assertThat(dto.getPosition()).isEqualTo(4);
        assertThat(dto.getNameEs()).isEqualTo("Cine");
        assertThat(dto.getNameEn()).isEqualTo("Cinema");
    }

    @Test
    void create_storesPhrasesOnePerLineAndReturnsThemAsList() {
        when(repository.existsBySlug("cine")).thenReturn(false);
        when(repository.findMaxPosition()).thenReturn(-1);
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        SiteSectionDto dto = service.create(new SiteSectionRequest("cine", "Cine", "Cinema",
                List.of(" Luz y\nsombra ", "", "  "), null));

        assertThat(dto.getPhrasesEs()).containsExactly("Luz y sombra");
        assertThat(dto.getPhrasesEn()).isEmpty();
    }

    @Test
    void splitPhrases_ignoresBlankLines() {
        assertThat(SiteSectionService.splitPhrases("Uno\n\n Dos \r\nTres")).containsExactly("Uno", "Dos", "Tres");
        assertThat(SiteSectionService.joinPhrases(List.of("Uno", "Dos"))).isEqualTo("Uno\nDos");
    }

    @Test
    void create_duplicateSlug_throwsConflict() {
        when(repository.existsBySlug("cine")).thenReturn(true);

        assertThatThrownBy(() -> service.create(new SiteSectionRequest("cine", "Cine", "Cinema")))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("409");
    }

    @Test
    void update_missing_throwsNotFound() {
        when(repository.findById(9L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.update(9L, new SiteSectionRequest("cine", "Cine", "Cinema")))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("404");
    }

    @Test
    void reorder_setsPositionsInGivenOrder() {
        SiteSection a = section(1, "a", 0), b = section(2, "b", 1), c = section(3, "c", 2);
        when(repository.findAll()).thenReturn(List.of(a, b, c));

        service.reorder(List.of(3L, 1L, 2L));

        assertThat(c.getPosition()).isZero();
        assertThat(a.getPosition()).isEqualTo(1);
        assertThat(b.getPosition()).isEqualTo(2);
    }

    @Test
    void reorder_incompleteList_throwsBadRequest() {
        when(repository.findAll()).thenReturn(List.of(section(1, "a", 0), section(2, "b", 1)));

        assertThatThrownBy(() -> service.reorder(List.of(1L)))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("400");
        verify(repository, never()).saveAll(any());
    }

    @Test
    void delete_removesSection() {
        SiteSection a = section(1, "a", 0);
        when(repository.findById(1L)).thenReturn(Optional.of(a));

        service.delete(1L);

        verify(repository).delete(a);
    }
}
