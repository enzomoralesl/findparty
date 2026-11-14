# FindParty API (backend): plano e estado do projeto

Este é o plano de construção, **atualizado para refletir o código**. A descrição narrativa do sistema está em `docs/ARQUITETURA.md`. Ao mudar o código, atualize os dois.

## 0. Contexto

API REST para descobrir festas na cidade, consumida por um app web e um app mobile. O usuário procura festas, segue outros usuários, curte, favorita, marca presença, avalia, comenta, publica posts e denuncia conteúdo. As festas são cadastradas por organizadores ou importadas de uma API pública de eventos.

**Decisões tomadas com o dono do projeto:**
- Os comentários existem **nos dois lugares**: direto na festa e em **posts** que os usuários publicam sobre uma festa.
- A presença é **autodeclarada**: "vou" antes do término e "fui" depois, sem verificação.
- Para virar ORGANIZER, o usuário **faz uma solicitação e um ADMIN aprova**.
- O pacote base é `com.findparty.api`.

---

## 1. Stack

| Item | Escolha | Observação |
|---|---|---|
| Runtime | Java 25, Spring Boot **4.1.0** (Framework 7, Security 7, Hibernate 7, Jackson 3) | |
| Build | **Maven**, com wrapper (`mvnw` / `mvnw.cmd`, Maven 3.10.0) | Projeto de um módulo, sem lógica de build própria; o `spring-boot-starter-parent` gerencia as versões. |
| Starters | `webmvc`, `data-jpa`, `security`, `oauth2-resource-server`, `validation`, `actuator`, `flyway`, `restclient`, `spring-boot-docker-compose` (dev) | |
| JWT | `NimbusJwtEncoder` / `NimbusJwtDecoder` do Spring Security (HS256) | Sem biblioteca de terceiros. |
| Geo | PostGIS + `hibernate-spatial` + JTS | Coluna `geometry(Point,4326)`; consultas e índice sobre o cast para `geography`. |
| OpenAPI | springdoc-openapi 3.0.3 | |
| Mapper | Classes `@Component` escritas à mão em `mapper/` | MapStruct foi avaliado e descartado: não tinha suporte declarado ao JDK 25 e os mappers dependem de `MediaService`. |
| Rate limiting | Interface `RateLimiter` com duas implementações: Bucket4j 8.22.0 + Caffeine (memória) e contadores no Postgres | Escolha por `app.rate-limit.store`. |
| Retry | `@Retryable` nativo do Spring Framework 7 (`@EnableResilientMethods`) | |
| Trava da importação | Índice único parcial em `sync_runs(provider) WHERE status = 'RUNNING'` | Vale entre instâncias. |
| Storage | Disco local (dev) ou AWS SDK v2 `s3` + `S3Presigner` (prod); MinIO no compose | |
| Testes | JUnit Jupiter, Mockito, AssertJ, `spring-boot-starter-webmvc-test`, `spring-boot-starter-security-test`, Testcontainers 2 (`postgis/postgis`), ArchUnit, H2 (só no `ContextSmokeTest`), JaCoCo | |
| Null safety | JSpecify: `@NullMarked` em cada `package-info.java`, `@Nullable` onde aplicável | |

**Recursos do Java 25 e do Spring 7 em uso:**
- records para DTOs, eventos e propriedades (`AppProperties`);
- `sealed interface` em `DomainEvent` e em `TicketmasterMapper.Result`, com pattern matching em `switch`;
- virtual threads (`spring.threads.virtual.enabled=true`) para requisições, `@Async` e jobs;
- HTTP Service Client: interface `@HttpExchange` (`TicketmasterClient`) criada com `HttpServiceProxyFactory` + `RestClient` em `HttpClientsConfig`;
- Jackson 3.

**Versionamento da API:** prefixo fixo `/api/v1`, aplicado em `WebConfig` a todos os controllers. O versionamento nativo do Spring 7 (`configureApiVersioning`, `@GetMapping(version = ...)`) fica para quando existir uma v2.

---

## 2. Estrutura de pastas (MVC, com subpacotes por domínio)

