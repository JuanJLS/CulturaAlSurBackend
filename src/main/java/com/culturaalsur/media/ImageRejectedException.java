package com.culturaalsur.media;

import org.springframework.http.HttpStatus;

/** An upload that is not an acceptable image. Carries the HTTP status to answer with. */
public class ImageRejectedException extends RuntimeException {

    private final HttpStatus status;

    public ImageRejectedException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
