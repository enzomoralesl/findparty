package com.findparty.api.integration.events.ticketmaster;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;

/** HTTP Service Client declarativo da Ticketmaster Discovery API v2. */
@HttpExchange("/discovery/v2")
public interface TicketmasterClient {

    /**
     * @param latlong      "lat,long"
     * @param startDateTime ISO-8601 sem milissegundos, ex.: 2026-11-20T00:00:00Z
     */
    @GetExchange("/events.json")
    ResponseEntity<TicketmasterDtos.EventsResponse> searchEvents(
            @RequestParam("apikey") String apiKey,
            @RequestParam("countryCode") String countryCode,
            @RequestParam("latlong") String latlong,
            @RequestParam("radius") int radius,
            @RequestParam("unit") String unit,
            @RequestParam("startDateTime") String startDateTime,
            @RequestParam("endDateTime") String endDateTime,
            @RequestParam("classificationName") String classificationName,
            @RequestParam("size") int size,
            @RequestParam("page") int page,
            @RequestParam("sort") String sort,
            @RequestParam("locale") String locale);
}
