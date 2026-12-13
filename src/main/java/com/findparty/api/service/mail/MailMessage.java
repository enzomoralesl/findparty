package com.findparty.api.service.mail;

/** E-mail de texto simples. Também é o evento publicado para envio depois do commit. */
public record MailMessage(String to, String subject, String body) {
}
