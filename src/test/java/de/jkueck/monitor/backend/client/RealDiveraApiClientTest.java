package de.jkueck.monitor.backend.client;

import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;
import de.jkueck.monitor.backend.config.DiveraProperties;
import de.jkueck.monitor.backend.dto.configuration.DiveraConfig;
import de.jkueck.monitor.backend.dto.response.divera.DiveraResponse;
import de.jkueck.monitor.backend.dto.response.divera.EventsResponse;
import de.jkueck.monitor.backend.dto.response.divera.NewsListResponse;
import de.jkueck.monitor.backend.dto.response.divera.PullAllResponse;
import de.jkueck.monitor.backend.dto.response.divera.VehicleStatusGroupResponse;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import tools.jackson.databind.json.JsonMapper;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@WireMockTest
class RealDiveraApiClientTest {

    private RealDiveraApiClient createClient() {
        return createClient(Duration.ofSeconds(5), Duration.ofSeconds(10));
    }

    private RealDiveraApiClient createClient(Duration connectTimeout, Duration readTimeout) {
        DiveraProperties defaults = new DiveraProperties(null, 10000L, connectTimeout, readTimeout);
        TenantRestClientProvider provider = new TenantRestClientProvider(RestClient.builder(), defaults);
        return new RealDiveraApiClient(provider, new SimpleMeterRegistry());
    }

    private DiveraConfig credentials(String baseUrl) {
        return new DiveraConfig("test-key", baseUrl);
    }

    @Test
    @DisplayName("pullAll() gibt DiveraResponse bei erfolgreicher Antwort zurück")
    void pullAllReturnsResponse(WireMockRuntimeInfo wm) {
        stubFor(get(urlPathEqualTo("/v2/alarms"))
                .withQueryParam("accesskey", equalTo("test-key"))
                .willReturn(okJson("""
                        {
                          "success": true,
                          "data": {
                            "items": {}
                          }
                        }
                        """)));

        RealDiveraApiClient client = createClient();
        DiveraResponse response = client.pullAll(credentials(wm.getHttpBaseUrl()));

        assertThat(response.success()).isTrue();
        assertThat(response.data().items()).isEmpty();
    }

    @Test
    @DisplayName("pullAll() parst aktiven Alarm korrekt")
    void pullAllParsesActiveAlarm(WireMockRuntimeInfo wm) {
        stubFor(get(urlPathEqualTo("/v2/alarms"))
                .willReturn(okJson("""
                        {
                          "success": true,
                          "data": {
                            "items": {
                              "123": {
                                "id": 123,
                                "title": "F01 Kleinbrand",
                                "text": "Brennt Hecke",
                                "address": "Musterstr. 1",
                                "date": 1725192000,
                                "closed": false,
                                "priority": true,
                                "ucr_answered": {
                                  "13475": {"51965": {"ts": 1766250000, "note": ""}}
                                }
                              }
                            }
                          }
                        }
                        """)));

        RealDiveraApiClient client = createClient();
        DiveraResponse response = client.pullAll(credentials(wm.getHttpBaseUrl()));

        assertThat(response.data().items()).hasSize(1);
        assertThat(response.data().items().get("123").title()).isEqualTo("F01 Kleinbrand");
        assertThat(response.data().items().get("123").address()).isEqualTo("Musterstr. 1");
        assertThat(response.data().items().get("123").closed()).isFalse();
        assertThat(response.data().items().get("123").ucrAnswered().get("13475").get("51965").ts())
                .isEqualTo(1766250000L);
        assertThat(JsonMapper.builder().build().writeValueAsString(response))
                .doesNotContain("ucr_answered", "51965");
    }

    @Test
    void pullMasterDataParsesStatusesAndConsumers(WireMockRuntimeInfo wm) {
        stubFor(get(urlPathEqualTo("/v2/pull/all"))
                .withQueryParam("accesskey", equalTo("test-key"))
                .willReturn(okJson("""
                        {"success": true, "data": {"cluster": {
                          "status": {"13475": {"id": 13475, "name": "5 Minuten"}},
                          "consumer": {"51965": {"firstname": "Max", "lastname": "Mustermann"}}
                        }}}
                        """)));

        PullAllResponse response = createClient().pullMasterData(credentials(wm.getHttpBaseUrl()));

        assertThat(response.data().cluster().status().get("13475").name()).isEqualTo("5 Minuten");
        assertThat(response.data().cluster().consumer().get("51965").lastname()).isEqualTo("Mustermann");
    }

