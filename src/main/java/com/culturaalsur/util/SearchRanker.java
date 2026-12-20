package com.culturaalsur.util;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/**
 * Relevance of a post for a search text. Deliberately broad: case and accents
 * are ignored, any one word is enough to match, and small typos still match.
 */
public final class SearchRanker {

    /** Longest search text used; anything after it is ignored. */
    static final int MAX_QUERY_LENGTH = 100;

    /** Words that say nothing on their own; skipped unless the search has no other word. */
    private static final Set<String> STOPWORDS = Set.of(
            "a", "al", "con", "de", "del", "el", "en", "la", "las", "lo", "los", "o", "para",
            "por", "que", "un", "una", "y", "an", "and", "in", "of", "on", "or", "the", "to");

    private static final int TITLE = 10;
    private static final int TAG = 8;
    private static final int SECTION = 6;
    private static final int SUMMARY = 4;
    private static final int BODY = 1;

    private final String phrase;
    private final List<String> terms;

    public SearchRanker(String query) {
        String q = query.length() > MAX_QUERY_LENGTH ? query.substring(0, MAX_QUERY_LENGTH) : query;
        phrase = fold(q).trim();
        List<String> all = Arrays.stream(phrase.split("[\\s,;#]+"))
                .filter(t -> !t.isEmpty()).distinct().toList();
        List<String> meaningful = all.stream().filter(t -> !STOPWORDS.contains(t)).toList();
        terms = meaningful.isEmpty() ? all : meaningful;
    }

    /** Lower-case without accents: "Imágenes" becomes "imagenes". */
    static String fold(String text) {
        if (text == null) return "";
        return Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase();
    }

    /**
     * 0 when the post does not match; the higher, the more relevant.
     *
     * @param section the section's slug and names, space separated
     * @param body    the body as stored (HTML)
     */
    public int score(String title, String tag, String section, String summary, String body) {
        String t = fold(title);
        String g = fold(tag);
        String s = fold(section);
        String a = fold(summary);
        String b = fold(PlainText.of(body));

        int score = 0;
        int found = 0;
        for (String term : terms) {
            int points = points(term, t, TITLE) + points(term, g, TAG) + points(term, s, SECTION)
                    + (contains(a, term) ? SUMMARY : 0) + (contains(b, term) ? BODY : 0);
            if (points > 0) found++;
            score += points;
        }
        if (score == 0) return 0;
        // Posts matching more of the words, or the whole phrase, come first.
        if (!phrase.isEmpty() && t.contains(phrase)) score += TITLE;
        return found * 100 + score;
    }

    /** Full weight for a literal match, half for a word that is only close (a typo, a plural). */
    private static int points(String term, String text, int weight) {
        if (contains(text, term)) return weight;
        return hasSimilarWord(text, term) ? weight / 2 : 0;
    }

    /** One or two letters only match the start of a word, or almost every text would match. */
    private static boolean contains(String text, String term) {
        if (term.length() > 2) return text.contains(term);
        for (int i = text.indexOf(term); i >= 0; i = text.indexOf(term, i + 1)) {
            if (i == 0 || !Character.isLetterOrDigit(text.charAt(i - 1))) return true;
        }
        return false;
    }

    private static boolean hasSimilarWord(String text, String term) {
        if (term.length() < 4) return false;
        int allowed = term.length() < 8 ? 1 : 2;
        for (String word : text.split("[^\\p{L}\\p{N}]+")) {
            if (Math.abs(word.length() - term.length()) <= allowed && distance(word, term) <= allowed) {
                return true;
            }
        }
        return false;
    }

    /** Edits (insert, delete, replace, swap of neighbours) turning one word into the other. */
    private static int distance(String a, String b) {
        List<int[]> rows = new ArrayList<>();
        for (int i = 0; i <= a.length(); i++) {
            int[] row = new int[b.length() + 1];
            rows.add(row);
            for (int j = 0; j <= b.length(); j++) {
                if (i == 0 || j == 0) {
                    row[j] = i + j;
                    continue;
                }
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                row[j] = Math.min(Math.min(row[j - 1] + 1, rows.get(i - 1)[j] + 1), rows.get(i - 1)[j - 1] + cost);
                if (i > 1 && j > 1 && a.charAt(i - 1) == b.charAt(j - 2) && a.charAt(i - 2) == b.charAt(j - 1)) {
                    row[j] = Math.min(row[j], rows.get(i - 2)[j - 2] + 1);
                }
            }
        }
        return rows.get(a.length())[b.length()];
    }
}
