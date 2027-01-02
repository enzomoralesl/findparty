# Interações: like, favorito e presença (`interaction`)

Os sinais que um usuário deixa numa festa: curtir (público), favoritar (particular) e marcar presença
("vou" e "fui", autodeclarados).

## Arquitetura

| Camada | Classes |
|---|---|
| Controller | `PartyInteractionController` (`/parties/{id}/like`, `/favorite`, `/attendance`, `/attendees`), `MeController` (`/users/me/favorites`, `/users/me/attendances`) |
| Service | `PartyLikeService`, `FavoriteService`, `AttendanceService` |
| Políticas | `PartyLookup.requirePublic` (nada em rascunho ou festa removida), `OrganizerPolicy.seesAllAttendees` |
| Repository | `PartyLikeRepository`, `FavoriteRepository`, `AttendanceRepository` (inclui `findVisibleAttendees`) |
| Model | `PartyLike`, `Favorite`, `Attendance`, `AttendanceStatus` (GOING, ATTENDED) |
| DTOs | `AttendanceRequest` → `LikeResponse{liked, likeCount}`, `FavoriteResponse{favorited, favoriteCount}`, `AttendanceResponse` |

Tabelas: `party_likes`, `favorites`, `attendances` (`going_at`, `attended_at`, `reminded_for`), todas com
`UNIQUE (user_id, party_id)`. Contadores na festa: `like_count`, `favorite_count`, `going_count`.

## Endpoints

| Método | Rota | Acesso | Resultado |
|---|---|---|---|
| PUT / DELETE | `/parties/{id}/like` | Auth | 200 `{liked, likeCount}` |
| PUT / DELETE | `/parties/{id}/favorite` | Auth | 200 `{favorited, favoriteCount}` |
| PUT | `/parties/{id}/attendance` | Auth | `{status: GOING\|ATTENDED}` → 200; 409; 422 |
| DELETE | `/parties/{id}/attendance` | Auth | 204; 409 `has-rating` |
| GET | `/parties/{id}/attendees?status=GOING` | Auth | Page de `UserSummary` |
| GET | `/users/me/favorites?when=upcoming\|past\|all` | Auth | |
| GET | `/users/me/attendances?status=&when=upcoming\|past\|all` | Auth | `upcoming`: a mais próxima primeiro, com as adiadas; `past`: a mais recente primeiro; `all` (padrão): pela data em que a presença foi marcada; outro valor → 400 `invalid-filter` |

Rascunho → 404 e festa removida → 410 em todas as interações.

## Regras de negócio

**Like e favorito**
- Idempotentes; o contador só muda quando a linha foi inserida ou removida.
- O like é público: aparece no feed de quem me segue (`PartyLiked`/`PartyUnliked`). O favorito é uma lista
  particular, pesa o dobro na popularidade e no "em alta", e faz o usuário receber os avisos de mudança da festa.

**"Vou" (GOING)**
- Festa PUBLICADA que não terminou, ou ADIADA (senão 422 `cannot-mark-going`). Repetir não faz nada; quem já
  marcou "fui" recebe 409 `already-attended`.
- Classificação etária como **salvaguarda** (decisão 1 do dono do projeto): barra com 422 `age-restricted` quem
  tem, na data da festa, menos que a idade exigida. Com `app.signup.min-age` em 18 (padrão) ninguém é barrado;
  só faz efeito com a idade mínima de cadastro abaixo de 18. Sem data de nascimento conhecida, não barra.
- Publica `AttendingMarked` (feed) e soma em `going_count`.

**"Fui" (ATTENDED)**
- Depois do término, até `app.attendance.attended-window` (30 dias); nunca em festa CANCELADA, ADIADA ou
  SUSPENSA (422 `party-did-not-happen`, `party-not-ended`, `attendance-window-closed`).
- Exige ter marcado "vou" antes do início, **ou** conta com pelo menos `app.attendance.min-account-age`
  (3 dias); senão 422 `account-too-new`. Dificulta criar conta só para avaliar.
- Um "vou" existente vira "fui" e `going_count` diminui.

**Remover presença:** idempotente; "fui" com avaliação → 409 `has-rating`. Remover "vou" apaga a atividade
do feed.

**Lista de participantes**
- Exige login. Contas banidas e excluídas não aparecem, nem quem tem bloqueio com quem vê, em qualquer sentido.
- Cada pessoa aparece conforme o `attendanceVisibility`: EVERYONE (qualquer logado, se a conta for aberta),
  FOLLOWERS (padrão, só quem a segue) ou NOBODY. Conta privada aparece no máximo para os seguidores. A
  própria pessoa sempre se vê.
- Quem gere a festa (`OrganizerPolicy`) e ADMIN veem todos. Quem eu sigo aparece primeiro.

## Testes

`AttendanceServiceTest`; integração: `AgeRatingIntegrationTest` (min-age 16). Sem teste: like e favorito
sob concorrência.

## Pontos de atenção

- O `attendanceVisibility` também vale para o feed: o "vou" de quem escolheu NOBODY não aparece para os
  seguidores ([feed.md](feed.md)).
