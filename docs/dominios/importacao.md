# Importação de festas (`sync` + `integration/events`)

Traz festas de APIs públicas de eventos. Hoje há um provedor: a Ticketmaster Discovery API v2.

## Arquitetura

```
PartySyncScheduler (app.sync.cron) ──┐
AdminSyncController (POST) ──────────┴→ PartySyncService
      ├─ SyncRunService.start()      linha RUNNING em sync_runs (índice único impede execução simultânea → 409)
      ├─ para cada cidade de app.sync.cities:
      │     EventProvider.fetch(EventQuery, página) → ProviderPage
      │     para cada evento: PartyUpsertService.upsert()   (transação própria)
      │     PartyUpsertService.markMissing()                 (só se todas as páginas da cidade foram lidas)
      └─ SyncRunService.finish() + SyncMetrics.recordRun()
EventProvider ← TicketmasterEventProvider ← TicketmasterClient (@HttpExchange GET /discovery/v2/events.json)
```

| Camada | Classes |
|---|---|
| Porta | `EventProvider` (`id()`, `isEnabled()`, `fetch(query, page)`), `EventQuery`, `ExternalEvent`, `ProviderPage`, `ProviderBudget` |
| Adapter | `TicketmasterEventProvider` (rate limit, orçamento, retry), `TicketmasterClient` (`@HttpExchange`, criado em `HttpClientsConfig`), `TicketmasterMapper`, `TicketmasterDtos` |
| Service | `PartySyncService` (orquestra), `PartyUpsertService` (upsert idempotente), `SyncRunService` (histórico), `SyncJobRunner` (execução assíncrona), `SyncMetrics`, `DatabaseProviderBudget` |
| Controller | `AdminSyncController` (`/admin/sync-runs`) |
| Scheduler | `PartySyncScheduler` |
| Repository | `SyncRunRepository`, `SyncRunErrorRepository`, `ProviderUsageRepository`; usa `PartyRepository`, `GenreMappingRepository` e `VenueService.upsertImported` |
| Model | `SyncRun`, `SyncRunError`, `SyncRunStatus` (RUNNING, SUCCESS, PARTIAL, FAILED), `SyncTrigger` (SCHEDULED, MANUAL) |

Tabelas: `sync_runs` (único parcial `(provider) WHERE status = 'RUNNING'`), `sync_run_errors`,
`provider_daily_usage` (PK `(provider, usage_date)`), `genre_mappings`.

## Endpoints

| Método | Rota | Acesso | Resultado |
|---|---|---|---|
| POST | `/admin/sync-runs` | Adm | `{provider?, cities?}` → 202, assíncrono e auditado; 400 `no-provider`/`unknown-city`; 409 `sync-running` |
| GET | `/admin/sync-runs` | Adm | Histórico (filtros `provider`, `status`) |
| GET | `/admin/sync-runs/{id}` | Adm | Detalhe com até 200 erros |

## Regras de negócio

**Volume:** cidades de `app.sync.cities` (São Paulo, Rio de Janeiro e Belo Horizonte, cada uma com raio),
eventos dos próximos `days-ahead` (60) dias, até `pages-per-city` (5) páginas de 100 eventos. Agendado por
`app.sync.cron` (a cada 6h) quando `app.sync.enabled=true`; o disparo manual pode escolher provedor e cidades.

**Mapeamento (`TicketmasterMapper`):** nome, `info`/`pleaseNote`, início (sem horário assume 22h; sem término
assume 6h de duração), fuso, o primeiro local com coordenadas e cidade (com o id dele no provedor), faixa de
preço, gêneros via `genre_mappings` (sem mapeamento cai em "outros"; no máximo 5), line-up (`attractions`, sem
repetição, até 30), até 3 imagens (prefere 16:9; guarda a URL externa), link do ingresso, maioridade
(`legalAgeEnforced` → DEZOITO, senão NAO_INFORMADA) e status (`cancelled` → CANCELLED, `postponed` →
POSTPONED, os demais, inclusive `rescheduled`, → ACTIVE). Evento sem nome, local, coordenadas, cidade ou data é
ignorado com motivo.

**Upsert (`PartyUpsertService`)**
- Chave `(provider, external_id)`, com índice único; rodar duas vezes não duplica. Cada evento numa transação
  própria (`REQUIRES_NEW`).
- Festa nova nasce PUBLICADA, origem IMPORTADA, sem organizador.
- Festa com `sync_locked` (editada à mão) não é sobrescrita; só o `last_synced_at` é atualizado.
- Sem faixa de preço → `UNKNOWN` (nunca gratuita); valor máximo zero → FREE.
- Local com id externo cria ou atualiza o `venue` importado e liga a festa a ele.
- Status: CANCELLED cancela a festa publicada ou adiada; POSTPONED adia a publicada; ACTIVE remarca a adiada.
  Uma festa publicada que já terminou é encerrada.
- Avisos (ator `SYSTEM`), com as mesmas regras da edição manual: cancelou → `PartyCancelled`; adiou →
  `PartyPostponed`; voltou de adiada ou mudou a data → `PartyRescheduled` (`PARTY_RESCHEDULED`, e o lembrete
  volta a valer para a nova data); só o local mudou → `PartyScheduleChanged` (`PARTY_CHANGED`).
- Festa nova, publicada e futura, num local do provedor publica `PartyPublished`: quem segue o local recebe
  `NEW_PARTY_AT_VENUE`. Não entra no feed (o `ActivityRecorder` ignora eventos do sistema).

**Festa que some do provedor:** ao fim de uma busca completa da cidade (todas as páginas lidas), as festas
futuras importadas do provedor, no raio da cidade, que não vieram nesta execução têm `missed_syncs`
incrementado. Com `stale-after-missed-runs` (3), o detalhe traz `stale: true`. Nunca é cancelada sozinha.

**Falhas**
- `@Retryable` (Spring Framework 7): até 3 novas tentativas, espera exponencial a partir de 1s com jitter, para
  429, 5xx e erro de rede, respeitando `Retry-After` de até 10s. Exige `@EnableResilientMethods(proxyTargetClass = true)`.
- 401/403 abortam a execução; outros 4xx não são repetidos.
- Erro de evento vai para `sync_run_errors` e a execução segue; erro de cidade passa para a próxima.
- Resultado: FAILED se houve erro e nada foi criado ou atualizado; PARTIAL se houve erro ou falha de evento;
  senão SUCCESS. Execução presa em RUNNING há mais de 2h é marcada FAILED na próxima partida.

**Limites:** `requests-per-second` (4, Bucket4j em memória, por instância) e orçamento diário
`daily-budget` (4.000), contado no banco (`provider_daily_usage`, UPSERT atômico, dia em UTC), que vale entre
instâncias e reinícios. Cada tentativa conta, inclusive os retries.

**Métricas:** `findparty.sync.runs`, `findparty.sync.duration`, `findparty.sync.events{outcome}`,
`findparty.sync.last.success`, `findparty.provider.requests{outcome}`.

## Testes

`PartyUpsertServiceTest`, `TicketmasterMapperTest`, `TicketmasterEventProviderTest` (retry com o `CoreConfig`
real); integração: `SyncIdempotencyIntegrationTest` (rodado em 29/12/2026, passa). Cobertura da Ticketmaster no Brasil ainda
não medida.

## Pontos de atenção

- Festa importada sem organizador não pode ser repetida (409 `not-repeatable`) até ser reivindicada.
- O limite de 4 req/s é por instância; só o orçamento diário é compartilhado.
- Os termos da Ticketmaster (atribuição, cache, imagens) precisam de revisão antes de produção.
