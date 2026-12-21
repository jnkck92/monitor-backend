package de.jkueck.monitor.backend.client;

import de.jkueck.monitor.backend.dto.configuration.DiveraConfig;
import de.jkueck.monitor.backend.dto.response.divera.*;

public interface DiveraClient {

    DiveraResponse pullAll(DiveraConfig diveraConfig);

    VehicleStatusGroupResponse pullVehicleStatus(DiveraConfig diveraConfig);

    EventsResponse pullEvents(DiveraConfig diveraConfig);

    NewsListResponse pullNews(DiveraConfig diveraConfig);

    PullAllResponse pullMasterData(DiveraConfig diveraConfig);

}
