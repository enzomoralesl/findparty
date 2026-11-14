package com.findparty.api.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.findparty.api.service.user.CurrentUserService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Em todo {@code /admin/**}, confere no banco que a conta ainda está ativa e que o papel do token ainda é o
 * papel atual. Sem isso, um ADMIN rebaixado ou banido manteria acesso até o access token expirar (15 min).
 * As falhas viram 401 (Problem Details) pelo GlobalExceptionHandler.
 */
public class AdminAccessInterceptor implements HandlerInterceptor {

    private final ObjectProvider<CurrentUserService> currentUser;

    public AdminAccessInterceptor(ObjectProvider<CurrentUserService> currentUser) {
        this.currentUser = currentUser;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AuthenticatedUser principal) {
            currentUser.getObject().require(principal);
        }
        return true;
    }
}
