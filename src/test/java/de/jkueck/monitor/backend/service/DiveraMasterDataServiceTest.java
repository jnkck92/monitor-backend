package de.jkueck.monitor.backend.service;

import de.jkueck.monitor.backend.client.DiveraClient;
import de.jkueck.monitor.backend.dto.configuration.Configuration;
import de.jkueck.monitor.backend.dto.configuration.DiveraConfig;
import de.jkueck.monitor.backend.dto.response.divera.AlarmPersonResponse;
import de.jkueck.monitor.backend.dto.response.divera.AlarmResponse;
import de.jkueck.monitor.backend.dto.response.divera.AlarmStatusResponse;
import de.jkueck.monitor.backend.dto.response.divera.PullAllResponse;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClientException;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DiveraMasterDataServiceTest {

    private final DiveraClient client = mock(DiveraClient.class);
    private final ConfigurationProvider configs = mock(ConfigurationProvider.class);
    private final DiveraMasterDataService service = new DiveraMasterDataService(client, configs);
    private final DiveraConfig configA = new DiveraConfig("key-a", null);
    private final DiveraConfig configB = new DiveraConfig("key-b", null);

    private Configuration configuration(DiveraConfig divera) {
        return new Configuration("FW", divera, List.of(), List.of(), List.of(), null, Map.of(), List.of());
    }

    private PullAllResponse data(String statusName, String firstname) {
        return new PullAllResponse(true, new PullAllResponse.Data(new PullAllResponse.Cluster(
                Map.of("13475", new PullAllResponse.Status(13475L, statusName)),
                Map.of("51965", new PullAllResponse.Consumer(firstname, "Mustermann")))));
    }

    private AlarmResponse alarm() {
        return new AlarmResponse(1L, "Alarm", null, null, null, false, false,
                Map.of("13475", Map.of(
                                "51965", new AlarmResponse.Answer(1766250000L, ""),
                                "99999", new AlarmResponse.Answer(1766250001L, "")),
                        "99999", Map.of("51965", new AlarmResponse.Answer(1766250002L, ""))));
    }

    @Test
    void resolvesAnswersWithTenantSpecificDataAndPreservesUnknownPersonIds() {
        when(configs.getKnownTenants()).thenReturn(List.of("a", "b"));
        when(configs.getConfigForTenant("a")).thenReturn(configuration(configA));
        when(configs.getConfigForTenant("b")).thenReturn(configuration(configB));
        when(client.pullMasterData(configA)).thenReturn(data("5 Minuten", "Max"));
        when(client.pullMasterData(configB)).thenReturn(data("10 Minuten", "Erika"));

        service.initialPoll();

        assertThat(service.resolveResponses("a", alarm())).containsExactly(
                new AlarmStatusResponse("13475", "5 Minuten", List.of(
                        new AlarmPersonResponse("51965", "Max Mustermann", 1766250000L),
                        new AlarmPersonResponse("99999", null, 1766250001L))));
        assertThat(service.resolveResponses("b", alarm()).getFirst().persons().getFirst().name())
                .isEqualTo("Erika Mustermann");
    }

    @Test
    void includesOnlyAnfahrtFiveMinutesAndTenMinutesInThatOrder() {
        AlarmResponse alarm = new AlarmResponse(1L, "Alarm", null, null, null, false, false,
                Map.of(
                        "13475", Map.of("51965", new AlarmResponse.Answer(1L, "")),
                        "13476", Map.of("51965", new AlarmResponse.Answer(1L, "")),
                        "15872", Map.of("51965", new AlarmResponse.Answer(1L, "")),
                        "13477", Map.of("51965", new AlarmResponse.Answer(1L, "")),
                        "15597", Map.of("51965", new AlarmResponse.Answer(1L, "")),
                        "99999", Map.of("51965", new AlarmResponse.Answer(1L, ""))));

        assertThat(service.resolveResponses("a", alarm))
                .extracting(AlarmStatusResponse::statusId)
                .containsExactly("15872", "13475", "13476");
    }

    @Test
    void retainsLastSuccessfulDataWhenRefreshFails() {
        when(configs.getKnownTenants()).thenReturn(List.of("a", "b"));
        when(configs.getConfigForTenant("a")).thenReturn(configuration(configA));
        when(configs.getConfigForTenant("b")).thenReturn(configuration(configB));
        when(client.pullMasterData(configA))
                .thenReturn(data("5 Minuten", "Max"))
                .thenThrow(new RestClientException("unavailable"));
        when(client.pullMasterData(configB))
                .thenReturn(data("10 Minuten", "Erika"))
                .thenReturn(data("Anfahrt", "Erika"));

        service.initialPoll();
        service.poll();

        assertThat(service.resolveResponses("a", alarm()).getFirst().status()).isEqualTo("5 Minuten");
        assertThat(service.resolveResponses("b", alarm()).getFirst().status()).isEqualTo("Anfahrt");
    }

    @Test
    void handlesMissingAnswersAndMissingMasterData() {
        AlarmResponse withoutAnswers = new AlarmResponse(1L, null, null, null, null, false, false, null);

        assertThat(service.resolveResponses("a", withoutAnswers)).isEmpty();
        assertThat(service.resolveResponses("a", alarm()).getFirst())
                .isEqualTo(new AlarmStatusResponse("13475", null, List.of(
                        new AlarmPersonResponse("51965", null, 1766250000L),
                        new AlarmPersonResponse("99999", null, 1766250001L))));
    }

    @Test
    void preservesMissingTimestamp() {
        AlarmResponse alarm = new AlarmResponse(1L, null, null, null, null, false, false,
                Map.of("13475", Map.of("51965", new AlarmResponse.Answer(null, ""))));

        assertThat(service.resolveResponses("a", alarm).getFirst().persons())
                .containsExactly(new AlarmPersonResponse("51965", null, null));
    }
}
