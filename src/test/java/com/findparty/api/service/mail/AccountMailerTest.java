package com.findparty.api.service.mail;

import com.findparty.api.model.user.Role;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.context.ApplicationEventPublisher;

import static com.findparty.api.support.TestFixtures.props;
import static com.findparty.api.support.TestFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

class AccountMailerTest {

    @Test
    void emailHasTheWebLinkTheAppLinkAndTheCode() {
        ApplicationEventPublisher events = Mockito.mock(ApplicationEventPublisher.class);

        new AccountMailer(events, props()).verification(user(1, "ana", Role.USER), "abc123");

        ArgumentCaptor<MailMessage> mail = ArgumentCaptor.forClass(MailMessage.class);
        verify(events).publishEvent(mail.capture());
        assertThat(mail.getValue().body())
                .contains("http://localhost:3000/verify-email?token=abc123")
                .contains("findparty://verify-email?token=abc123")
                .contains("cole no app: abc123");
    }
}
