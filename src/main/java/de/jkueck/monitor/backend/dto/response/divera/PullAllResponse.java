package de.jkueck.monitor.backend.dto.response.divera;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.Map;

@JsonIgnoreProperties(ignoreUnknown = true)
public record PullAllResponse(
        boolean success,
        Data data
) {
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Data(
            Cluster cluster
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Cluster(
            Map<String, Status> status,
            Map<String, Consumer> consumer
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Status(
            Long id,
            String name
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Consumer(
            String firstname,
            String lastname
    ) {}
}