package com.jewelry.backend.service;

import com.jewelry.backend.entity.Category;
import com.jewelry.backend.entity.Product;
import com.jewelry.backend.repository.CategoryRepository;
import com.jewelry.backend.repository.ProductRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Product feeds for the shopping channels (Google Merchant Center, the Meta
 * catalogue behind Instagram, Facebook and WhatsApp) and a plain CSV.
 *
 * A feed is a live view of the catalogue: the channel fetches the URL on its
 * own schedule, so publishing, repricing or selling a product needs no export
 * step. A product is in the feeds when it is published, has a price, a photo,
 * a name and a SKU, and the owner has not excluded it. Everything else is
 * listed, with the reason, by {@link #status()} for the admin.
 *
 * Only what the product record says goes into a feed. Nothing here adds
 * claims (natural, certified, origin) that the listing itself does not make.
 */
@Service
public class FeedService {

    public static final String BRAND = "Caratloop";
    /** Shopping channels cap additional images; ten is within both Google's and Meta's limits. */
    static final int MAX_EXTRA_IMAGES = 10;

    @Autowired
    ProductRepository productRepository;

    @Autowired
    CategoryRepository categoryRepository;

    @Value("${app.frontend-url:http://localhost:4200}")
    String frontendUrl;

    /** One product as the channels need it. Money is already formatted ("16500.00 INR"). */
    public record FeedItem(
            UUID productId,
            String id,
            String title,
            String description,
            String link,
            List<String> images,
            boolean inStock,
            String price,
            String productType) {
    }

    /** A product that is not in the feeds, and why. */
    public record Exclusion(UUID id, String sku, String name, String reason) {
    }

    // ------------------------------------------------------------------
    // Which products
    // ------------------------------------------------------------------

    /** Null when the product belongs in the feeds; otherwise the reason it does not. */
    public static String exclusionReason(Product product) {
        if (product == null) {
            return "Missing product";
        }
        if (ProductService.isDraft(product)) {
            return "Draft (not published)";
        }
        if (Boolean.TRUE.equals(product.getExcludeFromFeeds())) {
            return "Excluded from feeds";
        }
        if (isBlank(product.getName())) {
            return "No name";
        }
        if (isBlank(product.getSku())) {
            return "No SKU";
        }
        if (product.getPrice() == null || product.getPrice().signum() <= 0) {
            return "No price";
        }
        if (firstImages(product).isEmpty()) {
            return "No photo";
        }
        return null;
    }

    /** Usable image URLs in the product's own order: https only, blanks dropped. */
    static List<String> firstImages(Product product) {
        List<String> out = new ArrayList<>();
        if (product.getImages() != null) {
            for (String url : product.getImages()) {
                if (url != null && url.trim().toLowerCase(Locale.ROOT).startsWith("https://")) {
                    out.add(url.trim());
                }
            }
        }
        return out;
    }

    @Transactional(readOnly = true)
    public List<FeedItem> items() {
        String base = trimSlash(frontendUrl);
        Map<String, String> typeCache = new HashMap<>();
        List<Product> products = new ArrayList<>(productRepository.findAll());
        products.sort(Comparator.comparing((Product p) -> p.getName() == null ? "" : p.getName().toLowerCase(Locale.ROOT)));
        List<FeedItem> items = new ArrayList<>();
        for (Product product : products) {
            if (exclusionReason(product) != null) {
                continue;
            }
            String description = isBlank(product.getDescription()) ? product.getName() : product.getDescription().trim();
            items.add(new FeedItem(
                    product.getId(),
                    product.getSku().trim(),
                    product.getName().trim(),
                    description,
                    base + "/products/" + product.getId(),
                    firstImages(product),
                    product.getStock() == null || product.getStock() > 0,
                    money(product.getPrice()),
                    typeCache.computeIfAbsent(product.getCategory() == null ? "" : product.getCategory(), this::productType)));
        }
        return items;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> status() {
        int published = 0;
        int included = 0;
        List<Exclusion> excluded = new ArrayList<>();
        for (Product product : productRepository.findAll()) {
            if (!ProductService.isDraft(product)) {
                published++;
            }
            String reason = exclusionReason(product);
            if (reason == null) {
                included++;
            } else {
                excluded.add(new Exclusion(product.getId(), product.getSku(), product.getName(), reason));
            }
        }
        excluded.sort(Comparator.comparing((Exclusion e) -> e.reason()).thenComparing(e -> e.name() == null ? "" : e.name()));
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("published", published);
        out.put("includedInFeeds", included);
        out.put("excluded", excluded);
        return out;
    }

    /** "Loose Gemstones > Precious > Ruby (Manik)" from the category tree; the raw name when it is not a category. */
    String productType(String categoryName) {
        if (isBlank(categoryName)) {
            return "";
        }
        List<Category> matches = categoryRepository.findByNameIgnoreCase(categoryName.trim());
        if (matches == null || matches.isEmpty()) {
            return categoryName.trim();
        }
        List<String> path = new ArrayList<>();
        Category node = matches.get(0);
        for (int depth = 0; node != null && depth < 8; depth++) {   // the tree is three deep; the bound stops a cycle
            path.add(0, isBlank(node.getDisplayName()) ? node.getName() : node.getDisplayName().trim());
            node = node.getParent();
        }
        return String.join(" > ", path);
    }

    // ------------------------------------------------------------------
    // Formats
    // ------------------------------------------------------------------

    /**
     * RSS 2.0 with Google's g: namespace, the format Merchant Center reads.
     * No GTIN exists for a one-off stone, hence identifier_exists = no.
     */
    public static String googleXml(List<FeedItem> items, String storeUrl) {
        StringBuilder xml = new StringBuilder(4096);
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        xml.append("<rss version=\"2.0\" xmlns:g=\"http://base.google.com/ns/1.0\">\n<channel>\n");
        xml.append("<title>").append(xml(BRAND)).append("</title>\n");
        xml.append("<link>").append(xml(trimSlash(storeUrl))).append("</link>\n");
        xml.append("<description>").append(xml(BRAND + " products")).append("</description>\n");
        for (FeedItem item : items) {
            xml.append("<item>\n");
            tag(xml, "g:id", item.id());
            tag(xml, "g:title", limit(item.title(), 150));
            tag(xml, "g:description", limit(item.description(), 5000));
            tag(xml, "g:link", item.link());
            tag(xml, "g:image_link", item.images().get(0));
            for (String extra : extraImages(item.images())) {
                tag(xml, "g:additional_image_link", extra);
            }
            tag(xml, "g:availability", item.inStock() ? "in_stock" : "out_of_stock");
            tag(xml, "g:price", item.price());
            tag(xml, "g:condition", "new");
            tag(xml, "g:brand", BRAND);
            tag(xml, "g:identifier_exists", "no");
            if (!isBlank(item.productType())) {
                tag(xml, "g:product_type", item.productType());
            }
            xml.append("</item>\n");
        }
        xml.append("</channel>\n</rss>\n");
        return xml.toString();
    }

    /**
     * The CSV Meta's Commerce Manager reads for the catalogue that Instagram,
     * Facebook and WhatsApp share. {@code imageUrl} turns a stored image into
     * the URL the feed should carry (Meta's documented formats are JPEG and
     * PNG, so WebP photos go through the JPEG endpoint).
     */
    public static String facebookCsv(List<FeedItem> items, java.util.function.BiFunction<FeedItem, Integer, String> imageUrl) {
        StringBuilder csv = new StringBuilder(4096);
        csv.append("id,title,description,availability,condition,price,link,image_link,brand,additional_image_link,product_type\n");
        for (FeedItem item : items) {
            List<String> extras = new ArrayList<>();
            for (int i = 1; i < item.images().size() && i <= MAX_EXTRA_IMAGES; i++) {
                extras.add(imageUrl.apply(item, i));
            }
            row(csv,
                    item.id(),
                    limit(item.title(), 150),
                    limit(item.description(), 5000),
                    item.inStock() ? "in stock" : "out of stock",
                    "new",
                    item.price(),
                    item.link(),
                    imageUrl.apply(item, 0),
                    BRAND,
                    String.join(",", extras),
                    item.productType());
        }
        return csv.toString();
    }

    /** A plain list for spreadsheets and marketplaces that take a simple upload. */
    public static String productsCsv(List<FeedItem> items) {
        StringBuilder csv = new StringBuilder(4096);
        csv.append("sku,name,description,price,in_stock,category,link,image\n");
        for (FeedItem item : items) {
            row(csv, item.id(), item.title(), item.description(), item.price(), item.inStock() ? "yes" : "no",
                    item.productType(), item.link(), item.images().get(0));
        }
        return csv.toString();
    }

    static List<String> extraImages(List<String> images) {
        return images.size() <= 1 ? List.of() : images.subList(1, Math.min(images.size(), 1 + MAX_EXTRA_IMAGES));
    }

    /** "16500.00 INR": two decimals and the ISO currency, as both channels expect. */
    static String money(BigDecimal price) {
        return price.setScale(2, RoundingMode.HALF_UP).toPlainString() + " INR";
    }

    private static void tag(StringBuilder xml, String name, String value) {
        xml.append('<').append(name).append('>').append(xml(value)).append("</").append(name).append(">\n");
    }

    /** Escapes text for XML and drops the control characters XML 1.0 forbids. */
    static String xml(String value) {
        if (value == null) {
            return "";
        }
        StringBuilder out = new StringBuilder(value.length() + 16);
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '"' -> out.append("&quot;");
                case '\'' -> out.append("&apos;");
                default -> {
                    if (c >= 0x20 || c == '\n' || c == '\t') {
                        out.append(c);
                    }
                }
            }
        }
        return out.toString();
    }

    private static void row(StringBuilder csv, String... cells) {
        for (int i = 0; i < cells.length; i++) {
            if (i > 0) {
                csv.append(',');
            }
            csv.append(csv(cells[i]));
        }
        csv.append('\n');
    }

    /** One CSV cell: always quoted, quotes doubled, line breaks flattened to spaces. */
    static String csv(String value) {
        String text = value == null ? "" : value.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ');
        return '"' + text.replace("\"", "\"\"") + '"';
    }

    static String limit(String value, int max) {
        if (value == null) {
            return "";
        }
        String text = value.trim();
        return text.length() <= max ? text : text.substring(0, max).trim();
    }

    public static String trimSlash(String url) {
        if (url == null) {
            return "";
        }
        String text = url.trim();
        while (text.endsWith("/")) {
            text = text.substring(0, text.length() - 1);
        }
        return text;
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
