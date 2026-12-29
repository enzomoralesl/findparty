package com.findparty.api.integration;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import com.findparty.api.model.user.Role;
import com.findparty.api.repository.user.UserRepository;
import com.findparty.api.service.party.PartyMaintenanceService;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Um teste por regra das políticas de {@code security/} (decisões registradas no CLAUDE.md, seção 5), com
 * banco real. A matriz completa (estado da conta × papel × bloqueio × conta privada × tipo de conteúdo) roda
 * sem Docker em {@code ContentVisibilityPolicyTest}; aqui cada caso é exercitado de ponta a ponta pela API.
 * Cada teste usa usernames próprios, porque o banco é compartilhado entre os testes.
 */
class PolicyRulesIntegrationTest extends AbstractIntegrationTest {

    static final String PASSWORD = "Senha@1234";

    @Autowired UserRepository users;
    @Autowired TransactionTemplate tx;
    @Autowired PartyMaintenanceService maintenance;

    // ---------------- 1. classificação etária (configuração padrão) ----------------

    @Test
    void withTheDefaultSignupAgeNobodyUnder18GetsAnAccount() throws Exception {
        String birth = java.time.LocalDate.now().minusYears(17).toString();
        mvc.perform(post(API + "/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                        {"name":"Teen","username":"age_teen","email":"age_teen@test.dev","password":"%s",
                         "city":"São Paulo","birthDate":"%s","acceptTerms":true}
                        """.formatted(PASSWORD, birth)))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("under-age"));
    }

    // ---------------- 2. bloqueio entre usuários comuns, com menções ----------------

    @Test
    void blockBetweenRegularUsersHidesProfilesBothWaysAndPreventsMentions() throws Exception {
        Tokens admin = newUser("blk_admin", Role.ADMIN);
        Tokens organizer = newUser("blk_org", Role.ORGANIZER);
        Tokens a = newUser("blk_a", Role.USER);
        Tokens b = newUser("blk_b", Role.USER);
        Tokens c = newUser("blk_c", Role.USER);
        String party = createParty(admin, Instant.now().minus(2, ChronoUnit.DAYS), Duration.ofHours(5));
        markAttended(b, party);
        comment(b, party, "comentário de B").andExpect(status().isCreated());
        String aComment = JsonPath.read(comment(a, party, "comentário de A").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
        String aPost = JsonPath.read(mvc.perform(post(API + "/parties/" + party + "/posts")
                        .header(HttpHeaders.AUTHORIZATION, bearer(a))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"post de A\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");

        // só usuários comuns se bloqueiam: organizador e ADMIN ficam de fora, nos dois sentidos
        block(organizer, "blk_b").andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("block-not-allowed"));
        block(admin, "blk_b").andExpect(status().isForbidden());
        block(b, "blk_org").andExpect(status().isForbidden());
        block(b, "blk_admin").andExpect(status().isForbidden());

        block(a, "blk_b").andExpect(status().isNoContent());

        // os perfis somem um para o outro (404, sem revelar que existem), mas não para os demais
        profile(b, "blk_a").andExpect(status().isNotFound());
        profile(a, "blk_b").andExpect(status().isNotFound());
        profile(c, "blk_a").andExpect(status().isOk());
        profile(c, "blk_b").andExpect(status().isOk());
        mvc.perform(get(API + "/users").param("q", "blk_a").header(HttpHeaders.AUTHORIZATION, bearer(b)))
                .andExpect(jsonPath("$.content[?(@.username == 'blk_a')]", hasSize(0)));
        mvc.perform(get(API + "/users").param("q", "blk_b").header(HttpHeaders.AUTHORIZATION, bearer(a)))
                .andExpect(jsonPath("$.content[?(@.username == 'blk_b')]", hasSize(0)));
        mvc.perform(put(API + "/users/blk_a/follow").header(HttpHeaders.AUTHORIZATION, bearer(b)))
                .andExpect(status().isNotFound());

        // B não responde ao comentário de A (403), e o post de A não existe para ele (404)
        mvc.perform(post(API + "/parties/" + party + "/comments").header(HttpHeaders.AUTHORIZATION, bearer(b))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"resposta\",\"parentId\":\"" + aComment + "\"}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("blocked"));
        mvc.perform(post(API + "/posts/" + aPost + "/comments").header(HttpHeaders.AUTHORIZATION, bearer(b))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"oi\"}"))
                .andExpect(status().isNotFound());

        // o conteúdo de A não aparece para B; o de B aparece recolhido para A
        comments(b, party).andExpect(jsonPath("$.content[?(@.text == 'comentário de A')]", hasSize(0)));
        comments(c, party).andExpect(jsonPath("$.content[?(@.text == 'comentário de A')]", hasSize(1)));
        comments(a, party).andExpect(jsonPath("$.content[?(@.text == 'comentário de B')].hiddenByBlock",
                contains(true)));

        // menções: quem se bloqueou não se menciona (o texto fica, sem link e sem aviso)
        comment(b, party, "@blk_a olha isso").andExpect(status().isCreated())
                .andExpect(jsonPath("$.mentions", hasSize(0)));
        comment(a, party, "@blk_b sumiu").andExpect(status().isCreated())
                .andExpect(jsonPath("$.mentions", hasSize(0)));
        // um terceiro menciona os dois: todos veem a menção, mas o perfil bloqueado não abre
        comment(c, party, "@blk_a e @blk_b bora").andExpect(status().isCreated())
                .andExpect(jsonPath("$.mentions[*].username", contains("blk_a", "blk_b")));
        comments(a, party).andExpect(jsonPath("$.content[?(@.text == '@blk_a e @blk_b bora')].mentions[*].username",
                contains("blk_a", "blk_b")));
        profile(a, "blk_b").andExpect(status().isNotFound());
        eventually(() -> mvc.perform(get(API + "/notifications").header(HttpHeaders.AUTHORIZATION, bearer(b)))
                .andExpect(jsonPath("$.content[?(@.type == 'COMMENT_MENTION')]", hasSize(1))));
        mvc.perform(get(API + "/notifications").header(HttpHeaders.AUTHORIZATION, bearer(a)))
                .andExpect(jsonPath("$.content[?(@.type == 'COMMENT_MENTION')]", hasSize(1)))
                .andExpect(jsonPath("$.content[?(@.actor.username == 'blk_b')]", hasSize(0)));

        // B continua avaliando a festa, e para A a avaliação vem recolhida
        rate(b, party, 2, "fraca").andExpect(status().isCreated());
        mvc.perform(get(API + "/parties/" + party + "/ratings").header(HttpHeaders.AUTHORIZATION, bearer(a)))
                .andExpect(jsonPath("$.content[0].hiddenByBlock").value(true));
        mvc.perform(get(API + "/parties/" + party + "/ratings").header(HttpHeaders.AUTHORIZATION, bearer(c)))
                .andExpect(jsonPath("$.content[0].hiddenByBlock").value(false));
    }

    @Test
    void becomingOrganizerUndoesTheBlocks() throws Exception {
        Tokens admin = newUser("blkp_admin", Role.ADMIN);
        Tokens d = newUser("blkp_d", Role.USER);
        Tokens e = newUser("blkp_e", Role.USER);
        block(d, "blkp_e").andExpect(status().isNoContent());
        profile(e, "blkp_d").andExpect(status().isNotFound());

        changeRole(admin, userId(admin, "blkp_d"), "ORGANIZER");

        profile(e, "blkp_d").andExpect(status().isOk());
        mvc.perform(get(API + "/users/me/blocks").header(HttpHeaders.AUTHORIZATION, bearer(login("blkp_d", PASSWORD))))
                .andExpect(jsonPath("$.content", hasSize(0)));
    }

    // ---------------- 3. organizador rebaixado ----------------

    @Test
    void demotedOrganizerLosesEveryPowerAndRegainsThemWhenPromotedAgain() throws Exception {
        Tokens admin = newUser("dem_admin", Role.ADMIN);
        Tokens org = newUser("dem_org", Role.ORGANIZER);
        String party = createParty(org, Instant.now().plus(5, ChronoUnit.DAYS), Duration.ofHours(6));
        String venue = JsonPath.read(mvc.perform(post(API + "/venues").header(HttpHeaders.AUTHORIZATION, bearer(org))
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"name":"Clube Dem","city":"São Paulo","latitude":-23.55,"longitude":-46.63}
                                """))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        long orgId = userId(admin, "dem_org");

