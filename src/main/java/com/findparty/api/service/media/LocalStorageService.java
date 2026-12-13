package com.findparty.api.service.media;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Stream;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import com.findparty.api.config.AppProperties;
import com.findparty.api.exception.BadRequestException;
import com.findparty.api.exception.ForbiddenActionException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/**
 * Storage em disco para desenvolvimento. Simula URLs assinadas com HMAC: o cliente faz
 * PUT /files/upload?key=...&expires=...&sig=... e a imagem fica disponível em GET /files/{key}.
 */
@Service
@ConditionalOnProperty(name = "app.storage.type", havingValue = "local", matchIfMissing = true)
public class LocalStorageService implements StorageService {

    private final Path root;
    private final byte[] secret;
    private final AppProperties props;
    private final Clock clock;

    public LocalStorageService(AppProperties props, Clock clock) {
        this.props = props;
        this.clock = clock;
        this.root = Path.of(props.storage().localDir()).toAbsolutePath().normalize();
        if (props.storage().signingSecret().isBlank()) {
            throw new IllegalStateException(
                    "app.storage.signing-secret é obrigatório com app.storage.type=local (APP_STORAGE_SIGNING_SECRET)");
        }
        this.secret = props.storage().signingSecret().getBytes(StandardCharsets.UTF_8);
    }

    public Path root() {
        return root;
    }

    @Override
    public PresignedUpload presignUpload(String key, String contentType, long sizeBytes) {
        Instant expiresAt = clock.instant().plus(props.storage().uploadUrlTtl());
        long expires = expiresAt.getEpochSecond();
        String sig = sign(key, expires, contentType, sizeBytes);
        String url = props.publicBaseUrl() + "/files/upload?key=" + enc(key) + "&expires=" + expires
                + "&size=" + sizeBytes + "&sig=" + sig;
        return new PresignedUpload(url, "PUT", Map.of("Content-Type", contentType), expiresAt);
    }

    /** Valida a assinatura e grava o arquivo. Chamado pelo LocalFileController. */
    public void storeSigned(String key, long expires, long size, String sig, String contentType, InputStream body) {
        if (clock.instant().getEpochSecond() > expires) {
            throw new ForbiddenActionException("URL de upload expirada");
        }
        byte[] expected = sign(key, expires, contentType, size).getBytes(StandardCharsets.UTF_8);
        if (!MessageDigest.isEqual(expected, sig.getBytes(StandardCharsets.UTF_8))) {
            throw new ForbiddenActionException("Assinatura de upload inválida");
        }
        Path target = resolve(key);
        try {
            Files.createDirectories(target.getParent());
            Path tmp = Files.createTempFile(target.getParent(), "upload", ".tmp");
            long written = Files.copy(body, tmp, StandardCopyOption.REPLACE_EXISTING);
            if (written != size) {
                Files.deleteIfExists(tmp);
                throw new BadRequestException("size-mismatch", "Tamanho do arquivo diferente do informado no presign");
            }
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            throw new IllegalStateException("Falha ao gravar upload", e);
        }
    }

    @Override
    public String publicUrl(String key) {
        return props.publicBaseUrl() + "/files/" + key;
    }

    @Override
    public boolean exists(String key) {
        return Files.isRegularFile(resolve(key));
    }

    @Override
    public void forEachObjectOlderThan(Instant cutoff, Consumer<String> keyConsumer) {
        Path publicDir = root.resolve(PUBLIC_PREFIX);
        if (!Files.isDirectory(publicDir)) {
            return;
        }
        try (Stream<Path> files = Files.walk(publicDir)) {
            files.filter(Files::isRegularFile)
                    .filter(p -> !p.getFileName().toString().endsWith(".tmp"))
                    .filter(p -> lastModified(p).isBefore(cutoff))
                    .map(p -> root.relativize(p).toString().replace('\\', '/'))
                    .forEach(keyConsumer);
        } catch (IOException e) {
            throw new UncheckedIOException("Falha ao listar uploads locais", e);
        }
    }

    @Override
    public void delete(String key) {
        try {
            Files.deleteIfExists(resolve(key));
        } catch (IOException e) {
            throw new UncheckedIOException("Falha ao remover " + key, e);
        }
    }

    private static Instant lastModified(Path p) {
        try {
            return Files.getLastModifiedTime(p).toInstant();
        } catch (IOException e) {
            return Instant.MAX; // na dúvida, não apaga
        }
    }

    private Path resolve(String key) {
        Path p = root.resolve(key).normalize();
        if (!p.startsWith(root)) {
            throw new BadRequestException("invalid-key", "Chave de arquivo inválida");
        }
        return p;
    }

    private String sign(String key, long expires, String contentType, long size) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            byte[] raw = mac.doFinal((key + "|" + expires + "|" + contentType + "|" + size).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(raw);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }
}
