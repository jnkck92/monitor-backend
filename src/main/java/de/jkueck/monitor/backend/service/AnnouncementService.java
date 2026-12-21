package de.jkueck.monitor.backend.service;

import de.jkueck.monitor.backend.client.PiperClient;
import de.jkueck.monitor.backend.config.AnnouncementProperties;
import de.jkueck.monitor.backend.dto.configuration.Configuration;
import de.jkueck.monitor.backend.dto.configuration.Unit;
import de.jkueck.monitor.backend.dto.response.divera.AlarmResponse;
import de.jkueck.monitor.backend.dto.response.divera.DiveraResponse;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Slf4j
@Service
public class AnnouncementService {
    public record Audio(UUID id, byte[] wav) {}

    private static final Pattern POSTAL_CODE = Pattern.compile("(?<![\\p{L}\\p{N}])[0-9]{5}(?![\\p{L}\\p{N}])");

    private static final class Entry {
        final UUID id = UUID.randomUUID();
        final Instant due;
        byte[] wav;
        boolean failed;

        Entry(Instant due) {
            this.due = due;
        }
    }

    private static final class Tenant {
        final Set<Long> seen = new HashSet<>();
        final ArrayDeque<Entry> queue = new ArrayDeque<>();
        boolean initialized;
        Instant heartbeat;
        Entry playing;
        Instant claimedAt;
    }

    private final AnnouncementProperties properties;
    private final PiperClient piper;
    private final Clock clock;
    private final KeywordMatcher keywordMatcher;
    private final VehicleOrderBuilder vehicleOrderBuilder;
    private final Map<String, Tenant> tenants = new HashMap<>();
    private final ThreadPoolExecutor executor;

