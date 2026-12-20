package com.jewelry.backend.service.social;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;

/**
 * Publishes one photo post to Instagram (content publishing API: create a media container,
 * then publish it) or to a Facebook Page (POST /{page-id}/photos). Configured by
 * {@code social.meta.access-token} with {@code social.meta.instagram-user-id} and / or
 * {@code social.meta.facebook-page-id}; a channel without its id is "not configured" and
 * the job leaves its posts APPROVED. The token is never logged.
 */
@Component
public class MetaSocialPublisher {

    static final String GRAPH_BASE = "https://graph.facebook.com/v20.0";

    @Value("${social.meta.access-token:}")
    String accessToken;

    @Value("${social.meta.instagram-user-id:}")
    String instagramUserId;

    @Value("${social.meta.facebook-page-id:}")
    String facebookPageId;

    @Autowired
    ObjectMapper objectMapper;

    private volatile RestClient restClient;

    public record Published(String externalId, String permalink) {
    }

    /** A publishing failure with a message safe to store and show (no token). */
    public static class PublishException extends RuntimeException {
        public PublishException(String message) {
            super(message);
        }
    }

    public boolean instagramConfigured() {
        return notBlank(accessToken) && notBlank(instagramUserId);
    }

    public boolean facebookConfigured() {
        return notBlank(accessToken) && notBlank(facebookPageId);
    }

    public Published publishInstagram(String imageUrl, String caption) {
        if (!instagramConfigured()) throw new PublishException("Instagram is not configured");
        JsonNode container = post("/" + instagramUserId.trim() + "/media", form(
                "image_url", imageUrl, "caption", caption));
        String creationId = text(container, "id");
        if (creationId == null) throw new PublishException("Instagram returned no media container id");
        JsonNode published = post("/" + instagramUserId.trim() + "/media_publish", form("creation_id", creationId));
        String mediaId = text(published, "id");
        if (mediaId == null) throw new PublishException("Instagram returned no media id");
        String permalink = null;
        try {
            JsonNode media = client().get()
                    .uri(GRAPH_BASE + "/" + mediaId + "?fields=permalink&access_token={t}", accessToken.trim())
                    .retrieve().body(JsonNode.class);
            permalink = text(media, "permalink");
        } catch (RuntimeException ignored) {
            // The post is live; a missing permalink is cosmetic.
        }
        return new Published(mediaId, permalink);
    }

    public Published publishFacebook(String imageUrl, String caption) {
        if (!facebookConfigured()) throw new PublishException("Facebook is not configured");
        JsonNode res = post("/" + facebookPageId.trim() + "/photos", form("url", imageUrl, "caption", caption));
        String postId = text(res, "post_id");
        String id = postId != null ? postId : text(res, "id");
        if (id == null) throw new PublishException("Facebook returned no post id");
        return new Published(id, postId != null ? "https://www.facebook.com/" + postId : null);
    }

    private JsonNode post(String path, MultiValueMap<String, String> body) {
        body.add("access_token", accessToken.trim());
        try {
            return client().post().uri(GRAPH_BASE + path)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(body)
                    .retrieve().body(JsonNode.class);
        } catch (RestClientResponseException e) {
            throw new PublishException("Meta answered " + e.getStatusCode().value() + ": " + graphError(e.getResponseBodyAsString()));
        } catch (RuntimeException e) {
            throw new PublishException("Meta request failed: " + e.getClass().getSimpleName());
        }
    }

    /** The "message" of a Graph error body, trimmed; never echoes the request. */
    String graphError(String body) {
        try {
            JsonNode n = objectMapper.readTree(body);
            String m = n.path("error").path("message").asText(null);
            if (m != null) return m.length() > 300 ? m.substring(0, 300) : m;
        } catch (Exception ignored) {
            // fall through
        }
        return "unreadable error body";
    }

    private static MultiValueMap<String, String> form(String... kv) {
        MultiValueMap<String, String> m = new LinkedMultiValueMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.add(kv[i], kv[i + 1]);
        return m;
    }

    private static String text(JsonNode n, String field) {
        if (n == null) return null;
        String v = n.path(field).asText(null);
        return v == null || v.isBlank() ? null : v;
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }

    private RestClient client() {
        RestClient c = restClient;
        if (c == null) {
            SimpleClientHttpRequestFactory f = new SimpleClientHttpRequestFactory();
            f.setConnectTimeout((int) Duration.ofSeconds(10).toMillis());
            f.setReadTimeout((int) Duration.ofSeconds(60).toMillis());
            c = RestClient.builder().requestFactory(f).build();
            restClient = c;
        }
        return c;
    }
}
