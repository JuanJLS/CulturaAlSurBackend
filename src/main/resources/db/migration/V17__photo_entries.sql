-- Photo entries: posts made of photos, shown with their own page layout.
-- photo_layout is null for ordinary articles.
ALTER TABLE post ADD COLUMN photo_layout VARCHAR(12);
ALTER TABLE post ADD COLUMN photo_captions BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE post ADD COLUMN photo_dark BOOLEAN NOT NULL DEFAULT FALSE;
