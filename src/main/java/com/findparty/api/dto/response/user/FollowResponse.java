package com.findparty.api.dto.response.user;

/**
 * Resultado de seguir alguém: {@code FOLLOWING} em conta aberta; {@code REQUESTED} em conta privada, até o
 * dono aceitar o pedido.
 */
public record FollowResponse(FollowStatus status) {
}
