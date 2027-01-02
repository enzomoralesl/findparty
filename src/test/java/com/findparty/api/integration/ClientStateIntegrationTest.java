package com.findparty.api.integration;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import com.findparty.api.model.user.Role;
import com.findparty.api.repository.party.PartyRepository;
import com.findparty.api.repository.user.UserRepository;
import com.findparty.api.service.post.PostService;
import com.jayway.jsonpath.JsonPath;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** O que a API conta ao cliente para ele mostrar o botão certo, sem repetir as regras de negócio. */
class ClientStateIntegrationTest extends AbstractIntegrationTest {

    static final String PASSWORD = "Senha@1234";

    @Autowired UserRepository users;
    @Autowired PartyRepository parties;
    @Autowired PostService postService;
    @Autowired TransactionTemplate tx;

    @Test
    void partyTellsWhatTheViewerCanDoAndTheirWholeRating() throws Exception {
        Tokens org = newUser("cs_org", Role.ORGANIZER);
        Tokens fan = newUser("cs_fan", Role.USER);
        String party = createParty(org, Duration.ofDays(5));

        call(fan, get(API + "/parties/" + party), null)
                .andExpect(jsonPath("$.viewer.canMarkGoing").value(true))
                .andExpect(jsonPath("$.viewer.canMarkAttended").value(false))
                .andExpect(jsonPath("$.viewer.canRate").value(false));
        attend(fan, party, "GOING");
        moveTo(party, Duration.ofDays(-2));
        call(fan, get(API + "/parties/" + party), null)
                .andExpect(jsonPath("$.viewer.canMarkGoing").value(false))
                .andExpect(jsonPath("$.viewer.canMarkAttended").value(true));
        attend(fan, party, "ATTENDED");
        call(fan, put(API + "/parties/" + party + "/ratings/me"), "{\"score\":4,\"text\":\"Som ótimo\"}")
                .andExpect(status().isCreated());
        call(fan, get(API + "/parties/" + party), null)
                .andExpect(jsonPath("$.viewer.canRate").value(true))
                .andExpect(jsonPath("$.viewer.myRating").value(4))
                .andExpect(jsonPath("$.viewer.myRatingText").value("Som ótimo"));

        moveTo(party, Duration.ofDays(-90));
        call(fan, get(API + "/parties/" + party), null)
                .andExpect(jsonPath("$.viewer.canMarkAttended").value(false))
                .andExpect(jsonPath("$.viewer.canRate").value(false));
    }

    @Test
    void patchClearsTheTicketLinkAndOneOfThePrices() throws Exception {
        Tokens org = newUser("cs_price", Role.ORGANIZER);
        String party = createParty(org, Duration.ofDays(5));
        call(org, patch(API + "/parties/" + party),
                "{\"pricing\":\"PAID\",\"priceMin\":40,\"priceMax\":90,\"ticketUrl\":\"https://ingressos.dev/1\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.priceMax").value(90));

