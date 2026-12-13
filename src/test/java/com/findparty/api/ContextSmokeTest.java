package com.findparty.api;

import java.util.List;
import java.util.UUID;

import com.findparty.api.integration.events.EventProvider;
import com.findparty.api.integration.events.ticketmaster.TicketmasterMapper;
import org.junit.jupiter.api.Test;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Sobe o contexto completo SEM Docker: valida injeção de dependências, configuração de segurança,
 * mapeamentos JPA, todas as queries JPQL dos repositories (validadas na inicialização) e a geração do
 * OpenAPI. O banco é um H2 em memória usado só como conexão (dialeto PostgreSQL fixo, sem Flyway); o schema
 * real, o SQL nativo e o PostGIS são cobertos pelos *IntegrationTest com Testcontainers.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:smoke;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.flyway.enabled=false",
        "spring.jpa.database-platform=org.hibernate.dialect.PostgreSQLDialect",
        "spring.jpa.properties.hibernate.boot.allow_jdbc_metadata_access=false"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ContextSmokeTest {

    @Autowired MockMvc mvc;
    @Autowired List<EventProvider> providers;

    @Test
    void openApiDocumentListsTheMainEndpoints() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/parties']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/auth/login']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/auth/forgot-password']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/reports']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/venues']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/notifications']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/users/{username}/block']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/parties/{id}/postpone']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/parties/{id}/claims']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/admin/sync-runs']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/admin/party-claims']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/admin/audit-log']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/users/me/follow-requests']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/users/me/follow-requests/{username}/accept']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/users/me/followers/{username}']").exists());
    }

    @Test
    void paginationHasNoFreeSortParameter() throws Exception {
        // o único "sort" de GET /parties é o do domínio (date, popularity, rating, distance)
        mvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath("$.paths['/api/v1/parties'].get.parameters[?(@.name == 'sort')]").value(
                        org.hamcrest.Matchers.hasSize(1)))
                .andExpect(jsonPath("$.paths['/api/v1/admin/users'].get.parameters[?(@.name == 'sort')]").value(
                        org.hamcrest.Matchers.hasSize(0)));
    }

    @Test
    void protectedEndpointsRequireAuthentication() throws Exception {
        UUID id = UUID.randomUUID();
        mvc.perform(get("/api/v1/feed")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/admin/users")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/admin/audit-log")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/notifications")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/users").param("q", "ana")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/users/me/export")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/parties/" + id + "/attendees")).andExpect(status().isUnauthorized());
        mvc.perform(put("/api/v1/venues/" + id + "/follow")).andExpect(status().isUnauthorized());
        mvc.perform(put("/api/v1/users/alguem/block")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/auth/resend-verification")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/users/me/follow-requests")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/users/me/follow-requests/alguem/accept")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/parties").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void invalidRegistrationIsRejectedBeforeReachingTheDatabase() throws Exception {
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\",\"username\":\"x\",\"email\":\"nope\",\"password\":\"1\",\"city\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation-error"));
    }

    @Test
    void registrationRequiresBirthDateAndAcceptedTerms() throws Exception {
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                        {"name":"Ana","username":"ana.silva","email":"ana@test.dev","password":"Senha@1234",
                         "city":"Recife","acceptTerms":false}
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field == 'birthDate')]").exists())
                .andExpect(jsonPath("$.errors[?(@.field == 'acceptTerms')]").exists());
    }

    @Test
    void accountRecoveryEndpointsArePublicAndValidated() throws Exception {
        // 400 de validação (e não 401) mostra que a rota é pública e que o corpo é validado antes do banco
        mvc.perform(post("/api/v1/auth/forgot-password").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"nao-e-email\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation-error"));
        mvc.perform(post("/api/v1/auth/reset-password").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"abc\",\"newPassword\":\"curta\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/auth/verify-email").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/auth/confirm-email-change").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void ticketmasterProviderIsProxiedByClassSoThatRetryApplies() {
        // com proxy por interface o @Retryable do método da implementação seria ignorado (ver CoreConfig)
        EventProvider ticketmaster = providers.stream()
                .filter(p -> p.id().equals(TicketmasterMapper.PROVIDER))
                .findFirst().orElseThrow();

        assertThat(AopUtils.isCglibProxy(ticketmaster)).isTrue();
    }

    @Test
    void healthEndpointIsPublic() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }
}
