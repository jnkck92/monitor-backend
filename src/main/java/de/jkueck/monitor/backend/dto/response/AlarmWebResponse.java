package de.jkueck.monitor.backend.dto.response;

import de.jkueck.monitor.backend.dto.response.divera.AlarmStatusResponse;

import java.time.Instant;
import java.util.List;

public record AlarmWebResponse(

        String title,

        String keyword,

        String description,

        String address,

        String label,

        String color,

        String hint,

        Instant timestamp,

        Double lat,

        Double lon,

        List<AlarmStatusResponse> responses

) {
}
