package com.findparty.api.model.party;

/**
 * RASCUNHO → PUBLICADA → (ADIADA → PUBLICADA) → CANCELADA | ENCERRADA.
 * SUSPENSA: o organizador foi banido; volta ao status anterior se ele for reativado.
 * REMOVIDA: retirada do ar pela moderação.
 */
public enum PartyStatus {
    RASCUNHO, PUBLICADA, ADIADA, SUSPENSA, CANCELADA, ENCERRADA, REMOVIDA;

    /** Rascunho e festa removida pela moderação só existem para o dono e para ADMIN. */
    public boolean isPublic() {
        return this != RASCUNHO && this != REMOVIDA;
    }

    /** Ainda pode acontecer: aceita "vou" e conta como festa futura do organizador. */
    public boolean isUpcoming() {
        return this == PUBLICADA || this == ADIADA;
    }

    /** A festa não aconteceu (ou não se sabe quando vai acontecer): não vale "fui" nem avaliação. */
    public boolean didNotHappen() {
        return this == CANCELADA || this == ADIADA || this == SUSPENSA;
    }
}