```
src/main/java/com/findparty/api/
├── FindPartyApplication.java
├── controller/
│   ├── auth/AuthController
│   ├── user/{UserController, MeController, OrganizerRequestController}
│   ├── follow/FollowController
│   ├── feed/FeedController
│   ├── party/PartyController                    (CRUD, busca, listagens especiais, gêneros)
│   ├── interaction/PartyInteractionController   (like, favorito, presença, participantes)
│   ├── rating/RatingController
│   ├── post/PostController
│   ├── comment/CommentController
│   ├── media/{UploadController, LocalFileController (só storage local, fora do prefixo /api/v1)}
│   ├── report/ReportController
│   └── admin/{AdminUserController, AdminSyncController, AdminReportController}
├── service/
│   ├── auth/{AuthService, RefreshTokenService}
│   ├── user/{UserService, OrganizerRequestService, CurrentUserService}
│   ├── follow/FollowService
│   ├── feed/{FeedService, ActivityRecorder}
│   ├── party/{PartyService, PartySearchService, PartyMaintenanceService, PartyLookup, DateRanges}
│   ├── interaction/{PartyLikeService, FavoriteService, AttendanceService}
│   ├── rating/RatingService
│   ├── post/PostService
│   ├── comment/CommentService
│   ├── media/{StorageService, LocalStorageService, S3StorageService, MediaService, MediaCleanupService}
│   ├── sync/{PartySyncService, PartyUpsertService, SyncRunService, SyncJobRunner, SyncMetrics}
│   ├── report/ReportService
│   └── event/DomainEvent                        (sealed interface com um record por evento)
├── repository/
│   ├── user/{UserRepository, OrganizerRequestRepository, RefreshTokenRepository}
│   ├── follow/FollowRepository
│   ├── party/{PartyRepository, PartySearchRepository, PartySearchRepositoryImpl, PartySearchCriteria, GenreRepository, GenreMappingRepository}
│   ├── interaction/{PartyLikeRepository, FavoriteRepository, AttendanceRepository}
│   ├── rating/RatingRepository
│   ├── post/PostRepository
│   ├── comment/CommentRepository
│   ├── feed/ActivityRepository
│   ├── sync/{SyncRunRepository, SyncRunErrorRepository}
│   ├── media/MediaReferenceRepository
│   ├── ratelimit/RateLimitRepository
│   └── report/ReportRepository
├── model/
│   ├── common/BaseEntity                        (id, createdAt, updatedAt, version)
│   ├── user/{User, Role, OrganizerRequest, OrganizerRequestStatus, RefreshToken}
│   ├── follow/Follow
│   ├── party/{Party, PartyStatus, PartyOrigin, AgeRating, Genre, GenreMapping}
│   ├── interaction/{PartyLike, Favorite, Attendance, AttendanceStatus}
│   ├── rating/Rating
│   ├── post/Post
│   ├── comment/Comment
│   ├── feed/{Activity, ActivityType}
│   ├── sync/{SyncRun, SyncRunError, SyncRunStatus, SyncTrigger}
│   └── report/{Report, ReportTargetType, ReportReason, ReportStatus}
├── dto/
│   ├── request/   auth, user, party, attendance, rating, post, comment, media, report, admin
│   └── response/  common/{PageResponse, CursorPageResponse}, auth, user, party, rating, post, comment, feed, media, sync, report
├── mapper/        UserMapper, PartyMapper, RatingMapper, PostMapper, CommentMapper, ActivityMapper, SyncRunMapper, ReportMapper
├── security/      JwtTokenService, JwtAuthConverter, AuthenticatedUser, CurrentUser, ResourceAuthorization,
│                  AdminAccessInterceptor, ProblemResponseWriter,
│                  ratelimit/{RateLimitFilter, RateLimitPolicy, RateLimiter, InMemoryRateLimiter, PostgresRateLimiter}
├── config/        AppProperties, CoreConfig (Clock, @EnableAsync, @EnableScheduling, @EnableResilientMethods),
│                  SecurityConfig (inclui CORS), WebConfig, OpenApiConfig, HttpClientsConfig, AdminBootstrap
├── exception/     ApiException (base), NotFoundException, ConflictException, ForbiddenActionException, BusinessRuleException,
│                  BadRequestException, UnauthorizedException, ExternalProviderException, GlobalExceptionHandler
├── integration/events/
│   ├── EventProvider, EventQuery, ExternalEvent, ProviderPage
│   └── ticketmaster/{TicketmasterClient, TicketmasterEventProvider, TicketmasterMapper, TicketmasterDtos}
├── scheduler/     PartySyncScheduler, PartyMaintenanceScheduler, RateLimitCleanupScheduler
└── util/          GeoUtils, TextUtils

src/main/resources/
├── application.yml, application-dev.yml, application-prod.yml
└── db/migration/  V1__extensions_and_users, V2__parties, V3__interactions, V4__posts_comments, V5__social, V6__sync, V7__rate_limit, V8__reports

src/test/java/com/findparty/api/   espelha as camadas; support/TestFixtures; integration/ com os testes Testcontainers
src/test/resources/application-test.yml
compose.yaml (PostGIS + MinIO) · Dockerfile · mvnw, mvnw.cmd · .github/workflows/ci.yml · docs/{ARQUITETURA.md, http/flow.http}
.claude/agents/findparty-maintainer.md   agente do Claude Code para manter código, testes e documentação em sincronia
```

