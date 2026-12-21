package de.jkueck.monitor.backend.service;

import de.jkueck.monitor.backend.dto.configuration.*;
import de.jkueck.monitor.backend.dto.response.Coordinates;
import de.jkueck.monitor.backend.dto.response.MonitorWebResponse;
import de.jkueck.monitor.backend.dto.response.UnitWebResponse;
import de.jkueck.monitor.backend.dto.response.divera.AlarmResponse;
import de.jkueck.monitor.backend.dto.response.divera.AlarmPersonResponse;
import de.jkueck.monitor.backend.dto.response.divera.AlarmStatusResponse;
import de.jkueck.monitor.backend.dto.response.divera.DiveraResponse;
import de.jkueck.monitor.backend.dto.response.divera.VehicleStatus;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MonitorStateBuilderTest {

    private final KeywordMatcher ruleResolver = new KeywordMatcher();
    private final VehicleOrderBuilder vehicleOrderBuilder = new VehicleOrderBuilder();
    private final UnitStatusEnricher statusEnricher = new UnitStatusEnricher();
    private final ActiveAlarmResolver activeAlarmResolver = new ActiveAlarmResolver();
    private final GeocodingService geocodingService = mock(GeocodingService.class);
    private final DiveraMasterDataService masterDataService = mock(DiveraMasterDataService.class);
    private final MonitorStateBuilder stateBuilder = new MonitorStateBuilder(ruleResolver, vehicleOrderBuilder, statusEnricher, activeAlarmResolver, geocodingService, Clock.fixed(Instant.parse("2026-09-01T12:00:00Z"), ZoneId.of("UTC")), masterDataService);

    private Configuration defaultConfig() {
        Unit vehicle = new Unit("v1", "LF20", "LF20", "vehicle", "FL-FW 11", 100L);
        Unit person = new Unit("p1", "Max", "Max", "person", "P1", 200L);
        Rule rule = new Rule("Zimmerbrand", List.of("B2"), List.of("v1"), null, null, "Atemschutz bereitstellen");
        RuleGroup group = new RuleGroup("Brand", "Brandeinsatz", "#ff0000", List.of(rule));
        return new Configuration("TestFW", null, List.of(person), List.of(vehicle),
                List.of("v1"), null,
                Map.of("2", new Status("Status 2", "#00ff00")),
                List.of(group));
    }

    private DiveraResponse noAlarmResponse() {
        return new DiveraResponse(true, new DiveraResponse.Data(Map.of()));
    }

    private DiveraResponse activeAlarmResponse(String title) {
        AlarmResponse alarm = new AlarmResponse(1L, title, null, "Musterstr. 1", null, false, false, Map.of());
        return new DiveraResponse(true, new DiveraResponse.Data(Map.of("1", alarm)));
    }

    @Test
    void buildReturnsStandbyWhenNoAlarm() {
        List<VehicleStatus> live = List.of(new VehicleStatus(100L, 2));

        MonitorWebResponse result = stateBuilder.build("tenant", noAlarmResponse(), live, defaultConfig());

        assertThat(result.mode()).isEqualTo("STANDBY");
        assertThat(result.alarm()).isNull();
        assertThat(result.departmentName()).isEqualTo("TestFW");
        assertThat(result.vehicles()).hasSize(1);
        assertThat(result.persons()).hasSize(1);
    }

    @Test
    void buildReturnsAlarmWhenActiveAlarm() {
        List<VehicleStatus> live = List.of(new VehicleStatus(100L, 2));

        MonitorWebResponse result = stateBuilder.build("tenant", activeAlarmResponse("B2 Zimmerbrand"), live, defaultConfig());

        assertThat(result.mode()).isEqualTo("ALARM");
        assertThat(result.alarm()).isNotNull();
        assertThat(result.alarm().title()).isEqualTo("B2 Zimmerbrand");
        assertThat(result.alarm().label()).isEqualTo("Zimmerbrand");
        assertThat(result.alarm().color()).isEqualTo("#ff0000");
        assertThat(result.alarm().address()).isEqualTo("Musterstr. 1");
        assertThat(result.persons()).allMatch(UnitWebResponse::alerted);
    }

    @Test
    void includesResolvedResponsesForTheCurrentTenant() {
        AlarmResponse alarm = new AlarmResponse(1L, "B2 Zimmerbrand", null, null, null, false, false,
                Map.of("13475", Map.of("51965", new AlarmResponse.Answer(1766250000L, ""))));
        List<AlarmStatusResponse> responses = List.of(new AlarmStatusResponse(
                "13475", "5 Minuten", List.of(new AlarmPersonResponse("51965", "Max Mustermann", 1766250000L))));
        when(masterDataService.resolveResponses("tenant", alarm)).thenReturn(responses);

        MonitorWebResponse result = stateBuilder.build("tenant",
                new DiveraResponse(true, new DiveraResponse.Data(Map.of("1", alarm))), List.of(), defaultConfig());

        assertThat(result.alarm().responses()).isEqualTo(responses);
    }

    @Test
    void buildReturnsAlarmWithDefaultRuleWhenNoKeywordMatch() {
        List<VehicleStatus> live = List.of(new VehicleStatus(100L, 2));

        MonitorWebResponse result = stateBuilder.build("tenant", activeAlarmResponse("XYZ Unbekannt"), live, defaultConfig());

        assertThat(result.mode()).isEqualTo("ALARM");
        assertThat(result.alarm().label()).isEqualTo("Unbekannter Einsatz");
        assertThat(result.alarm().color()).isEqualTo("#999999");
    }

    @Test
    void buildHandlesNullData() {
        DiveraResponse response = new DiveraResponse(true, null);
        List<VehicleStatus> live = List.of();

        MonitorWebResponse result = stateBuilder.build("tenant", response, live, defaultConfig());

        assertThat(result.mode()).isEqualTo("STANDBY");
    }

    @Test
    void buildHandlesClosedAlarm() {
        AlarmResponse closed = new AlarmResponse(1L, "B2 Brand", null, null, null, true, false, Map.of());
        DiveraResponse response = new DiveraResponse(true, new DiveraResponse.Data(Map.of("1", closed)));
        List<VehicleStatus> live = List.of(new VehicleStatus(100L, 2));

        MonitorWebResponse result = stateBuilder.build("tenant", response, live, defaultConfig());

        assertThat(result.mode()).isEqualTo("STANDBY");
    }

    @Test
    void findActiveAlarmReturnsEmptyForNullItems() {
        DiveraResponse response = new DiveraResponse(true, new DiveraResponse.Data(null));

        assertThat(activeAlarmResolver.find(response)).isEmpty();
    }

    @Test
    void buildReturnsHintFromMatchedRule() {
        Unit vehicle = new Unit("v1", "LF20", "LF20", "vehicle", "FL-FW 11", 100L);
        Rule rule = new Rule("Zimmerbrand", List.of("B2"), List.of("v1"), null, null, "Atemschutz bereitstellen");
        RuleGroup group = new RuleGroup("Brand", "Brandeinsatz", "#ff0000", List.of(rule));
        Configuration config = new Configuration("TestFW", null, List.of(), List.of(vehicle),
                List.of("v1"), null,
                Map.of("2", new Status("Status 2", "#00ff00")),
                List.of(group));
        List<VehicleStatus> live = List.of(new VehicleStatus(100L, 2));

        MonitorWebResponse result = stateBuilder.build("tenant", activeAlarmResponse("B2 Zimmerbrand"), live, config);

        assertThat(result.alarm().hint()).isEqualTo("Atemschutz bereitstellen");
    }

    @Test
    void buildReturnsNullHintWhenRuleHasNoHint() {
        List<VehicleStatus> live = List.of(new VehicleStatus(100L, 2));

        MonitorWebResponse result = stateBuilder.build("tenant", activeAlarmResponse("B2 Zimmerbrand"), live, defaultConfig());

        assertThat(result.mode()).isEqualTo("ALARM");
        assertThat(result.alarm().hint()).isEqualTo("Atemschutz bereitstellen");
    }

    @Test
    void buildReturnsNullHintWhenNoRuleMatches() {
        List<VehicleStatus> live = List.of(new VehicleStatus(100L, 2));

        MonitorWebResponse result = stateBuilder.build("tenant", activeAlarmResponse("XYZ Unbekannt"), live, defaultConfig());

        assertThat(result.alarm().hint()).isNull();
    }

    @Test
    void buildReturnsNullHintInStandby() {
        List<VehicleStatus> live = List.of(new VehicleStatus(100L, 2));

        MonitorWebResponse result = stateBuilder.build("tenant", noAlarmResponse(), live, defaultConfig());

        assertThat(result.alarm()).isNull();
    }

    @Test
    void standbyStateNeverMarksVehiclesAsAlertedEvenWithLiveStatus() {
        // Konfiguration mit einem Fahrzeug, das einen Live-Status hat
        Unit vehicle = new Unit("v1", "LF20", "LF20", "vehicle", "FL-FW 11", 100L);
        Configuration config = new Configuration("TestFW", null, List.of(), List.of(vehicle),
                List.of("v1"), null, Map.of("2", new Status("Status 2", "#00ff00")), List.of());

        List<VehicleStatus> liveStatuses = List.of(new VehicleStatus(100L, 2));
        DiveraResponse noActiveAlarm = new DiveraResponse(true, new DiveraResponse.Data(Map.of()));

        MonitorWebResponse result = stateBuilder.build("tenant", noActiveAlarm, liveStatuses, config);

        assertThat(result.mode()).isEqualTo("STANDBY");
        assertThat(result.vehicles()).allMatch(v -> !v.alerted());
    }

    @Test
    void mapsDiveraDateToAlarmTimestamp() {
        long epochSeconds = 1725192000L; // 2024-09-01T12:00:00Z

        Unit vehicle = new Unit("v1", "LF20", "LF20", "vehicle", "FL-FW 11", 100L);
        Configuration config = new Configuration("TestFW", null, List.of(), List.of(vehicle),
                List.of("v1"), null, Map.of("2", new Status("Status 2", "#00ff00")), List.of());

        AlarmResponse alarm = new AlarmResponse(1L, "F 01 - Kleinbrand", null, "Musterstr. 1", epochSeconds, false, false, Map.of());
        DiveraResponse response = new DiveraResponse(true,
                new DiveraResponse.Data(Map.of("1", alarm)));

        MonitorWebResponse result = stateBuilder.build("tenant", response, List.of(), config);

        assertThat(result.alarm().timestamp()).isEqualTo(Instant.ofEpochSecond(epochSeconds));
    }

    @Test
    void setsNullTimestampWhenDiveraDateIsNull() {

        Unit vehicle = new Unit("v1", "LF20", "LF20", "vehicle", "FL-FW 11", 100L);
        Configuration config = new Configuration("TestFW", null, List.of(), List.of(vehicle),
                List.of("v1"), null, Map.of("2", new Status("Status 2", "#00ff00")), List.of());

        AlarmResponse alarm = new AlarmResponse(1L, "F 01 - Kleinbrand", null, "Musterstr. 1", null, false, false, Map.of());
        DiveraResponse response = new DiveraResponse(true,
                new DiveraResponse.Data(Map.of("1", alarm)));

        MonitorWebResponse result = stateBuilder.build("tenant", response, List.of(), config);

        assertThat(result.alarm().timestamp()).isNull();
    }

    @Test
    void allPersonsAreMarkedAlertedInAlarmMode() {
        List<VehicleStatus> live = List.of(new VehicleStatus(100L, 2));

        MonitorWebResponse result = stateBuilder.build("tenant", activeAlarmResponse("B2 Zimmerbrand"), live, defaultConfig());

        assertThat(result.mode()).isEqualTo("ALARM");
        assertThat(result.persons()).isNotEmpty();
        assertThat(result.persons()).allMatch(UnitWebResponse::alerted);
    }

    @Test
    void personsAreNotAlertedInStandbyMode() {
        List<VehicleStatus> live = List.of(new VehicleStatus(100L, 2));

        MonitorWebResponse result = stateBuilder.build("tenant", noAlarmResponse(), live, defaultConfig());

        assertThat(result.mode()).isEqualTo("STANDBY");
        assertThat(result.persons()).isNotEmpty();
        assertThat(result.persons()).allMatch(p -> !p.alerted());
    }

    @Test
    void personAttributesArePreservedWhenMarkingAlerted() {
        List<VehicleStatus> live = List.of();

        MonitorWebResponse result = stateBuilder.build("tenant", activeAlarmResponse("B2 Zimmerbrand"), live, defaultConfig());

        UnitWebResponse person = result.persons().get(0);
        assertThat(person.id()).isEqualTo("p1");
        assertThat(person.name()).isEqualTo("Max");
        assertThat(person.callSign()).isEqualTo("P1");
        assertThat(person.alerted()).isTrue();
        assertThat(person.radioStatus()).isNotNull();
    }

    @Test
    void buildReturnsCoordinatesWhenGeocodingSucceeds() {
        when(geocodingService.geocode("Musterstr. 1")).thenReturn(Optional.of(new Coordinates(53.17, 8.98)));
        List<VehicleStatus> live = List.of(new VehicleStatus(100L, 2));

        MonitorWebResponse result = stateBuilder.build("tenant", activeAlarmResponse("B2 Zimmerbrand"), live, defaultConfig());

        assertThat(result.alarm().lat()).isEqualTo(53.17);
        assertThat(result.alarm().lon()).isEqualTo(8.98);
    }

    @Test
    void buildReturnsNullCoordinatesWhenGeocodingFails() {
        when(geocodingService.geocode(any())).thenReturn(Optional.empty());
        List<VehicleStatus> live = List.of(new VehicleStatus(100L, 2));

        MonitorWebResponse result = stateBuilder.build("tenant", activeAlarmResponse("B2 Zimmerbrand"), live, defaultConfig());

        assertThat(result.alarm().lat()).isNull();
        assertThat(result.alarm().lon()).isNull();
    }


}