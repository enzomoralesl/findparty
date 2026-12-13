package com.findparty.api.service.mail;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/**
 * Não envia nada: escreve o e-mail no log, com o link e o token. Serve só para desenvolvimento e testes;
 * em produção use {@code app.mail.mode=smtp}, senão os tokens ficam nos logs.
 */
@Service
@ConditionalOnProperty(name = "app.mail.mode", havingValue = "log", matchIfMissing = true)
public class LoggingMailService implements MailService {

    private static final Logger log = LoggerFactory.getLogger(LoggingMailService.class);

    @Override
    public void send(MailMessage message) {
        log.info("E-mail (modo log) para {} | {}\n{}", message.to(), message.subject(), message.body());
    }
}
