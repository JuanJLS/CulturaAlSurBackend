package com.culturaalsur.seo;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Public identity of the site (prefix {@code site}), used to build absolute
 * links in the sitemap, the RSS feed and robots.txt.
 *
 * @param url  public origin of the site, without a trailing slash (SITE_URL)
 * @param name site name shown in feed readers
 */
@ConfigurationProperties(prefix = "site")
public record SiteProperties(
        @DefaultValue("http://localhost:4200") String url,
        @DefaultValue("Cultura al Sur") String name,
        @DefaultValue("Cultura al sur del Sur") String description) {

    public SiteProperties {
        url = url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
