package com.culturaalsur.media;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

/**
 * POST /api/media — upload one image (multipart field {@code file}); requires ROLE_ADMIN.
 * Returns {@code {"url": "/media/…", "width": …, "height": …}}.
 */
@RestController
@RequestMapping("/api/media")
@RequiredArgsConstructor
@Slf4j
public class MediaController {

    private final ImageStorageService storage;

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<StoredImage> upload(@RequestParam("file") MultipartFile file) throws IOException {
        StoredImage stored = storage.store(file.getBytes());
        log.info("Stored image {} ({}x{})", stored.url(), stored.width(), stored.height());
        return ResponseEntity.status(HttpStatus.CREATED).body(stored);
    }

    /** Rejections carry a short, client-safe reason (no file names or stack traces). */
    @ExceptionHandler(ImageRejectedException.class)
    public ResponseEntity<ProblemDetail> rejected(ImageRejectedException ex) {
        return ResponseEntity.status(ex.getStatus())
                .body(ProblemDetail.forStatusAndDetail(ex.getStatus(), ex.getMessage()));
    }
}