    public AnnouncementService(AnnouncementProperties properties, PiperClient piper, Clock clock,
                               KeywordMatcher keywordMatcher, VehicleOrderBuilder vehicleOrderBuilder) {
        this.properties = properties;
        this.piper = piper;
        this.clock = clock;
        this.keywordMatcher = keywordMatcher;
        this.vehicleOrderBuilder = vehicleOrderBuilder;
        this.executor = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(properties.queueCapacity()));
    }

    public synchronized void observe(String tenantId, DiveraResponse response, Configuration configuration) {
        if (!properties.enabled() || response == null || !response.success()
                || response.data() == null || response.data().items() == null) {
            return;
        }
        Tenant tenant = tenants.computeIfAbsent(tenantId, key -> new Tenant());
        if (response.data().items().values().stream().anyMatch(a -> a == null || a.id() == null)) {
            log.warn("[{}] Divera-Einsatz ohne ID kann nicht angesagt werden", tenantId);
        }
        List<AlarmResponse> alarms = response.data().items().values().stream()
                .filter(a -> a != null && a.id() != null)
                .sorted(Comparator.comparing(AlarmResponse::date, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(AlarmResponse::id))
                .toList();
        for (AlarmResponse alarm : alarms) {
            boolean isNew = tenant.seen.add(alarm.id());
            if (tenant.initialized && isNew && !Boolean.TRUE.equals(alarm.closed())) {
                enqueue(tenantId, tenant, alarm, configuration);
            }
        }
        tenant.initialized = true;
    }

    private void enqueue(String tenantId, Tenant tenant, AlarmResponse alarm, Configuration configuration) {
        if (tenant.queue.size() >= properties.queueCapacity()) {
            log.error("[{}] Ansage für Einsatz {} verworfen: Warteschlange voll", tenantId, alarm.id());
            return;
        }
        AlarmTitleParser.TitleParts title = AlarmTitleParser.parse(alarm.title());
        String details = Stream.of(title.keyword(), title.description(), spellPostalCode(alarm.address()))
                .filter(value -> value != null && !value.isBlank())
                .collect(Collectors.joining(". "));
        if (details.isBlank()) {
            log.warn("[{}] Ansage für Einsatz {} verworfen: keine ansagbaren Daten", tenantId, alarm.id());
            return;
        }
        String vehicles = keywordMatcher.matchRuleGroup(alarm, configuration)
                .flatMap(group -> keywordMatcher.matchRule(alarm, group))
                .map(rule -> vehicleOrderBuilder.buildOrderedAlertedVehicles(configuration.vehicles(), rule).stream()
                        .map(Unit::shortName)
                        .filter(shortName -> shortName != null && !shortName.isBlank())
                        .map(AnnouncementService::spellVehicleName)
                        .collect(Collectors.joining(", ")))
                .orElse("");
        String text = "Einsatz für die " + configuration.departmentName() + ". " + details
                + (vehicles.isEmpty() ? "" : ". Alarmierte Fahrzeuge: " + vehicles);
        Entry entry = new Entry(Instant.now(clock).plus(properties.delay()));
        tenant.queue.add(entry);
        try {
            executor.execute(() -> synthesize(tenantId, entry, text));
        } catch (RejectedExecutionException e) {
            tenant.queue.remove(entry);
            log.error("[{}] Ansage für Einsatz {} verworfen: Synthesewarteschlange voll", tenantId, alarm.id());
        }
    }

    private static String spellVehicleName(String name) {
        return name.replaceAll("(?<=\\p{L})(?=[\\p{L}\\p{N}])|(?<=\\p{N})(?=\\p{L})", " ");
    }

    private static String spellPostalCode(String address) {
        if (address == null) {
            return null;
        }
        return POSTAL_CODE.matcher(address).replaceAll(match -> match.group().chars()
                .mapToObj(character -> Character.toString(character))
                .collect(Collectors.joining(" ")));
    }

    private void synthesize(String tenantId, Entry entry, String text) {
        try {
            byte[] audio = piper.synthesize(text);
            synchronized (this) {
                entry.wav = audio;
            }
        } catch (RuntimeException e) {
            synchronized (this) {
                entry.failed = true;
            }
            log.error("[{}] Sprachsynthese fehlgeschlagen ({})", tenantId, e.getClass().getSimpleName());
        }
    }

    public synchronized Audio claim(String tenantId, String clientId) {
        requireClient(clientId);
        Tenant tenant = tenants.computeIfAbsent(tenantId, key -> new Tenant());
        Instant now = Instant.now(clock);
        expire(tenantId, tenant, now);
        tenant.heartbeat = now;
        if (tenant.playing != null || tenant.queue.isEmpty()) {
            return null;
        }
        Entry entry = tenant.queue.peek();
        if (now.isBefore(entry.due) || entry.wav == null) {
            return null;
        }
        tenant.playing = tenant.queue.remove();
        tenant.claimedAt = now;
        return new Audio(entry.id, entry.wav);
    }

    public synchronized void finish(String tenantId, String clientId, UUID id, boolean success) {
        requireClient(clientId);
        Tenant tenant = tenants.get(tenantId);
        if (tenant == null || tenant.playing == null || !tenant.playing.id.equals(id)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Announcement not found or already finished");
        }
        if (!success) {
            log.error("[{}] Wiedergabe der Ansage {} fehlgeschlagen", tenantId, id);
        }
        tenant.playing = null;
        tenant.claimedAt = null;
        tenant.heartbeat = Instant.now(clock);
    }

    private void requireClient(String clientId) {
        if (!properties.enabled()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Announcements are disabled");
        }
        if (!properties.clientId().equals(clientId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Unknown announcement client");
        }
    }

    @Scheduled(fixedDelay = 1000)
    public synchronized void cleanup() {
        if (!properties.enabled()) {
            return;
        }
        Instant now = Instant.now(clock);
        tenants.forEach((id, tenant) -> expire(id, tenant, now));
    }

    private void expire(String tenantId, Tenant tenant, Instant now) {
        if (tenant.playing != null && !now.isBefore(tenant.claimedAt.plus(properties.playbackTimeout()))) {
            log.error("[{}] Keine Wiedergaberückmeldung für Ansage {}", tenantId, tenant.playing.id);
            tenant.playing = null;
            tenant.claimedAt = null;
        }
        while (!tenant.queue.isEmpty()) {
            Entry entry = tenant.queue.peek();
            if (entry.failed) {
                tenant.queue.remove();
                continue;
            }
            if (tenant.playing != null || now.isBefore(entry.due)) {
                return;
            }
            Instant lastContact = tenant.heartbeat != null && tenant.heartbeat.isAfter(entry.due)
                    ? tenant.heartbeat : entry.due;
            if (now.isBefore(lastContact.plus(properties.unavailableTimeout()))) {
                return;
            }
            tenant.queue.remove();
            log.error("[{}] Ansage {} verworfen: Wiedergabegerät nicht erreichbar", tenantId, entry.id);
        }
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
    }
}
