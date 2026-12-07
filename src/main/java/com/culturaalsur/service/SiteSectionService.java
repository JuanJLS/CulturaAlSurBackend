package com.culturaalsur.service;

import com.culturaalsur.dto.SiteSectionDto;
import com.culturaalsur.dto.SiteSectionRequest;
import com.culturaalsur.entity.SiteSection;
import com.culturaalsur.repository.SiteSectionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class SiteSectionService {

    private final SiteSectionRepository repository;

    @Transactional(readOnly = true)
    public List<SiteSectionDto> getAll() {
        return repository.findAllByOrderByPositionAscIdAsc().stream().map(this::toDto).toList();
    }

    @Transactional
    public SiteSectionDto create(SiteSectionRequest req) {
        String slug = req.getSlug().trim();
        if (repository.existsBySlug(slug)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Slug already in use");
        }
        SiteSection section = SiteSection.builder()
                .slug(slug)
                .nameEs(req.getNameEs().trim())
                .nameEn(req.getNameEn().trim())
                .phrasesEs(joinPhrases(req.getPhrasesEs()))
                .phrasesEn(joinPhrases(req.getPhrasesEn()))
                .position(repository.findMaxPosition() + 1)
                .build();
        log.info("Creating section '{}'", slug);
        return toDto(repository.save(section));
    }

    @Transactional
    public SiteSectionDto update(Long id, SiteSectionRequest req) {
        SiteSection section = find(id);
        String slug = req.getSlug().trim();
        if (repository.existsBySlugAndIdNot(slug, id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Slug already in use");
        }
        section.setSlug(slug);
        section.setNameEs(req.getNameEs().trim());
        section.setNameEn(req.getNameEn().trim());
        section.setPhrasesEs(joinPhrases(req.getPhrasesEs()));
        section.setPhrasesEn(joinPhrases(req.getPhrasesEn()));
        log.info("Updating section id={} ('{}')", id, slug);
        return toDto(repository.save(section));
    }

    /** Deletes the section only; posts keep their category and stay visible on the home page. */
    @Transactional
    public void delete(Long id) {
        SiteSection section = find(id);
        log.info("Deleting section id={} ('{}')", id, section.getSlug());
        repository.delete(section);
    }

    /**
     * Sets the display order. {@code orderedIds} must list every section exactly once.
     */
    @Transactional
    public List<SiteSectionDto> reorder(List<Long> orderedIds) {
        List<SiteSection> all = repository.findAll();
        Set<Long> unique = new HashSet<>(orderedIds);
        if (unique.size() != orderedIds.size() || unique.size() != all.size()
                || !all.stream().allMatch(s -> unique.contains(s.getId()))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Must list every section exactly once");
        }
        Map<Long, SiteSection> byId = all.stream()
                .collect(Collectors.toMap(SiteSection::getId, Function.identity()));
        for (int i = 0; i < orderedIds.size(); i++) {
            byId.get(orderedIds.get(i)).setPosition(i);
        }
        repository.saveAll(all);
        return getAll();
    }

    private SiteSection find(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Section not found"));
    }

    /** Stores phrases one per line, trimmed, without blanks or line breaks inside a phrase. */
    static String joinPhrases(List<String> phrases) {
        if (phrases == null) return null;
        String joined = phrases.stream()
                .filter(p -> p != null && !p.isBlank())
                .map(p -> p.replaceAll("\\s+", " ").trim())
                .collect(Collectors.joining("\n"));
        return joined.isEmpty() ? null : joined;
    }

    static List<String> splitPhrases(String stored) {
        if (stored == null || stored.isBlank()) return List.of();
        return Arrays.stream(stored.split("\\R")).map(String::trim).filter(p -> !p.isEmpty()).toList();
    }

    private SiteSectionDto toDto(SiteSection s) {
        return SiteSectionDto.builder()
                .id(s.getId())
                .slug(s.getSlug())
                .nameEs(s.getNameEs())
                .nameEn(s.getNameEn())
                .phrasesEs(splitPhrases(s.getPhrasesEs()))
                .phrasesEn(splitPhrases(s.getPhrasesEn()))
                .position(s.getPosition())
                .build();
    }
}
