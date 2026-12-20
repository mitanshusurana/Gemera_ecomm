package com.jewelry.backend.service.social;

import com.jewelry.backend.dto.GrowthDtos.SocialPostRequest;
import com.jewelry.backend.entity.GlobalSetting;
import com.jewelry.backend.entity.Product;
import com.jewelry.backend.entity.SocialPost;
import com.jewelry.backend.repository.GlobalSettingRepository;
import com.jewelry.backend.repository.ProductRepository;
import com.jewelry.backend.repository.SocialPostRepository;
import com.jewelry.backend.security.AccessService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SocialPostServiceTest {

    private SocialPostService service;
    private AccessService access;
    private GlobalSettingRepository settings;
    private ProductRepository products;

    @BeforeEach
    void setUp() {
        SocialPostRepository repo = mock(SocialPostRepository.class);
        when(repo.save(any(SocialPost.class))).thenAnswer(inv -> {
            SocialPost p = inv.getArgument(0);
            if (p.getId() == null) p.setId(UUID.randomUUID());
            return p;
        });
        access = mock(AccessService.class);
        when(access.currentEmailOr(anyString())).thenReturn("someone");
        settings = mock(GlobalSettingRepository.class);
        when(settings.findBySettingKey(anyString())).thenReturn(Optional.empty());
        products = mock(ProductRepository.class);
        service = new SocialPostService();
        service.socialPostRepository = repo;
        service.productRepository = products;
        service.globalSettingRepository = settings;
        service.access = access;
        service.publisher = mock(MetaSocialPublisher.class);
        service.apiPublicUrl = "https://api.caratloop.com/api/v1/";
    }

    private SocialPostRequest instagram(boolean approve) {
        SocialPostRequest r = new SocialPostRequest();
        r.setChannel(SocialPost.Channel.INSTAGRAM);
        r.setImageUrl("https://cdn.example.com/a.jpg");
        r.setCaption("A 3.1 ct Zambian emerald, cut in Jaipur.");
        r.setApprove(approve);
        return r;
    }

    @Test
    void staffCanApproveOnCreate() {
        when(access.currentRole()).thenReturn("MANAGER");
        assertThat(service.create(instagram(true)).getStatus()).isEqualTo(SocialPost.Status.APPROVED);
    }

    @Test
    void automationPostsWaitForReviewUnlessAutoPublishIsOn() {
        when(access.currentRole()).thenReturn("AUTOMATION");
        assertThat(service.create(instagram(true)).getStatus()).isEqualTo(SocialPost.Status.DRAFT);

        GlobalSetting on = new GlobalSetting();
        on.setSettingKey(SocialPostService.AUTO_PUBLISH_SETTING);
        on.setSettingValue("true");
        when(settings.findBySettingKey(SocialPostService.AUTO_PUBLISH_SETTING)).thenReturn(Optional.of(on));
        assertThat(service.create(instagram(true)).getStatus()).isEqualTo(SocialPost.Status.APPROVED);
    }

    @Test
    void instagramNeedsAnImageAndAnHttpsUrl() {
        SocialPostRequest r = instagram(false);
        r.setImageUrl(null);
        assertThatThrownBy(() -> service.create(r)).isInstanceOf(IllegalArgumentException.class);
        r.setImageUrl("http://insecure/a.jpg");
        assertThatThrownBy(() -> service.create(r)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void whatsappStatusNeedsNoImage() {
        SocialPostRequest r = new SocialPostRequest();
        r.setChannel(SocialPost.Channel.WHATSAPP_STATUS);
        r.setCaption("New in: emerald studs.");
        assertThat(service.create(r).getStatus()).isEqualTo(SocialPost.Status.DRAFT);
    }

    @Test
    void webpProductPhotosGoThroughTheJpegCopy() {
        Product p = new Product();
        p.setId(UUID.randomUUID());
        p.setImages(List.of("https://cdn.example.com/x.webp"));
        when(products.findById(p.getId())).thenReturn(Optional.of(p));
        SocialPost post = new SocialPost();
        post.setProductId(p.getId());
        assertThat(service.resolveImageUrl(post))
                .isEqualTo("https://api.caratloop.com/api/v1/feeds/image/" + p.getId() + "/0.jpg");

        p.setImages(List.of("https://cdn.example.com/x.JPG"));
        assertThat(service.resolveImageUrl(post)).isEqualTo("https://cdn.example.com/x.JPG");
    }
}
