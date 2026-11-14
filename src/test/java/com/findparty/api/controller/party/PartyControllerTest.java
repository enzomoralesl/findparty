package com.findparty.api.controller.party;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.findparty.api.config.AppProperties;
import com.findparty.api.config.SecurityConfig;
import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.party.PartyResponse;
import com.findparty.api.model.party.AgeRating;
import com.findparty.api.model.party.PartyOrigin;
import com.findparty.api.model.party.PartyStatus;
import com.findparty.api.model.user.Role;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.security.JwtAuthConverter;
import com.findparty.api.security.ratelimit.InMemoryRateLimiter;
import com.findparty.api.service.party.PartySearchService;
import com.findparty.api.service.party.PartyService;
import com.findparty.api.service.user.CurrentUserService;
import com.findparty.api.support.TestFixtures;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PartyController.class)
@Import({SecurityConfig.class, JwtAuthConverter.class, InMemoryRateLimiter.class, PartyControllerTest.Config.class})
@ActiveProfiles("test")
class PartyControllerTest {

    @TestConfiguration
    @EnableConfigurationProperties(AppProperties.class)
    static class Config {
    }

    @Autowired MockMvc mvc;
    @MockitoBean PartyService partyService;
    @MockitoBean PartySearchService searchService;
    @MockitoBean CurrentUserService currentUser;

    private static final String VALID_BODY = """
            {"title":"Rave","startsAt":"2026-12-01T23:00:00Z","endsAt":"2026-12-02T06:00:00Z",
             "venueName":"Galpão","city":"São Paulo","latitude":-23.55,"longitude":-46.63,
             "ageRating":"DEZOITO","genres":["techno"],"publish":true}
            """;

    private static RequestPostProcessor as(Role role) {
        var principal = new AuthenticatedUser(UUID.randomUUID(), "u", role);
        return authentication(UsernamePasswordAuthenticationToken.authenticated(principal, null,
                List.of(new SimpleGrantedAuthority("ROLE_" + role.name()))));
    }

    @Test
    void searchIsPublic() throws Exception {
        when(searchService.search(any(), any())).thenReturn(new PageResponse<>(List.of(), 0, 20, 0, 0, true, true));

        mvc.perform(get("/api/v1/parties").param("city", "São Paulo"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void invalidSortIsBadRequestWithProblemDetail() throws Exception {
        mvc.perform(get("/api/v1/parties").param("sort", "hack"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation-error"));
    }

    @Test
    void createRequiresAuthentication() throws Exception {
        mvc.perform(post("/api/v1/parties").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("unauthorized"));
    }

    @Test
    void regularUserCannotCreateParty() throws Exception {
        mvc.perform(post("/api/v1/parties").with(as(Role.USER))
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isForbidden());
    }

    @Test
    void invalidBodyReturnsFieldErrors() throws Exception {
        mvc.perform(post("/api/v1/parties").with(as(Role.ORGANIZER))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors").isArray());
    }

    @Test
    void organizerCreatesPartyWithLocation() throws Exception {
        UUID id = UUID.randomUUID();
        when(currentUser.require(any())).thenReturn(TestFixtures.user(1, "org", Role.ORGANIZER));
        when(partyService.create(any(), any())).thenReturn(sampleResponse(id));

        mvc.perform(post("/api/v1/parties").with(as(Role.ORGANIZER))
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/v1/parties/" + id))
                .andExpect(jsonPath("$.id").value(id.toString()));
    }

    private static PartyResponse sampleResponse(UUID id) {
        Instant start = Instant.parse("2026-12-01T23:00:00Z");
        return new PartyResponse(id, "Rave", null, start, start.plusSeconds(7 * 3600), "America/Sao_Paulo",
                new PartyResponse.Venue("Galpão", null, "São Paulo", -23.55, -46.63),
                null, null, "BRL", true, AgeRating.DEZOITO, null, List.of(), List.of(), null,
                PartyStatus.PUBLICADA, null, PartyOrigin.MANUAL, null, null,
                new PartyResponse.Stats(0, 0, 0, null, 0), null, start, start);
    }
}
