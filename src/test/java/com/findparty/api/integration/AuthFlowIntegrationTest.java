package com.findparty.api.integration;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuthFlowIntegrationTest extends AbstractIntegrationTest {

    @Test
    void registerLoginMeRefreshAndReuseDetection() throws Exception {
        register("alice", "Senha@1234");
        Tokens tokens = login("alice@test.dev", "Senha@1234");

        mvc.perform(get(API + "/users/me").header(HttpHeaders.AUTHORIZATION, bearer(tokens)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("alice"))
                .andExpect(jsonPath("$.role").value("USER"));

        String refreshed = mvc.perform(post(API + "/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + tokens.refresh() + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String newRefresh = com.jayway.jsonpath.JsonPath.read(refreshed, "$.refreshToken");

        // reapresentar o token antigo = possível roubo → 401 e a família inteira é revogada
        mvc.perform(post(API + "/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + tokens.refresh() + "\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post(API + "/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + newRefresh + "\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void duplicateUsernameIsConflict() throws Exception {
        register("bob", "Senha@1234");
        mvc.perform(post(API + "/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                        {"name":"Outro","username":"BOB","email":"outro@test.dev","password":"Senha@1234","city":"Rio",
                         "birthDate":"1995-05-20","acceptTerms":true}
                        """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("username-taken"));
    }

    @Test
    void wrongPasswordIsGeneric401() throws Exception {
        register("carol", "Senha@1234");
        mvc.perform(post(API + "/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"login\":\"carol\",\"password\":\"errada123\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("invalid-credentials"));
        mvc.perform(post(API + "/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"login\":\"naoexiste\",\"password\":\"errada123\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("invalid-credentials"));
    }

    @Test
    void deletedAccountCannotLoginAndFreesUsername() throws Exception {
        register("dave", "Senha@1234");
        Tokens tokens = login("dave", "Senha@1234");

        mvc.perform(delete(API + "/users/me").header(HttpHeaders.AUTHORIZATION, bearer(tokens))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"Senha@1234\"}"))
                .andExpect(status().isNoContent());

        mvc.perform(post(API + "/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"login\":\"dave\",\"password\":\"Senha@1234\"}"))
                .andExpect(status().isUnauthorized());
        register("dave", "Senha@1234");
    }
}
