package de.jkueck.monitor.backend.dto.response.divera;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Map;

@JsonIgnoreProperties(ignoreUnknown = true)
public record AlarmResponse(

        Long id,

        String title,

        String text,

        String address,

        Long date,

        Boolean closed,

        Boolean priority,

        @JsonProperty(
                value = "ucr_answered",
                access = JsonProperty.Access.WRITE_ONLY
        )
        Map<String, Map<String, Answer>> ucrAnswered

) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Answer(
            Long ts,
            String note
    ) {
    }

}