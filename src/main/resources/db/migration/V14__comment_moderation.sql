-- Reader comments without an account: a display name, an optional email
-- (seen only by the admin) and a moderation status. Comments that already
-- exist were written by logged-in users and stay visible.
ALTER TABLE comment ADD COLUMN author_name VARCHAR(60);
ALTER TABLE comment ADD COLUMN author_email VARCHAR(254);
ALTER TABLE comment ADD COLUMN status VARCHAR(10) NOT NULL DEFAULT 'APPROVED';
ALTER TABLE comment ALTER COLUMN status SET DEFAULT 'PENDING';

CREATE INDEX comment_post_status_idx ON comment (post_id, status, created_at);
CREATE INDEX comment_status_created_idx ON comment (status, created_at);
