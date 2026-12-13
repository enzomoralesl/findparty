package com.findparty.api.dto.request.common;

import jakarta.validation.constraints.Min;

import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

/**
 * Paginação da API: {@code ?page=0&size=20}. Não há parâmetro de ordenação livre: cada listagem tem a sua
 * ordem definida no service, e o cliente não escolhe colunas.
 */
public record PageQuery(@Nullable @Min(0) Integer page, @Nullable @Min(1) Integer size) {

    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 100;

    /** Sem ordenação; tamanho acima de {@link #MAX_SIZE} é reduzido ao máximo. */
    public Pageable toPageable() {
        return PageRequest.of(page == null ? 0 : page, Math.min(size == null ? DEFAULT_SIZE : size, MAX_SIZE));
    }
}
