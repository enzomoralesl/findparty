package com.findparty.api.service.mail;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import com.findparty.api.config.AppProperties;
import com.findparty.api.model.user.User;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * Monta os e-mails de conta. Os links apontam para o app web ({@code app.mail.link-base-url}), que lê o token
 * da URL e chama o endpoint correspondente da API.
 */
@Component
public class AccountMailer {

    private final ApplicationEventPublisher events;
    private final String linkBase;
    private final String appLinkBase;

    public AccountMailer(ApplicationEventPublisher events, AppProperties props) {
        this.events = events;
        String base = props.mail().linkBaseUrl();
        this.linkBase = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
        String app = props.mail().appLinkBaseUrl().strip();
        this.appLinkBase = app.isEmpty() || app.endsWith("/") ? app : app + "/";
    }

    public void verification(User user, String token) {
        send(user.getEmail(), "Confirme seu e-mail no FindParty", """
                Olá, %s!

                Confirme seu e-mail para liberar todos os recursos da sua conta:
                %s

                Se você não criou uma conta no FindParty, ignore esta mensagem.
                """.formatted(user.getName(), links("/verify-email", token)));
    }

    public void passwordReset(User user, String token) {
        send(user.getEmail(), "Redefinição de senha do FindParty", """
                Olá, %s!

                Recebemos um pedido para redefinir a sua senha. O link vale por pouco tempo e só pode ser usado uma vez:
                %s

                Se não foi você, ignore esta mensagem: sua senha continua a mesma.
                """.formatted(user.getName(), links("/reset-password", token)));
    }

    public void emailChange(User user, String newEmail, String token) {
        send(newEmail, "Confirme o novo e-mail da sua conta FindParty", """
                Olá, %s!

                Confirme que este endereço deve ser o novo e-mail da sua conta:
                %s

                Se você não pediu essa troca, ignore esta mensagem.
                """.formatted(user.getName(), links("/confirm-email", token)));
    }

    public void accountLocked(User user, Duration lockDuration) {
        send(user.getEmail(), "Sua conta FindParty foi bloqueada temporariamente", """
                Olá, %s!

                Detectamos várias tentativas de login com senha incorreta. Por segurança, o login na sua conta fica
                bloqueado por %d minutos.

                Se não foi você, recomendamos redefinir a senha pelo "esqueci minha senha".
                """.formatted(user.getName(), Math.max(1, lockDuration.toMinutes())));
    }

    private void send(String to, String subject, String body) {
        events.publishEvent(new MailMessage(to, subject, body));
    }

    /** O link do app web e, se configurado, o que abre o app do celular, com o código para digitar nele. */
    private String links(String path, String token) {
        String query = "?token=" + URLEncoder.encode(token, StandardCharsets.UTF_8);
        String web = linkBase + path + query;
        return appLinkBase.isBlank() ? web : """
                %s

                No celular, com o app instalado:
                %s
                Se o link não abrir, copie este código e cole no app: %s""".formatted(web,
                appLinkBase + path.substring(1) + query, token);
    }
}
