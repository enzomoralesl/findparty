# Festas (`party`)

O centro do sistema: cadastro e ciclo de vida das festas, visibilidade, busca, séries, reivindicação de festas
importadas e os jobs de manutenção.

## Arquitetura

| Camada | Classes |
|---|---|
| Controller | `PartyController` (`/parties/**`, `/genres`), `AdminPartyClaimController` (`/admin/party-claims`), `MeController` (`/users/me/parties`), `UserController` (`/users/{username}/parties`) |
| Service | `PartyService` (CRUD e transições), `PartyLookup` (visibilidade por status), `PartySearchService` (busca e listagens), `DateRanges` ("hoje" e "fim de semana"), `PartyClaimService`, `OrganizerPartiesService` (efeito do estado da conta do organizador), `PartyMaintenanceService` (jobs) |
| Políticas | `OrganizerPolicy` (quem gere), `ContentVisibilityPolicy` (se o organizador aparece), `AccountStatePolicy` |
| Repository | `PartyRepository` (contadores atômicos, transições em lote, trending, médias), `PartySearchRepository` + `PartySearchRepositoryImpl` + `PartySearchCriteria` (SQL nativo da busca), `PartyClaimRepository`, `GenreRepository`, `GenreMappingRepository` |
| Model | `Party`, `PartyStatus`, `PartyOrigin` (MANUAL, IMPORTADA), `PriceType` (FREE, PAID, UNKNOWN), `AgeRating` (LIVRE, CATORZE, DEZESSEIS, DEZOITO, NAO_INFORMADA), `Genre`, `GenreMapping`, `PartyClaim`, `PartyClaimStatus` |
| Mapper | `PartyMapper` (inclui `stale` e a média) |
| Scheduler | `PartyMaintenanceScheduler` |

Tabelas: `parties`, `party_genres`, `party_images` (posição 0 é a capa; chave do storage ou URL externa),
`party_lineup`, `genres` (seed na V2), `genre_mappings`, `party_claims`. Índices principais: GIST em
`location::geography` (raio) e em `location` (área do mapa), GIN de trigramas em `search_text`, único
parcial em `(provider, external_id)`.

**Cópia do local:** a festa pode apontar para um `venue`, mas sempre guarda nome, endereço, cidade, cidade
normalizada e coordenadas; é o que as buscas usam. `search_text` (título, local, cidade, line-up e descrição,
minúsculo e sem acento) é refeito em código (`Party.refreshSearchText`) a cada criação, edição e sincronização.

**Contadores denormalizados:** `like_count`, `favorite_count`, `going_count`, `rating_count`, `rating_sum`,
`trending_score`. Na entidade são `insertable = false, updatable = false`; mudam por `UPDATE ... + :delta`.

## Endpoints

| Método | Rota | Acesso | Notas |
|---|---|---|---|
| GET | `/parties` | Pub | Busca; ver "Busca" abaixo |
| GET | `/parties/today` · `/this-weekend` | Pub | Exigem `city`, `lat`/`lng` ou a área do mapa (400 `location-required`) |
| GET | `/parties/trending` | Pub | Por `trending_score`, só festas com pontuação |
| GET | `/parties/{id}` | Pub | `PartyResponse`; com login traz `viewer{liked, favorited, attendance, myRating, myRatingText, canEdit, canMarkGoing, canMarkAttended, canRate}` |
| GET | `/parties/{id}/series` | Pub | Datas da série (publicadas, adiadas, encerradas, canceladas) |
| POST | `/parties` | Org | 201 + Location |
| PATCH | `/parties/{id}` | Dono/Adm | Campos nulos são ignorados |
| POST | `/parties/{id}/publish` | Dono/Adm | 409 se não é rascunho; 422 `party-in-past` |
| POST | `/parties/{id}/postpone` | Dono/Adm | Body opcional `{reason}` |
| POST | `/parties/{id}/reschedule` | Dono/Adm | `{startsAt, endsAt}`; só ADIADA |
| POST | `/parties/{id}/cancel` | Dono/Adm | Body opcional `{reason}` |
| POST | `/parties/{id}/repeat` | Dono/Adm | `{frequency, occurrences 1–12, publish?}` → 201 lista; 409 `not-repeatable` para importada sem organizador |
| POST | `/parties/{id}/claims` | Org | 201; 409 `not-claimable`/`claim-pending` |
| DELETE | `/parties/{id}` | Dono/Adm | Só rascunho (409 `not-a-draft`) |
| GET | `/genres` | Pub | |
| GET | `/users/me/parties` | Auth | Festas que organizo, inclusive rascunhos |
| GET | `/users/{username}/parties?when=upcoming\|past` | Pub | Festas públicas do organizador |
| GET | `/admin/party-claims?status=` | Adm | Padrão PENDING, mais antigas primeiro |
| POST | `/admin/party-claims/{id}/approve` · `/reject` | Adm | 409 `already-decided`, `not-claimable`, `account-not-active`, `organizer-role-required` |

