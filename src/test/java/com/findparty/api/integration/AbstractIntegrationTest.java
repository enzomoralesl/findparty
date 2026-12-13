package com.findparty.api.integration;

import com.jayway.jsonpath.JsonPath;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Base dos testes de integração: PostGIS real via Testcontainers (um container para toda a suíte),
 * migrations do Flyway aplicadas e MockMvc com a cadeia de segurança completa.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class AbstractIntegrationTest {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(
            DockerImageName.parse("postgis/postgis:17-3.5").asCompatibleSubstituteFor("postgres"));

    static {
        POSTGRES.start();
    }

    @Autowired
    protected MockMvc mvc;

    protected static final String API = "/api/v1";

    protected void register(String username, String password) throws Exception {
        mvc.perform(post(API + "/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                        {"name":"%s","username":"%s","email":"%s@test.dev","password":"%s","city":"São Paulo",
                         "birthDate":"1995-05-20","acceptTerms":true}
                        """.formatted(username, username, username, password)))
                .andExpect(status().isCreated());
    }

    protected Tokens login(String login, String password) throws Exception {
        String body = mvc.perform(post(API + "/auth/login").contentType(MediaType.APPLICATION_JSON).content("""
                        {"login":"%s","password":"%s"}
                        """.formatted(login, password)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return new Tokens(JsonPath.read(body, "$.accessToken"), JsonPath.read(body, "$.refreshToken"));
    }

    protected static String bearer(Tokens t) {
        return "Bearer " + t.access();
    }

    protected record Tokens(String access, String refresh) {
    }
}
