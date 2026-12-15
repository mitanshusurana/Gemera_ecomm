package com.jewelry.backend.controller;

import com.jewelry.backend.entity.Product;
import com.jewelry.backend.repository.ProductRepository;
import com.jewelry.backend.service.FeedImageService;
import com.jewelry.backend.service.FeedService;
import com.jewelry.backend.service.FeedService.FeedItem;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.persistence.EntityNotFoundException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.net.URI;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Public product feeds (the channels fetch these without signing in) and the
 * staff view of what is and is not in them. See {@link FeedService}.
 */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Feeds", description = "Product feeds for Google Merchant Center and the Meta catalogue")
public class FeedController {

    private static final MediaType CSV = new MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8);
    private static final MediaType XML = new MediaType("application", "xml", java.nio.charset.StandardCharsets.UTF_8);

    @Autowired
    FeedService feedService;

    @Autowired
    FeedImageService feedImageService;

    @Autowired
    ProductRepository productRepository;

    @Value("${app.frontend-url:http://localhost:4200}")
    String frontendUrl;

    @GetMapping("/feeds/google.xml")
    @Operation(summary = "Google Merchant Center feed (RSS 2.0 with the g: namespace)")
    public ResponseEntity<String> google() {
        return feed(XML, FeedService.googleXml(feedService.items(), frontendUrl));
    }

    @GetMapping("/feeds/facebook.csv")
    @Operation(summary = "Meta catalogue feed for Instagram, Facebook and WhatsApp (CSV)")
    public ResponseEntity<String> facebook(HttpServletRequest request) {
        String api = publicBase(request);
        return feed(CSV, FeedService.facebookCsv(feedService.items(), (item, index) -> metaImage(api, item, index)));
    }

    @GetMapping("/feeds/products.csv")
    @Operation(summary = "Plain product list (CSV)")
    public ResponseEntity<String> products() {
        return feed(CSV, FeedService.productsCsv(feedService.items()));
    }

    /**
     * The n-th photo of a product as a JPEG, for channels that do not read
     * WebP. Only products that are in the feeds are served, and the source is
     * always the product's own stored photo.
     */
    @GetMapping("/feeds/image/{productId}/{index}.jpg")
    @Transactional(readOnly = true)
    @Operation(summary = "A feed product's photo as JPEG")
    public ResponseEntity<Resource> image(@PathVariable UUID productId, @PathVariable int index) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new EntityNotFoundException("Product not found"));
        if (FeedService.exclusionReason(product) != null) {
            throw new EntityNotFoundException("Product not found");
        }
        List<String> images = product.getImages().stream()
                .filter(url -> url != null && url.trim().toLowerCase(java.util.Locale.ROOT).startsWith("https://"))
                .map(String::trim)
                .toList();
        if (index < 0 || index >= images.size()) {
            throw new EntityNotFoundException("Photo not found");
        }
        String source = images.get(index);
        if (FeedImageService.isJpegOrPng(source)) {
            return ResponseEntity.status(302).location(URI.create(source)).build();
        }
        try {
            return ResponseEntity.ok()
                    .contentType(MediaType.IMAGE_JPEG)
                    .cacheControl(CacheControl.maxAge(7, TimeUnit.DAYS).cachePublic())
                    .body(new FileSystemResource(feedImageService.jpeg(source)));
        } catch (IOException e) {
            java.util.logging.Logger.getLogger(FeedController.class.getName())
                    .log(java.util.logging.Level.WARNING, "Feed image could not be prepared for product " + productId, e);
            return ResponseEntity.status(502).build();
        }
    }

    @GetMapping("/admin/feeds/status")
    @PreAuthorize("@access.has('products.read')")
    @Operation(summary = "How many products are in the feeds, which are not and why, and the feed URLs")
    public ResponseEntity<Map<String, Object>> status(HttpServletRequest request) {
        Map<String, Object> body = new LinkedHashMap<>(feedService.status());
        String base = publicBase(request) + "/api/v1/feeds";
        Map<String, String> urls = new LinkedHashMap<>();
        urls.put("google", base + "/google.xml");
        urls.put("facebook", base + "/facebook.csv");
        urls.put("csv", base + "/products.csv");
        body.put("urls", urls);
        return ResponseEntity.ok(body);
    }

    private static ResponseEntity<String> feed(MediaType type, String body) {
        return ResponseEntity.ok()
                .contentType(type)
                // Channels fetch on their own schedule; a short public cache only absorbs a burst of retries.
                .header(HttpHeaders.CACHE_CONTROL, "public, max-age=300")
                .body(body);
    }

    /** JPEG and PNG photos are linked directly; anything else goes through the JPEG endpoint. */
    public static String metaImage(String apiBase, FeedItem item, int index) {
        String stored = item.images().get(index);
        return FeedImageService.isJpegOrPng(stored)
                ? stored
                : apiBase + "/api/v1/feeds/image/" + item.productId() + "/" + index + ".jpg";
    }

    /**
     * This API's own public origin, as the caller reached it. The API sits
     * behind a reverse proxy that terminates TLS, so the scheme comes from
     * X-Forwarded-Proto when the proxy sets it.
     */
    static String publicBase(HttpServletRequest request) {
        String proto = firstValue(request.getHeader("X-Forwarded-Proto"));
        String host = firstValue(request.getHeader("X-Forwarded-Host"));
        if (proto == null || !(proto.equals("http") || proto.equals("https"))) {
            proto = request.getScheme();
        }
        if (host == null || !host.matches("[A-Za-z0-9.\\-]+(:\\d{1,5})?")) {
            host = request.getServerName() + (request.getServerPort() == 80 || request.getServerPort() == 443 ? "" : ":" + request.getServerPort());
        }
        return proto + "://" + host;
    }

    private static String firstValue(String header) {
        if (header == null) {
            return null;
        }
        String first = header.split(",")[0].trim();
        return first.isEmpty() ? null : first.toLowerCase(java.util.Locale.ROOT);
    }
}
