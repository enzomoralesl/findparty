package com.findparty.api.integration.events;

/**
 * Porta para provedores de eventos externos. Para somar/trocar uma fonte (PredictHQ, Sympla...), crie um
 * novo adapter que implemente esta interface; o restante do sync não muda.
 */
public interface EventProvider {

    /** Identificador estável, gravado em parties.provider (ex.: "ticketmaster"). */
    String id();

    /** Habilitado e com credenciais configuradas. */
    boolean isEnabled();

    /**
     * Busca uma página de eventos. Lança {@link com.findparty.api.exception.ExternalProviderException} em
     * falhas (RETRYABLE já esgotou os retries; AUTH aborta a execução).
     */
    ProviderPage fetch(EventQuery query, int page);
}
