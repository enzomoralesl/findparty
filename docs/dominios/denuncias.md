# Denúncias e moderação (`report`)

Denúncia de festas, comentários, posts e avaliações; ocultação automática; fila e decisão da moderação.

## Arquitetura

| Camada | Classes |
|---|---|
| Controller | `ReportController` (`POST /reports`), `AdminReportController` (`/admin/reports`) |
| Service | `ReportService` (chama `PartyService`, `CommentService`, `PostService` e `RatingService` para remover, ocultar e restaurar) |
| Políticas | `ContentVisibilityPolicy` (o alvo precisa estar visível para quem denuncia), `EmailVerificationPolicy` |
| Repository | `ReportRepository` |
| Model | `Report`, `ReportTargetType` (PARTY, COMMENT, POST, RATING), `ReportReason`, `ReportStatus` (OPEN, RESOLVED, DISMISSED) |
| Mapper | `ReportMapper` (visão de quem denunciou e visão do admin, com a contagem de denúncias abertas do alvo) |
| DTOs | `ReportRequest{targetType, targetId, reason, details?}`, `ReportDecisionRequest{action: REMOVE_CONTENT\|DISMISS, note?}` → `ReportResponse` |

Tabela `reports`: `UNIQUE (reporter_id, target_type, target_public_id)`; guarda `target_owner_id` (autor ou
organizador).

## Endpoints

| Método | Rota | Acesso | Resultado |
|---|---|---|---|
| POST | `/reports` | Auth | 201; 400 `cannot-report-own`; 403 `email-not-verified`; 404 alvo invisível; 409 `already-reported` |
| GET | `/admin/reports?status=&targetType=` | Adm | Fila, padrão OPEN; cada item traz `content` |
| PATCH | `/admin/reports/{id}` | Adm | 200; 409 `already-decided` |

## Regras de negócio

**Denunciar**
- E-mail verificado (se exigido); uma denúncia por usuário e alvo; não se denuncia o próprio conteúdo.
- O alvo precisa existir e estar visível para quem denuncia: festa não em rascunho nem removida; comentário
  não removido, de festa visível, de autor visível; post ativo, de festa visível, visível pela regra de conta
  privada; avaliação de festa visível e autor visível.
- Rate limit: 20 denúncias por hora por usuário.

**Ocultação automática**
- Só comentários e posts. Com `app.reports.auto-hide-threshold` (5) denúncias abertas **de contas com pelo
  menos `app.reports.min-reporter-account-age` (7 dias)**, o conteúdo é ocultado (`hidden_by_reports`) até a
  decisão; contadores e feed são ajustados como numa remoção.
- Festas e avaliações nunca são ocultadas automaticamente: um grupo poderia derrubar a festa de um concorrente,
  e um organizador poderia esconder críticas.

**Conteúdo na fila**
- `content{author, text, imageUrls, partyId, partyTitle, postId, score, visible}` traz o que foi denunciado, mesmo
  oculto ou removido (`visible: false`), porque as rotas públicas desse conteúdo respondem 404. É nulo quando ele já
  não existe (avaliação removida). Só na visão do ADMIN; quem denunciou não o recebe.

**Decisão**
- Fecha todas as denúncias abertas do alvo com o mesmo status, nota e responsável.
- `REMOVE_CONTENT` → RESOLVED: remove o comentário, o post ou a avaliação (com a média ajustada), ou retira a
  festa do ar (status REMOVIDA; avisos `PARTY_REMOVED`, ver [festas.md](festas.md) e
  [notificacoes.md](notificacoes.md)).
- `DISMISS` → DISMISSED: restaura o comentário ou post ocultado, com os contadores e a atividade do feed na
  data original.
- Toda decisão entra na auditoria (`COMMENT_REMOVED`, `POST_REMOVED`, `RATING_REMOVED`, `PARTY_REMOVED`,
  `REPORTS_DISMISSED`).

## Testes

`ReportServiceTest`; integração: `PartyFlowIntegrationTest.partyRemovedByModerationDisappearsForThePublicButNotForItsOwner`
(rodado em 29/12/2026, passa).
