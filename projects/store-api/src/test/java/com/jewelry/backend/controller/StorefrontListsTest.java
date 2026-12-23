package com.jewelry.backend.controller;

import com.jewelry.backend.entity.GlobalSetting;
import com.jewelry.backend.entity.Product;
import com.jewelry.backend.repository.GlobalSettingRepository;
import com.jewelry.backend.repository.ProductRepository;
import com.jewelry.backend.service.ProductService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** What the storefront is told: filter values, public settings and the sitemap. */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class StorefrontListsTest {

    @Autowired ProductRepository productRepository;
    @Autowired ProductService productService;
    @Autowired GlobalSettingRepository globalSettingRepository;
    @Autowired SettingController settingController;
    @Autowired SitemapController sitemapController;

    private void product(String sku, String category, String style, String price, Boolean published) {
        Product p = new Product();
        p.setName(sku);
        p.setSku(sku);
        p.setCategory(category);
        p.setStyles(new java.util.ArrayList<>(List.of(style)));
        p.setPrice(new BigDecimal(price));
        p.setStock(1);
        p.setFeatured(false);
        p.setPublished(published);
        productRepository.saveAndFlush(p);
    }

    @Test
    void draftsAddNothingToTheFiltersOrTheSitemap() {
        product("FACET-LIVE", "facet-emerald-(panna)", "Facet oval", "20000", true);
        product("FACET-OLD", "facet-ruby", "Facet round", "15000", null);
        product("FACET-DRAFT", "facet-draft-category", "Facet heart", "9999999", false);

        var facets = productService.getFacets();
        assertThat(facets.getCategories()).contains("facet-emerald-(panna)", "facet-ruby")
                .doesNotContain("facet-draft-category");
        assertThat(facets.getStyles()).contains("Facet oval", "Facet round").doesNotContain("Facet heart");
        assertThat(facets.getPriceMax()).isLessThan(new BigDecimal("9999999"));

        assertThat(sitemapController.getSitemap())
                .contains("/products?category=facet-emerald-%28panna%29</loc>")
                .doesNotContain("facet-draft-category");
    }

    @Test
    void publicSettingsCarryThePoliciesAndWhetherOnlinePaymentWorks() {
        save("returnPolicyDays", "7");
        save("shippingPolicyText", "Shipping words");
        save("taxRateGemstones", "0.25");

        Map<String, String> body = settingController.getPublicSettings().getBody();
        assertThat(body).containsEntry("returnPolicyDays", "7")
                .containsEntry("shippingPolicyText", "Shipping words")
                .containsEntry("onlinePayments", "false")
                .doesNotContainKey("taxRateGemstones");
    }

    private void save(String key, String value) {
        GlobalSetting setting = globalSettingRepository.findAll().stream()
                .filter(s -> key.equals(s.getSettingKey())).findFirst().orElseGet(GlobalSetting::new);
        setting.setSettingKey(key);
        setting.setSettingValue(value);
        globalSettingRepository.saveAndFlush(setting);
    }
}
