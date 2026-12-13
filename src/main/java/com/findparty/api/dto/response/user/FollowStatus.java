package com.findparty.api.dto.response.user;

/** Relação de quem está logado com outro usuário. */
public enum FollowStatus {
    /** Não segue. */
    NONE,
    /** Pediu para seguir uma conta privada e aguarda a decisão. */
    REQUESTED,
    /** Segue. */
    FOLLOWING
}
