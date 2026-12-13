package com.findparty.api.integration;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import com.findparty.api.model.user.Role;
import com.findparty.api.repository.user.UserRepository;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.transaction.support.TransactionTemplate;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Fluxo E2E: criar festa → busca por raio → like idempotente → "fui" → avaliar → média. */
class PartyFlowIntegrationTest extends AbstractIntegrationTest {

    @Autowired UserRepository users;
    @Autowired TransactionTemplate tx;

    private void promote(String username, Role role) {
        tx.executeWithoutResult(s -> users.findActiveByUsername(username).orElseThrow().setRole(role));
    }

    private String createParty(Tokens t, Instant startsAt, Instant endsAt, double lat, double lng) throws Exception {
        String body = mvc.perform(post(API + "/parties").header(HttpHeaders.AUTHORIZATION, bearer(t))
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"title":"Rave %s","startsAt":"%s","endsAt":"%s","venueName":"Galpão",
                                 "city":"São Paulo","latitude":%s,"longitude":%s,"pricing":"FREE","ageRating":"DEZOITO",
                                 "genres":["techno"],"publish":true}
                                """.formatted(startsAt, startsAt, endsAt, lat, lng)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    @Test
    void geoSearchFindsNearbyPartiesOnly() throws Exception {
        register("org1", "Senha@1234");
        promote("org1", Role.ORGANIZER);
        Tokens org = login("org1", "Senha@1234");
        Instant start = Instant.now().plus(2, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);
        String id = createParty(org, start, start.plus(6, ChronoUnit.HOURS), -23.5614, -46.6559); // Paulista

        // ~2 km de distância: encontra, com distância calculada
        mvc.perform(get(API + "/parties").param("lat", "-23.5505").param("lng", "-46.6333")
                        .param("radiusKm", "5").param("sort", "distance"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.id == '" + id + "')]", hasSize(1)))
                .andExpect(jsonPath("$.content[0].distanceKm").isNumber());

        // Rio de Janeiro: fora do raio
        mvc.perform(get(API + "/parties").param("lat", "-22.9068").param("lng", "-43.1729").param("radiusKm", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.id == '" + id + "')]", hasSize(0)));
    }

    @Test
    void likeIsIdempotentAndRatingRequiresAttended() throws Exception {
        register("admin1", "Senha@1234");
        promote("admin1", Role.ADMIN);
        Tokens admin = login("admin1", "Senha@1234");
        register("fan1", "Senha@1234");
        Tokens fan = login("fan1", "Senha@1234");

        // ADMIN pode criar festa no passado (ex.: corrigir/registrar evento já ocorrido)
        Instant start = Instant.now().minus(2, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);
        String id = createParty(admin, start, start.plus(5, ChronoUnit.HOURS), -23.55, -46.63);

        mvc.perform(put(API + "/parties/" + id + "/like").header(HttpHeaders.AUTHORIZATION, bearer(fan)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.likeCount").value(1));
        mvc.perform(put(API + "/parties/" + id + "/like").header(HttpHeaders.AUTHORIZATION, bearer(fan)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.likeCount").value(1));

        // sem "fui" → 422
        mvc.perform(put(API + "/parties/" + id + "/ratings/me").header(HttpHeaders.AUTHORIZATION, bearer(fan))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"score\":5}"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("attendance-required"));

        // "vou" depois do fim → 422
        mvc.perform(put(API + "/parties/" + id + "/attendance").header(HttpHeaders.AUTHORIZATION, bearer(fan))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"GOING\"}"))
                .andExpect(status().isUnprocessableContent());

        mvc.perform(put(API + "/parties/" + id + "/attendance").header(HttpHeaders.AUTHORIZATION, bearer(fan))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"ATTENDED\"}"))
                .andExpect(status().isOk());

        mvc.perform(put(API + "/parties/" + id + "/ratings/me").header(HttpHeaders.AUTHORIZATION, bearer(fan))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"score\":4,\"text\":\"Muito boa\"}"))
                .andExpect(status().isCreated());
        mvc.perform(put(API + "/parties/" + id + "/ratings/me").header(HttpHeaders.AUTHORIZATION, bearer(fan))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"score\":2}"))
                .andExpect(status().isOk());

        mvc.perform(get(API + "/parties/" + id).header(HttpHeaders.AUTHORIZATION, bearer(fan)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stats.ratingCount").value(1))
                .andExpect(jsonPath("$.stats.ratingAverage").value(2.0))
                .andExpect(jsonPath("$.viewer.liked").value(true))
                .andExpect(jsonPath("$.viewer.attendance").value("ATTENDED"))
                .andExpect(jsonPath("$.viewer.myRating").value(2));
    }

    @Test
    void draftIsInvisibleToOthers() throws Exception {
        register("org2", "Senha@1234");
        promote("org2", Role.ORGANIZER);
        Tokens org = login("org2", "Senha@1234");
        Instant start = Instant.now().plus(3, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);
        String body = mvc.perform(post(API + "/parties").header(HttpHeaders.AUTHORIZATION, bearer(org))
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"title":"Rascunho","startsAt":"%s","endsAt":"%s","venueName":"Bar","city":"São Paulo",
                                 "latitude":-23.55,"longitude":-46.63,"pricing":"UNKNOWN","ageRating":"DEZOITO",
                                 "genres":["funk"]}
                                """.formatted(start, start.plus(4, ChronoUnit.HOURS))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("RASCUNHO"))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(body, "$.id");