"Dono" é o dono que **ainda tem o papel ORGANIZER**; o rebaixado recebe 403 `organizer-role-required`.

## Ciclo de vida

```mermaid
stateDiagram-v2
    [*] --> RASCUNHO: create
    [*] --> PUBLICADA: create(publish=true) / importação
    RASCUNHO --> PUBLICADA: publish
    RASCUNHO --> [*]: delete (físico)
    PUBLICADA --> ADIADA: postpone
    ADIADA --> PUBLICADA: reschedule
    PUBLICADA --> CANCELADA: cancel
    ADIADA --> CANCELADA: cancel
    SUSPENSA --> CANCELADA: cancel / exclusão da conta
    PUBLICADA --> SUSPENSA: organizador banido
    ADIADA --> SUSPENSA: organizador banido
    SUSPENSA --> PUBLICADA: organizador reativado (volta ao status anterior)
    PUBLICADA --> ENCERRADA: job (término passou)
    PUBLICADA --> REMOVIDA: moderação
```

Qualquer status pode ir para REMOVIDA por decisão de denúncia. Transição inválida → 409 `invalid-transition`.

| Status | Quem vê (`PartyLookup`) | Busca | Interações |
|---|---|---|---|
| RASCUNHO | Dono e ADMIN; demais 404 | não | não |
| PUBLICADA | todos | sim | sim |
| ADIADA | todos (pelo link) | não | sim; aceita "vou" |
| SUSPENSA, CANCELADA, ENCERRADA | todos, com o status visível | não | sim (com as regras de cada uma) |
| REMOVIDA | Dono e ADMIN; demais **410** `party-removed`, sem o motivo | não | não |

`requirePublic` (usado pelas interações) recusa rascunho (404) e removida (410) para qualquer um.

## Regras de negócio

**Criar e editar (`PartyService`)**
- Só ORGANIZER ou ADMIN cria. Datas: `endsAt > startsAt`, no máximo 72h, início no futuro (ADMIN pode criar no
  passado; na edição, um início inalterado pode estar no passado, para estender uma festa em andamento).
- Fuso: `timezone` válido ou `app.default-timezone`.
- Local: `venueId` **ou** `venueName` + `city` + `latitude` + `longitude`, nunca os dois (400 `venue-conflict`).
- Preço (`pricing` obrigatório): PAID exige `priceMin` e/ou `priceMax`, com o maior valor acima de zero e
  `min <= max`; FREE e UNKNOWN não aceitam valores. No PATCH, mandar um valor sem `pricing` transforma a festa
  em PAID, e mandar só um valor (sem `pricing`) mantém o outro; com `pricing: PAID` e algum valor, os dois são
  substituídos e o que não veio é apagado. Moeda padrão BRL.
- `ticketUrl` vazio no PATCH apaga o link.
- `viewer.canMarkGoing`, `canMarkAttended` e `canRate` dizem o que o estado e os prazos da festa permitem agora
  (`Party.acceptsGoing` e `isWithinWindowAfterEnd`), para o cliente não repetir as regras. Regras da conta (idade,
  conta nova, e-mail não verificado) continuam sendo conferidas só na ação.
- `PartySummaryResponse` traz o `timezone` da festa: o cliente mostra a data no fuso dela, não no do aparelho.
- Classificação etária obrigatória em festa manual (não aceita NAO_INFORMADA).
- 1 a 5 gêneros existentes, até 10 imagens do próprio usuário com upload concluído, até 30 nomes no line-up
  (sem repetição), link de ingresso em https.
- Edição: festa ENCERRADA, CANCELADA, SUSPENSA ou REMOVIDA só por ADMIN (409 `party-closed`); festa ADIADA não
  muda de data pelo PATCH (409 `party-postponed`, use `reschedule`). Editar festa importada liga `sync_locked`.
  Edição por quem não é o dono entra na auditoria.
- Mudar a data de uma festa PUBLICADA publica `PartyRescheduled` (avisa quem ia e libera um novo lembrete);
  mudar só o local publica `PartyScheduleChanged` (`PARTY_CHANGED`).

**Transições**
- Publicar: só rascunho, e só se ainda não terminou.
- Adiar: só PUBLICADA que não terminou. Sai das buscas, mantém as presenças.
- Remarcar: só ADIADA; nova data no futuro, inclusive para ADMIN. Volta a PUBLICADA.
- Cancelar: PUBLICADA, ADIADA ou SUSPENSA; rascunho é excluído, não cancelado. Cancelamento por terceiros é auditado.
- Repetir: de RASCUNHO ou PUBLICADA, cria 1 a 12 cópias no mesmo horário local (semanal, quinzenal, mensal),
  todas com o `series_id` da original. Nascem rascunho; com `publish=true` e a original publicada, nascem
  publicadas e o feed recebe uma entrada só (a da primeira cópia). As cópias são festas MANUAIS do mesmo
  organizador. Festa importada sem organizador não é repetida (409 `not-repeatable`): ela reflete a agenda do
  provedor; depois de reivindicada, pode. Uma original importada com classificação NAO_INFORMADA gera cópias
  com DEZOITO, porque festa manual precisa de classificação.
