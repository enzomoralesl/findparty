package com.findparty.api.service.mail;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Envia os e-mails depois do commit e fora da requisição (virtual thread). Uma falha no servidor de e-mail
 * nunca desfaz o cadastro nem atrasa a resposta; o usuário pode pedir o reenvio.
 */
@Component
public class MailDispatcher {

    private static final Logger log = LoggerFactory.getLogger(MailDispatcher.class);

    private final MailService mailService;

    public MailDispatcher(MailService mailService) {
        this.mailService = mailService;
    }

    @Async
    @TransactionalEventListener(fallbackExecution = true)
    public void on(MailMessage message) {
        try {
            mailService.send(message);
        } catch (RuntimeException e) {
            log.warn("Falha ao enviar e-mail \"{}\": {}", message.subject(), e.getMessage());
        }
    }
}