    @Test
    @DisplayName("pullVehicleStatus() gibt VehicleStatusGroupResponse zurück")
    void pullVehicleStatusReturnsResponse(WireMockRuntimeInfo wm) {
        stubFor(get(urlPathEqualTo("/v2/pull/vehicle-status"))
                .withQueryParam("accesskey", equalTo("test-key"))
                .willReturn(okJson("""
                        {
                          "success": true,
                          "data": [
                            {"id": 4716, "fmsstatus": 2},
                            {"id": 4714, "fmsstatus": 1}
                          ]
                        }
                        """)));

        RealDiveraApiClient client = createClient();
        VehicleStatusGroupResponse response = client.pullVehicleStatus(credentials(wm.getHttpBaseUrl()));

        assertThat(response.success()).isTrue();
        assertThat(response.data()).hasSize(2);
        assertThat(response.data().getFirst().id()).isEqualTo(4716L);
        assertThat(response.data().getFirst().fmsstatus()).isEqualTo(2);
    }

    @Test
    @DisplayName("pullAll() sendet accesskey als Query-Parameter")
    void pullAllSendsAccessKey(WireMockRuntimeInfo wm) {
        stubFor(get(urlPathEqualTo("/v2/alarms"))
                .willReturn(okJson("""
                        {"success": true, "data": {"items": {}}}
                        """)));

        RealDiveraApiClient client = createClient();
        client.pullAll(credentials(wm.getHttpBaseUrl()));

        verify(getRequestedFor(urlPathEqualTo("/v2/alarms"))
                .withQueryParam("accesskey", equalTo("test-key")));
    }

    @Test
    @DisplayName("pullAll() nutzt unterschiedliche accesskeys pro Tenant")
    void pullAllUsesPerTenantAccessKey(WireMockRuntimeInfo wm) {
        stubFor(get(urlPathEqualTo("/v2/alarms"))
                .withQueryParam("accesskey", equalTo("tenant-a-key"))
                .willReturn(okJson("""
                        {"success": true, "data": {"items": {}}}
                        """)));
        stubFor(get(urlPathEqualTo("/v2/alarms"))
                .withQueryParam("accesskey", equalTo("tenant-b-key"))
                .willReturn(okJson("""
                        {"success": true, "data": {"items": {}}}
                        """)));

        RealDiveraApiClient client = createClient();
        client.pullAll(new DiveraConfig("tenant-a-key", wm.getHttpBaseUrl()));
        client.pullAll(new DiveraConfig("tenant-b-key", wm.getHttpBaseUrl()));

        verify(getRequestedFor(urlPathEqualTo("/v2/alarms"))
                .withQueryParam("accesskey", equalTo("tenant-a-key")));
        verify(getRequestedFor(urlPathEqualTo("/v2/alarms"))
                .withQueryParam("accesskey", equalTo("tenant-b-key")));
    }

    @Test
    @DisplayName("pullAll() wirft Exception bei Server-Fehler")
    void pullAllThrowsOnServerError(WireMockRuntimeInfo wm) {
        stubFor(get(urlPathEqualTo("/v2/alarms"))
                .willReturn(serverError()));

        RealDiveraApiClient client = createClient();
        DiveraConfig cfg = credentials(wm.getHttpBaseUrl());

        assertThatThrownBy(() -> client.pullAll(cfg)).isInstanceOf(Exception.class);
    }

    @Test
    @DisplayName("pullAll() wirft Exception bei Timeout")
    void pullAllThrowsOnTimeout(WireMockRuntimeInfo wm) {
        stubFor(get(urlPathEqualTo("/v2/alarms"))
                .willReturn(ok().withFixedDelay(15000))); // 15s > 10s readTimeout

        RealDiveraApiClient client = createClient();
        DiveraConfig cfg = credentials(wm.getHttpBaseUrl());

        assertThatThrownBy(() -> client.pullAll(cfg))
                .isInstanceOf(ResourceAccessException.class);
    }