**Regras de camada** (verificadas pelo `ArchitectureTest`):
- O controller valida a entrada (`@Valid`) e delega a um service. Não usa repository nem entidade e só devolve DTOs.
- O service é transacional, aplica as regras de negócio e devolve DTOs. As entidades não saem dele.
- DTOs não referenciam entidades (enums do domínio são permitidos).
- **Records de request não usam tipos primitivos** (`boolean`, `int`): o Jackson 3 rejeita o JSON quando o campo falta. Use `@Nullable Boolean` / `Integer`.

---

## 3. Modelo de dados (PostgreSQL + PostGIS)

Convenções:
- PK `bigint` identity. `users`, `parties`, `posts` e `comments` têm também `public_id uuid`, que é o id exposto na API.
- `created_at` / `updated_at timestamptz` e `version` (optimistic locking) nas tabelas mutáveis. Instantes em UTC.
- Cada festa guarda o seu `timezone`.

| Tabela | Colunas principais | Constraints / índices |
|---|---|---|
| `users` | public_id, name, username, email, password_hash, city, photo_key?, bio?, role, enabled, deleted_at? | únicos parciais em `lower(username)` e `lower(email)` `WHERE deleted_at IS NULL`; índice em `city` |
| `organizer_requests` | user_id, message, status, decided_by?, decided_at?, decision_note? | único parcial `(user_id) WHERE status = 'PENDING'`; índice `(status, created_at)` |
| `refresh_tokens` | user_id, token_hash (SHA-256), family_id, expires_at, revoked_at?, replaced_by_id?, user_agent, ip | `UNIQUE (token_hash)`; índices em `user_id`, `family_id` e `expires_at` |
| `follows` | id, follower_id, followee_id, created_at | `UNIQUE (follower_id, followee_id)`, `CHECK (follower_id <> followee_id)`; índices por seguidor e por seguido |
| `parties` | public_id, title, description, starts_at, ends_at, timezone, venue_name, address, city, city_normalized, **location geometry(Point,4326)**, price_min?, price_max?, currency, age_rating (LIVRE, CATORZE, DEZESSEIS, DEZOITO), ticket_url?, organizer_id?, status, cancel_reason?, **origin** (MANUAL, IMPORTADA), **provider?**, external_id?, external_url?, last_synced_at?, missed_syncs, sync_locked, like_count, favorite_count, going_count, rating_count, rating_sum, trending_score | checks de datas e de preço; check de que festa IMPORTADA tem `provider` e `external_id`; **único parcial `(provider, external_id)`**; **GIST em `(location::geography)`**; índices por `(city_normalized, starts_at)`, por início e fim das publicadas, por `trending_score` e por organizador |
| `genres`, `party_genres`, `genre_mappings` | gêneros (seed em V2), relação com a festa e de-para `(provider, external_name) → genre` | |
| `party_images` | party_id, position, image_ref (chave do storage ou URL externa) | PK `(party_id, position)`; posição 0 é a capa |
| `party_likes`, `favorites` | id, user_id, party_id, created_at | `UNIQUE (user_id, party_id)`; índice `(party_id, created_at)` |
| `attendances` | user_id, party_id, status (GOING, ATTENDED), going_at?, attended_at? | `UNIQUE (user_id, party_id)` |
| `ratings` | user_id, party_id, score, text? | `UNIQUE (user_id, party_id)`, `CHECK (score BETWEEN 1 AND 5)` |
| `posts`, `post_images` | public_id, author_id, party_id, text, comment_count, edited_at?, deleted_at?, hidden_by_reports | |
| `comments` | public_id, author_id, party_id?, post_id?, parent_id?, text, reply_count, edited_at?, deleted_at?, deleted_by_moderator, hidden_by_reports | `CHECK` de exatamente um alvo (festa ou post) |
| `activities` | actor_id, type, party_id, ref_id?, created_at | índices `(actor_id, created_at DESC, id DESC)` e `(created_at)` |
| `sync_runs`, `sync_run_errors` | provider, trigger_type, triggered_by?, cities, status, started_at, finished_at?, contadores, error_message? | único parcial `(provider) WHERE status = 'RUNNING'` |
| `rate_limit_counters` | bucket_key, window_start, hits | tabela UNLOGGED; PK `(bucket_key, window_start)` |
| `reports` | reporter_id, target_type (PARTY, COMMENT, POST), target_public_id, target_owner_id?, reason, details?, status (OPEN, RESOLVED, DISMISSED), resolved_by?, resolved_at?, resolution_note? | `UNIQUE (reporter_id, target_type, target_public_id)`; índices `(status, created_at)` e do alvo com denúncia aberta |

