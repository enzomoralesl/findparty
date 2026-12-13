package com.findparty.api.model.party;

public enum PartyClaimStatus {
    PENDING, APPROVED, REJECTED,
    /** Cancelada porque a conta de quem pediu foi excluída. */
    CANCELLED
}
