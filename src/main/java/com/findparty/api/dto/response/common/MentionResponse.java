package com.findparty.api.dto.response.common;

/**
 * Menção dentro de um comentário ou post. {@code handle}: como a pessoa foi escrita no texto (sem @), para o
 * cliente achar o trecho e transformá-lo em link. {@code username}: o username atual, para abrir o perfil
 * ({@code GET /users/{username}}). O perfil pode responder 404 para quem não pode vê-lo (conta banida,
 * bloqueio): a menção continua aparecendo, só o perfil não abre.
 */
public record MentionResponse(String handle, String username) {
}
