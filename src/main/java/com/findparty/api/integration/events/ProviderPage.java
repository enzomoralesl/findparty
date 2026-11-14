package com.findparty.api.integration.events;

import java.util.List;

/**
 * Página retornada por um provedor. {@code skipped} são itens que vieram mas não puderam ser mapeados
 * (ex.: sem coordenadas), com o motivo.
 */
public record ProviderPage(List<ExternalEvent> events,
                           List<Skipped> skipped,
                           boolean hasNext,
                           long totalElements) {

    public record Skipped(String externalId, String reason) {
    }

    public static ProviderPage empty() {
        return new ProviderPage(List.of(), List.of(), false, 0);
    }
}
