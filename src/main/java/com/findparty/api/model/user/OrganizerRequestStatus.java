package com.findparty.api.model.user;

public enum OrganizerRequestStatus {
    PENDING, APPROVED, REJECTED,
    /** Cancelada porque a conta de quem pediu foi excluída. */
    CANCELLED
}
