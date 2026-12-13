package com.findparty.api.integration;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

import com.findparty.api.model.user.Role;
import com.findparty.api.repository.user.UserRepository;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.support.TransactionTemplate;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Salvaguarda da classificação etária. Com a idade mínima de cadastro padrão (18) a regra nunca dispara
 * (PolicyRulesIntegrationTest confere que menores não criam conta); com {@code app.signup.min-age} abaixo de 18,
 * como aqui, ela barra o "vou" de quem não tem a idade exigida pela festa.
 */
@TestPropertySource(properties = "app.signup.min-age=16")
class AgeRatingIntegrationTest extends AbstractIntegrationTest {

    static final String PASSWORD = "Senha@1234";

    @Autowired UserRepository users;
    @Autowired TransactionTemplate tx;

    @Test
    void sixteenYearOldCanSignUpButCannotMarkGoingOnAnAdultParty() throws Exception {
        mvc.perform(post(API + "/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                        {"name":"Teen","username":"age16_teen","email":"age16_teen@test.dev","password":"%s",
                         "city":"São Paulo","birthDate":"%s","acceptTerms":true}
                        """.formatted(PASSWORD, LocalDate.now().minusYears(16).minusDays(1))))
                .andExpect(status().isCreated());
        Tokens teen = login("age16_teen", PASSWORD);

        register("age16_org", PASSWORD);
        tx.executeWithoutResult(s -> users.findActiveByUsername("age16_org").orElseThrow().setRole(Role.ORGANIZER));
        Tokens org = login("age16_org", PASSWORD);
        Instant start = Instant.now().plus(5, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);
        String adultParty = createParty(org, start, "DEZOITO");
        String teenParty = createParty(org, start.plus(1, ChronoUnit.DAYS), "DEZESSEIS");

        mvc.perform(put(API + "/parties/" + adultParty + "/attendance").header(HttpHeaders.AUTHORIZATION, bearer(teen))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"GOING\"}"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("age-restricted"));
        mvc.perform(put(API + "/parties/" + teenParty + "/attendance").header(HttpHeaders.AUTHORIZATION, bearer(teen))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"GOING\"}"))
                .andExpect(status().isOk());
    }

    private String createParty(Tokens org, Instant start, String ageRating) throws Exception {
        String body = mvc.perform(post(API + "/parties").header(HttpHeaders.AUTHORIZATION, bearer(org))
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"title":"Festa %s","startsAt":"%s","endsAt":"%s","venueName":"Galpão",
                                 "city":"São Paulo","latitude":-23.55,"longitude":-46.63,"pricing":"FREE",
                                 "ageRating":"%s","genres":["techno"],"publish":true}
                                """.formatted(ageRating, start, start.plus(6, ChronoUnit.HOURS), ageRating)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }
}
