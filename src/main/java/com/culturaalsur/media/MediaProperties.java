package com.culturaalsur.media;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.util.List;

/**
 * Settings for uploaded images (prefix {@code media}).
 *
 * @param storageDir    directory the image files are written to; served at /media/**
 * @param maxUploadBytes largest accepted upload
 * @param maxPixels     largest accepted image area (guards against decompression bombs)
 * @param maxWidth      images wider than this are scaled down; this is the stored "full" size
 * @param variantWidths smaller copies generated for srcset (only those narrower than the image)
 */
@ConfigurationProperties(prefix = "media")
public record MediaProperties(
        @DefaultValue("./uploads") String storageDir,
        @DefaultValue("15728640") long maxUploadBytes,
        @DefaultValue("25000000") long maxPixels,
        @DefaultValue("1600") int maxWidth,
        @DefaultValue({"400", "800"}) List<Integer> variantWidths) {
}