        call(org, patch(API + "/parties/" + party), "{\"pricing\":\"PAID\",\"priceMin\":40,\"ticketUrl\":\"\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.priceMin").value(40))
                .andExpect(jsonPath("$.priceMax").value(nullValue()))
                .andExpect(jsonPath("$.ticketUrl").value(nullValue()));
        call(org, patch(API + "/parties/" + party), "{\"ticketUrl\":\"http://inseguro.dev\"}")
                .andExpect(status().isBadRequest());
    }

    @Test
    void agendaSeparatesWhatIsComingFromWhatIsOver() throws Exception {
        Tokens org = newUser("cs_agenda_org", Role.ORGANIZER);
        Tokens fan = newUser("cs_agenda", Role.USER);
        String far = createParty(org, Duration.ofDays(9));
        String near = createParty(org, Duration.ofDays(3));
        String postponed = createParty(org, Duration.ofDays(4));
        String over = createParty(org, Duration.ofDays(5));
        for (String party : new String[] {near, far, postponed, over}) {
            attend(fan, party, "GOING");
        }
        call(org, post(API + "/parties/" + postponed + "/postpone"), "{}").andExpect(status().isOk());
        moveTo(postponed, Duration.ofDays(-1));
        moveTo(over, Duration.ofDays(-2));

        call(fan, get(API + "/users/me/attendances?status=GOING&when=upcoming"), null)
                .andExpect(jsonPath("$.content[*].party.id", contains(postponed, near, far)))
                .andExpect(jsonPath("$.content[0].party.timezone").value("America/Sao_Paulo"));
        call(fan, get(API + "/users/me/attendances?status=GOING&when=past"), null)
                .andExpect(jsonPath("$.content[*].party.id", contains(over)));
        call(fan, get(API + "/users/me/attendances"), null).andExpect(jsonPath("$.totalElements").value(4));
        call(fan, get(API + "/users/me/attendances?when=ontem"), null).andExpect(status().isBadRequest());
    }

    @Test
    void peopleListsAndProfileTellTheRelationship() throws Exception {
        Tokens fan = newUser("cs_rel_fan", Role.USER);
        Tokens closed = newUser("cs_rel_closed", Role.USER);
        call(closed, patch(API + "/users/me"), "{\"privateAccount\":true}").andExpect(status().isOk());
        call(fan, put(API + "/users/cs_rel_closed/follow"), null).andExpect(status().isOk());
        call(closed, put(API + "/users/cs_rel_fan/follow"), null).andExpect(status().isOk());

        call(fan, get(API + "/users?q=cs_rel_closed"), null)
                .andExpect(jsonPath("$.content[0].followStatus").value("REQUESTED"))
                .andExpect(jsonPath("$.content[0].followedByMe").value(false));
        call(fan, get(API + "/users/cs_rel_closed"), null).andExpect(jsonPath("$.followsMe").value(true));
        call(closed, get(API + "/users/cs_rel_fan"), null).andExpect(jsonPath("$.followsMe").value(false));
    }

    @Test
    void venueTellsWhoCanEditIt() throws Exception {
        Tokens owner = newUser("cs_venue", Role.ORGANIZER);
        Tokens other = newUser("cs_venue_other", Role.ORGANIZER);
        String venue = id(call(owner, post(API + "/venues"),
                "{\"name\":\"Clube\",\"city\":\"São Paulo\",\"latitude\":-23.5,\"longitude\":-46.6}")
                .andExpect(status().isCreated()));

        call(owner, get(API + "/venues/" + venue), null).andExpect(jsonPath("$.canEdit").value(true));
        call(other, get(API + "/venues/" + venue), null).andExpect(jsonPath("$.canEdit").value(false));
    }

    @Test
    void aCommentOpensByIdAndKnowsItsPost() throws Exception {
        Tokens org = newUser("cs_talk", Role.ORGANIZER);
        String party = createParty(org, Duration.ofDays(5));
        String post = id(call(org, post(API + "/parties/" + party + "/posts"), "{\"text\":\"Line-up no ar\"}"));
        String root = id(call(org, post(API + "/posts/" + post + "/comments"), "{\"text\":\"Quem vai?\"}"));
        call(org, post(API + "/posts/" + post + "/comments"), "{\"text\":\"Eu\",\"parentId\":\"" + root + "\"}")
                .andExpect(status().isCreated());

        mvc.perform(get(API + "/comments/" + root))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.text").value("Quem vai?"))
                .andExpect(jsonPath("$.postId").value(post))
                .andExpect(jsonPath("$.partyId").value(party))
                .andExpect(jsonPath("$.replies[0].text").value("Eu"));
        call(org, delete(API + "/posts/" + post), null).andExpect(status().isNoContent());
        mvc.perform(get(API + "/comments/" + root)).andExpect(status().isNotFound());
    }

    @Test
    void moderatorReadsTheReportedContentEvenWhenHidden() throws Exception {
        Tokens org = newUser("cs_rep_org", Role.ORGANIZER);
        Tokens fan = newUser("cs_rep_fan", Role.USER);
        Tokens admin = newUser("cs_rep_admin", Role.ADMIN);
        String party = createParty(org, Duration.ofDays(5));
        String post = id(call(org, post(API + "/parties/" + party + "/posts"), "{\"text\":\"Post denunciado\"}"));
        String comment = id(call(org, post(API + "/posts/" + post + "/comments"), "{\"text\":\"Comentário denunciado\"}"));
        report(fan, "COMMENT", comment);
        report(fan, "POST", post);
        report(fan, "PARTY", party);
        tx.executeWithoutResult(s -> postService.hideByReports(UUID.fromString(post)));

        String byId = "$.content[?(@.targetId == '%s')].content";
        call(admin, get(API + "/admin/reports?size=100"), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath(byId.formatted(post) + ".text", hasItem("Post denunciado")))
                .andExpect(jsonPath(byId.formatted(post) + ".visible", hasItem(false)))
                .andExpect(jsonPath(byId.formatted(comment) + ".text", hasItem("Comentário denunciado")))
                .andExpect(jsonPath(byId.formatted(comment) + ".postId", hasItem(post)))
                .andExpect(jsonPath(byId.formatted(party) + ".author.username", hasItem("cs_rep_org")));
    }

    // ---------------- apoio ----------------

    private Tokens newUser(String username, Role role) throws Exception {
        register(username, PASSWORD);
        tx.executeWithoutResult(s -> users.findActiveByUsername(username).orElseThrow().setRole(role));
        return login(username, PASSWORD);
    }

    private ResultActions call(Tokens t, MockHttpServletRequestBuilder request, @Nullable String json) throws Exception {
        request.header(HttpHeaders.AUTHORIZATION, bearer(t));
        return mvc.perform(json == null ? request : request.contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static String id(ResultActions result) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id");
    }

    private String createParty(Tokens t, Duration fromNow) throws Exception {
        Instant start = Instant.now().plus(fromNow).truncatedTo(ChronoUnit.SECONDS);
        return id(call(t, post(API + "/parties"), """
                {"title":"Festa","startsAt":"%s","endsAt":"%s","venueName":"Galpão","city":"São Paulo",
                 "latitude":-23.55,"longitude":-46.63,"pricing":"FREE","ageRating":"DEZOITO","genres":["techno"],
                 "publish":true}
                """.formatted(start, start.plus(5, ChronoUnit.HOURS))).andExpect(status().isCreated()));
    }

    /** Desloca a festa no tempo direto no banco: a API não deixa marcar "vou" numa festa que já passou. */
    private void moveTo(String partyId, Duration fromNow) {
        tx.executeWithoutResult(s -> {
            var party = parties.findByPublicId(UUID.fromString(partyId)).orElseThrow();
            party.setStartsAt(Instant.now().plus(fromNow));
            party.setEndsAt(Instant.now().plus(fromNow).plus(5, ChronoUnit.HOURS));
        });
    }

    private void attend(Tokens t, String party, String status) throws Exception {
        call(t, put(API + "/parties/" + party + "/attendance"), "{\"status\":\"" + status + "\"}")
                .andExpect(status().isOk());
    }

    private void report(Tokens t, String type, String target) throws Exception {
        call(t, post(API + "/reports"),
                "{\"targetType\":\"%s\",\"targetId\":\"%s\",\"reason\":\"SPAM\"}".formatted(type, target))
                .andExpect(status().isCreated());
    }
}
