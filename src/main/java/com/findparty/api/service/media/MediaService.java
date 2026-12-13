package com.findparty.api.service.media;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.findparty.api.dto.request.media.PresignUploadRequest;
import com.findparty.api.dto.request.media.PresignUploadRequest.UploadPurpose;
import com.findparty.api.dto.response.media.PresignUploadResponse;
import com.findparty.api.exception.BadRequestException;
import com.findparty.api.model.user.User;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.service.user.CurrentUserService;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Regras de upload: tipos e tamanhos permitidos, chaves por usuário
 * ({@code public/{purpose}/{userPublicId}/{uuid}.{ext}}) e validação de posse ao referenciar uma chave.
 */
@Service
public class MediaService {

    private static final Map<String, String> ALLOWED_TYPES = Map.of(
            "image/jpeg", "jpg",
            "image/png", "png",
            "image/webp", "webp");

    private final StorageService storage;
    private final CurrentUserService currentUser;

    public MediaService(StorageService storage, CurrentUserService currentUser) {
        this.storage = storage;
        this.currentUser = currentUser;
    }

    @Transactional(readOnly = true)
    public PresignUploadResponse presign(AuthenticatedUser principal, PresignUploadRequest req) {
        User user = currentUser.require(principal);
        String ext = ALLOWED_TYPES.get(req.contentType().toLowerCase());
        if (ext == null) {
            throw new BadRequestException("unsupported-media-type", "Tipos aceitos: " + ALLOWED_TYPES.keySet());
        }
        if (req.sizeBytes() > req.purpose().maxBytes()) {
            throw new BadRequestException("file-too-large",
                    "Tamanho máximo para " + req.purpose() + ": " + req.purpose().maxBytes() / (1024 * 1024) + " MB");
        }
        String key = prefixFor(req.purpose(), user) + UUID.randomUUID() + "." + ext;
        StorageService.PresignedUpload up = storage.presignUpload(key, req.contentType().toLowerCase(), req.sizeBytes());
        return new PresignUploadResponse(up.url(), up.method(), up.headers(), key, up.expiresAt());
    }

    /** Garante que cada chave foi gerada para este usuário/finalidade e que o upload foi concluído. */
    public void requireOwnedKeys(User user, UploadPurpose purpose, List<String> keys) {
        String prefix = prefixFor(purpose, user);
        for (String key : Set.copyOf(keys)) {
            if (!key.startsWith(prefix) || key.contains("..")) {
                throw new BadRequestException("invalid-image-key", "Chave de imagem inválida: " + key);
            }
            if (!storage.exists(key)) {
                throw new BadRequestException("image-not-uploaded", "Upload não encontrado para a chave: " + key);
            }
        }
    }

    /** Resolve uma referência de imagem (chave do storage ou URL externa) para URL pública. */
    public @Nullable String resolveUrl(@Nullable String ref) {
        if (ref == null || ref.isBlank()) {
            return null;
        }
        return ref.startsWith("http://") || ref.startsWith("https://") ? ref : storage.publicUrl(ref);
    }

    private static String prefixFor(UploadPurpose purpose, User user) {
        return "public/" + purpose.prefix() + "/" + user.getPublicId() + "/";
    }
}
