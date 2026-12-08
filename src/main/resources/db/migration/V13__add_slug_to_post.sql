-- Readable, stable post URLs (/post/{slug}). Filled for existing posts at
-- startup by PostSlugBackfill (slugs are derived from titles in Java, which
-- handles accents without needing the unaccent extension).
ALTER TABLE post ADD COLUMN slug VARCHAR(120);
CREATE UNIQUE INDEX post_slug_key ON post (slug);
