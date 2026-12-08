package com.culturaalsur.media;

/** An image saved under /media: its public URL (the full-size file) and pixel size. */
public record StoredImage(String url, int width, int height) {
}
