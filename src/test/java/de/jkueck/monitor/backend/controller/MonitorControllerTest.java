package de.jkueck.monitor.backend.controller;

import de.jkueck.monitor.backend.dto.response.AlarmWebResponse;
import de.jkueck.monitor.backend.dto.response.MonitorWebResponse;
import de.jkueck.monitor.backend.dto.response.RadioStatusWebResponse;
import de.jkueck.monitor.backend.dto.response.UnitWebResponse;
import de.jkueck.monitor.backend.dto.response.divera.AlarmPersonResponse;
import de.jkueck.monitor.backend.dto.response.divera.AlarmStatusResponse;
import de.jkueck.monitor.backend.service.GeocodingService;
import de.jkueck.monitor.backend.service.MonitorPollingService;
import de.jkueck.monitor.backend.service.MonitorStateBuilder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(MonitorController.class)
class MonitorControllerTest {

    private static final String TENANT = "musterstadt";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MonitorPollingService pollingService;

    @Test
    @DisplayName("GET /api/v1/monitor/status gibt STANDBY-State für den angegebenen Tenant zurück")
    void getStatusReturnsStandbyState() throws Exception {
        MonitorWebResponse state = new MonitorWebResponse("TestFW", "STANDBY",
                List.of(), List.of(), null, Instant.parse("2026-09-01T12:00:00Z"), null);

        when(pollingService.getCurrentState(TENANT, null)).thenReturn(state);

        mockMvc.perform(get("/api/v1/monitor/status").header("X-Tenant", TENANT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.departmentName").value("TestFW"))
                .andExpect(jsonPath("$.mode").value("STANDBY"))
                .andExpect(jsonPath("$.alarm").isEmpty())
                .andExpect(jsonPath("$.error").isEmpty())
                .andExpect(jsonPath("$.persons").isArray())
                .andExpect(jsonPath("$.persons").isEmpty())
                .andExpect(jsonPath("$.vehicles").isArray())
                .andExpect(jsonPath("$.vehicles").isEmpty());
    }

    @Test
    @DisplayName("GET /api/v1/monitor/status gibt ALARM-State mit Alarm-Details zurück")
    void getStatusReturnsAlarmState() throws Exception {
        AlarmWebResponse alarm = new AlarmWebResponse("B2 Zimmerbrand", "B2", "Zimmerbrand", "Musterstr. 1", "Zimmerbrand", "#ff0000", "Atemschutz bereitstellen", Instant.parse("2024-09-01T12:00:00Z"), null, null,
                List.of(new AlarmStatusResponse("13475", "5 Minuten", List.of(new AlarmPersonResponse("51965", "Max Mustermann", 1766250000L)))));
        MonitorWebResponse state = new MonitorWebResponse("TestFW", "ALARM",
                List.of(), List.of(), alarm, Instant.parse("2026-09-01T12:00:00Z"), null);

        when(pollingService.getCurrentState(TENANT, null)).thenReturn(state);

        mockMvc.perform(get("/api/v1/monitor/status").header("X-Tenant", TENANT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("ALARM"))
                .andExpect(jsonPath("$.alarm.title").value("B2 Zimmerbrand"))
                .andExpect(jsonPath("$.alarm.address").value("Musterstr. 1"))
                .andExpect(jsonPath("$.alarm.label").value("Zimmerbrand"))
                .andExpect(jsonPath("$.alarm.color").value("#ff0000"))
                .andExpect(jsonPath("$.alarm.timestamp").value("2024-09-01T12:00:00Z"))
                .andExpect(jsonPath("$.alarm.hint").value("Atemschutz bereitstellen"))
                .andExpect(jsonPath("$.alarm.responses[0].statusId").value("13475"))
                .andExpect(jsonPath("$.alarm.responses[0].status").value("5 Minuten"))
                .andExpect(jsonPath("$.alarm.responses[0].persons[0].userId").value("51965"))
                .andExpect(jsonPath("$.alarm.responses[0].persons[0].name").value("Max Mustermann"))
                .andExpect(jsonPath("$.alarm.responses[0].persons[0].ts").value(1766250000L));
    }

    @Test
    @DisplayName("GET /api/v1/monitor/status gibt Vehicles und Persons zurück")
    void getStatusReturnsVehiclesAndPersons() throws Exception {
        UnitWebResponse vehicle = new UnitWebResponse("v1", "LF20", "FL-FW 11", true,
                new RadioStatusWebResponse("Status 2", "#00ff00"), false);
        UnitWebResponse person = new UnitWebResponse("p1", "Max", "P1", false,
                new RadioStatusWebResponse("UNBEKANNT", "#cccccc"), false);

        MonitorWebResponse state = new MonitorWebResponse("TestFW", "STANDBY",
                List.of(person), List.of(vehicle), null, Instant.parse("2026-09-01T12:00:00Z"), null);

        when(pollingService.getCurrentState(TENANT, null)).thenReturn(state);

        mockMvc.perform(get("/api/v1/monitor/status").header("X-Tenant", TENANT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.vehicles[0].id").value("v1"))
                .andExpect(jsonPath("$.vehicles[0].name").value("LF20"))
                .andExpect(jsonPath("$.vehicles[0].callSign").value("FL-FW 11"))
                .andExpect(jsonPath("$.vehicles[0].alerted").value(true))
                .andExpect(jsonPath("$.vehicles[0].ownVehicle").value(false))
                .andExpect(jsonPath("$.vehicles[0].radioStatus.label").value("Status 2"))
                .andExpect(jsonPath("$.vehicles[0].radioStatus.color").value("#00ff00"))
                .andExpect(jsonPath("$.persons[0].id").value("p1"))
                .andExpect(jsonPath("$.persons[0].alerted").value(false));
    }

    @Test
    @DisplayName("GET /api/v1/monitor/status mit X-Vehicle Header markiert eigenes Fahrzeug")
    void getStatusWithVehicleHeaderMarksOwnVehicle() throws Exception {
        UnitWebResponse vehicle = new UnitWebResponse("elw1", "ELW1", "15/11-4", false,
                new RadioStatusWebResponse("BEREIT", "#00ff00"), true);

        MonitorWebResponse state = new MonitorWebResponse("TestFW", "STANDBY",
                List.of(), List.of(vehicle), null, Instant.parse("2026-09-01T12:00:00Z"), null);

        when(pollingService.getCurrentState(TENANT, "elw1")).thenReturn(state);

        mockMvc.perform(get("/api/v1/monitor/status")
                        .header("X-Tenant", TENANT)
                        .header("X-Vehicle", "elw1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.vehicles[0].id").value("elw1"))
                .andExpect(jsonPath("$.vehicles[0].ownVehicle").value(true));
    }

    @Test
    @DisplayName("GET /api/v1/monitor/status ohne X-Vehicle Header funktioniert weiterhin (Backward-Compatibility)")
    void getStatusWithoutVehicleHeaderStillWorks() throws Exception {
        UnitWebResponse vehicle = new UnitWebResponse("elw1", "ELW1", "15/11-4", false,
                new RadioStatusWebResponse("BEREIT", "#00ff00"), false);

        MonitorWebResponse state = new MonitorWebResponse("TestFW", "STANDBY",
                List.of(), List.of(vehicle), null, Instant.parse("2026-09-01T12:00:00Z"), null);

        when(pollingService.getCurrentState(TENANT, null)).thenReturn(state);

        mockMvc.perform(get("/api/v1/monitor/status").header("X-Tenant", TENANT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.vehicles[0].ownVehicle").value(false));
    }

    @Test
    @DisplayName("GET /api/v1/monitor/status gibt Error-State zurück")
    void getStatusReturnsErrorState() throws Exception {
        MonitorWebResponse state = new MonitorWebResponse("TestFW", "STANDBY",
                List.of(), List.of(), null, Instant.parse("2026-09-01T12:00:00Z"), "API timeout");

        when(pollingService.getCurrentState(TENANT, null)).thenReturn(state);

        mockMvc.perform(get("/api/v1/monitor/status").header("X-Tenant", TENANT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.error").value("API timeout"))
                .andExpect(jsonPath("$.mode").value("STANDBY"));
    }

    @Test
    @DisplayName("GET /api/v1/monitor/status liefert JSON Content-Type")
    void getStatusReturnsJson() throws Exception {
        MonitorWebResponse state = new MonitorWebResponse("TestFW", "STANDBY",
                List.of(), List.of(), null, Instant.now(), null);

        when(pollingService.getCurrentState(TENANT, null)).thenReturn(state);

        mockMvc.perform(get("/api/v1/monitor/status").header("X-Tenant", TENANT))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("application/json"));
    }

    @Test
    @DisplayName("GET /api/v1/monitor/status gibt lastUpdate zurück")
    void getStatusReturnsLastUpdate() throws Exception {
        Instant timestamp = Instant.parse("2026-09-01T12:00:00Z");
        MonitorWebResponse state = new MonitorWebResponse("TestFW", "STANDBY",
                List.of(), List.of(), null, timestamp, null);

        when(pollingService.getCurrentState(TENANT, null)).thenReturn(state);

        mockMvc.perform(get("/api/v1/monitor/status").header("X-Tenant", TENANT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lastUpdate").value("2026-09-01T12:00:00Z"));
    }

    @Test
    @DisplayName("GET /api/v1/monitor/status ohne X-Tenant Header liefert 400")
    void getStatusWithoutTenantHeaderReturnsBadRequest() throws Exception {
        mockMvc.perform(get("/api/v1/monitor/status"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("GET /api/v1/monitor/status liefert unterschiedliche States für unterschiedliche Tenants")
    void getStatusReturnsDifferentStatesForDifferentTenants() throws Exception {
        MonitorWebResponse stateA = new MonitorWebResponse("FW A", "STANDBY",
                List.of(), List.of(), null, Instant.now(), null);
        MonitorWebResponse stateB = new MonitorWebResponse("FW B", "ALARM",
                List.of(), List.of(), null, Instant.now(), null);

        when(pollingService.getCurrentState("tenant-a", null)).thenReturn(stateA);
        when(pollingService.getCurrentState("tenant-b", null)).thenReturn(stateB);

        mockMvc.perform(get("/api/v1/monitor/status").header("X-Tenant", "tenant-a"))
                .andExpect(jsonPath("$.departmentName").value("FW A"))
                .andExpect(jsonPath("$.mode").value("STANDBY"));

        mockMvc.perform(get("/api/v1/monitor/status").header("X-Tenant", "tenant-b"))
                .andExpect(jsonPath("$.departmentName").value("FW B"))
                .andExpect(jsonPath("$.mode").value("ALARM"));
    }
}