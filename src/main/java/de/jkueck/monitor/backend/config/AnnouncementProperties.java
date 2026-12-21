package de.jkueck.monitor.backend.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.net.URI;
import java.time.Duration;

@ConfigurationProperties(prefix = "announcements")
public record AnnouncementProperties(
        @DefaultValue("false") boolean enabled,
        String clientId,
        @DefaultValue("PT10S") Duration delay,
        @DefaultValue("PT10S") Duration unavailableTimeout,
        @DefaultValue("PT2M") Duration playbackTimeout,
        @DefaultValue("http://piper:5000") URI piperUrl,
        @DefaultValue("50") int queueCapacity
) {
    public AnnouncementProperties {
        if (enabled && (clientId == null || clientId.isBlank())) {
            throw new IllegalArgumentException("announcements.client-id is required when announcements are enabled");
        }
        if (delay.isNegative() || unavailableTimeout.isNegative() || unavailableTimeout.isZero()
                || playbackTimeout.isNegative() || playbackTimeout.isZero() || queueCapacity < 1) {
            throw new IllegalArgumentException("Invalid announcement timing or queue capacity");
        }
    }
}
