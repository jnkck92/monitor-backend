package de.jkueck.monitor.backend.client;

import de.jkueck.monitor.backend.dto.configuration.DiveraConfig;
import de.jkueck.monitor.backend.dto.response.divera.*;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

@Component
@Profile("dev")
@RequiredArgsConstructor
public class MockDiveraApiClient implements DiveraClient {

    private final Clock clock;
    private final AtomicReference<Instant> alarmStartedAt = new AtomicReference<>();
    private final AtomicLong alarmSequence = new AtomicLong(122);

    public synchronized void setAlarmActive(boolean active) {
        if (active && alarmStartedAt.get() == null) {
            alarmSequence.incrementAndGet();
            alarmStartedAt.set(Instant.now(clock));
        } else if (!active) {
            alarmStartedAt.set(null);
        }
    }

    public boolean isAlarmActive() {
        return alarmStartedAt.get() != null;
    }

    @Override
    public synchronized DiveraResponse pullAll(DiveraConfig diveraConfig) {
        Instant alarmStart = alarmStartedAt.get();
        if (alarmStart == null) {
            return new DiveraResponse(true, new DiveraResponse.Data(Map.of()));
        }
        long alarmId = alarmSequence.get();
        return new DiveraResponse(
                true,
                new DiveraResponse.Data(
                        Map.of(Long.toString(alarmId),
                                new AlarmResponse(
                                        alarmId, "H 052 - Türnotöffnung",
                                        "Brennt ein Wahlplakat an einer Laterne",
                                        "Kiepelbergstraße, 27721 Ritterhude Ritterhude",
                                        Instant.now().minus(10, ChronoUnit.MINUTES).getEpochSecond(),
                                        false,
                                        true,
                                        Map.of(
                                                "13475", Map.of(
                                                        "51965", new AlarmResponse.Answer(alarmStart.getEpochSecond(), ""),
                                                        "51966", new AlarmResponse.Answer(alarmStart.getEpochSecond(), ""),
                                                        "51967", new AlarmResponse.Answer(alarmStart.getEpochSecond(), ""),
                                                        "51970", new AlarmResponse.Answer(alarmStart.getEpochSecond(), "")
                                                ),
                                                "13476", Map.of(
                                                        "51968", new AlarmResponse.Answer(alarmStart.getEpochSecond(), ""),
                                                        "51969", new AlarmResponse.Answer(alarmStart.getEpochSecond(), ""),
                                                        "51971", new AlarmResponse.Answer(alarmStart.getEpochSecond(), "")
                                                ),
                                                "15872", Map.of(
                                                        "51972", new AlarmResponse.Answer(alarmStart.getEpochSecond(), ""),
                                                        "51973", new AlarmResponse.Answer(alarmStart.getEpochSecond(), "")
                                                )
                                        )
                                )
                        )
                )
        );
    }

    @Override
    public PullAllResponse pullMasterData(DiveraConfig diveraConfig) {
        return new PullAllResponse(true, new PullAllResponse.Data(new PullAllResponse.Cluster(
                Map.of(
                        "13475", new PullAllResponse.Status(13475L, "5 Minuten"),
                        "13476", new PullAllResponse.Status(13476L, "10 Minuten"),
                        "15872", new PullAllResponse.Status(15872L, "Anfahrt")
                ),
                Map.of(
                        "51965", new PullAllResponse.Consumer("Max", "Mustermann"),
                        "51966", new PullAllResponse.Consumer("Anna", "Beispiel"),
                        "51967", new PullAllResponse.Consumer("Tim", "Muster"),
                        "51968", new PullAllResponse.Consumer("Lisa", "Becker"),
                        "51969", new PullAllResponse.Consumer("Jan", "Fischer"),
                        "51970", new PullAllResponse.Consumer("Sophie", "Weber"),
                        "51971", new PullAllResponse.Consumer("Paul", "Hansen"),
                        "51972", new PullAllResponse.Consumer("Marie", "Schulz"),
                        "51973", new PullAllResponse.Consumer("Lukas", "Meyer")
                ))));
    }

