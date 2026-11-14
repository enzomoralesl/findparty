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
        Cors cors,
        @DefaultValue RateLimit rateLimit,
        Storage storage,
        @DefaultValue Attendance attendance,
        @DefaultValue BootstrapAdmin bootstrapAdmin,
        @DefaultValue Sync sync,
        @DefaultValue Reports reports) {

    public record Jwt(String secret,
                      @DefaultValue("findparty-api") String issuer,
                      @DefaultValue("15m") Duration accessTokenTtl,
                      @DefaultValue("30d") Duration refreshTokenTtl) {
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
                          String signingSecret,
                          @DefaultValue("10m") Duration uploadUrlTtl,
                          @DefaultValue S3 s3,
                          @DefaultValue("24h") Duration orphanRetention) {
    }

    /** {@code autoHideThreshold}: denúncias abertas que ocultam automaticamente um comentário ou post. */
    public record Reports(@DefaultValue("5") int autoHideThreshold) {
    }

    public record S3(@Nullable String bucket,
                     @DefaultValue("us-east-1") String region,
                     @Nullable String endpoint,
                     @Nullable String publicBaseUrl,
                     @Nullable String accessKey,
                     @Nullable String secretKey) {
    }

    public record Attendance(@DefaultValue("30d") Duration attendedWindow) {
    }

    public record BootstrapAdmin(@Nullable String email,
                                 @DefaultValue("admin") String username,
                                 @Nullable String password) {
    }

    public record Sync(@DefaultValue("false") boolean enabled,
                       @DefaultValue("5") int pagesPerCity,
                       @DefaultValue("60") int daysAhead,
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
}
