package com.findparty.api.config;

import com.findparty.api.service.user.UserService;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * Cria o primeiro ADMIN na subida se {@code app.bootstrap-admin.email/password} estiverem definidos e
 * ainda não houver nenhum ADMIN.
 */
@Component
public class AdminBootstrap implements ApplicationRunner {

    private final AppProperties props;
    private final UserService userService;

    public AdminBootstrap(AppProperties props, UserService userService) {
        this.props = props;
        this.userService = userService;
    }

    @Override
    public void run(ApplicationArguments args) {
        var admin = props.bootstrapAdmin();
        if (StringUtils.hasText(admin.email()) && StringUtils.hasText(admin.password())) {
            userService.ensureAdminExists(admin.email(), admin.username(), admin.password());
        }
    }
}