    @Override
    public VehicleStatusGroupResponse pullVehicleStatus(DiveraConfig diveraConfig) {
        boolean alarmActive = isAlarmActive();
        List<VehicleStatus> mockStatuses = List.of(
                new VehicleStatus(4716L, alarmActive ? 4 : 2), // ELW
                new VehicleStatus(4714L, alarmActive ? 3 : 2), // HLF
                new VehicleStatus(4715L, alarmActive ? 3 : 2), // TLF
                new VehicleStatus(7185L, 2), // RW
                new VehicleStatus(7184L, 2), // SW
                new VehicleStatus(44882L, 2), // MTW
                new VehicleStatus(45764L, 2), // RTB
                new VehicleStatus(55884L, alarmActive ? 4 : 2), // OBM
                new VehicleStatus(55885L, alarmActive ? 4 : 2), // OBMV
                new VehicleStatus(55886L, alarmActive ? 4 : 2), // ZF
                new VehicleStatus(86298L, alarmActive ? 4 : 2) // ZFV
        );

        return new VehicleStatusGroupResponse(true, mockStatuses);
    }

    @Override
    public EventsResponse pullEvents(DiveraConfig diveraConfig) {
        return new EventsResponse(
                true,
                new EventsResponse.Data(
                        Map.of("1",
                                new EventResponse(
                                        1L, null, "Rechtsgrundlagen / Grundlagen Zivil- und KatS",
                                        "MGA 13.1 Grundlagen des Zivil- und Katastrophenschutzes",
                                        "Feuerwehrhaus",
                                        Instant.now().plus(3, ChronoUnit.DAYS).getEpochSecond(),
                                        Instant.now().plus(3, ChronoUnit.DAYS).getEpochSecond(),
                                        true, 0, null, false
                                ),
                                "2",
                                new EventResponse(
                                        2L, null, "Unterweisung UVV",
                                        "jährliche Unterweisung Unfallverhütungsvorschriften",
                                        "Feuerwehrhaus",
                                        Instant.now().plus(3, ChronoUnit.DAYS).getEpochSecond(),
                                        Instant.now().plus(3, ChronoUnit.DAYS).getEpochSecond(),
                                        true, 0, null, false
                                ),
                                "3",
                                new EventResponse(
                                        3L, null, "Fahrzeugreservierung MTW, TLF und Sprinter",
                                        "JF-DIENST Sportwettbewerb",
                                        "OHZ",
                                        Instant.now().plus(3, ChronoUnit.DAYS).getEpochSecond(),
                                        Instant.now().plus(3, ChronoUnit.DAYS).getEpochSecond(),
                                        true, 0, null, false
                                ),
                                "4",
                                new EventResponse(
                                        3L, null, "Fahrzeugreservierung MTW, TLF und Sprinter",
                                        "JF-DIENST Sportwettbewerb",
                                        "OHZ",
                                        Instant.now().plus(3, ChronoUnit.DAYS).getEpochSecond(),
                                        Instant.now().plus(3, ChronoUnit.DAYS).getEpochSecond(),
                                        true, 0, null, false
                                ),
                                "5",
                                new EventResponse(
                                        3L, null, "Fahrzeugreservierung MTW, TLF und Sprinter",
                                        "JF-DIENST Sportwettbewerb",
                                        "OHZ",
                                        Instant.now().plus(3, ChronoUnit.DAYS).getEpochSecond(),
                                        Instant.now().plus(3, ChronoUnit.DAYS).getEpochSecond(),
                                        true, 0, null, false
                                ),
                                "6",
                                new EventResponse(
                                        3L, null, "Fahrzeugreservierung MTW, TLF und Sprinter",
                                        "JF-DIENST Sportwettbewerb",
                                        "OHZ",
                                        Instant.now().plus(3, ChronoUnit.DAYS).getEpochSecond(),
                                        Instant.now().plus(3, ChronoUnit.DAYS).getEpochSecond(),
                                        true, 0, null, false
                                ),
                                "7",
                                new EventResponse(
                                        3L, null, "Fahrzeugreservierung MTW, TLF und Sprinter",
                                        "JF-DIENST Sportwettbewerb",
                                        "OHZ",
                                        Instant.now().plus(3, ChronoUnit.DAYS).getEpochSecond(),
                                        Instant.now().plus(3, ChronoUnit.DAYS).getEpochSecond(),
                                        true, 0, null, false
                                )
                        ),
                        List.of(1L, 2L, 3L, 4L, 5L, 6L, 7L)
                )
        );
    }

