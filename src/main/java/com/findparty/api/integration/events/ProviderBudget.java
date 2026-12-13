package com.findparty.api.integration.events;

/**
 * Orçamento diário de chamadas a um provedor externo. A implementação conta no banco, então o limite vale
 * para todas as instâncias e sobrevive a reinícios.
 */
public interface ProviderBudget {

    /** Conta uma chamada. Retorna false se ela ultrapassa o limite do dia (em UTC). */
    boolean tryConsume(String provider, int dailyLimit);
}
