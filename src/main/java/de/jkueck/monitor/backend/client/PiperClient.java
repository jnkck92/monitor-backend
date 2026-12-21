package de.jkueck.monitor.backend.client;

import de.jkueck.monitor.backend.config.AnnouncementProperties;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.Map;
import java.nio.charset.StandardCharsets;

@Component
public class PiperClient {
    private final RestClient client;

    public PiperClient(AnnouncementProperties properties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(30));
        this.client = RestClient.builder().baseUrl(properties.piperUrl().toString()).requestFactory(factory).build();
    }

    public byte[] synthesize(String text) {
        byte[] audio = client.post().uri("/synthesize")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("text", text, "length_scale", 1.0))
                .retrieve().body(byte[].class);
        if (audio == null || audio.length < 44
                || !new String(audio, 0, 4, StandardCharsets.US_ASCII).equals("RIFF")
                || !new String(audio, 8, 4, StandardCharsets.US_ASCII).equals("WAVE")) {
            throw new IllegalStateException("Piper returned empty or invalid audio");
        }
        return audio;
    }
}