        mvc.perform(get(API + "/parties/" + id)).andExpect(status().isNotFound());
        mvc.perform(get(API + "/parties/" + id).header(HttpHeaders.AUTHORIZATION, bearer(org)))
                .andExpect(status().isOk());
    }

    @Test
    void partyRemovedByModerationDisappearsForThePublicButNotForItsOwner() throws Exception {
        register("org3", "Senha@1234");
        promote("org3", Role.ORGANIZER);
        Tokens org = login("org3", "Senha@1234");
        register("admin3", "Senha@1234");
        promote("admin3", Role.ADMIN);
        Tokens admin = login("admin3", "Senha@1234");
        register("fan3", "Senha@1234");
        Tokens fan = login("fan3", "Senha@1234");

        Instant start = Instant.now().plus(4, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);
        String id = createParty(org, start, start.plus(6, ChronoUnit.HOURS), -23.56, -46.65);

        mvc.perform(put(API + "/parties/" + id + "/favorite").header(HttpHeaders.AUTHORIZATION, bearer(fan)))
                .andExpect(status().isOk());
        mvc.perform(put(API + "/parties/" + id + "/attendance").header(HttpHeaders.AUTHORIZATION, bearer(fan))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"GOING\"}"))
                .andExpect(status().isOk());

        String report = mvc.perform(post(API + "/reports").header(HttpHeaders.AUTHORIZATION, bearer(fan))
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"targetType":"PARTY","targetId":"%s","reason":"SCAM","details":"evento não existe"}
                                """.formatted(id)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        Integer reportId = JsonPath.read(report, "$.id");

        // uma denúncia não tira a festa do ar: festas nunca são ocultadas automaticamente
        mvc.perform(get(API + "/parties/" + id)).andExpect(status().isOk());

        mvc.perform(patch(API + "/admin/reports/" + reportId).header(HttpHeaders.AUTHORIZATION, bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"REMOVE_CONTENT\",\"note\":\"evento falso\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESOLVED"));

        // para o público a festa responde 410 Gone, sem o motivo da moderação
        mvc.perform(get(API + "/parties/" + id))
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.code").value("party-removed"))
                .andExpect(jsonPath("$.detail").value(not(containsString("evento falso"))));
        mvc.perform(get(API + "/parties/" + id).header(HttpHeaders.AUTHORIZATION, bearer(fan)))
                .andExpect(status().isGone());
        mvc.perform(get(API + "/parties").param("city", "São Paulo"))
                .andExpect(jsonPath("$.content[?(@.id == '" + id + "')]", hasSize(0)));
        mvc.perform(get(API + "/users/me/favorites").param("when", "all").header(HttpHeaders.AUTHORIZATION, bearer(fan)))
                .andExpect(jsonPath("$.content[?(@.id == '" + id + "')]", hasSize(0)));
        mvc.perform(get(API + "/users/me/attendances").header(HttpHeaders.AUTHORIZATION, bearer(fan)))
                .andExpect(jsonPath("$.content[?(@.party.id == '" + id + "')]", hasSize(0)));

        // o organizador ainda a vê, com o motivo, e a decisão fica na trilha de auditoria
        mvc.perform(get(API + "/parties/" + id).header(HttpHeaders.AUTHORIZATION, bearer(org)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REMOVIDA"))
                .andExpect(jsonPath("$.statusReason").value("evento falso"));
        mvc.perform(get(API + "/admin/audit-log").param("action", "PARTY_REMOVED")
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.targetId == '" + id + "')]", hasSize(1)));
    }

    @Test
    void postponedPartyLeavesTheSearchAndComesBackWhenRescheduled() throws Exception {
        register("org4", "Senha@1234");
        promote("org4", Role.ORGANIZER);
        Tokens org = login("org4", "Senha@1234");
        Instant start = Instant.now().plus(5, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);
        String id = createParty(org, start, start.plus(6, ChronoUnit.HOURS), -23.57, -46.66);

        mvc.perform(post(API + "/parties/" + id + "/postpone").header(HttpHeaders.AUTHORIZATION, bearer(org))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"chuva\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ADIADA"));

        // adiada: continua acessível pelo link, mas sai da busca
        mvc.perform(get(API + "/parties/" + id)).andExpect(status().isOk());
        mvc.perform(get(API + "/parties").param("city", "São Paulo"))
                .andExpect(jsonPath("$.content[?(@.id == '" + id + "')]", hasSize(0)));

        Instant newStart = start.plus(7, ChronoUnit.DAYS);
        mvc.perform(post(API + "/parties/" + id + "/reschedule").header(HttpHeaders.AUTHORIZATION, bearer(org))
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"startsAt":"%s","endsAt":"%s"}
                                """.formatted(newStart, newStart.plus(6, ChronoUnit.HOURS))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PUBLICADA"));
        mvc.perform(get(API + "/parties").param("city", "São Paulo").param("size", "100"))
                .andExpect(jsonPath("$.content[?(@.id == '" + id + "')]", hasSize(1)));
    }
}
