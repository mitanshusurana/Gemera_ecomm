package com.jewelry.backend.service;

import com.jewelry.backend.controller.FeedController;
import com.jewelry.backend.entity.Product;
import com.jewelry.backend.service.FeedService.FeedItem;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What goes into the shopping feeds and how it is written. A draft or an
 * unpriced product must never reach Google or Instagram, and a product name
 * must not be able to break the XML or shift a CSV column.
 */
class FeedServiceTest {

    private static Product sellable() {
        Product p = new Product();
        p.setName("6.00 ct Emerald Oval");
        p.setSku("ST-PR-EME-1BA9");
        p.setPrice(new BigDecimal("24000"));
        p.setStock(1);
        p.setImages(List.of("https://cdn.example/a.webp", "https://cdn.example/b.webp"));
        return p;
    }

    private static FeedItem item(String title, String description, List<String> images) {
        return new FeedItem(UUID.fromString("00000000-0000-0000-0000-000000000001"), "ST-PR-EME-1BA9", title, description,
                "https://shop.example/products/00000000-0000-0000-0000-000000000001", images, true, "24000.00 INR",
                "Loose Gemstones > Precious > Emerald (Panna)");
    }

    @Test
    void onlyPublishedPricedPhotographedProductsAreInTheFeeds() {
        assertThat(FeedService.exclusionReason(sellable())).isNull();

        Product draft = sellable();
        draft.setPublished(Boolean.FALSE);
        assertThat(FeedService.exclusionReason(draft)).isEqualTo("Draft (not published)");

        Product optedOut = sellable();
        optedOut.setExcludeFromFeeds(Boolean.TRUE);
        assertThat(FeedService.exclusionReason(optedOut)).isEqualTo("Excluded from feeds");

        Product unpriced = sellable();
        unpriced.setPrice(null);
        assertThat(FeedService.exclusionReason(unpriced)).isEqualTo("No price");

        Product free = sellable();
        free.setPrice(BigDecimal.ZERO);
        assertThat(FeedService.exclusionReason(free)).isEqualTo("No price");

        Product noPhoto = sellable();
        noPhoto.setImages(List.of());
        assertThat(FeedService.exclusionReason(noPhoto)).isEqualTo("No photo");

        // A photo that is not https cannot be shown by the channels, so it does not count.
        Product insecurePhoto = sellable();
        insecurePhoto.setImages(List.of("http://cdn.example/a.jpg"));
        assertThat(FeedService.exclusionReason(insecurePhoto)).isEqualTo("No photo");

        Product noSku = sellable();
        noSku.setSku(" ");
        assertThat(FeedService.exclusionReason(noSku)).isEqualTo("No SKU");
    }

    @Test
    void moneyIsTwoDecimalsWithTheCurrency() {
        assertThat(FeedService.money(new BigDecimal("16500"))).isEqualTo("16500.00 INR");
        assertThat(FeedService.money(new BigDecimal("999.999"))).isEqualTo("1000.00 INR");
    }

    @Test
    void googleFeedCarriesWhatMerchantCenterRequires() {
        String xml = FeedService.googleXml(List.of(item("6.00 ct Emerald Oval", "Treatment: none as declared.",
                List.of("https://cdn.example/a.webp", "https://cdn.example/b.webp"))), "https://shop.example/");
        assertThat(xml).startsWith("<?xml version=\"1.0\" encoding=\"UTF-8\"?>");
        assertThat(xml).contains("xmlns:g=\"http://base.google.com/ns/1.0\"")
                .contains("<link>https://shop.example</link>")
                .contains("<g:id>ST-PR-EME-1BA9</g:id>")
                .contains("<g:title>6.00 ct Emerald Oval</g:title>")
                .contains("<g:link>https://shop.example/products/00000000-0000-0000-0000-000000000001</g:link>")
                .contains("<g:image_link>https://cdn.example/a.webp</g:image_link>")
                .contains("<g:additional_image_link>https://cdn.example/b.webp</g:additional_image_link>")
                .contains("<g:availability>in_stock</g:availability>")
                .contains("<g:price>24000.00 INR</g:price>")
                .contains("<g:condition>new</g:condition>")
                .contains("<g:brand>Caratloop</g:brand>")
                .contains("<g:identifier_exists>no</g:identifier_exists>")
                .contains("<g:product_type>Loose Gemstones &gt; Precious &gt; Emerald (Panna)</g:product_type>");
    }

