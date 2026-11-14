package com.findparty.api.service.media;

import java.time.Instant;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Abstração do storage de imagens. Dev: disco local ({@link LocalStorageService}); prod: S3 compatível
 * ({@link S3StorageService}). O upload é feito pelo cliente direto no storage via URL assinada.
 */
public interface StorageService {

    /** Prefixo de todas as chaves geradas pela aplicação. */
    String PUBLIC_PREFIX = "public/";

    PresignedUpload presignUpload(String key, String contentType, long sizeBytes);

    String publicUrl(String key);

    boolean exists(String key);

    /** Percorre os objetos sob {@link #PUBLIC_PREFIX} modificados antes de {@code cutoff}. */
    void forEachObjectOlderThan(Instant cutoff, Consumer<String> keyConsumer);

    /** Remove o objeto (idempotente: não falha se ele não existir). */
    void delete(String key);

    record PresignedUpload(String url, String method, Map<String, String> headers, Instant expiresAt) {
    }
}