    @Override
    public NewsListResponse pullNews(DiveraConfig diveraConfig) {
        return new NewsListResponse(
                true,
                new NewsListResponse.Data(
                        Map.of("1",
                                new NewsResponse(
                                        1L, null, "Boot im Wasser",
                                        "Moin zusammen, \\nDas Boot liegt im Wasser. \\nDer Schlüssel zum Anleger und für das Boot wird auf dem Vito platziert, ebenso wie das Funkgerät. \\nDie Rettungswesten befinden sich im Holzschuppen des Vereins, vorne auf der Rechten Seite. Dort ist ein Spind, welcher mit einem der Schlüssel am Bootsschlüssel geöffnet werden kann. \\n\\nWenn das Boot in den Einsatz geht bitte folgendes beachten: \\n\\n- Persenning abnehmen\\n- Batterie Schlüssel an der Sitzbank (in Fahrtrichtung links) einstecken\\n- orangenes Ladekabel abziehen\\n- Luftschraube vom Kanister öffnen\\n- Schlüssel einstecken und auch den kleinen Clip am Notaus anstecken, sonst startet der Motor nicht\\n- unter Umständen Sprit über den Balk vor dem Motor vorpumpen\\n- das Boot ist mit ROTEN Feuerwehrleinen am Steck befestigt, alle lösen und los geht's",
                                        "Feuerwehrhaus Ritterhude",
                                        Instant.now().plus(3, ChronoUnit.DAYS).getEpochSecond(),
                                        true, null, false
                                ),
                                "2",
                                new NewsResponse(
                                        1L, null, "Getränke",
                                        "Hallo zusammen, ich melde mich als Getränkewart. Die Getränke in unserer Halle beim SW sind für die Feuerwehren der Gemeinde gedacht, sie können sich dort je nach Bedarf was abholen. Das gleiche gilt auch für uns. \\\"Unsere\\\" Getränke sollen weiterhin wie gewohnt aus dem Getränkebunker entnommen und auch wieder reingestellt werden. Wir versuchen im Getränkebunker immer alles auf Stand zu halten, falls eine Kiste  leer ist unterstützt das Team und tauscht diese mit einer vom SW Lager durch. Es sollen also keine Getränke einfach so vom Lager beim SW entnommen werden, unser Weg ist über den Getränkebunker. Weiter ist das Powerrade für Einsätze gedacht bei denen wir hart arbeiten mussten. Also bitte auch nur im Einsatz verzehren. Vielen Dank \uD83D\uDE42",
                                        "Feuerwehrhaus Ritterhude",
                                        Instant.now().plus(3, ChronoUnit.DAYS).getEpochSecond(),
                                        true, null, false
                                ),
                                "3",
                                new NewsResponse(
                                        1L, null, "Führungskräfte Fortbildung",
                                        "Hallo zusammen, ich würde eine Art Fortbildung für (angehende) Führungskräfte anbieten. Dabei möchte ich auf den Führungsvorgang, Hintergrundwissen und Vorgehen bei „Standardeinsätzen“, wie BMA, privater Rauchmelder, VU, Türnotöffnung eingehen und Wissen und Erfahrungen teilen. Gerade für die eingesetzten GF ohne Qualifikation eine Vorbereitung. Weitere Themenwünsche könnt ihr in der Freitextrückmeldung geben. \\n\\nWenn der Wunsch von eurer Seite besteht, wird im nächsten Schritt eine Terminabfrage erfolgen.",
                                        "Feuerwehrhaus Ritterhude",
                                        Instant.now().plus(3, ChronoUnit.DAYS).getEpochSecond(),
                                        true, null, false
                                ),
                                "4",
                                new NewsResponse(
                                        1L, null, "Interesse an GF/ZF Schulung/FoBi",
                                        "",
                                        "Feuerwehrhaus Ritterhude",
                                        Instant.now().plus(3, ChronoUnit.DAYS).getEpochSecond(),
                                        true, null, false
                                ),
                                "5",
                                new NewsResponse(
                                        1L, null, "Mini-Kreuzfahrt mit Color-Line nach Oslo",
                                        "Moin,\\nanbei die LFV Info zu den Mini-Kreuzfahrten mit Color-Line nach Oslo",
                                        "Feuerwehrhaus Ritterhude",
                                        Instant.now().plus(3, ChronoUnit.DAYS).getEpochSecond(),
                                        true, null, false
                                )
                        ),

                        List.of(1L, 2L, 3L, 4L, 5L)
                )
        );
    }

}