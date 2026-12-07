package com.culturaalsur.repository;

import com.culturaalsur.entity.SiteSection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface SiteSectionRepository extends JpaRepository<SiteSection, Long> {
    List<SiteSection> findAllByOrderByPositionAscIdAsc();
    boolean existsBySlug(String slug);
    boolean existsBySlugAndIdNot(String slug, Long id);

    @Query("SELECT COALESCE(MAX(s.position), -1) FROM SiteSection s")
    int findMaxPosition();
}
