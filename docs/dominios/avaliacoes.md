# Avaliações (`rating`)

Nota de 1 a 5 com texto opcional, uma por usuário por festa, e a resposta pública do organizador.

## Arquitetura

| Camada | Classes |
|---|---|
| Controller | `RatingController` (`/parties/{id}/ratings/**`), `UserController` (`/users/{username}/ratings`), `AdminUserController` (`DELETE /admin/ratings/{ratingId}`) |
| Service | `RatingService` (usa `AttendanceService.hasAttended`) |
| Políticas | `OrganizerPolicy.canReplyToRatings`, `ContentVisibilityPolicy` (banidos, bloqueio, conta privada nas listas do perfil), `AccountStatePolicy.countsTowardRatings`, `EmailVerificationPolicy` |
| Repository | `RatingRepository`; `PartyRepository.adjustRatings` e `recomputeRatings` |
| Model | `Rating` (`score`, `text`, `reply_text`, `replied_at`, `reply_outdated`) |
| Mapper | `RatingMapper` |

Tabela `ratings`: `UNIQUE (user_id, party_id)`, `UNIQUE (public_id)`, `CHECK (score BETWEEN 1 AND 5)`. A
festa guarda `rating_sum` e `rating_count`; a média é calculada em código.

## Endpoints

| Método | Rota | Acesso | Resultado |
|---|---|---|---|
| GET | `/parties/{id}/ratings?sort=createdAt\|score` | Pub | Page de `RatingResponse` com `hiddenByBlock`; padrão `createdAt`; outro valor → 400 `invalid-sort` |
| PUT | `/parties/{id}/ratings/me` | Auth | 201 (criou) ou 200 (editou); 403 `own-party`/`email-not-verified`; 422 |
| DELETE | `/parties/{id}/ratings/me` | Auth | 204 |
| PUT | `/parties/{id}/ratings/{ratingId}/reply` | Quem gere a festa / Adm | 200; texto até 1000 |
| DELETE | `/parties/{id}/ratings/{ratingId}/reply` | Quem gere a festa / Adm | 204 |
| GET | `/users/{username}/ratings` | Pub | 403 `private-account`; 404 |
| DELETE | `/admin/ratings/{ratingId}` | Adm | 204; auditado |

## Regras de negócio

- **Quem avalia:** e-mail verificado (se exigido); festa visível, terminada, não CANCELADA, ADIADA nem
  SUSPENSA; até `app.rating.window` (60 dias) depois do término; com "fui" marcado (422
  `attendance-required`). Erros 422: `party-did-not-happen`, `party-not-ended`, `rating-window-closed`.
- **O organizador não avalia a própria festa** (403 `own-party`), mesmo rebaixado.
- **Quem foi bloqueado pelo organizador avalia normalmente**, e a nota conta: o bloqueio não esconde críticas.
- A avaliação de quem está vendo (nota e texto) vem em `viewer` no detalhe da festa, para editar sem procurá-la na
  lista.
- Upsert por `(user, party)`: criar soma `score` e 1; editar soma só a diferença da nota.
- **Média sem banidos:** só avaliações de contas ativas entram em `rating_sum`/`rating_count`. Banir, reativar
  e excluir recalculam as médias (`recomputeRatings`). Remover a avaliação de uma conta banida não desconta de
  novo.
- **Resposta do organizador:** quem gere a festa ou ADMIN publica uma resposta por avaliação (repetir
  substitui). Vale também para avaliações de quem o organizador bloqueou. O autor recebe `RATING_REPLY`.
- **Resposta desatualizada** (decisão 7): se o autor muda a nota ou o texto depois da resposta, ela continua,
  com `outdated: true`, e o organizador recebe `RATING_EDITED`. Editar a resposta limpa a marcação.
- **Visibilidade:** avaliações de contas banidas somem (exceto para ADMIN); as de quem bloqueou quem vê são
  omitidas; as de quem eu bloqueei vêm com `hiddenByBlock: true`. Conta privada não fecha avaliações na festa,
  só a lista do perfil (`/users/{username}/ratings`).
- Remoção pela moderação (denúncia aceita ou `DELETE /admin/ratings`) ajusta a média e apaga a atividade do feed.

## Eventos publicados

`PartyRated` (feed e `PARTY_RATED` ao organizador), `RatingEdited` (`RATING_EDITED`), `RatingReplied`
(`RATING_REPLY`), `PartyRatingRemoved` (apaga a atividade).

## Testes

`RatingServiceTest`; integração: `replyBecomesOutdatedWhenTheRatingIsEditedAndEditingTheReplyClearsIt` (rodado em 29/12/2026, passa).

## Pontos de atenção

- O contador de avaliações do perfil conta também as de festas removidas pela moderação, que a lista não mostra.
- Menções não valem em avaliações nem em respostas (fora do escopo).
