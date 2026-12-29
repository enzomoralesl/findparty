# Notificações (`notification`)

Avisos dentro do app. Não há push nem e-mail de notificação.

## Arquitetura

| Camada | Classes |
|---|---|
| Controller | `NotificationController` (`/notifications/**`) |
| Service | `NotificationService` (leitura e marcação), `NotificationRecorder` (escrita, consumidor de `DomainEvent`) |
| Repository | `NotificationRepository` (inserts em lote em SQL nativo: público da festa, seguidores do local, público de festa removida, lembretes) |
| Model | `Notification` (`recipient_id`, `type`, `actor_id?`, `party_id?`, `target_public_id?`, `snapshot_title?`, `snapshot_starts_at?`, `read_at?`), `NotificationType` |
| Mapper | `NotificationMapper` |
| DTOs | `NotificationResponse{id, type, actor?, partyId?, partyTitle?, partyStartsAt?, targetId?, createdAt, read}`, `UnreadCountResponse` |

Tabela `notifications` com índices `(recipient_id, created_at DESC, id DESC)`, parcial de não lidas e `(created_at)`.

## Endpoints

| Método | Rota | Acesso | Resultado |
|---|---|---|---|
| GET | `/notifications?unread=` | Auth | Page de `NotificationResponse` |
| GET | `/notifications/unread-count` | Auth | `{unread}` |
| POST | `/notifications/{id}/read` | Auth | 204 (idempotente); 404 se não existe ou é de outra pessoa |
| POST | `/notifications/read-all` | Auth | 204 |

## Tipos

| Tipo | Quem recebe | Evento de origem |
|---|---|---|
| `NEW_FOLLOWER` | Quem foi seguido | `UserFollowed` |
| `FOLLOW_REQUEST` | Dono da conta privada | `FollowRequested` |
| `FOLLOW_ACCEPTED` | Quem pediu | `FollowRequestAccepted` |
| `COMMENT_REPLY` | Autor do comentário respondido | `CommentCreated` |
| `POST_COMMENT` | Autor do post | `CommentCreated` |
| `COMMENT_MENTION` / `POST_MENTION` | Mencionado | `UserMentioned` |
| `PARTY_RATED` / `RATING_EDITED` | Organizador da festa | `PartyRated` / `RatingEdited` |
| `RATING_REPLY` | Autor da avaliação | `RatingReplied` |
| `PARTY_CHANGED` | Quem marcou "vou" ou favoritou | `PartyScheduleChanged` (local) |
| `PARTY_RESCHEDULED` | idem | `PartyRescheduled` (data) |
| `PARTY_POSTPONED`, `PARTY_CANCELLED`, `PARTY_SUSPENDED`, `PARTY_RESUMED` | idem | eventos de mesmo nome |
| `PARTY_REMOVED` | Organizador (com link) e quem ia ou favoritou (só cópia do título e da data, sem link) | `PartyRemoved` |
| `PARTY_REMINDER` | Quem marcou "vou" | job de lembretes (direto no banco) |
| `NEW_PARTY_AT_VENUE` | Quem segue o local | `PartyPublished` com local cadastrado (também de festa importada nova, sem autor) |
| `ORGANIZER_REQUEST_APPROVED` / `_REJECTED` | Quem pediu (sem o nome do admin) | `OrganizerRequestDecided` |
| `PARTY_CLAIM_APPROVED` / `_REJECTED` | Quem reivindicou | `PartyClaimDecided` |

## Regras de negócio

- `NotificationRecorder` roda depois do commit, de forma assíncrona e em transação própria; falhas vão para o log.
- Ninguém é notificado da própria ação.
- Não há notificação individual entre duas pessoas com bloqueio em qualquer sentido.
- Avisos em massa sobre uma festa chegam a todos que iam ou favoritaram. Se quem recebe foi bloqueado pelo
  autor (um ex-organizador rebaixado), a leitura entrega o aviso sem o autor.
- Ações da importação usam o ator `DomainEvent.SYSTEM` (-1) e chegam sem autor.
- **Na leitura:** `partyId` só vem se quem recebe ainda pode abrir a festa (status público, ou o aviso
  `PARTY_REMOVED` do organizador); o aviso de festa removida para o público já é gravado sem `party_id`. Um ator
  que foi banido ou excluído depois não é mostrado.
- Notificações com mais de 90 dias são apagadas pela limpeza diária.

## Testes

`NotificationMapperTest`. Sem teste: `NotificationRecorder` (lacuna); integração em
`audienceOfARemovedPartyGetsANotificationWithoutALink` e `rescheduledPartyWarnsTheAudienceAndGetsANewReminder`
(rodados em 29/12/2026, passam).

## Pontos de atenção

- A importação usa os mesmos tipos da edição manual: data nova ou volta de festa adiada → `PARTY_RESCHEDULED`;
  só o local mudou → `PARTY_CHANGED` ([importacao.md](importacao.md)).
