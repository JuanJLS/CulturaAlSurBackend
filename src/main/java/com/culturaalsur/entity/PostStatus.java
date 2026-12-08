package com.culturaalsur.entity;

/**
 * Publication state of a post. A PUBLISHED post whose publishedAt lies in the
 * future is "scheduled": it appears on its own once that time has passed.
 */
public enum PostStatus {
    DRAFT,
    PUBLISHED
}
