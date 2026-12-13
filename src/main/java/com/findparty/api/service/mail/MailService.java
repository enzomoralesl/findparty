package com.findparty.api.service.mail;

/**
 * Envio de e-mail. {@code app.mail.mode}: "log" ({@link LoggingMailService}, para dev e testes) ou "smtp"
 * ({@link SmtpMailService}).
 */
public interface MailService {

    void send(MailMessage message);
}
