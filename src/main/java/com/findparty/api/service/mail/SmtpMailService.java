package com.findparty.api.service.mail;

import com.findparty.api.config.AppProperties;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

/** Envia por SMTP usando a configuração {@code spring.mail.*}. */
@Service
@ConditionalOnProperty(name = "app.mail.mode", havingValue = "smtp")
public class SmtpMailService implements MailService {

    private final JavaMailSender sender;
    private final String from;

    public SmtpMailService(ObjectProvider<JavaMailSender> sender, AppProperties props) {
        JavaMailSender available = sender.getIfAvailable();
        if (available == null) {
            throw new IllegalStateException("app.mail.mode=smtp exige spring.mail.host (variável SMTP_HOST)");
        }
        this.sender = available;
        this.from = props.mail().from();
    }

    @Override
    public void send(MailMessage message) {
        SimpleMailMessage mail = new SimpleMailMessage();
        mail.setFrom(from);
        mail.setTo(message.to());
        mail.setSubject(message.subject());
        mail.setText(message.body());
        sender.send(mail);
    }
}
