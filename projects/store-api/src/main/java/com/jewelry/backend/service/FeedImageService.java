package com.jewelry.backend.service;

import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * JPEG copies of product photos for channels that do not take WebP.
 *
 * Product photos are stored as WebP. Google reads WebP; Meta's catalogue
 * documents JPEG and PNG only. Rather than store every photo twice, a JPEG is
 * made the first time a channel asks for one and kept in the temp directory,
 * keyed by the source URL, so a changed photo (a new URL) gets a new copy.
 *
 * The source is always one of a product's own stored image URLs, chosen by
 * the caller from the database; nothing in a request names a URL to fetch.
 */
@Service
public class FeedImageService {

    /** A product photo is a few hundred kilobytes; this bounds what is downloaded and converted. */
    static final long MAX_SOURCE_BYTES = 15L * 1024 * 1024;

    private final Path cacheDir = Path.of(System.getProperty("java.io.tmpdir"), "caratloop-feed-images");
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    /** True when the stored image is already in a format every channel takes. */
    public static boolean isJpegOrPng(String url) {
        if (url == null) {
            return false;
        }
        String path = url.toLowerCase(Locale.ROOT);
        int query = path.indexOf('?');
        if (query >= 0) {
            path = path.substring(0, query);
        }
        return path.endsWith(".jpg") || path.endsWith(".jpeg") || path.endsWith(".png");
    }

    /** File name of the cached JPEG for a source URL: a hash, so the URL never reaches the file system. */
    static String cacheName(String sourceUrl) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(sourceUrl.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 16) + ".jpg";
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    /**
     * The JPEG copy of {@code sourceUrl}, made now if this is the first request for it.
     *
     * @throws IOException when the photo cannot be fetched or converted
     */
    public Path jpeg(String sourceUrl) throws IOException {
        if (sourceUrl == null || !sourceUrl.toLowerCase(Locale.ROOT).startsWith("https://")) {
            throw new IOException("Photo is not an https URL");
        }
        Files.createDirectories(cacheDir);
        Path cached = cacheDir.resolve(cacheName(sourceUrl));
        if (Files.isRegularFile(cached) && Files.size(cached) > 0) {
            return cached;
        }
        synchronized (this) {   // one conversion at a time: the VM is small and a crawler asks for many at once
            if (Files.isRegularFile(cached) && Files.size(cached) > 0) {
                return cached;
            }
            Path source = Files.createTempFile(cacheDir, "src-", ".img");
            Path converted = Files.createTempFile(cacheDir, "out-", ".jpg");
            try {
                download(sourceUrl, source);
                convert(source, converted);
                Files.move(converted, cached, StandardCopyOption.REPLACE_EXISTING);
                return cached;
            } finally {
                Files.deleteIfExists(source);
                Files.deleteIfExists(converted);
            }
        }
    }

    private void download(String sourceUrl, Path target) throws IOException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(sourceUrl)).timeout(Duration.ofSeconds(30)).GET().build();
        try {
            HttpResponse<InputStream> response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream body = response.body()) {
                if (response.statusCode() != 200) {
                    throw new IOException("Photo store answered " + response.statusCode());
                }
                long copied = 0;
                byte[] buffer = new byte[16 * 1024];
                try (var out = Files.newOutputStream(target)) {
                    int read;
                    while ((read = body.read(buffer)) > 0) {
                        copied += read;
                        if (copied > MAX_SOURCE_BYTES) {
                            throw new IOException("Photo is larger than the limit");
                        }
                        out.write(buffer, 0, read);
                    }
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while fetching the photo", e);
        }
    }

    /** ImageMagick, as the upload path already uses: flatten onto white (JPEG has no transparency), keep the pixels. */
    private void convert(Path source, Path target) throws IOException {
        Process process = new ProcessBuilder(
                "magick", source.toAbsolutePath().toString(),
                "-background", "white", "-flatten",
                "-quality", "88",
                "jpg:" + target.toAbsolutePath())
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .start();
        try {
            if (!process.waitFor(60, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new IOException("Image conversion timed out");
            }
        } catch (InterruptedException e) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while converting the photo", e);
        }
        if (process.exitValue() != 0 || Files.size(target) == 0) {
            throw new IOException("Image conversion failed");
        }
    }
}