        changeRole(admin, orgId, "USER");
        Tokens demoted = login("dem_org", PASSWORD);

        patchTitle(demoted, party, "x").andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("organizer-role-required"));
        mvc.perform(patch(API + "/venues/" + venue).header(HttpHeaders.AUTHORIZATION, bearer(demoted))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"description\":\"x\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post(API + "/parties/" + party + "/cancel").header(HttpHeaders.AUTHORIZATION, bearer(demoted)))
                .andExpect(status().isForbidden());

        // a festa continua publicada e passa a ser gerida pelo ADMIN
        mvc.perform(get(API + "/parties/" + party)).andExpect(jsonPath("$.status").value("PUBLICADA"));
        patchTitle(admin, party, "Gerida pela administração").andExpect(status().isOk());

        changeRole(admin, orgId, "ORGANIZER");
        Tokens promoted = login("dem_org", PASSWORD);
        patchTitle(promoted, party, "De volta").andExpect(status().isOk());
    }

    // ---------------- 4. usuário banido ----------------

    @Test
    void banHidesEverythingSuspendsPartiesAndIsReversible() throws Exception {
        Tokens admin = newUser("ban_admin", Role.ADMIN);
        Tokens bad = newUser("ban_bad", Role.ORGANIZER);
        Tokens fan = newUser("ban_fan", Role.USER);
        String past = createParty(admin, Instant.now().minus(2, ChronoUnit.DAYS), Duration.ofHours(5));
        markAttended(bad, past);
        rate(bad, past, 1, "spam").andExpect(status().isCreated());
        comment(bad, past, "comentário do banido").andExpect(status().isCreated());
        String future = createParty(bad, Instant.now().plus(5, ChronoUnit.DAYS), Duration.ofHours(6));
        markGoing(fan, future);
        long badId = userId(admin, "ban_bad");

        setEnabled(admin, badId, false);

        mvc.perform(get(API + "/users/ban_bad")).andExpect(status().isNotFound());
        mvc.perform(get(API + "/users/ban_bad").header(HttpHeaders.AUTHORIZATION, bearer(fan)))
                .andExpect(status().isNotFound());
        mvc.perform(get(API + "/users/ban_bad").header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isOk());
        mvc.perform(get(API + "/parties/" + past + "/ratings")).andExpect(jsonPath("$.content", hasSize(0)));
        mvc.perform(get(API + "/parties/" + past)).andExpect(jsonPath("$.stats.ratingCount").value(0));
        mvc.perform(get(API + "/parties/" + past + "/comments")).andExpect(jsonPath("$.content", hasSize(0)));
        mvc.perform(get(API + "/parties/" + future)).andExpect(jsonPath("$.status").value("SUSPENSA"));
        mvc.perform(post(API + "/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"login\":\"ban_bad\",\"password\":\"%s\"}".formatted(PASSWORD)))
                .andExpect(status().isUnauthorized());
        eventually(() -> mvc.perform(get(API + "/notifications").header(HttpHeaders.AUTHORIZATION, bearer(fan)))
                .andExpect(jsonPath("$.content[?(@.type == 'PARTY_SUSPENDED')]", hasSize(1))));

        setEnabled(admin, badId, true);

        mvc.perform(get(API + "/users/ban_bad")).andExpect(status().isOk());
        mvc.perform(get(API + "/parties/" + past)).andExpect(jsonPath("$.stats.ratingCount").value(1));
        mvc.perform(get(API + "/parties/" + past + "/comments")).andExpect(jsonPath("$.content", hasSize(1)));
        mvc.perform(get(API + "/parties/" + future)).andExpect(jsonPath("$.status").value("PUBLICADA"));
    }

    // ---------------- 5. conta excluída ----------------

    @Test
    void deletingTheAccountCancelsPendingRequestsCleansUpAndKeepsConversationsAnonymized() throws Exception {
        Tokens admin = newUser("del_admin", Role.ADMIN);
        Tokens org = newUser("del_org", Role.ORGANIZER);
        Tokens leaving = newUser("del_leaving", Role.USER);
        String party = createParty(org, Instant.now().plus(5, ChronoUnit.DAYS), Duration.ofHours(6));
        mvc.perform(post(API + "/organizer-requests").header(HttpHeaders.AUTHORIZATION, bearer(leaving))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"del_leaving quer organizar festas no centro\"}"))
                .andExpect(status().isCreated());
        mvc.perform(put(API + "/parties/" + party + "/like").header(HttpHeaders.AUTHORIZATION, bearer(leaving)))
                .andExpect(jsonPath("$.likeCount").value(1));
        mvc.perform(put(API + "/users/del_org/follow").header(HttpHeaders.AUTHORIZATION, bearer(leaving)))
                .andExpect(status().isOk());
        comment(leaving, party, "comentário que deve ficar").andExpect(status().isCreated());

        mvc.perform(delete(API + "/users/me").header(HttpHeaders.AUTHORIZATION, bearer(leaving))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"%s\"}".formatted(PASSWORD)))
                .andExpect(status().isNoContent());

        mvc.perform(get(API + "/admin/organizer-requests").param("status", "CANCELLED")
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(jsonPath("$.content[?(@.message == 'del_leaving quer organizar festas no centro')]",
                        hasSize(1)));
        mvc.perform(get(API + "/parties/" + party)).andExpect(jsonPath("$.stats.likeCount").value(0));
        mvc.perform(get(API + "/users/del_org")).andExpect(jsonPath("$.counters.followers").value(0));
        mvc.perform(get(API + "/parties/" + party + "/comments"))
                .andExpect(jsonPath("$.content[0].text").value("comentário que deve ficar"))
                .andExpect(jsonPath("$.content[0].author.name").value("Conta excluída"));
    }

    @Test
    void approvalIsRefusedWhenTheRequesterIsNoLongerActive() throws Exception {
        Tokens admin = newUser("apr_admin", Role.ADMIN);
        Tokens requester = newUser("apr_user", Role.USER);
        String request = mvc.perform(post(API + "/organizer-requests").header(HttpHeaders.AUTHORIZATION, bearer(requester))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"apr_user quer organizar festas no centro\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        Integer requestId = JsonPath.read(request, "$.id");
        setEnabled(admin, userId(admin, "apr_user"), false);

        mvc.perform(post(API + "/admin/organizer-requests/" + requestId + "/approve")
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("account-not-active"));
    }

    // ---------------- 6. festa removida pela moderação ----------------

    @Test
    void audienceOfARemovedPartyGetsANotificationWithoutALink() throws Exception {
        Tokens admin = newUser("rem_admin", Role.ADMIN);
        Tokens org = newUser("rem_org", Role.ORGANIZER);
        Tokens fan = newUser("rem_fan", Role.USER);
        String party = createParty(org, Instant.now().plus(3, ChronoUnit.DAYS), Duration.ofHours(6));
        markGoing(fan, party);
        String report = mvc.perform(post(API + "/reports").header(HttpHeaders.AUTHORIZATION, bearer(fan))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetType\":\"PARTY\",\"targetId\":\"%s\",\"reason\":\"SCAM\"}".formatted(party)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        Integer reportId = JsonPath.read(report, "$.id");

        mvc.perform(patch(API + "/admin/reports/" + reportId).header(HttpHeaders.AUTHORIZATION, bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"action\":\"REMOVE_CONTENT\",\"note\":\"golpe\"}"))
                .andExpect(status().isOk());

        mvc.perform(get(API + "/parties/" + party)).andExpect(status().isGone());
        eventually(() -> mvc.perform(get(API + "/notifications").header(HttpHeaders.AUTHORIZATION, bearer(fan)))
                .andExpect(jsonPath("$.content[?(@.type == 'PARTY_REMOVED')]", hasSize(1)))
                .andExpect(jsonPath("$.content[?(@.type == 'PARTY_REMOVED')].partyTitle").value("Rave rem_org"))
                .andExpect(jsonPath("$.content[?(@.type == 'PARTY_REMOVED' && @.partyId == null)]", hasSize(1))));
    }

    // ---------------- 7. resposta do organizador depois da edição ----------------

    @Test
    void replyBecomesOutdatedWhenTheRatingIsEditedAndEditingTheReplyClearsIt() throws Exception {
        Tokens owner = newUser("out_owner", Role.ADMIN);
        Tokens fan = newUser("out_fan", Role.USER);
        String party = createParty(owner, Instant.now().minus(2, ChronoUnit.DAYS), Duration.ofHours(5));
        markAttended(fan, party);
        String ratingId = JsonPath.read(rate(fan, party, 3, "ok").andReturn().getResponse().getContentAsString(), "$.id");
        reply(owner, party, ratingId, "Obrigado!").andExpect(jsonPath("$.organizerReply.outdated").value(false));

        rate(fan, party, 4, "melhor do que pensei")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.organizerReply.text").value("Obrigado!"))
                .andExpect(jsonPath("$.organizerReply.outdated").value(true));
        eventually(() -> mvc.perform(get(API + "/notifications").header(HttpHeaders.AUTHORIZATION, bearer(owner)))
                .andExpect(jsonPath("$.content[?(@.type == 'RATING_EDITED')]", hasSize(1))));

        reply(owner, party, ratingId, "Obrigado de novo!").andExpect(jsonPath("$.organizerReply.outdated").value(false));
    }

    // ---------------- 8. lembrete de festa remarcada ----------------

    @Test
    void rescheduledPartyWarnsTheAudienceAndGetsANewReminder() throws Exception {
        Tokens org = newUser("rmd_org", Role.ORGANIZER);
        Tokens fan = newUser("rmd_fan", Role.USER);
        Instant start = Instant.now().plus(12, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS);
        String party = createParty(org, start, Duration.ofHours(6));
        markGoing(fan, party);

        maintenance.sendReminders();
        maintenance.sendReminders(); // idempotente para a mesma data
        assertReminders(fan, 1);

        Instant newStart = start.plus(8, ChronoUnit.HOURS);
        patchDates(org, party, newStart).andExpect(status().isOk());
        eventually(() -> mvc.perform(get(API + "/notifications").header(HttpHeaders.AUTHORIZATION, bearer(fan)))
                .andExpect(jsonPath("$.content[?(@.type == 'PARTY_RESCHEDULED')]", hasSize(1))));
        maintenance.sendReminders();
        assertReminders(fan, 2);

        // nova data e cancelamento antes do job: o lembrete pendente é descartado
        patchDates(org, party, newStart.plus(2, ChronoUnit.HOURS)).andExpect(status().isOk());
        mvc.perform(post(API + "/parties/" + party + "/cancel").header(HttpHeaders.AUTHORIZATION, bearer(org)))
                .andExpect(status().isOk());
        maintenance.sendReminders();
        assertReminders(fan, 2);
    }

    // ---------------- conta privada ----------------

    @Test
    void privateAccountTurnsFollowIntoARequestAndClosesItsContent() throws Exception {
        Tokens org = newUser("prv_org", Role.ORGANIZER);
        Tokens owner = newUser("prv_owner", Role.USER);
        Tokens stranger = newUser("prv_stranger", Role.USER);
        String party = createParty(org, Instant.now().plus(5, ChronoUnit.DAYS), Duration.ofHours(6));
        mvc.perform(patch(API + "/users/me").header(HttpHeaders.AUTHORIZATION, bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"privateAccount\":true}"))
                .andExpect(jsonPath("$.privateAccount").value(true));
        mvc.perform(post(API + "/parties/" + party + "/posts").header(HttpHeaders.AUTHORIZATION, bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"post fechado\"}"))
                .andExpect(status().isCreated());

        mvc.perform(get(API + "/users/prv_owner")).andExpect(jsonPath("$.privateAccount").value(true));
        mvc.perform(get(API + "/users/prv_owner/posts").header(HttpHeaders.AUTHORIZATION, bearer(stranger)))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("private-account"));
        mvc.perform(get(API + "/parties/" + party + "/posts").header(HttpHeaders.AUTHORIZATION, bearer(stranger)))
                .andExpect(jsonPath("$.content", hasSize(0)));
        mvc.perform(get(API + "/parties/" + party + "/posts").header(HttpHeaders.AUTHORIZATION, bearer(org)))
                .andExpect(jsonPath("$.content", hasSize(1))); // quem modera a festa vê

        mvc.perform(put(API + "/users/prv_owner/follow").header(HttpHeaders.AUTHORIZATION, bearer(stranger)))
                .andExpect(jsonPath("$.status").value("REQUESTED"));
        mvc.perform(get(API + "/users/prv_owner").header(HttpHeaders.AUTHORIZATION, bearer(stranger)))
                .andExpect(jsonPath("$.followStatus").value("REQUESTED"));
        mvc.perform(get(API + "/users/me/follow-requests").header(HttpHeaders.AUTHORIZATION, bearer(owner)))
                .andExpect(jsonPath("$.content[0].username").value("prv_stranger"));

        mvc.perform(post(API + "/users/me/follow-requests/prv_stranger/accept")
                        .header(HttpHeaders.AUTHORIZATION, bearer(owner)))
                .andExpect(status().isNoContent());
        mvc.perform(get(API + "/users/prv_owner/posts").header(HttpHeaders.AUTHORIZATION, bearer(stranger)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content", hasSize(1)));
        eventually(() -> mvc.perform(get(API + "/notifications").header(HttpHeaders.AUTHORIZATION, bearer(stranger)))
                .andExpect(jsonPath("$.content[?(@.type == 'FOLLOW_ACCEPTED')]", hasSize(1))));

        mvc.perform(delete(API + "/users/me/followers/prv_stranger").header(HttpHeaders.AUTHORIZATION, bearer(owner)))
                .andExpect(status().isNoContent());
        mvc.perform(get(API + "/users/prv_owner/posts").header(HttpHeaders.AUTHORIZATION, bearer(stranger)))
                .andExpect(status().isForbidden());
    }

    // ---------------- apoio ----------------

    private Tokens newUser(String username, Role role) throws Exception {
        register(username, PASSWORD);
        if (role != Role.USER) {
            tx.executeWithoutResult(s -> users.findActiveByUsername(username).orElseThrow().setRole(role));
        }
        return login(username, PASSWORD);
    }

    private String createParty(Tokens t, Instant start, Duration duration) throws Exception {
        Instant startsAt = start.truncatedTo(ChronoUnit.SECONDS);
        String username = JsonPath.read(mvc.perform(get(API + "/users/me").header(HttpHeaders.AUTHORIZATION, bearer(t)))
                .andReturn().getResponse().getContentAsString(), "$.username");
        String body = mvc.perform(post(API + "/parties").header(HttpHeaders.AUTHORIZATION, bearer(t))
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"title":"Rave %s","startsAt":"%s","endsAt":"%s","venueName":"Galpão",
                                 "city":"São Paulo","latitude":-23.55,"longitude":-46.63,"pricing":"FREE",
                                 "ageRating":"DEZOITO","genres":["techno"],"publish":true}
                                """.formatted(username, startsAt, startsAt.plus(duration))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private long userId(Tokens admin, String username) throws Exception {
        String body = mvc.perform(get(API + "/admin/users").param("q", username)
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<Number> ids = JsonPath.read(body, "$.content[?(@.username == '" + username + "')].internalId");
        return ids.getFirst().longValue();
    }

    private void changeRole(Tokens admin, long userId, String role) throws Exception {
        mvc.perform(patch(API + "/admin/users/" + userId + "/role").header(HttpHeaders.AUTHORIZATION, bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"" + role + "\"}"))
                .andExpect(status().isOk());
    }

    private void setEnabled(Tokens admin, long userId, boolean enabled) throws Exception {
        mvc.perform(patch(API + "/admin/users/" + userId + "/status").header(HttpHeaders.AUTHORIZATION, bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":" + enabled + "}"))
                .andExpect(status().isOk());
    }

    private void markAttended(Tokens t, String party) throws Exception {
        mvc.perform(put(API + "/parties/" + party + "/attendance").header(HttpHeaders.AUTHORIZATION, bearer(t))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"ATTENDED\"}"))
                .andExpect(status().isOk());
    }

    private void markGoing(Tokens t, String party) throws Exception {
        mvc.perform(put(API + "/parties/" + party + "/attendance").header(HttpHeaders.AUTHORIZATION, bearer(t))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"GOING\"}"))
                .andExpect(status().isOk());
    }

    private ResultActions block(Tokens t, String username) throws Exception {
        return mvc.perform(put(API + "/users/" + username + "/block").header(HttpHeaders.AUTHORIZATION, bearer(t)));
    }

    private ResultActions profile(Tokens t, String username) throws Exception {
        return mvc.perform(get(API + "/users/" + username).header(HttpHeaders.AUTHORIZATION, bearer(t)));
    }

    private ResultActions comments(Tokens t, String party) throws Exception {
        return mvc.perform(get(API + "/parties/" + party + "/comments").param("size", "50")
                .header(HttpHeaders.AUTHORIZATION, bearer(t)));
    }

    private ResultActions comment(Tokens t, String party, String text) throws Exception {
        return mvc.perform(post(API + "/parties/" + party + "/comments").header(HttpHeaders.AUTHORIZATION, bearer(t))
                .contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"" + text + "\"}"));
    }

    private ResultActions rate(Tokens t, String party, int score, String text) throws Exception {
        return mvc.perform(put(API + "/parties/" + party + "/ratings/me").header(HttpHeaders.AUTHORIZATION, bearer(t))
                .contentType(MediaType.APPLICATION_JSON).content("{\"score\":%d,\"text\":\"%s\"}".formatted(score, text)));
    }

    private ResultActions reply(Tokens t, String party, String ratingId, String text) throws Exception {
        return mvc.perform(put(API + "/parties/" + party + "/ratings/" + ratingId + "/reply")
                .header(HttpHeaders.AUTHORIZATION, bearer(t))
                .contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"" + text + "\"}"));
    }

    private ResultActions patchTitle(Tokens t, String party, String title) throws Exception {
        return mvc.perform(patch(API + "/parties/" + party).header(HttpHeaders.AUTHORIZATION, bearer(t))
                .contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"" + title + "\"}"));
    }

    private ResultActions patchDates(Tokens t, String party, Instant start) throws Exception {
        return mvc.perform(patch(API + "/parties/" + party).header(HttpHeaders.AUTHORIZATION, bearer(t))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"startsAt\":\"%s\",\"endsAt\":\"%s\"}".formatted(start, start.plus(6, ChronoUnit.HOURS))));
    }

    private void assertReminders(Tokens t, int expected) throws Exception {
        mvc.perform(get(API + "/notifications").param("size", "100").header(HttpHeaders.AUTHORIZATION, bearer(t)))
                .andExpect(jsonPath("$.content[?(@.type == 'PARTY_REMINDER')]", hasSize(expected)));
    }

    /** Notificações são gravadas depois do commit, de forma assíncrona: espera até 5s pela condição. */
    private static void eventually(CheckedRunnable check) throws Exception {
        AssertionError last = null;
        for (int attempt = 0; attempt < 50; attempt++) {
            try {
                check.run();
                return;
            } catch (AssertionError e) {
                last = e;
                Thread.sleep(100);
            }
        }
        throw last;
    }

    @FunctionalInterface
    interface CheckedRunnable {
        void run() throws Exception;
    }
}
