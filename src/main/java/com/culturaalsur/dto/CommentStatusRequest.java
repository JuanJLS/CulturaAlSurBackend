package com.culturaalsur.dto;

import com.culturaalsur.entity.CommentStatus;
import jakarta.validation.constraints.NotNull;

/** Body of PUT /api/admin/comments/{id}/status. */
public record CommentStatusRequest(@NotNull CommentStatus status) {
}
