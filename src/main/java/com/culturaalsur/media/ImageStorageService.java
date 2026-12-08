package com.culturaalsur.media;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Validates uploaded images and stores them as files under {@code media.storage-dir},
 * served at {@code /media/**}.
 *
 * <ul>
 *   <li>The format is detected from the file's bytes, never from its name or the
 *       Content-Type the client claims. JPEG, PNG, GIF and WebP are accepted;
 *       SVG is refused because it can carry script.</li>
 *   <li>The pixel size is read from the header before decoding, so a small file
 *       claiming to be 100 000 × 100 000 px is refused without allocating it.</li>
 *   <li>Everything except GIF is decoded and re-encoded (JPEG, or PNG when it has
 *       transparency). That strips EXIF/GPS metadata and anything appended to
 *       the file. The EXIF orientation is applied first so photos stay upright.</li>
 *   <li>Images wider than {@code max-width} are scaled down, and narrower copies
 *       are written for each {@code variant-widths} entry, for {@code srcset}.</li>
 * </ul>
 *
 * Files are named after a hash of the uploaded bytes plus the stored size:
 * {@code {hash}_{W}x{H}.jpg}, with variants {@code {hash}_{W}x{H}-{w}.jpg}. The
 * name never changes for the same content, so files can be cached forever and
 * uploading the same image twice stores it once. The frontend derives the
 * variant URLs and the width/height attributes from that name.
 */
@Service
@Slf4j
public class ImageStorageService {

    public static final String PUBLIC_PREFIX = "/media/";

    /** File names this service writes; anything else under /media is not ours. */
    public static final Pattern FILE_NAME =
            Pattern.compile("([0-9a-f]{32})_(\\d{1,5})x(\\d{1,5})(?:-(\\d{1,5}))?\\.(jpg|png|gif)");

    private static final float JPEG_QUALITY = 0.85f;

    private final MediaProperties props;
    private final Path dir;

    public ImageStorageService(MediaProperties props) {
        this.props = props;
        this.dir = Path.of(props.storageDir()).toAbsolutePath().normalize();
        // Register the WebP/JPEG readers from the TwelveMonkeys jars with this
        // class loader (inside a Spring Boot fat jar they are not found otherwise).
        ImageIO.scanForPlugins();
        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot create media directory " + dir, e);
        }
        log.info("Media files are stored in {}", dir);
    }

    public Path directory() {
        return dir;
    }

    /** Validates, normalises and stores an image; returns where it is served. */
    public StoredImage store(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            throw new ImageRejectedException(HttpStatus.BAD_REQUEST, "Empty file");
        }
        if (bytes.length > props.maxUploadBytes()) {
            throw new ImageRejectedException(HttpStatus.PAYLOAD_TOO_LARGE, "File too large");
        }
        Format format = Format.sniff(bytes);
        if (format == null) {
            throw new ImageRejectedException(HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                    "Only JPEG, PNG, GIF and WebP images are accepted");
        }

        int[] size = readSize(bytes);
        if ((long) size[0] * size[1] > props.maxPixels()) {
            throw new ImageRejectedException(HttpStatus.PAYLOAD_TOO_LARGE, "Image dimensions too large");
        }

        String hash = hash(bytes);
        return format == Format.GIF ? storeGif(bytes, hash, size) : storeReencoded(bytes, format, hash);
    }

    // ── GIF: kept byte-for-byte so animations survive ─────────────────────────

    private StoredImage storeGif(byte[] bytes, String hash, int[] size) {
        String name = "%s_%dx%d.gif".formatted(hash, size[0], size[1]);
        writeIfAbsent(name, bytes);
        return new StoredImage(PUBLIC_PREFIX + name, size[0], size[1]);
    }

    // ── JPEG / PNG / WebP: decoded, oriented, scaled and re-encoded ───────────

    private StoredImage storeReencoded(byte[] bytes, Format format, String hash) {
        BufferedImage decoded = decode(bytes);
        boolean alpha = decoded.getColorModel().hasAlpha() && hasTransparentPixel(decoded);
        BufferedImage img = normalise(decoded, alpha);
        if (format == Format.JPEG) {
            img = ExifOrientation.apply(img, ExifOrientation.read(bytes));
        }

        BufferedImage full = img.getWidth() > props.maxWidth() ? scale(img, props.maxWidth()) : img;
        int w = full.getWidth();
        int h = full.getHeight();
        String ext = alpha ? "png" : "jpg";
        String base = "%s_%dx%d".formatted(hash, w, h);

        writeIfAbsent(base + "." + ext, () -> encode(full, ext));
        for (int variant : props.variantWidths()) {
            if (variant < w) {
                writeIfAbsent(base + "-" + variant + "." + ext, () -> encode(scale(full, variant), ext));
            }
        }
        return new StoredImage(PUBLIC_PREFIX + base + "." + ext, w, h);
    }

    private static BufferedImage decode(byte[] bytes) {
        try {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(bytes));
            if (img == null) throw new IOException("No reader");
            return img;
        } catch (IOException | RuntimeException e) {
            throw new ImageRejectedException(HttpStatus.BAD_REQUEST, "The image could not be read");
        }
    }

    /** Width and height from the image header, without decoding the pixels. */
    private static int[] readSize(byte[] bytes) {
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) throw new IOException("No reader");
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                return new int[]{reader.getWidth(0), reader.getHeight(0)};
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException e) {
            throw new ImageRejectedException(HttpStatus.BAD_REQUEST, "The image could not be read");
        }
    }

    /** Copies into a plain RGB/ARGB raster (palette, grey or CMYK images included). */
    private static BufferedImage normalise(BufferedImage src, boolean alpha) {
        BufferedImage out = new BufferedImage(src.getWidth(), src.getHeight(),
                alpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        if (!alpha) {
            g.setColor(java.awt.Color.WHITE); // transparent-but-unused pixels become white, not black
            g.fillRect(0, 0, src.getWidth(), src.getHeight());
        }
        g.drawImage(src, 0, 0, null);
        g.dispose();
        return out;
    }

    private static boolean hasTransparentPixel(BufferedImage img) {
        int stepX = Math.max(1, img.getWidth() / 256);
        int stepY = Math.max(1, img.getHeight() / 256);
        for (int y = 0; y < img.getHeight(); y += stepY) {
            for (int x = 0; x < img.getWidth(); x += stepX) {
                if ((img.getRGB(x, y) >>> 24) < 255) return true;
            }
        }
        return false;
    }

    /** Scales down to the given width, keeping the aspect ratio, in halving steps for quality. */
    private static BufferedImage scale(BufferedImage src, int targetWidth) {
        int targetHeight = Math.max(1, Math.round((float) src.getHeight() * targetWidth / src.getWidth()));
        BufferedImage current = src;
        int w = src.getWidth();
        int h = src.getHeight();
        do {
            w = Math.max(targetWidth, w / 2);
            h = w == targetWidth ? targetHeight : Math.max(targetHeight, h / 2);
            BufferedImage next = new BufferedImage(w, h, src.getType());
            Graphics2D g = next.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(current, 0, 0, w, h, null);
            g.dispose();
            current = next;
        } while (w > targetWidth);
        return current;
    }

    private static byte[] encode(BufferedImage img, String ext) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            if (ext.equals("png")) {
                ImageIO.write(img, "png", out);
                return out.toByteArray();
            }
            ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
            try (ImageOutputStream ios = ImageIO.createImageOutputStream(out)) {
                writer.setOutput(ios);
                ImageWriteParam param = writer.getDefaultWriteParam();
                param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                param.setCompressionQuality(JPEG_QUALITY);
                param.setProgressiveMode(ImageWriteParam.MODE_DEFAULT);
                writer.write(null, new IIOImage(img, null, null), param);
            } finally {
                writer.dispose();
            }
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // ── files ─────────────────────────────────────────────────────────────────

    private void writeIfAbsent(String name, byte[] bytes) {
        writeIfAbsent(name, () -> bytes);
    }

    /** Writes via a temp file + move, so a half-written file is never served. */
    private void writeIfAbsent(String name, java.util.function.Supplier<byte[]> content) {
        Path target = dir.resolve(name);
        if (Files.exists(target)) return;
        try {
            Path tmp = Files.createTempFile(dir, ".upload-", ".tmp");
            try {
                Files.write(tmp, content.get());
                // Temp files are owner-only; make the image world-readable so a
                // web server (nginx, a CDN origin) can serve the directory too.
                makeReadable(tmp);
                try {
                    Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(tmp);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot write media file " + name, e);
        }
    }

    private static void makeReadable(Path file) throws IOException {
        try {
            Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-r--r--"));
        } catch (UnsupportedOperationException e) {
            // Not a POSIX file system (Windows): default permissions apply.
        }
    }

    private static String hash(byte[] bytes) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
            return HexFormat.of().formatHex(digest, 0, 16);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** True if the URL points at a file this service stored. */
    public static boolean isStoredUrl(String url) {
        if (url == null || !url.startsWith(PUBLIC_PREFIX)) return false;
        Matcher m = FILE_NAME.matcher(url.substring(PUBLIC_PREFIX.length()));
        return m.matches();
    }

    private enum Format {
        JPEG, PNG, GIF, WEBP;

        static Format sniff(byte[] b) {
            if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) return JPEG;
            if (b.length >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G'
                    && b[4] == 0x0D && b[5] == 0x0A && b[6] == 0x1A && b[7] == 0x0A) return PNG;
            if (b.length >= 6 && b[0] == 'G' && b[1] == 'I' && b[2] == 'F' && b[3] == '8'
                    && (b[4] == '7' || b[4] == '9') && b[5] == 'a') return GIF;
            if (b.length >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                    && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') return WEBP;
            return null;
        }
    }
}