    @Test
    @DisplayName("pullAll() behandelt 401 Unauthorized")
    void pullAllHandlesUnauthorized(WireMockRuntimeInfo wm) {
        stubFor(get(urlPathEqualTo("/v2/alarms"))
                .willReturn(unauthorized()));

        RealDiveraApiClient client = createClient();
        DiveraConfig cfg = credentials(wm.getHttpBaseUrl());

        assertThatThrownBy(() -> client.pullAll(cfg)).isInstanceOf(Exception.class);
    }

    @Test
    @DisplayName("pullAll() respektiert konfigurierten (kürzeren) readTimeout")
    void pullAllRespectsConfiguredReadTimeout(WireMockRuntimeInfo wm) {
        stubFor(get(urlPathEqualTo("/v2/alarms"))
                .willReturn(ok().withFixedDelay(2000))); // 2s Delay

        RealDiveraApiClient client = createClient(Duration.ofSeconds(5), Duration.ofMillis(500));
        DiveraConfig cfg = credentials(wm.getHttpBaseUrl());

        assertThatThrownBy(() -> client.pullAll(cfg))
                .isInstanceOf(ResourceAccessException.class);
    }

    @Test
    @DisplayName("pullAll() funktioniert mit großzügigem readTimeout trotz Verzögerung")
    void pullAllSucceedsWithGenerousReadTimeout(WireMockRuntimeInfo wm) {
        stubFor(get(urlPathEqualTo("/v2/alarms"))
                .willReturn(okJson("""
                        {"success": true, "data": {"items": {}}}
                        """).withFixedDelay(1000))); // 1s Delay

        RealDiveraApiClient client = createClient(Duration.ofSeconds(5), Duration.ofSeconds(5)); // ← readTimeout 5s statt 500ms
        DiveraConfig cfg = credentials(wm.getHttpBaseUrl());

        DiveraResponse response = client.pullAll(cfg);

        assertThat(response.success()).isTrue();
    }

    @Test
    @DisplayName("pullEvents() gibt EventsResponse bei erfolgreicher Antwort zurück")
    void pullEventsReturnsResponse(WireMockRuntimeInfo wm) {
        stubFor(get(urlPathEqualTo("/v2/events"))
                .withQueryParam("accesskey", equalTo("test-key"))
                .willReturn(okJson("""
                    {
                      "success": true,
                      "data": {
                        "items": {
                          "1": {
                            "id": 1,
                            "title": "Übung",
                            "text": "Monatliche Übung",
                            "address": "Feuerwehrhaus",
                            "date": 1725192000
                          }
                        },
                        "sorting": [1]
                      }
                    }
                    """)));

        RealDiveraApiClient client = createClient();
        EventsResponse response = client.pullEvents(credentials(wm.getHttpBaseUrl()));

        assertThat(response.success()).isTrue();
        assertThat(response.data().items()).hasSize(1);
        assertThat(response.data().items().get("1").title()).isEqualTo("Übung");
    }

    @Test
    @DisplayName("pullNews() gibt NewsListResponse bei erfolgreicher Antwort zurück")
    void pullNewsReturnsResponse(WireMockRuntimeInfo wm) {
        stubFor(get(urlPathEqualTo("/v2/news"))
                .withQueryParam("accesskey", equalTo("test-key"))
                .willReturn(okJson("""
                    {
                      "success": true,
                      "data": {
                        "items": {
                          "1": {
                            "id": 1,
                            "title": "Dienstanweisung",
                            "text": "Rückwärtsfahren nur mit Einweiser",
                            "address": "Feuerwehrhaus",
                            "date": 1725192000
                          }
                        },
                        "sorting": [1]
                      }
                    }
                    """)));

        RealDiveraApiClient client = createClient();
        NewsListResponse response = client.pullNews(credentials(wm.getHttpBaseUrl()));

        assertThat(response.success()).isTrue();
        assertThat(response.data().items()).hasSize(1);
        assertThat(response.data().items().get("1").title()).isEqualTo("Dienstanweisung");
    }

}