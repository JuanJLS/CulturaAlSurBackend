-- Optional short summary shown on home cards, and an optional cover image
-- (stored as a data URL or remote URL, same as post_media.url).
ALTER TABLE post ADD COLUMN abstract_text VARCHAR(500);
ALTER TABLE post ADD COLUMN cover_image_url TEXT;
