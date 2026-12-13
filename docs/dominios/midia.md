# Upload de imagens (`media`)

Upload direto do cliente para o storage por URL assinada, validação de posse das chaves e limpeza de arquivos
órfãos.

## Arquitetura

| Camada | Classes |
|---|---|
| Controller | `UploadController` (`POST /uploads/presign`), `LocalFileController` (`PUT /files/upload`, só com storage local e fora do prefixo `/api/v1`) |
| Service | `MediaService` (tipos, tamanhos, chaves, posse), `StorageService` (interface) com `LocalStorageService` (dev) e `S3StorageService` (prod, AWS SDK v2 + `S3Presigner`), `MediaCleanupService` |
| Repository | `MediaReferenceRepository` (quais chaves ainda são referenciadas) |
| Config | `WebConfig` serve `GET /files/public/**` com storage local |
| DTOs | `PresignUploadRequest{purpose, contentType, sizeBytes}` → `PresignUploadResponse{uploadUrl, method, headers, key, expiresAt}` |

## Fluxo

1. O cliente chama `POST /uploads/presign` com a finalidade (`AVATAR`, `PARTY_IMAGE`, `POST_IMAGE`,
   `VENUE_IMAGE`), o tipo e o tamanho.
2. Recebe uma URL assinada válida por `app.storage.upload-url-ttl` (10 min) e faz o upload direto nela.
3. Usa a `key` devolvida no perfil, na festa, no post ou no local. O service do domínio chama
   `MediaService.requireOwnedKeys`.

## Regras de negócio

- Tipos aceitos: `image/jpeg`, `image/png`, `image/webp` (400 `unsupported-media-type`). Tamanho máximo:
  5 MB para avatar, 10 MB para as demais (400 `file-too-large`).
- Chave: `public/{avatar|party|post|venue}/{userPublicId}/{uuid}.{ext}`.
- **Posse:** uma chave só é aceita se começa com o prefixo da finalidade e do próprio usuário, não contém `..`
  (400 `invalid-image-key`) e o arquivo existe no storage (400 `image-not-uploaded`).
- Referências de imagem podem ser uma chave do storage ou uma URL externa (imagens importadas);
  `resolveUrl` devolve a URL pública em ambos os casos.
- **Storage local (dev):** arquivos em `./uploads`; a URL assinada é simulada com HMAC
  (`app.storage.signing-secret`, obrigatório nesse modo) e recebida em `PUT /files/upload`.
- **S3 (prod):** bucket compatível com S3 (AWS, R2...), configurado por `S3_*`.
- **Limpeza diária (04:30):** apaga, em lotes de 500, arquivos mais velhos que `app.storage.orphan-retention`
  (24h) sem referência em `users.photo_key`, `venues.image_key`, `party_images` ou `post_images`. Métrica
  `findparty.media.orphans.removed`.
- Rate limit: 20 presigns por minuto por usuário.

## Testes

`MediaCleanupServiceTest`.
