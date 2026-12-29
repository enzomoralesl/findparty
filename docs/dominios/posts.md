# Posts (`post`)

Publicações de usuários sobre uma festa: texto de até 2000 caracteres e até 4 imagens, com comentários
([comentarios.md](comentarios.md)) e menções ([mencoes.md](mencoes.md)).

## Arquitetura

| Camada | Classes |
|---|---|
| Controller | `PostController` (`/parties/{id}/posts`, `/posts/{postId}`), `UserController` (`/users/{username}/posts`) |
| Service | `PostService` (usa `MentionService`, `MediaService`) |
| Políticas | `BlockPolicy`, `ContentVisibilityPolicy` (banidos, conta privada, bloqueio), `ContentModerationPolicy`, `EmailVerificationPolicy` |
| Repository | `PostRepository` (inclui `comment_count` atômico) |
| Model | `Post` (`text`, `comment_count`, `edited_at`, `deleted_at`, `hidden_by_reports`) |
| Mapper | `PostMapper` (o autor de uma conta excluída já vem com o nome "Conta excluída", gravado na anonimização) |
| DTOs | `PostRequest{text, imageKeys}` → `PostResponse` com `hiddenByBlock` e `mentions` |

Tabelas `posts` e `post_images`.

## Endpoints

| Método | Rota | Acesso | Resultado |
|---|---|---|---|
| GET | `/parties/{id}/posts` | Pub | Page de `PostResponse` |
| POST | `/parties/{id}/posts` | Auth | 201 + Location; 403 `blocked`/`email-not-verified`; 422 `party-cancelled` |
| GET | `/posts/{postId}` | Pub | 404 se não visível |
| PATCH | `/posts/{postId}` | Autor | 200 |
| DELETE | `/posts/{postId}` | Autor, quem modera a festa ou Adm | 204 |
| GET | `/users/{username}/posts` | Pub | 403 `private-account`; 404 |

## Regras de negócio

- Postar exige e-mail verificado (se configurado), festa visível (nem rascunho nem removida) e **não
  cancelada**. As imagens precisam ser chaves de post do próprio usuário com upload concluído.
- Quem foi bloqueado pelo organizador não posta nas festas dele (403 `blocked`). Como só usuários comuns
  bloqueiam, isso só acontece com um ex-organizador rebaixado.
- **Visibilidade** (`ContentVisibilityPolicy.canSeePost`): autor banido só para ADMIN; autor que bloqueou quem
  vê, omitido; autor com conta privada, só para seguidores aprovados, a própria pessoa, quem modera a festa e
  ADMIN. Posts de quem eu bloqueei vêm com `hiddenByBlock: true`. Post de festa removida ou em rascunho → 404.
- Editar: só o autor; refaz as menções; as imagens novas passam pela checagem de posse.
- Remover: soft delete pelo autor, por quem modera a festa ou por ADMIN (`ContentModerationPolicy`); remoção
  por terceiros entra na auditoria e apaga a atividade do feed.
- **Moderação por denúncia:** com 5 denúncias qualificadas o post é ocultado (`hidden_by_reports`) até a
  decisão; REMOVE_CONTENT confirma a remoção; DISMISS devolve o post ao ar e recria a atividade com a data
  original ([denuncias.md](denuncias.md)).
- Conta excluída: o post fica no ar, assinado por "Conta excluída".

## Eventos publicados

`PostCreated` (feed), `PostRemoved` (apaga a atividade), `PostRestored` (recria a atividade), e
`UserMentioned` pelo `MentionService`. Comentar no post gera `POST_COMMENT` ao autor.

## Testes

Sem teste unitário próprio; coberto pela matriz do `ContentVisibilityPolicyTest` e pelo
`PolicyRulesIntegrationTest` (rodado em 29/12/2026; falta acertar o caso do bloqueio, ver [bloqueio](bloqueio.md)).
