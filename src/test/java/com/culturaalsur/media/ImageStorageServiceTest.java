package com.culturaalsur.media;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpStatus;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ImageStorageServiceTest {

    @TempDir
    Path dir;

    private ImageStorageService service;

    @BeforeEach
    void setUp() {
        service = new ImageStorageService(
                new MediaProperties(dir.toString(), 5_000_000, 25_000_000, 1600, List.of(400, 800)));
    }

    private static byte[] image(int w, int h, boolean alpha, String format) throws IOException {
        BufferedImage img = new BufferedImage(w, h, alpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(alpha ? new Color(255, 0, 0, 100) : Color.BLUE);
        g.fillRect(0, 0, w / 2, h);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, format, out);
        return out.toByteArray();
    }

    private BufferedImage read(String url) throws IOException {
        return ImageIO.read(dir.resolve(url.substring("/media/".length())).toFile());
    }

    @Test
    void largeJpeg_isScaledToMaxWidth_withSmallerVariants() throws IOException {
        StoredImage stored = service.store(image(3200, 1600, false, "jpg"));

        assertThat(stored.width()).isEqualTo(1600);
        assertThat(stored.height()).isEqualTo(800);
        assertThat(stored.url()).matches("/media/[0-9a-f]{32}_1600x800\\.jpg");
        assertThat(ImageStorageService.isStoredUrl(stored.url())).isTrue();

        String base = stored.url().replace(".jpg", "");
        assertThat(read(base + "-400.jpg").getWidth()).isEqualTo(400);
        assertThat(read(base + "-800.jpg").getHeight()).isEqualTo(400);
        assertThat(read(stored.url()).getWidth()).isEqualTo(1600);
    }

    @Test
    void smallImage_keepsSize_andGetsOnlyNarrowerVariants() throws IOException {
        StoredImage stored = service.store(image(600, 300, false, "png"));

        assertThat(stored.url()).endsWith("_600x300.jpg"); // opaque PNG → JPEG
        try (var files = Files.list(dir)) {
            assertThat(files.map(p -> p.getFileName().toString()))
                    .anyMatch(n -> n.endsWith("-400.jpg"))
                    .noneMatch(n -> n.endsWith("-800.jpg"));
        }
    }

    @Test
    void storedFiles_areWorldReadable() throws IOException {
        StoredImage stored = service.store(image(500, 300, false, "jpg"));

        assertThat(java.nio.file.attribute.PosixFilePermissions.toString(
                Files.getPosixFilePermissions(dir.resolve(stored.url().substring(7)))))
                .isEqualTo("rw-r--r--");
    }

    @Test
    void transparentPng_staysPng() throws IOException {
        StoredImage stored = service.store(image(100, 100, true, "png"));

        assertThat(stored.url()).endsWith("_100x100.png");
        assertThat(read(stored.url()).getColorModel().hasAlpha()).isTrue();
    }

    @Test
    void gif_isKeptByteForByte() throws IOException {
        byte[] gif = image(40, 20, false, "gif");

        StoredImage stored = service.store(gif);

        assertThat(stored.url()).endsWith("_40x20.gif");
        assertThat(Files.readAllBytes(dir.resolve(stored.url().substring(7)))).isEqualTo(gif);
    }

    @Test
    void sameContentTwice_sameFile() throws IOException {
        byte[] bytes = image(500, 500, false, "jpg");

        assertThat(service.store(bytes).url()).isEqualTo(service.store(bytes).url());
    }

    @Test
    void metadataAndTrailingBytes_areStripped() throws IOException {
        byte[] jpeg = image(300, 200, false, "jpg");
        byte[] withTrailer = new byte[jpeg.length + 12];
        System.arraycopy(jpeg, 0, withTrailer, 0, jpeg.length);
        System.arraycopy("<script>x()<".getBytes(StandardCharsets.US_ASCII), 0, withTrailer, jpeg.length, 12);

        StoredImage stored = service.store(withTrailer);

        byte[] written = Files.readAllBytes(dir.resolve(stored.url().substring(7)));
        assertThat(new String(written, StandardCharsets.ISO_8859_1)).doesNotContain("<script>");
    }

    @Test
    void svg_isRefused() {
        byte[] svg = "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>alert(1)</script></svg>"
                .getBytes(StandardCharsets.UTF_8);

        assertThatThrownBy(() -> service.store(svg))
                .isInstanceOf(ImageRejectedException.class)
                .extracting("status").isEqualTo(HttpStatus.UNSUPPORTED_MEDIA_TYPE);
    }

    @Test
    void htmlRenamedToJpg_isRefused() {
        assertThatThrownBy(() -> service.store("<html>hi</html>".getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(ImageRejectedException.class);
    }

    @Test
    void truncatedJpeg_isRefused() throws IOException {
        byte[] jpeg = image(300, 200, false, "jpg");
        byte[] broken = java.util.Arrays.copyOf(jpeg, 20);

        assertThatThrownBy(() -> service.store(broken)).isInstanceOf(ImageRejectedException.class);
    }

    @Test
    void tooManyPixels_isRefusedBeforeDecoding() throws IOException {
        ImageStorageService strict = new ImageStorageService(
                new MediaProperties(dir.toString(), 5_000_000, 10_000, 1600, List.of(400)));

        assertThatThrownBy(() -> strict.store(image(200, 200, false, "png")))
                .isInstanceOf(ImageRejectedException.class)
                .extracting("status").isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE);
    }

    @Test
    void tooManyBytes_isRefused() {
        ImageStorageService tiny = new ImageStorageService(
                new MediaProperties(dir.toString(), 10, 25_000_000, 1600, List.of(400)));

        assertThatThrownBy(() -> tiny.store(new byte[11]))
                .extracting("status").isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE);
    }

    @Test
    void exifOrientation6_isRotatedUpright() throws IOException {
        byte[] jpeg = withExifOrientation(image(400, 200, false, "jpg"), 6);

        StoredImage stored = service.store(jpeg);

        assertThat(stored.width()).isEqualTo(200);
        assertThat(stored.height()).isEqualTo(400);
        BufferedImage out = ImageIO.read(new ByteArrayInputStream(Files.readAllBytes(dir.resolve(stored.url().substring(7)))));
        assertThat(out.getWidth()).isEqualTo(200);
    }

    /** Inserts a minimal big-endian EXIF APP1 segment with the given orientation after SOI. */
    private static byte[] withExifOrientation(byte[] jpeg, int orientation) {
        byte[] tiff = {
                'M', 'M', 0, 42, 0, 0, 0, 8,         // header, IFD at offset 8
                0, 1,                                // 1 entry
                0x01, 0x12, 0, 3, 0, 0, 0, 1,        // tag 0x0112 SHORT count 1
                0, (byte) orientation, 0, 0,         // value
                0, 0, 0, 0                           // next IFD
        };
        byte[] exifHeader = {'E', 'x', 'i', 'f', 0, 0};
        int len = 2 + exifHeader.length + tiff.length;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(jpeg, 0, 2);
        out.write(0xFF);
        out.write(0xE1);
        out.write(len >> 8);
        out.write(len & 0xFF);
        out.writeBytes(exifHeader);
        out.writeBytes(tiff);
        out.write(jpeg, 2, jpeg.length - 2);
        return out.toByteArray();
    }
}
