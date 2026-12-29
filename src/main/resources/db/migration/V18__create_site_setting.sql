-- Small site-wide settings edited from the admin panel (e.g. the Google Analytics ID).
CREATE TABLE site_setting
(
    setting_key   VARCHAR(60)  PRIMARY KEY,
    setting_value VARCHAR(255) NOT NULL
);
