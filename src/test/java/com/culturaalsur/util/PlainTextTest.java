package com.culturaalsur.util;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PlainTextTest {

    @Test
    void stripsTagsFiguresAndLegacyMarkers() {
        String html = "<p>Hola <strong>mundo</strong>&nbsp;&amp; más</p>"
                + "<figure><img src=\"/media/a.jpg\"><figcaption>Pie</figcaption></figure>[[img:0]]";

        assertThat(PlainText.of(html)).isEqualTo("Hola mundo & más");
    }

    @Test
    void readingMinutes_roundsAtTwoHundredWordsPerMinute() {
        assertThat(PlainText.readingMinutes(null)).isEqualTo(1);
        assertThat(PlainText.readingMinutes("<p>short</p>")).isEqualTo(1);
        assertThat(PlainText.readingMinutes("<p>" + "word ".repeat(1000) + "</p>")).isEqualTo(5);
        assertThat(PlainText.readingMinutes("word ".repeat(700))).isEqualTo(4);
    }
}