**Decisões do modelo:**
- **Contadores denormalizados** na festa são atualizados com `UPDATE ... SET x = x + :delta` atômico, na mesma transação. Na entidade `Party` eles são `insertable = false, updatable = false`. A média é `rating_sum / rating_count`, calculada em código, e "gratuita" é `price_max` nulo ou zero.
- **Contadores do perfil** (seguidores, seguindo, favoritos, avaliações) são `count(*)`.
- **Soft delete do usuário:** preenche `deleted_at`, anonimiza nome, e-mail e username (`deleted_<id>`), revoga os refresh tokens e remove os follows. As consultas filtram `deleted_at` explicitamente.
- **Rascunho de festa** é excluído fisicamente (não tem interações). Festa publicada só é cancelada.
- **Feed calculado na leitura** (fan-out on read), com paginação por cursor `(created_at, id)`.

---

## 4. Endpoints (prefixo `/api/v1`, JSON)

Acesso: **Pub** = anônimo, **Auth** = autenticado, **Org** = ORGANIZER ou ADMIN, **Dono** = autor ou dono do recurso, **Adm** = ADMIN.
Paginação: `?page=0&size=20` (máximo 100), resposta `PageResponse{content, page, size, totalElements, totalPages, first, last}`. O feed usa `CursorPageResponse{content, nextCursor, hasNext}`.

### Auth — `AuthController`
| Método | Rota | Acesso | Request → Response | Status |
|---|---|---|---|---|
| POST | /auth/register | Pub | RegisterRequest → UserProfileResponse | 201, 400, 409 |
| POST | /auth/login | Pub | LoginRequest{login, password} → TokenResponse{accessToken, tokenType, expiresIn, refreshToken, refreshExpiresIn} | 200, 401, 429 |
| POST | /auth/refresh | Pub | RefreshRequest → TokenResponse (rotação) | 200, 401 |
| POST | /auth/logout | Auth | RefreshRequest | 204 |
| POST | /auth/logout-all | Auth | — | 204 |

### Usuários — `UserController`, `MeController`, `OrganizerRequestController`
| Método | Rota | Acesso | Notas | Status |
|---|---|---|---|---|
| GET | /users/me | Auth | UserProfileResponse (com e-mail e papel) | 200 |
| PATCH | /users/me | Auth | UpdateProfileRequest; campos nulos são ignorados | 200 |
| PUT | /users/me/password | Auth | revoga os refresh tokens | 204, 400 |
| DELETE | /users/me | Auth | soft delete; exige a senha no body | 204 |
| GET | /users/me/favorites?when=upcoming\|past\|all | Auth | favoritos são privados | 200 |
| GET | /users/me/attendances?status= | Auth | | 200 |
| GET | /users/me/parties | Auth | festas que organizo, inclusive rascunhos | 200 |
| GET | /users/{username} | Pub | PublicProfileResponse com contadores e `followedByMe` | 200, 404 |
| GET | /users/{username}/ratings · /posts | Pub | paginados | 200 |
| POST | /organizer-requests | Auth (USER) | OrganizerRequestCreate | 201, 409, 422 |
| GET | /organizer-requests/me | Auth | última solicitação | 200, 404 |

### Seguir e feed — `FollowController`, `FeedController`
| Método | Rota | Acesso | Notas | Status |
|---|---|---|---|---|
| PUT / DELETE | /users/{username}/follow | Auth | idempotentes | 204, 400 (seguir a si mesmo), 404 |
| GET | /users/{username}/followers · /following | Pub | Page de UserSummary com `followedByMe` | 200 |
| GET | /feed?cursor=&size= | Auth | ActivityResponse{type, actor, party, createdAt}; `size` padrão 20, máximo 50 | 200, 400 (cursor inválido) |

### Festas — `PartyController`
| Método | Rota | Acesso | Notas | Status |
|---|---|---|---|---|
| GET | /parties | Pub | filtros `city, from, to, lat, lng, radiusKm (máx. 100, padrão 25), genres, priceMax, free, ageRating, q`; `sort=date\|popularity\|rating\|distance`; só PUBLICADA; sem `from`, só futuras ou em andamento | 200, 400 |
| GET | /parties/today · /this-weekend | Pub | exigem `city` ou `lat`/`lng` | 200, 400 |
| GET | /parties/trending | Pub | | 200 |
| GET | /parties/{id} | Pub | PartyResponse; com login traz `viewer{liked, favorited, attendance, myRating, canEdit}`; rascunho só para dono e ADMIN | 200, 404 |
| POST | /parties | Org | PartyCreateRequest (`publish` opcional) | 201 + Location, 400, 403 |
| PATCH | /parties/{id} | Dono/Adm | importada: só ADMIN | 200, 403, 409 |
| POST | /parties/{id}/publish · /cancel | Dono/Adm | | 200, 409, 422 |
| DELETE | /parties/{id} | Dono/Adm | só rascunho | 204, 409 |
| GET | /genres | Pub | | 200 |

