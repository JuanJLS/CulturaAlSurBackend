-- Site sections (Filosofía, Fotografía, …) shown in the home logo menu and the
-- side bar. Admins add, rename, reorder and delete them from the admin panel.
-- A section's slug matches post.category, so a section lists the posts filed under it.
CREATE TABLE site_section
(
    id         BIGSERIAL PRIMARY KEY,
    slug       VARCHAR(50)  NOT NULL UNIQUE,
    name_es    VARCHAR(80)  NOT NULL,
    name_en    VARCHAR(80)  NOT NULL,
    position   INT          NOT NULL DEFAULT 0,
    created_at TIMESTAMP    NOT NULL DEFAULT NOW()
);

INSERT INTO site_section (slug, name_es, name_en, position)
VALUES ('filosofia',  'Filosofía',  'Philosophy',  0),
       ('fotografia', 'Fotografía', 'Photography', 1),
       ('politica',   'Política',   'Politics',    2),
       ('literatura', 'Literatura', 'Literature',  3)
ON CONFLICT (slug) DO NOTHING;
