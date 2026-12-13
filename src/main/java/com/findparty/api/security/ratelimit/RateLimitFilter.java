package com.findparty.api.security.ratelimit;

import java.io.IOException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.security.ProblemResponseWriter;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Aplica as {@link RateLimitPolicy} às requisições de escrita e de autenticação. Roda depois da autenticação
 * JWT para poder limitar escritas por usuário. O armazenamento dos contadores é do {@link RateLimiter}
 * (memória ou Postgres).
 */
public class RateLimitFilter extends OncePerRequestFilter {

    private final RateLimiter rateLimiter;
    private final boolean enabled;

    public RateLimitFilter(RateLimiter rateLimiter, boolean enabled) {
        this.rateLimiter = rateLimiter;
        this.enabled = enabled;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        RateLimitPolicy policy = enabled ? policyFor(request) : null;
        if (policy == null) {
            chain.doFilter(request, response);
            return;
        }
        RateLimiter.Decision decision = rateLimiter.tryAcquire(policy, identity(request, policy));
        if (decision.allowed()) {
            response.setHeader("X-RateLimit-Remaining", String.valueOf(decision.remaining()));
            chain.doFilter(request, response);
            return;
        }
        response.setHeader("Retry-After", String.valueOf(decision.retryAfterSeconds()));
        ProblemResponseWriter.write(response, HttpStatus.TOO_MANY_REQUESTS, "rate-limited",
                "Muitas requisições. Tente novamente em " + decision.retryAfterSeconds() + "s");
    }

    static @Nullable RateLimitPolicy policyFor(HttpServletRequest request) {
        String method = request.getMethod();
        String path = request.getRequestURI();
        if ("GET".equals(method) || "HEAD".equals(method) || "OPTIONS".equals(method)) {
            return null;
        }
        if (path.endsWith("/auth/login")) return RateLimitPolicy.LOGIN;
        if (path.endsWith("/auth/register")) return RateLimitPolicy.REGISTER;
        if (path.endsWith("/auth/refresh")) return RateLimitPolicy.REFRESH;
        if (path.endsWith("/auth/forgot-password") || path.endsWith("/auth/resend-verification")
                || path.endsWith("/users/me/email")) {
            return RateLimitPolicy.ACCOUNT_MAIL;
        }
        if (path.endsWith("/uploads/presign")) return RateLimitPolicy.PRESIGN;
        if (path.endsWith("/reports")) return RateLimitPolicy.REPORT;
        if (path.startsWith("/api/")) return RateLimitPolicy.WRITE;
        return null;
    }

    private static String identity(HttpServletRequest request, RateLimitPolicy policy) {
        if (policy.perUser()) {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth != null && auth.getPrincipal() instanceof AuthenticatedUser user) {
                return "u:" + user.id();
            }
        }
        // em prod (server.forward-headers-strategy=native) getRemoteAddr já reflete o X-Forwarded-For de proxies
        // confiáveis; fora de prod o header é ignorado
        return "ip:" + request.getRemoteAddr();
    }
}