### Interações, avaliações, posts e comentários
| Método | Rota | Acesso | Notas | Status |
|---|---|---|---|---|
| PUT / DELETE | /parties/{id}/like | Auth | idempotente; `{liked, likeCount}`; rascunho → 404 | 200 |
| PUT / DELETE | /parties/{id}/favorite | Auth | idempotente; `{favorited, favoriteCount}` | 200 |
| PUT | /parties/{id}/attendance | Auth | `{status: GOING\|ATTENDED}` | 200, 409, 422 |
| DELETE | /parties/{id}/attendance | Auth | "fui" com avaliação → 409 | 204, 409 |
| GET | /parties/{id}/attendees?status=GOING | Pub | prioriza quem eu sigo | 200 |
| GET | /parties/{id}/ratings?sort=createdAt\|score | Pub | | 200 |
| PUT | /parties/{id}/ratings/me | Auth | cria (201) ou edita (200) | 201/200, 422 |
| DELETE | /parties/{id}/ratings/me | Auth | | 204 |
| GET / POST | /parties/{id}/posts | Pub / Auth | PostRequest{text ≤ 2000, imageKeys ≤ 4} | 200 / 201 |
| GET / PATCH / DELETE | /posts/{postId} | Pub / Dono / Dono, organizador da festa ou Adm | | 200, 204 |
| GET / POST | /parties/{id}/comments · /posts/{postId}/comments | Pub / Auth | lista só os de topo, com as 2 primeiras respostas; CommentRequest{text ≤ 1000, parentId?} | 200 / 201, 422 |
| GET | /comments/{commentId}/replies | Pub | | 200 |
| PATCH / DELETE | /comments/{commentId} | Dono / Dono, organizador da festa ou Adm | remoção é soft | 200, 204 |

### Upload, denúncias e admin
| Método | Rota | Acesso | Notas | Status |
|---|---|---|---|---|
| POST | /uploads/presign | Auth | `{purpose: AVATAR\|PARTY_IMAGE\|POST_IMAGE, contentType, sizeBytes}` → `{uploadUrl, method, headers, key, expiresAt}` | 201, 400 |
| POST | /reports | Auth | ReportRequest{targetType, targetId, reason, details?} | 201, 400, 404, 409 |
| GET | /admin/reports?status=&targetType= | Adm | fila de moderação | 200 |
| PATCH | /admin/reports/{id} | Adm | `{action: REMOVE_CONTENT\|DISMISS, note?}` | 200, 409 |
| GET | /admin/users?q= | Adm | | 200 |
| PATCH | /admin/users/{id}/role · /status | Adm | | 200 |
| DELETE | /admin/users/{id} | Adm | soft delete | 204 |
| GET | /admin/organizer-requests?status= | Adm | | 200 |
| POST | /admin/organizer-requests/{id}/approve · /reject | Adm | | 200, 409 |
| DELETE | /admin/ratings/{ratingId} | Adm | | 204 |
| POST | /admin/sync-runs | Adm | `{provider?, cities?}`; assíncrono | 202, 400, 409 |
| GET | /admin/sync-runs · /admin/sync-runs/{id} | Adm | histórico e detalhe com erros | 200 |

### Infra
`/actuator/health` e `/actuator/info` públicos; `/actuator/metrics` e `/actuator/prometheus` só para ADMIN (são os quatro endpoints expostos). `/v3/api-docs` e `/swagger-ui.html` abertos em dev e desligados em prod. `PUT /files/upload` e `GET /files/public/**` existem só com storage local.

---

## 5. Regras de negócio (por service)

**AuthService / RefreshTokenService**
- Username aceito com `[A-Za-z0-9._]{3,30}`, gravado em minúsculas; há lista de nomes reservados (`me`, `admin`...). E-mail em minúsculas.
- Senha de 8 a 72 caracteres, BCrypt com custo 12. Login falho sempre devolve o mesmo 401 (`invalid-credentials`).
- Usuário removido ou banido não faz login nem refresh.
- Rotação do refresh token a cada uso; reapresentar um token revogado revoga a família inteira. A busca do token usa lock pessimista.
- Trocar a senha ou o papel (via admin) revoga os refresh tokens.

**CurrentUserService**
- Resolve o usuário do token e confere que a conta está ativa e que **o papel do JWT ainda é o papel no banco**. Se não for, 401 `token-stale` e o cliente renova o token. Em `/admin/**` isso é aplicado pelo `AdminAccessInterceptor`.

**UserService / OrganizerRequestService**
- Unicidade com checagem prévia amigável; a constraint do banco é a fonte da verdade (409).
- `photoKey` precisa ser uma chave do próprio usuário (`public/avatar/{publicId}/...`) com upload concluído.
- Só USER solicita virar organizador; uma solicitação pendente por vez; após rejeição, 7 dias de espera. A aprovação muda o papel na mesma transação e o próximo refresh já traz o novo papel.

**FollowService**
- Não segue a si mesmo (400) nem usuário inexistente (404). `INSERT ... ON CONFLICT DO NOTHING`.

