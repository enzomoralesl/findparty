package com.findparty.api.controller.party;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.findparty.api.config.AppProperties;
import com.findparty.api.config.SecurityConfig;
import com.findparty.api.dto.request.party.PostponePartyRequest;
import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.party.PartyResponse;
import com.findparty.api.model.party.AgeRating;
import com.findparty.api.model.party.PartyOrigin;
import com.findparty.api.model.party.PartyStatus;
import com.findparty.api.model.party.PriceType;
import com.findparty.api.model.user.Role;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.security.JwtAuthConverter;
import com.findparty.api.security.ratelimit.InMemoryRateLimiter;
import com.findparty.api.service.party.PartyClaimService;
import com.findparty.api.service.party.PartySearchService;
import com.findparty.api.service.party.PartyService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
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
    @MockitoBean PartyClaimService claimService;

    private static final String VALID_BODY = """
            {"title":"Rave","startsAt":"2026-12-01T23:00:00Z","endsAt":"2026-12-02T06:00:00Z",
             "venueName":"Galpão","city":"São Paulo","latitude":-23.55,"longitude":-46.63,
             "pricing":"PAID","priceMin":40,"priceMax":80,
             "ageRating":"DEZOITO","genres":["techno"],"lineup":["DJ Ana"],"publish":true}
            """;

    private static final AuthenticatedUser ORGANIZER = new AuthenticatedUser(UUID.randomUUID(), "org", Role.ORGANIZER);

    private static RequestPostProcessor as(AuthenticatedUser principal) {
        return authentication(UsernamePasswordAuthenticationToken.authenticated(principal, null,
                List.of(new SimpleGrantedAuthority("ROLE_" + principal.role().name()))));
    }

    private static RequestPostProcessor as(Role role) {
        return as(new AuthenticatedUser(UUID.randomUUID(), "u", role));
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
    void pageSizeIsCappedAndTheClientCannotChooseTheSortColumn() throws Exception {
        when(searchService.search(any(), any())).thenReturn(new PageResponse<>(List.of(), 0, 100, 0, 0, true, true));

        mvc.perform(get("/api/v1/parties").param("size", "5000").param("page", "2").param("sort", "date"))
                .andExpect(status().isOk());

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(searchService).search(any(), pageable.capture());
        assertThat(pageable.getValue().getPageSize()).isEqualTo(100);
        assertThat(pageable.getValue().getPageNumber()).isEqualTo(2);
        assertThat(pageable.getValue().getSort().isSorted()).isFalse();
    }

    @Test
    void negativePageIsBadRequest() throws Exception {
        mvc.perform(get("/api/v1/parties").param("page", "-1"))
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
        verifyNoInteractions(partyService);
    }

    @Test
    void invalidBodyReturnsFieldErrors() throws Exception {
        mvc.perform(post("/api/v1/parties").with(as(Role.ORGANIZER))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors").isArray());
    }

    @Test
    void pricingIsRequired() throws Exception {
        String withoutPricing = VALID_BODY.replace("\"pricing\":\"PAID\",\"priceMin\":40,\"priceMax\":80,", "");

        mvc.perform(post("/api/v1/parties").with(as(Role.ORGANIZER))
                        .contentType(MediaType.APPLICATION_JSON).content(withoutPricing))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("pricing"));
    }

    @Test
    void organizerCreatesPartyAndTheControllerHandsThePrincipalToTheService() throws Exception {
        UUID id = UUID.randomUUID();
        when(partyService.create(any(), any())).thenReturn(sampleResponse(id));

        mvc.perform(post("/api/v1/parties").with(as(ORGANIZER))
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/v1/parties/" + id))
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.pricing").value("PAID"))
                .andExpect(jsonPath("$.lineup[0]").value("DJ Ana"));

        verify(partyService).create(eq(ORGANIZER), any());
    }

    @Test
    void postponeWorksWithoutBody() throws Exception {
        UUID id = UUID.randomUUID();
        when(partyService.postpone(any(), any(), any())).thenReturn(sampleResponse(id));

        mvc.perform(post("/api/v1/parties/" + id + "/postpone").with(as(ORGANIZER)))
                .andExpect(status().isOk());

        verify(partyService).postpone(ORGANIZER, id, new PostponePartyRequest(null));
    }

    @Test
    void postponeAndClaimRequireAuthentication() throws Exception {
        UUID id = UUID.randomUUID();
        mvc.perform(post("/api/v1/parties/" + id + "/postpone")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/parties/" + id + "/claims").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"sou o produtor deste evento\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void seriesIsPublic() throws Exception {
        UUID id = UUID.randomUUID();
        when(partyService.series(eq(id), any())).thenReturn(List.of());

        mvc.perform(get("/api/v1/parties/" + id + "/series")).andExpect(status().isOk());
    }

    @Test
    void attendeesListRequiresAuthentication() throws Exception {
        mvc.perform(get("/api/v1/parties/" + UUID.randomUUID() + "/attendees"))
                .andExpect(status().isUnauthorized());
    }

    private static PartyResponse sampleResponse(UUID id) {
        Instant start = Instant.parse("2026-12-01T23:00:00Z");
        return new PartyResponse(id, "Rave", null, start, start.plusSeconds(7 * 3600), "America/Sao_Paulo",
                new PartyResponse.Venue(null, "Galpão", null, "São Paulo", -23.55, -46.63),
                PriceType.PAID, new java.math.BigDecimal("40"), new java.math.BigDecimal("80"), "BRL", false,
                AgeRating.DEZOITO, null, List.of(), List.of(), List.of("DJ Ana"), null,
                PartyStatus.PUBLICADA, null, PartyOrigin.MANUAL, null, null, false, null,
                new PartyResponse.Stats(0, 0, 0, null, 0), null, start, start);
    }
}
