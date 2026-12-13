# Feed (`feed`)

A atividade de quem eu sigo, montada na leitura (fan-out on read), com paginação por cursor.

## Arquitetura

| Camada | Classes |
|---|---|
| Controller | `FeedController` (`GET /feed`) |
| Service | `FeedService` (leitura), `ActivityRecorder` (escrita, consumidor de `DomainEvent`) |
| Repository | `ActivityRepository` |
| Model | `Activity` (`actor_id`, `type`, `party_id`, `ref_id`, `created_at`), `ActivityType` |
| Mapper | `ActivityMapper` |
| DTOs | `FeedResponse{content, nextCursor, hasNext, suggestions}`, `ActivityResponse` |

Tabela `activities` com índices `(actor_id, created_at DESC, id DESC)` e `(created_at)`.

## Endpoint

| Método | Rota | Acesso | Resultado |
|---|---|---|---|
| GET | `/feed?cursor=&size=` | Auth | `size` padrão 20, entre 1 e 50; 400 `invalid-cursor` |

## Escrita (`ActivityRecorder`)

Roda depois do commit, de forma assíncrona e em transação própria; uma falha é só registrada no log.

| Evento | Atividade |
|---|---|
| `PartyPublished` | PARTY_CREATED (grava) |
| `PartyLiked` / `PartyUnliked` | PARTY_LIKED (grava / apaga) |
| `PartyRated` / `PartyRatingRemoved` | PARTY_RATED (grava / apaga) |
| `CommentCreated` / `CommentRemoved` / `CommentRestored` | PARTY_COMMENTED (grava / apaga / recria com a data original) |
| `PostCreated` / `PostRemoved` / `PostRestored` | POST_CREATED (grava / apaga / recria com a data original) |
| `AttendingMarked` / `AttendingRemoved` | ATTENDING (grava / apaga) |

Os demais eventos só geram notificações. Favoritos não entram no feed (são particulares). Eventos do sistema
(ator `DomainEvent.SYSTEM`, a importação) são ignorados: não há um usuário autor.

## Leitura (`FeedService`)

- Atividades de quem eu sigo, das mais recentes para as mais antigas, por `(created_at, id)`. O cursor é
  `base64url("<instante>|<id>")`.
- Ignora festas em rascunho ou removidas e atores excluídos ou banidos.
- Ignora o "vou" (ATTENDING) de quem escolheu `attendanceVisibility = NOBODY`. O filtro é na leitura, então
  mudar a preferência vale também para as atividades antigas. Com FOLLOWERS e EVERYONE nada muda, porque o
  feed só mostra quem eu sigo.
- O bloqueio desfaz os follows, então o conteúdo de quem foi bloqueado não chega ao feed.
- Se a primeira página vem vazia, `suggestions` traz até 10 festas em alta na cidade do usuário, ou de qualquer
  lugar se a cidade não tiver nenhuma.
- Atividades com mais de 90 dias são apagadas pela limpeza diária ([festas.md](festas.md), jobs).

## Testes

`ActivityRecorderTest` (eventos do sistema fora do feed). A consulta é validada pelo `ContextSmokeTest`
(JPQL). Lacuna: cursor e sugestões.

## Pontos de atenção

- O feed degrada para quem segue muita gente; a evolução é gravar o feed na escrita (fan-out on write).
- Festas importadas não geram PARTY_CREATED (não há autor), mas avisam quem segue o local.
