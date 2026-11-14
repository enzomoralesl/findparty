package com.findparty.api.dto.response.media;

import java.time.Instant;
import java.util.Map;

/**
 * Faça um {@code PUT uploadUrl} com o arquivo no corpo e os {@code headers} indicados; depois use
 * {@code key} no recurso (photoKey, imageKeys).
 */
public record PresignUploadResponse(String uploadUrl,
                                    String method,
                                    Map<String, String> headers,
                                    String key,
                                    Instant expiresAt) {
}
