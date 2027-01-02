package com.findparty.api.config;

import java.time.Duration;
import java.time.ZoneId;
import java.util.List;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Todas as propriedades {@code app.*} da aplicação, tipadas. */
@ConfigurationProperties("app")
public record AppProperties(
        @DefaultValue("America/Sao_Paulo") ZoneId defaultTimezone,
        @DefaultValue("http://localhost:8080") String publicBaseUrl,
        Jwt jwt,
        @DefaultValue Signup signup,
        @DefaultValue Auth auth,
        @DefaultValue Mail mail,
        Cors cors,
        @DefaultValue RateLimit rateLimit,
        Storage storage,
        @DefaultValue Attendance attendance,
        @DefaultValue Rating rating,
        @DefaultValue BootstrapAdmin bootstrapAdmin,
        @DefaultValue Sync sync,
        @DefaultValue Reports reports) {

    public record Jwt(String secret,
                      @DefaultValue("findparty-api") String issuer,
                      @DefaultValue("15m") Duration accessTokenTtl,
                      @DefaultValue("30d") Duration refreshTokenTtl) {
    }

    /**
     * Cadastro. {@code minAge}: idade mínima para criar conta. Com o padrão (18) a classificação etária das
     * festas é só informativa e filtro de busca; abaixo de 18, ela também barra o "vou" de quem não tem a
     * idade da festa.
     */
    public record Signup(@DefaultValue("18") int minAge) {
    }

    /**
     * Regras de conta. {@code requireVerifiedEmail}: quando ligado, só contas com e-mail verificado publicam
     * conteúdo (comentários, posts, avaliações, denúncias) e pedem para virar organizador.
     */
    public record Auth(@DefaultValue("2026-11") String termsVersion,
                       @DefaultValue("false") boolean requireVerifiedEmail,
                       @DefaultValue("5") int maxFailedLogins,
                       @DefaultValue("15m") Duration lockDuration,
                       @DefaultValue("30d") Duration usernameChangeInterval,
                       @DefaultValue("48h") Duration emailVerificationTtl,
                       @DefaultValue("1h") Duration passwordResetTtl,
                       @DefaultValue("24h") Duration emailChangeTtl) {
    }

    /**
     * {@code mode}: "log" (escreve o e-mail no log, para dev) ou "smtp" (envia por {@code spring.mail.*}).
     * {@code linkBaseUrl}: app web. {@code appLinkBaseUrl}: base dos links que abrem o app do celular; vazio deixa
     * os e-mails só com o link do app web.
     */
    public record Mail(@DefaultValue("log") String mode,
                       @DefaultValue("no-reply@findparty.local") String from,
                       @DefaultValue("http://localhost:3000") String linkBaseUrl,
                       @DefaultValue("findparty://") String appLinkBaseUrl) {
    }

    public record Cors(@DefaultValue List<String> allowedOrigins) {
    }

    /**
     * {@code store}: "memory" (Bucket4j local, uma instância) ou "postgres" (contadores compartilhados entre
     * instâncias).
     */
    public record RateLimit(@DefaultValue("true") boolean enabled,
                            @DefaultValue("memory") String store) {
    }

    /** {@code orphanRetention}: uploads não referenciados mais velhos que isso são apagados. */
    public record Storage(@DefaultValue("local") String type,
                          @DefaultValue("./uploads") String localDir,
                          @DefaultValue("") String signingSecret,
                          @DefaultValue("10m") Duration uploadUrlTtl,
                          @DefaultValue S3 s3,
                          @DefaultValue("24h") Duration orphanRetention) {
    }

    public record S3(@Nullable String bucket,
                     @DefaultValue("us-east-1") String region,
                     @Nullable String endpoint,
                     @Nullable String publicBaseUrl,
                     @Nullable String accessKey,
                     @Nullable String secretKey) {
    }

    /**
     * {@code minAccountAge}: idade mínima da conta para marcar "fui" sem ter marcado "vou" antes do início
     * (dificulta contas criadas só para avaliar). {@code reminderLead}: antecedência do lembrete.
     */
    public record Attendance(@DefaultValue("30d") Duration attendedWindow,
                             @DefaultValue("3d") Duration minAccountAge,
                             @DefaultValue("24h") Duration reminderLead) {
    }

    /**
     * {@code window}: prazo para avaliar depois do término. {@code priorMean}/{@code priorWeight}: parâmetros da
     * média bayesiana usada na ordenação por nota.
     */
    public record Rating(@DefaultValue("60d") Duration window,
                         @DefaultValue("3.5") double priorMean,
                         @DefaultValue("5") double priorWeight) {
    }

    public record BootstrapAdmin(@Nullable String email,
                                 @DefaultValue("admin") String username,
                                 @Nullable String password) {
    }

    /**
     * {@code staleAfterMissedRuns}: quantas execuções completas seguidas sem o evento até a festa importada ser
     * sinalizada como "não confirmada pelo provedor".
     */
    public record Sync(@DefaultValue("false") boolean enabled,
                       @DefaultValue("0 0 */6 * * *") String cron,
                       @DefaultValue("5") int pagesPerCity,
                       @DefaultValue("60") int daysAhead,
                       @DefaultValue("3") int staleAfterMissedRuns,
                       @DefaultValue List<City> cities,
                       @DefaultValue Ticketmaster ticketmaster) {
    }

    public record City(String name, double latitude, double longitude, @DefaultValue("30") int radiusKm) {
    }

    public record Ticketmaster(@DefaultValue("false") boolean enabled,
                               @DefaultValue("https://app.ticketmaster.com") String baseUrl,
                               @Nullable String apiKey,
                               @DefaultValue("BR") String countryCode,
                               @DefaultValue("4") int requestsPerSecond,
                               @DefaultValue("4000") int dailyBudget) {
    }

    /**
     * {@code autoHideThreshold}: denúncias abertas de contas qualificadas que ocultam automaticamente um
     * comentário ou post. {@code minReporterAccountAge}: idade mínima da conta para a denúncia contar.
     */
    public record Reports(@DefaultValue("5") int autoHideThreshold,
                          @DefaultValue("7d") Duration minReporterAccountAge) {
    }
}
