package de.jkueck.monitor.backend.controller;

import de.jkueck.monitor.backend.service.AnnouncementService;
import de.jkueck.monitor.backend.service.ConfigurationProvider;
import de.jkueck.monitor.backend.exception.UnknownTenantException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/announcements")
public class AnnouncementController {
    private final AnnouncementService announcements;
    private final ConfigurationProvider configurations;

    @PostMapping("/next")
    public ResponseEntity<byte[]> next(@RequestHeader("X-Tenant") String tenant,
                                       @RequestHeader("X-Announcement-Client") String client) {
        requireTenant(tenant);
        AnnouncementService.Audio audio = announcements.claim(tenant, client);
        if (audio == null) {
            return ResponseEntity.noContent().build();
        }
        return ResponseEntity.ok().header("X-Announcement-Id", audio.id().toString())
                .contentType(MediaType.parseMediaType("audio/wav"))
                .cacheControl(org.springframework.http.CacheControl.noStore())
                .body(audio.wav());
    }

    @PostMapping("/{id}/finish")
    public ResponseEntity<Void> finish(@RequestHeader("X-Tenant") String tenant,
                                       @RequestHeader("X-Announcement-Client") String client,
                                       @PathVariable UUID id, @RequestParam boolean success) {
        requireTenant(tenant);
        announcements.finish(tenant, client, id, success);
        return ResponseEntity.noContent().build();
    }

    private void requireTenant(String tenant) {
        if (!configurations.getKnownTenants().contains(tenant)) {
            throw new UnknownTenantException(tenant);
        }
    }
}
