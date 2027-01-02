# Comentários (`comment`)

Comentários direto na festa ou num post, com respostas de um nível.

## Arquitetura

| Camada | Classes |
|---|---|
| Controller | `CommentController` (`/parties/{id}/comments`, `/posts/{postId}/comments`, `/comments/{commentId}/**`) |
| Service | `CommentService` (usa `PostService.requireVisible`, `MentionService`) |
| Políticas | `BlockPolicy`, `ContentModerationPolicy`, `ContentVisibilityPolicy`, `EmailVerificationPolicy` |
| Repository | `CommentRepository` (`reply_count` atômico, prévia das respostas), `PostRepository` (`comment_count`) |
| Model | `Comment` (`party_id` **ou** `post_id`, `parent_id`, `reply_count`, `deleted_at`, `deleted_by_moderator`, `hidden_by_reports`) |
| Mapper | `CommentMapper` (comentário removido sai como "[removido]", sem autor; o autor de conta excluída já se chama "Conta excluída") |
| DTOs | `CommentRequest{text ≤ 1000, parentId?}`, `CommentUpdateRequest` → `CommentResponse` com `replies`, `hiddenByBlock` e `mentions` |

Tabela `comments` com `CHECK` de exatamente um alvo (festa ou post).

## Endpoints

| Método | Rota | Acesso | Resultado |
|---|---|---|---|
| GET | `/parties/{id}/comments` · `/posts/{postId}/comments` | Pub | Só os de topo, cada um com as 2 primeiras respostas |
| POST | `/parties/{id}/comments` · `/posts/{postId}/comments` | Auth | 201; 403 `blocked`; 404; 422 |
| GET | `/comments/{commentId}` | Pub | O comentário, com a prévia das respostas, `partyId` e `postId` (só em comentário de post); 404 se a festa, o post ou o autor não estiver visível |
| GET | `/comments/{commentId}/replies` | Pub | Page das respostas |
| PATCH | `/comments/{commentId}` | Autor | 200; 409 `comment-deleted` |
| DELETE | `/comments/{commentId}` | Autor, quem modera a festa ou Adm | 204 (idempotente) |

## Regras de negócio

- Comentar exige e-mail verificado (se configurado) e festa visível (nem rascunho nem removida). Em post,
  o post precisa estar visível para quem comenta. Festa cancelada aceita comentários.
- **Respostas:** `parentId` precisa existir (404), ser do mesmo alvo (422 `parent-mismatch`), ser de topo
  (422 `reply-depth`) e não estar removido (422 `parent-deleted`).
- **Bloqueio:** quem foi bloqueado não responde ao comentário de quem o bloqueou nem comenta nas festas de um
  ex-organizador rebaixado que o bloqueou (403 `blocked`). O post de quem o bloqueou responde 404.
- **Visibilidade:** comentários de autor banido somem (exceto para ADMIN); os de quem bloqueou quem vê são
  omitidos; os de quem eu bloqueei vêm com `hiddenByBlock: true`. Conta privada não fecha comentários.
  Comentário de post removido ou de festa não visível → 404.
- Editar: só o autor; refaz as menções.
- Remover: soft delete pelo autor, por quem modera a festa (inclusive em comentários de posts da festa) ou
  ADMIN; remoção por terceiros marca `deleted_by_moderator` e entra na auditoria.
- **Contadores:** `reply_count` e `comment_count` contam só o que está no ar: diminuem ao remover ou ocultar
  e voltam quando um comentário ocultado é restaurado.
- Um comentário de topo removido só continua listado ("[removido]", sem autor e sem menções) enquanto tiver
  respostas.
- **Moderação por denúncia:** como nos posts ([denuncias.md](denuncias.md)).

## Eventos publicados

`CommentCreated` (feed; `COMMENT_REPLY` ao autor do comentário respondido ou `POST_COMMENT` ao autor do
post), `CommentRemoved`, `CommentRestored`, e `UserMentioned` pelo `MentionService`.

## Testes

`CommentServiceTest`; matriz do `ContentVisibilityPolicyTest`.
