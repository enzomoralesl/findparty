package com.findparty.api.config;

import java.nio.charset.StandardCharsets;
import java.util.List;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import com.findparty.api.security.JwtAuthConverter;
import com.findparty.api.security.ProblemResponseWriter;
import com.findparty.api.security.ratelimit.RateLimitFilter;
import com.findparty.api.security.ratelimit.RateLimiter;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * API stateless com JWT (HS256) via resource server do próprio Spring Security.
 * Regras de URL aqui. Permissão por dono do recurso, estado da conta, bloqueio e visibilidade ficam nas
 * políticas deste pacote (OrganizerPolicy, AccountStatePolicy, BlockPolicy, ContentVisibilityPolicy,
 * ContentModerationPolicy), consultadas pelos services.
 */
@Configuration(proxyBeanMethods = false)
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    SecurityFilterChain apiSecurity(HttpSecurity http, JwtAuthConverter jwtAuthConverter, AppProperties props,
                                    RateLimiter rateLimiter)
            throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .cors(cors -> cors.configurationSource(corsConfigurationSource(props)))
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .httpBasic(b -> b.disable())
                .formLogin(f -> f.disable())
                .logout(l -> l.disable())
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/info").permitAll()
                        .requestMatchers("/actuator/**").hasRole("ADMIN")
                        .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                        .requestMatchers("/files/**", "/error").permitAll()
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/*/auth/register", "/api/*/auth/login", "/api/*/auth/refresh",
                                "/api/*/auth/verify-email", "/api/*/auth/forgot-password", "/api/*/auth/reset-password",
                                "/api/*/auth/confirm-email-change").permitAll()
                        .requestMatchers("/api/*/admin/**").hasRole("ADMIN")
                        .requestMatchers("/api/*/users/me", "/api/*/users/me/**").authenticated()
                        // a lista de quem vai/foi exige login e respeita a privacidade de cada pessoa
                        .requestMatchers(HttpMethod.GET, "/api/*/parties/*/attendees").authenticated()
                        .requestMatchers(HttpMethod.GET,
                                "/api/*/parties", "/api/*/parties/**",
                                "/api/*/users/*", "/api/*/users/*/followers", "/api/*/users/*/following",
                                "/api/*/users/*/ratings", "/api/*/users/*/posts", "/api/*/users/*/parties",
                                "/api/*/venues", "/api/*/venues/**",
                                "/api/*/posts/**", "/api/*/comments/**", "/api/*/genres").permitAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(rs -> rs
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthConverter))
                        .authenticationEntryPoint((req, res, ex) -> ProblemResponseWriter.write(res,
                                HttpStatus.UNAUTHORIZED, "unauthorized", "Autenticação necessária ou token inválido"))
                        .accessDeniedHandler((req, res, ex) -> ProblemResponseWriter.write(res,
                                HttpStatus.FORBIDDEN, "forbidden", "Você não tem permissão para esta ação")))
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((req, res, ex) -> ProblemResponseWriter.write(res,
                                HttpStatus.UNAUTHORIZED, "unauthorized", "Autenticação necessária"))
                        .accessDeniedHandler((req, res, ex) -> ProblemResponseWriter.write(res,
                                HttpStatus.FORBIDDEN, "forbidden", "Você não tem permissão para esta ação")))
                .addFilterAfter(new RateLimitFilter(rateLimiter, props.rateLimit().enabled()),
                        BearerTokenAuthenticationFilter.class);
        return http.build();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    JwtEncoder jwtEncoder(AppProperties props) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(secretKey(props)));
    }

    @Bean
    JwtDecoder jwtDecoder(AppProperties props) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(secretKey(props))
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                new JwtTimestampValidator(),
                new JwtIssuerValidator(props.jwt().issuer()),
                new JwtClaimValidator<String>("role", role -> role != null && !role.isBlank())));
        return decoder;
    }

    private static SecretKey secretKey(AppProperties props) {
        byte[] bytes = props.jwt().secret().getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            throw new IllegalStateException("app.jwt.secret precisa ter pelo menos 32 bytes (256 bits)");
        }
        return new SecretKeySpec(bytes, "HmacSHA256");
    }

    private static CorsConfigurationSource corsConfigurationSource(AppProperties props) {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(props.cors().allowedOrigins());
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type", "Accept"));
        config.setExposedHeaders(List.of("Location", "Retry-After", "X-RateLimit-Remaining"));
        config.setAllowCredentials(false);
        config.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }
}
