package com.findparty.api.config;

import com.findparty.api.controller.media.LocalFileController;
import com.findparty.api.security.AdminAccessInterceptor;
import com.findparty.api.service.media.LocalStorageService;
import com.findparty.api.service.user.CurrentUserService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.HandlerTypePredicate;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.PathMatchConfigurer;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Todos os controllers de {@code com.findparty.api.controller} recebem o prefixo {@code /api/v1}.
 *
 * <p>Versionamento: hoje há uma única versão, então o prefixo fixo basta. Quando surgir a v2, ative o
 * versionamento nativo do Spring Framework 7 ({@code configureApiVersioning(c -> c.usePathSegment(1))},
 * prefixo {@code /api/{version}} e {@code @GetMapping(version = "2")} nos handlers que divergirem).
 */
@Configuration(proxyBeanMethods = false)
public class WebConfig implements WebMvcConfigurer {

    public static final String API_PREFIX = "/api/v1";

    private final ObjectProvider<LocalStorageService> localStorage;
    private final ObjectProvider<CurrentUserService> currentUser;

    public WebConfig(ObjectProvider<LocalStorageService> localStorage, ObjectProvider<CurrentUserService> currentUser) {
        this.currentUser = currentUser;
        this.localStorage = localStorage;
    }

    @Override
    public void configurePathMatch(PathMatchConfigurer configurer) {
        configurer.addPathPrefix(API_PREFIX,
                HandlerTypePredicate.forBasePackage("com.findparty.api.controller")
                        .and(type -> !LocalFileController.class.equals(type)));
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new AdminAccessInterceptor(currentUser)).addPathPatterns(API_PREFIX + "/admin/**");
    }

    /** Em dev (storage local) serve as imagens enviadas em GET /files/**. */
    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        localStorage.ifAvailable(storage -> registry.addResourceHandler("/files/public/**")
                .addResourceLocations(publicDirLocation(storage)));
    }

    /** URI do diretório público com exatamente uma barra no final (exigido para resolver arquivos relativos). */
    private static String publicDirLocation(LocalStorageService storage) {
        String uri = storage.root().resolve("public").toUri().toString();
        return uri.endsWith("/") ? uri : uri + "/";
    }
}
