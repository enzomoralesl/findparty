package com.findparty.api.model.user;

/**
 * Estado da conta, derivado de {@code enabled} e {@code deleted_at}. As regras que dependem dele ficam em
 * {@code AccountStatePolicy}.
 */
public enum AccountState {
    /** Conta normal. */
    ATIVA,
    /** Banida por um ADMIN: não faz login e fica oculta para os demais usuários. Reversível. */
    BANIDA,
    /** Excluída: dados pessoais anonimizados; não volta. */
    EXCLUIDA
}
