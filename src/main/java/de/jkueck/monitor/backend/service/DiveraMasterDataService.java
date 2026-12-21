package de.jkueck.monitor.backend.service;

import de.jkueck.monitor.backend.client.DiveraClient;
import de.jkueck.monitor.backend.dto.configuration.DiveraConfig;
import de.jkueck.monitor.backend.dto.response.divera.AlarmPersonResponse;
import de.jkueck.monitor.backend.dto.response.divera.AlarmResponse;
import de.jkueck.monitor.backend.dto.response.divera.AlarmStatusResponse;
import de.jkueck.monitor.backend.dto.response.divera.PullAllResponse;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Slf4j
@Service
@RequiredArgsConstructor
public class DiveraMasterDataService {

    private static final List<String> ALARM_RESPONSE_STATUS_IDS = List.of("15872", "13475", "13476");

    private final DiveraClient client;
    private final ConfigurationProvider configService;

    private final Map<String, PullAllResponse.Cluster> clustersByTenant =
            new ConcurrentHashMap<>();

    @PostConstruct
    public void initialPoll() {
        poll();
    }

    @Scheduled(
            initialDelay = 86_400_000,
            fixedDelay = 86_400_000
    )
    public void poll() {
        for (String tenant : configService.getKnownTenants()) {
            try {
                pollTenant(tenant);
            } catch (RuntimeException e) {
                log.error(
                        "[{}] Divera-Stammdaten konnten nicht geladen werden: {}",
                        tenant,
                        e.getClass().getSimpleName()
                );
            }
        }
    }

    private void pollTenant(String tenant) {
        DiveraConfig config = configService.getConfigForTenant(tenant).divera();
        DiveraConfigValidator.requireAccessKey(tenant, config);

        PullAllResponse response = client.pullMasterData(config);

        if (response == null
                || !response.success()
                || response.data() == null
                || response.data().cluster() == null
                || response.data().cluster().status() == null
                || response.data().cluster().consumer() == null) {
            throw new IllegalStateException("Ungültige Divera-Stammdaten");
        }

        PullAllResponse.Cluster cluster = response.data().cluster();

        clustersByTenant.put(
                tenant,
                new PullAllResponse.Cluster(
                        Map.copyOf(cluster.status()),
                        Map.copyOf(cluster.consumer())
                )
        );

        log.info("[{}] Divera-Stammdaten aktualisiert", tenant);
    }

    public List<AlarmStatusResponse> resolveResponses(
            String tenant,
            AlarmResponse alarm
    ) {
        if (alarm.ucrAnswered() == null) {
            return List.of();
        }

        PullAllResponse.Cluster cluster = clustersByTenant.get(tenant);

        return ALARM_RESPONSE_STATUS_IDS.stream()
                .filter(alarm.ucrAnswered()::containsKey)
                .map(statusId -> {
                    PullAllResponse.Status status = cluster == null
                            ? null
                            : cluster.status().get(statusId);

                    List<AlarmPersonResponse> persons = alarm.ucrAnswered().get(statusId)
                            .entrySet()
                            .stream()
                            .sorted(Map.Entry.comparingByKey())
                            .map(answer -> {
                                String userId = answer.getKey();
                                PullAllResponse.Consumer consumer = cluster == null
                                        ? null
                                        : cluster.consumer().get(userId);

                                return new AlarmPersonResponse(
                                        userId,
                                        displayName(consumer),
                                        answer.getValue() != null ? answer.getValue().ts() : null
                                );
                            })
                            .toList();

                    return new AlarmStatusResponse(
                            statusId,
                            status != null ? status.name() : null,
                            persons
                    );
                })
                .toList();
    }

    private String displayName(PullAllResponse.Consumer consumer) {
        if (consumer == null) {
            return null;
        }

        String name = Stream.of(consumer.firstname(), consumer.lastname())
                .filter(part -> part != null && !part.isBlank())
                .map(String::trim)
                .collect(Collectors.joining(" "));

        return name.isEmpty() ? null : name;
    }
}