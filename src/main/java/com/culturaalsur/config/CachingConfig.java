package com.culturaalsur.config;

import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.filter.ShallowEtagHeaderFilter;

/**
 * Adds an ETag (hash of the body) to the public read endpoints. Together with
 * their {@code Cache-Control: no-cache}, a browser re-requesting unchanged data
 * gets an empty 304 instead of the whole JSON again, while edits still show up
 * immediately.
 */
@Configuration
public class CachingConfig {

    @Bean
    public FilterRegistrationBean<ShallowEtagHeaderFilter> etagFilter() {
        FilterRegistrationBean<ShallowEtagHeaderFilter> bean =
                new FilterRegistrationBean<>(new ShallowEtagHeaderFilter());
        bean.addUrlPatterns("/api/posts", "/api/posts/*", "/api/sections");
        bean.setName("etagFilter");
        return bean;
    }
}