**PartyService / PartyLookup / PartyMaintenanceService**
- `endsAt > startsAt`, duração máxima de 72h, início no futuro (ADMIN pode criar no passado), `priceMin <= priceMax`, link de ingresso em https, 1 a 5 gêneros existentes, até 10 imagens do próprio usuário.
- Estados: RASCUNHO → PUBLICADA → CANCELADA | ENCERRADA. Transição inválida → 409. Rascunho é excluído, não cancelado.
- Festa ENCERRADA ou CANCELADA só é editada por ADMIN. Festa importada só por ADMIN, e a edição liga `sync_locked`.
- Mudar data ou local de festa publicada publica `PartyScheduleChanged` (gancho para notificações futuras).
- `PartyLookup` centraliza a visibilidade: rascunho só existe para o dono e ADMIN; interações nunca valem para rascunho.
- Jobs: encerrar festas a cada 10 min; recalcular `trending_score` a cada 15 min (likes peso 1, "vou" 1,5, favoritos 2, últimos 7 dias, meia-vida de 48h).

**PartySearchService / PartySearchRepositoryImpl**
- SQL nativo montado só com fragmentos fixos e parâmetros nomeados. Raio com `ST_DWithin` e distância com `ST_Distance`, devolvida como `distanceKm`.
- Cidade comparada por `city_normalized` (sem acento e em minúsculas, normalizado em Java por `TextUtils`).
- Popularidade = `like_count + 2 * favorite_count + going_count`. Ordenação por nota só considera festas com 3 ou mais avaliações.
- "Hoje" e "fim de semana" (sexta 18h a domingo 23h59) usam `app.default-timezone` (`DateRanges`).

**PartyLikeService / FavoriteService**
- Idempotentes; o contador só muda se o insert ou o delete afetou uma linha.

**AttendanceService**
- GOING: festa PUBLICADA e antes do término. ATTENDED: depois do término, até `app.attendance.attended-window` (30 dias), sem exigir GOING; não vale para festa cancelada.
- GOING existente vira ATTENDED e `going_count` diminui. Remover ATTENDED com avaliação → 409.

**RatingService**
- Exige festa terminada, não cancelada, e ATTENDED. Upsert por `(user, party)`; ajusta `rating_sum` e `rating_count` pelo delta.

**PostService / CommentService**
- Post e comentário não valem para rascunho; post não vale para festa cancelada.
- `parentId` precisa ser um comentário de topo do mesmo alvo e não removido (422).
- Remoção é soft. Comentário removido aparece como "[removido]", sem autor, e as respostas continuam.

**ReportService**
- Uma denúncia por usuário e alvo; não se denuncia o próprio conteúdo; o alvo precisa estar visível.
- Comentário ou post com `app.reports.auto-hide-threshold` (5) denúncias abertas é ocultado. Festas nunca são ocultadas automaticamente.
- A decisão fecha todas as denúncias abertas do alvo: REMOVE_CONTENT remove o comentário ou post, ou cancela a festa publicada; DISMISS restaura o que foi ocultado automaticamente.

**FeedService / ActivityRecorder**
- Os services publicam `DomainEvent`; o `ActivityRecorder` grava após o commit, de forma assíncrona. Desfazer a ação apaga a atividade.
- O feed ignora festas em rascunho e atores removidos. Atividades com mais de 90 dias são apagadas.

**MediaService / StorageService / MediaCleanupService**
- Presign aceita jpeg, png e webp; 5 MB para avatar e 10 MB para as demais. Chave `public/{purpose}/{userPublicId}/{uuid}.{ext}`; a URL expira em 10 min.
- Em dev, `LocalStorageService` simula a URL assinada com HMAC e serve `/files/public/**`.
- A limpeza diária apaga arquivos com mais de `app.storage.orphan-retention` (24h) sem referência em `users.photo_key`, `party_images` ou `post_images`.

---

## 6. Segurança

- **Access token:** JWT HS256, 15 min. Claims: `sub` (public_id), `username`, `role`, `iss`, `iat`, `exp`, `jti`. O segredo (`app.jwt.secret`) precisa ter pelo menos 32 bytes.
- **Refresh token:** valor aleatório de 256 bits, 30 dias; o banco guarda só o hash SHA-256. Entregue no body para web e mobile.
- **SecurityFilterChain:** stateless, CSRF desligado, CORS por `app.cors.allowed-origins`. GETs públicos liberados por rota; `/admin/**` exige ADMIN; o resto exige login. `@PreAuthorize` na criação de festa e nos controllers de admin.
- **Autorização por dono** nos services, via `ResourceAuthorization`.
- **Rate limit** (`RateLimitFilter`, depois da autenticação): login 10/min por IP, cadastro 10/h por IP, refresh 30/min por IP, presign 20/min, denúncias 20/h e demais escritas 60/min por usuário. Resposta 429 com `Retry-After`. `app.rate-limit.store=memory` (uma instância) ou `postgres` (várias; padrão em prod; libera a requisição se o banco falhar).
- Erros de autenticação e autorização também saem como Problem Details. DTOs com senha ou token mascaram o `toString`. `server.forward-headers-strategy=framework` para o IP correto atrás de proxy.

