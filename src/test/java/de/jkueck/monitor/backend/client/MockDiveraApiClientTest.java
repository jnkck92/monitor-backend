package de.jkueck.monitor.backend.client;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MockDiveraApiClientTest {

    @Test
    void statusTimestampRemainsStableUntilTheNextAlarm() {
        Clock clock = mock(Clock.class);
        Instant first = Instant.parse("2026-01-01T10:00:00Z");
        Instant second = Instant.parse("2026-01-01T11:00:00Z");
        when(clock.instant()).thenReturn(first, second);
        MockDiveraApiClient client = new MockDiveraApiClient(clock);

        client.setAlarmActive(true);
        client.setAlarmActive(true);
        assertThat(client.pullAll(null).data().items().get("123")
                .ucrAnswered().get("13475").get("51965").ts()).isEqualTo(first.getEpochSecond());

        client.setAlarmActive(false);
        assertThat(client.pullAll(null).data().items()).isEmpty();
        client.setAlarmActive(true);
        assertThat(client.pullAll(null).data().items().get("124")
                .ucrAnswered().get("13475").get("51965").ts()).isEqualTo(second.getEpochSecond());
    }
}
