-- Drafts and scheduled posts: a post is public only when its status is
-- PUBLISHED and its published_at has passed. Every existing post is published,
-- dated when it was created.
--
-- Timestamps become timestamptz (absolute instants). The old values were written
-- in the application server's local time; the JDBC driver sets the session time
-- zone to the server's, so they are read in that zone here.
ALTER TABLE post ALTER COLUMN created_at TYPE TIMESTAMPTZ USING created_at AT TIME ZONE current_setting('TimeZone');
ALTER TABLE comment ALTER COLUMN created_at TYPE TIMESTAMPTZ USING created_at AT TIME ZONE current_setting('TimeZone');

ALTER TABLE post ADD COLUMN status VARCHAR(10) NOT NULL DEFAULT 'PUBLISHED';
ALTER TABLE post ADD COLUMN published_at TIMESTAMPTZ;
ALTER TABLE post ADD COLUMN updated_at TIMESTAMPTZ;
UPDATE post SET published_at = created_at, updated_at = created_at;
ALTER TABLE post ALTER COLUMN status SET DEFAULT 'DRAFT';

CREATE INDEX post_status_published_idx ON post (status, published_at DESC);
