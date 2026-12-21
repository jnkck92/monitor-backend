package de.jkueck.monitor.backend.dto.response.divera;

import java.util.List;

public record AlarmStatusResponse(

        String statusId,

        String status,

        List<AlarmPersonResponse> persons

) {}