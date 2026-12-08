package com.culturaalsur.util;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class SlugsTest {

    @Test
    void spanishTitle_becomesAsciiSlug() {
        assertThat(Slugs.slugify("¿Qué es la Filosofía? Año 2026")).isEqualTo("que-es-la-filosofia-ano-2026");
    }

    @Test
    void punctuationAndSpaces_collapse() {
        assertThat(Slugs.slugify("  Música  &  Cine — notas!! ")).isEqualTo("musica-cine-notas");
    }

    @Test
    void longTitle_isCutAtAWordBoundary() {
        String slug = Slugs.slugify("palabra ".repeat(30));
        assertThat(slug.length()).isLessThanOrEqualTo(Slugs.MAX_LENGTH);
        assertThat(slug).doesNotEndWith("-").endsWith("palabra");
    }

    @Test
    void unique_addsNumberedSuffix() {
        Set<String> taken = Set.of("hola", "hola-2");
        assertThat(Slugs.unique("Hola", taken::contains)).isEqualTo("hola-3");
    }

    @Test
    void titleWithoutLetters_fallsBackToPost() {
        assertThat(Slugs.unique("¡¿?!", s -> false)).isEqualTo("post");
    }
}