---

## 7. Integração com APIs de eventos

| API | Cobertura no Brasil | Acesso | Conclusão |
|---|---|---|---|
| **Ticketmaster Discovery v2** | a medir com `countryCode=BR` | chave gratuita; 5.000 chamadas/dia, 5 req/s | **Adotada como primeiro provedor.** Os termos exigem atribuição e limitam cache. |
| Sympla | boa | token de produtor | só eventos da própria conta; possível integração futura por organizador |
| Eventbrite | boa | busca pública descontinuada | descartada |
| PredictHQ | global | paga | alternativa se a Ticketmaster for fraca no Brasil |

**Desenho:**
```
PartySyncScheduler (app.sync.cron) ──┐
AdminSyncController (POST) ──────────┴→ PartySyncService
      ├─ SyncRunService.start()      linha RUNNING em sync_runs (o índice único impede execução simultânea → 409)
      ├─ para cada cidade de app.sync.cities:
      │     EventProvider.fetch(EventQuery, página) → ProviderPage
      │     para cada evento: PartyUpsertService.upsert()   (transação própria)
      │     PartyUpsertService.markMissing()                 (conta festas que não vieram)
      └─ SyncRunService.finish() + SyncMetrics.recordRun()
EventProvider ← TicketmasterEventProvider ← TicketmasterClient (@HttpExchange GET /discovery/v2/events.json)
```
- `EventProvider`: `id()`, `isEnabled()`, `fetch(query, page)`. Os providers são injetados como `List<EventProvider>`.
- **Mapeamento** (`TicketmasterMapper`): id, nome, `info`/`pleaseNote`, data de início (sem horário assume 22h; sem término assume 6h de duração), fuso, o primeiro local do evento (que precisa ter coordenadas e cidade), faixa de preço, gêneros via `genre_mappings` (sem mapeamento cai em "outros"), até 3 imagens (prefere 16:9; guarda a URL externa), link do ingresso, status `cancelled`. Evento sem nome, local, coordenadas, cidade ou data é ignorado com motivo.
- **Upsert idempotente** em Java, chaveado por `(provider, external_id)`: atualiza se existe, cria se não. Festa com `sync_locked` não é sobrescrita. Evento cancelado no provedor cancela a festa publicada.
- **Volume por execução:** cidades de `app.sync.cities` (hoje São Paulo, Rio de Janeiro e Belo Horizonte), eventos dos próximos `days-ahead` (60) dias, até `pages-per-city` (5) páginas de 100 eventos por cidade.
- **Falhas:** `@Retryable` (até 3 novas tentativas além da primeira, espera exponencial a partir de 1s, com jitter) para 429, 5xx e rede, respeitando `Retry-After` de até 10s; 401/403 abortam; erro de evento vai para `sync_run_errors` e a execução segue (PARTIAL); erro de cidade passa para a próxima. Limite local de 4 req/s e orçamento diário em memória.
- Execução presa em RUNNING por mais de 2h é marcada como FAILED.
- **Métricas:** `findparty.sync.runs`, `findparty.sync.duration`, `findparty.sync.events`, `findparty.sync.last.success`, `findparty.provider.requests`.

---

## 8. Aspectos transversais

- **Erros (RFC 9457):** `ApiException` já carrega um `ProblemDetail` com `type` (`https://findparty.app/problems/<code>`) e `code`. O `GlobalExceptionHandler` trata validação (400 com `errors: [{field, message}]`), violação de integridade e edição concorrente (409), acesso negado (403) e erros do próprio Spring, sempre com `code`. Regra de negócio é 422.
- **Paginação:** `PageResponse.of(page, mapper)`; `@PageableDefault(size = 20)`; `spring.data.web.pageable.max-page-size=100`.
- **Datas** em ISO-8601 (`Instant`), campos em camelCase, ids públicos em UUID.
- **Observabilidade:** Actuator com probes de liveness e readiness, métricas Prometheus, logs estruturados ECS em prod, porta de management separada em prod.
- **Perfis:** `dev` sobe o `compose.yaml` e cria o ADMIN inicial; `prod` lê tudo de variáveis de ambiente (lista no `README.md`).
- **Jobs** (`scheduler/`): encerrar festas, trending, limpeza diária (tokens, atividades, uploads órfãos), importação, limpeza do rate limit.

---

## 9. Testes

