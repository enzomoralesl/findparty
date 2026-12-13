# Auditoria (`audit`)

Trilha de quem fez o quê na moderação e na administração.

## Arquitetura

| Camada | Classes |
|---|---|
| Controller | `AdminAuditController` (`GET /admin/audit-log`) |
| Service | `AuditService` (`record`, `list`) |
| Repository | `ModerationActionRepository` |
| Model | `ModerationAction` (`actor_id`, `action`, `target_type`, `target_id` em texto, `details`, `created_at`), `ModerationActionType` |
| Mapper | `AuditMapper` → `AuditEntryResponse` |

Tabela `moderation_actions` com índices `(created_at DESC)` e `(target_type, target_id)`.

## Endpoint

| Método | Rota | Acesso | Resultado |
|---|---|---|---|
| GET | `/admin/audit-log?action=&targetType=` | Adm | Page, mais recentes primeiro |

## O que é registrado

| Ação | Quem registra | Alvo |
|---|---|---|
| `USER_ROLE_CHANGED`, `USER_DISABLED`, `USER_ENABLED`, `USER_DELETED` | `UserService` (admin) | USER |
| `ORGANIZER_REQUEST_APPROVED` / `_REJECTED` | `OrganizerRequestService` | USER |
| `PARTY_CLAIM_APPROVED` / `_REJECTED` | `PartyClaimService` | PARTY |
| `PARTY_EDITED`, `PARTY_CANCELLED` (só quando quem age não é o dono) | `PartyService` | PARTY |
| `PARTY_REMOVED`, `REPORTS_DISMISSED` | `ReportService` | PARTY, COMMENT, POST, RATING |
| `COMMENT_REMOVED`, `POST_REMOVED` (por terceiros ou por denúncia) | `CommentService`, `PostService`, `ReportService` | COMMENT, POST |
| `RATING_REMOVED` | `RatingService` (`DELETE /admin/ratings`), `ReportService` | RATING |
| `SYNC_TRIGGERED` | `PartySyncService` (disparo manual) | SYNC |

## Regras

- `record` roda dentro da transação da própria ação: se a ação falhar, o registro não fica; se o registro
  falhar, a ação é desfeita.
- Ações do próprio dono sobre o próprio conteúdo (editar a própria festa, apagar o próprio comentário) não são
  registradas.

## Testes

Coberto indiretamente pelos testes dos services que registram.