    @Test
    void aProductNameCannotBreakTheXml() {
        String xml = FeedService.googleXml(List.of(item("Ruby <b>&</b> \"best\" </g:title>", "a\u0001b",
                List.of("https://cdn.example/a.webp"))), "https://shop.example");
        assertThat(xml).contains("<g:title>Ruby &lt;b&gt;&amp;&lt;/b&gt; &quot;best&quot; &lt;/g:title&gt;</g:title>");
        assertThat(xml).contains("<g:description>ab</g:description>");   // the control character is dropped
        assertThat(xml).doesNotContain("additional_image_link");
    }

    @Test
    void metaFeedQuotesEveryCellAndSendsWebpThroughTheJpegRoute() {
        FeedItem it = item("Emerald, \"oval\"\nfine", "Line one\r\nline two",
                List.of("https://cdn.example/a.webp", "https://cdn.example/b.jpg"));
        String csv = FeedService.facebookCsv(List.of(it),
                (item, index) -> FeedController.metaImage("https://api.example", item, index));
        String[] lines = csv.split("\n");
        assertThat(lines).hasSize(2);   // header and one row: the line breaks inside cells were flattened
        assertThat(lines[0]).isEqualTo("id,title,description,availability,condition,price,link,image_link,brand,additional_image_link,product_type");
        assertThat(lines[1]).startsWith("\"ST-PR-EME-1BA9\",\"Emerald, \"\"oval\"\" fine\",\"Line one line two\",\"in stock\",\"new\",\"24000.00 INR\",");
        assertThat(lines[1]).contains("\"https://api.example/api/v1/feeds/image/00000000-0000-0000-0000-000000000001/0.jpg\"");
        assertThat(lines[1]).contains("\"https://cdn.example/b.jpg\"");   // already a JPEG: linked directly
    }

    @Test
    void jpegAndPngAreRecognisedByExtensionOnly() {
        assertThat(FeedImageService.isJpegOrPng("https://cdn.example/a.JPG")).isTrue();
        assertThat(FeedImageService.isJpegOrPng("https://cdn.example/a.jpeg?v=2")).isTrue();
        assertThat(FeedImageService.isJpegOrPng("https://cdn.example/a.png")).isTrue();
        assertThat(FeedImageService.isJpegOrPng("https://cdn.example/a.webp")).isFalse();
        assertThat(FeedImageService.isJpegOrPng("https://cdn.example/jpg/a.webp")).isFalse();
        assertThat(FeedImageService.isJpegOrPng(null)).isFalse();
        // The cache file name is a hash: nothing from the URL can become a path.
        assertThat(FeedImageService.cacheName("https://cdn.example/../../etc/passwd")).matches("[0-9a-f]{32}\\.jpg");
    }

    @Test
    void longTextIsCutAndUrlsLoseTheirTrailingSlash() {
        assertThat(FeedService.limit("x".repeat(200), 150)).hasSize(150);
        assertThat(FeedService.limit(null, 150)).isEmpty();
        assertThat(FeedService.trimSlash("https://shop.example//")).isEqualTo("https://shop.example");
        assertThat(FeedService.extraImages(List.of("a"))).isEmpty();
        assertThat(FeedService.extraImages(java.util.stream.IntStream.range(0, 20).mapToObj(i -> "i" + i).toList())).hasSize(10);
    }
}