| Tipo | Classes | Docker |
|---|---|---|
| Unitários | `AttendanceServiceTest`, `RatingServiceTest`, `CommentServiceTest`, `ReportServiceTest`, `RefreshTokenServiceTest`, `CurrentUserServiceTest`, `MediaCleanupServiceTest`, `ResourceAuthorizationTest`, `PostgresRateLimiterTest`, `DateRangesTest`, `TicketmasterMapperTest` | não |
| Controller | `PartyControllerTest` (`@WebMvcTest` com a cadeia de segurança) | não |
| Contexto | `ContextSmokeTest`: sobe a aplicação inteira com H2 só como conexão (beans, segurança, JPA, JPQL, OpenAPI) | não |
| Arquitetura | `ArchitectureTest` (ArchUnit) | não |
| Integração | base `AbstractIntegrationTest`; `AuthFlowIntegrationTest`, `PartyFlowIntegrationTest`, `SyncIdempotencyIntegrationTest`, `RateLimitRepositoryIntegrationTest` (PostGIS via Testcontainers) | **sim** |

Comandos: `./mvnw verify` roda tudo; `./mvnw test "-Dtest=!*IntegrationTest"` roda só o que não precisa de Docker.

**Lacunas de teste:** cliente HTTP da Ticketmaster (retry, `Retry-After`), contadores sob concorrência, feed com cursor, demais controllers.

---

## 10. Fases

| Fase | Entrega | Estado |
|---|---|---|
| 0. Setup | Maven, compose, perfis, Flyway, Actuator, springdoc, handler de erros, paginação, CI, wrapper | feito |
| 1. Auth e usuários | cadastro, login, refresh, logout, perfil, soft delete, solicitação de organizador | feito |
| 2. Festas | CRUD, estados, busca com filtros e raio, listagens especiais | feito |
| 3. Upload | presign, storage local e S3, limpeza de órfãos | feito |
| 4. Interações | like, favoritos, presença, avaliações, trending | feito |
| 5. Social | follow, posts, comentários, feed | feito |
| 6. Importação | `EventProvider`, Ticketmaster, upsert, scheduler, histórico, métricas | feito; falta medir a cobertura no Brasil |
| 7. Hardening | rate limit distribuído, métricas, perfil prod | feito; faltam revisão de índices com `EXPLAIN` e teste de carga |
| 8. Denúncias | denúncia, fila de moderação, ocultação automática | feito |

**Validação (14/11/2026, JDK 25):** o projeto compila, o jar é gerado e os 63 testes sem Docker passam. **Os testes de integração e a execução com banco real ainda não foram rodados** (a máquina não tinha Docker nem PostgreSQL). Ficam sem validação as migrations Flyway, o SQL nativo com PostGIS, o mapeamento da coluna `geometry`, as imagens do `compose.yaml` e as chamadas reais à Ticketmaster e ao S3. Próximo passo: `./mvnw verify` numa máquina com Docker.

---

## 11. Riscos, limitações e perguntas em aberto

**Riscos**
1. Cobertura da Ticketmaster no Brasil não medida. Se for baixa, entra outro adapter (PredictHQ é pago).
2. Termos de uso da Ticketmaster (atribuição, cache, imagens) precisam de revisão antes de produção.
3. O feed calculado na leitura degrada para quem segue muita gente; a evolução é gravar o feed na escrita.
4. A migration V1 executa `CREATE EXTENSION postgis`; em banco gerenciado o usuário precisa dessa permissão.
5. O wrapper `mvnw` / `mvnw.cmd` foi escrito à mão; para trocar pelos scripts oficiais, `mvn -N wrapper:wrapper`.

**Limitações conhecidas**
- "Hoje" e "fim de semana" usam o fuso padrão da aplicação, não o da cidade.
- O parâmetro `sort` de `/parties` tem o mesmo nome do `sort` da paginação e aparece duplicado no Swagger.
- Comentário removido sem respostas continua listado como "[removido]"; `reply_count` e `comment_count` não diminuem.
- Token expirado em rota pública devolve 401.
- Rate limit de login só por IP, sem limite por conta. Orçamento diário da Ticketmaster em memória, por instância.
- Restaurar conteúdo ocultado por denúncias não recria as atividades do feed.
- Fora do escopo: verificação de e-mail, recuperação de senha, notificações, contas privadas.

**Decisões assumidas (podem mudar)**
- PUT/DELETE idempotentes para follow, like e favorito.
- Janela de 30 dias para "fui"; avaliação sem prazo depois disso.
- Favoritos privados; likes e avaliações públicos.
- Festas importadas sem organizador.
- Access token de 15 min e refresh de 30 dias.

**Perguntas em aberto**
1. No web, o refresh token deve ir em cookie HttpOnly ou continuar no body?
2. Verificação de e-mail e "esqueci minha senha" entram no MVP?
3. Quais cidades a importação cobre no início, e há orçamento para um provedor pago?
4. Contas privadas entram no escopo?
5. Onde a produção vai rodar?
