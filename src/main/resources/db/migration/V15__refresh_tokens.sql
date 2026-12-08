-- Sessions: a short-lived access token (JWT, kept in the browser's memory) plus
-- a long-lived refresh token in an HttpOnly cookie. Refresh tokens are stored
-- only as SHA-256 hashes, rotate on every use, and belong to a "family" (one
-- login); reusing an already-rotated token revokes the whole family.
CREATE TABLE refresh_token
(
    id          BIGSERIAL PRIMARY KEY,
    user_id     BIGINT      NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    token_hash  VARCHAR(64) NOT NULL UNIQUE,
    family      VARCHAR(36) NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    expires_at  TIMESTAMPTZ NOT NULL,
    revoked_at  TIMESTAMPTZ,
    -- true when revoked because it was exchanged for the next token (not by a logout)
    rotated     BOOLEAN     NOT NULL DEFAULT FALSE
);
CREATE INDEX refresh_token_user_idx ON refresh_token (user_id);
CREATE INDEX refresh_token_family_idx ON refresh_token (family);
CREATE INDEX refresh_token_expires_idx ON refresh_token (expires_at);

-- Raised on a password change or "sign out everywhere": access tokens carry the
-- version they were issued with and stop working once it no longer matches.
ALTER TABLE app_user ADD COLUMN token_version INT NOT NULL DEFAULT 0;