- Remoção pela moderação: `removeByModeration`, chamado pelo `ReportService` ([denuncias.md](denuncias.md)).

**Estado da conta do organizador (`OrganizerPartiesService`)**
- Banido: PUBLICADA (que não terminou) e ADIADA → SUSPENSA, guardando o status anterior em `suspended_from`.
- Reativado: SUSPENSA → status anterior. Uma festa que terminou durante a suspensão só é encerrada pelo job.
- Conta excluída: PUBLICADA, ADIADA e SUSPENSA → CANCELADA ("Conta do organizador excluída"); rascunhos apagados.
- Rebaixado: nada muda nas festas; passam a ser geridas por ADMIN.

**Detalhe:** o organizador vem como `organizer: null` quando o perfil dele não é visível para quem vê
(banido, excluído, ou bloqueio em qualquer sentido). `stale: true` quando uma festa importada faltou em
`app.sync.stale-after-missed-runs` (3) sincronizações completas seguidas.

**Busca (`PartySearchService` + `PartySearchRepositoryImpl`)**
- SQL nativo montado só com fragmentos fixos e parâmetros nomeados; só festas PUBLICADA. Sem `from`, só
  futuras ou em andamento.
- Filtros: `city` (comparada por `city_normalized`), `from`/`to`, raio (`lat`, `lng`, `radiusKm` padrão 25,
  máximo 100, `ST_DWithin` sobre `geography`, devolve `distanceKm`), área do mapa (`minLat`, `minLng`,
  `maxLat`, `maxLng` juntos e mínimo < máximo, `ST_Intersects`), `genres` (até 10), `priceMax` (gratuitas e
  pagas com menor preço até o valor; preço desconhecido fica de fora), `free=true` (só FREE), `ageRating`,
  `q` (`LIKE` em `search_text` normalizado), `organizer` (username), `venueId`.
- `sort`: `date` (padrão), `popularity` (`like + 2 × favorito + vou`), `rating` (média bayesiana
  `(prior-weight × prior-mean + soma) / (prior-weight + contagem)`, 3,5 e 5; sem avaliação por último),
  `distance` (exige `lat`/`lng`).
- "Hoje" (de agora ao fim do dia local) e "fim de semana" (sexta 18h a domingo 23h59) são calculados no fuso
  de cada festa: uma janela por fuso presente nas festas publicadas.
- "Em alta" vazia na cidade do usuário cai para "em alta" de qualquer lugar (usado pelas sugestões do feed).

**Reivindicação (`PartyClaimService`)**
- Só ORGANIZER ou ADMIN, só festa importada sem organizador (e visível); mensagem de 20 a 1000 caracteres;
  uma pendente por usuário e festa.
- Aprovar exige que o reivindicante esteja ativo e ainda seja organizador; entrega a festa a ele e rejeita as
  outras pendentes da mesma festa (cada uma notificada). Decisão auditada e notificada
  (`PARTY_CLAIM_APPROVED`/`_REJECTED`).

**Jobs (`PartyMaintenanceScheduler` → `PartyMaintenanceService`)**

| Job | Frequência | O que faz |
|---|---|---|
| Encerrar | 10 min | PUBLICADA com término no passado → ENCERRADA |
| Em alta | 15 min | Zera e recalcula `trending_score`: likes 1, "vou" 1,5, favoritos 2, últimos 7 dias, meia-vida de 48h, só PUBLICADA que não terminou |
| Lembrete | 15 min | `PARTY_REMINDER` para quem marcou "vou" em PUBLICADA que começa dentro de `app.attendance.reminder-lead` (24h); um por pessoa, festa e data de início (`attendances.reminded_for`) |
| Limpeza | 04:30 | Atividades e notificações com mais de 90 dias, uso de provedores com mais de 30 dias (os tokens e os uploads órfãos são limpos pelos seus domínios no mesmo horário) |

## Eventos publicados

`PartyPublished`, `PartyRescheduled`, `PartyScheduleChanged`, `PartyPostponed`, `PartyCancelled`,
`PartySuspended`, `PartyResumed`, `PartyRemoved`, `PartyClaimDecided`.

## Testes

`PartyServiceTest`, `PartyLookupTest`, `DateRangesTest`, `PartyControllerTest` (`@WebMvcTest` com segurança);
integração: `PartyFlowIntegrationTest` e casos de `PolicyRulesIntegrationTest` (rodados em 29/12/2026, passam). Sem teste:
`PartySearchService` (só por integração), `PartyClaimService`.

## Pontos de atenção

- Festa adiada não aparece na busca, só pelo link, pela página do organizador, do local e da série.
- `GET /users/{username}/parties` segue a regra do perfil (`ContentVisibilityPolicy.isProfileVisibleTo`):
  conta banida, excluída ou bloqueio em qualquer sentido → 404.
