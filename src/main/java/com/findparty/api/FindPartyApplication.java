package com.findparty.api;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.event.ApplicationEnvironmentPreparedEvent;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.context.ApplicationListener;

@SpringBootApplication
@ConfigurationPropertiesScan
public class FindPartyApplication {

    public static void main(String[] args) {
        SpringApplication app = new SpringApplication(FindPartyApplication.class);
        app.addListeners(requireExplicitProfile());
        app.run(args);
    }

    /**
     * Não existe perfil padrão. Sem isso, um deploy que esquecesse o perfil subiria com os segredos e o ADMIN
     * de desenvolvimento.
     */
    private static ApplicationListener<ApplicationEnvironmentPreparedEvent> requireExplicitProfile() {
        return event -> {
            if (event.getEnvironment().getActiveProfiles().length == 0) {
                throw new IllegalStateException("""
                        Nenhum perfil ativo. Defina SPRING_PROFILES_ACTIVE=prod (ou dev em desenvolvimento). \
                        "mvnw spring-boot:run" já ativa o perfil dev.""");
            }
        };
    }
}
