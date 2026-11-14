package com.findparty.api.model.party;

public enum PartyStatus {
    RASCUNHO, PUBLICADA, CANCELADA, ENCERRADA;

    /** Status visíveis para o público (rascunho só para dono/admin). */
    public boolean isPublic() {
        return this != RASCUNHO;
    }
}
