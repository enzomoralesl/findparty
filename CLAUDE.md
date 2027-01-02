# FindParty API (backend): plano e estado do projeto

Este é o plano de construção, **atualizado para refletir o código**. A descrição narrativa do sistema está em `docs/ARQUITETURA.md`. Ao mudar o código, atualize os dois.

## 0. Contexto

API REST para descobrir festas na cidade, consumida por um app web e um app mobile. O usuário procura festas, segue pessoas e locais, curte, favorita, marca presença, avalia, comenta, publica posts, denuncia conteúdo e recebe notificações. As festas são cadastradas por organizadores ou importadas de uma API pública de eventos.

**Decisões tomadas com o dono do projeto:**
- Os comentários existem **nos dois lugares**: direto na festa e em **posts** que os usuários publicam sobre uma festa.
- A presença é **autodeclarada**: "vou" antes do término e "fui" depois, sem verificação.
- Para virar ORGANIZER, o usuário **faz uma solicitação e um ADMIN aprova**.
- O pacote base é `com.findparty.api`.
- **Contas privadas** no modelo do Instagram: seguir uma conta privada vira um pedido que o dono aceita ou recusa.
- **Bloqueio só entre usuários comuns:** organizador e ADMIN não bloqueiam ninguém e não podem ser bloqueados. Entre duas pessoas que se bloquearam, o perfil de uma não existe para a outra, nos dois sentidos.
- **Menções** (`@username`) em comentários e posts; quem se bloqueou não se menciona.
- **Regras de permissão e visibilidade ficam centralizadas** em classes de política em `security/` (`OrganizerPolicy`, `AccountStatePolicy`, `BlockPolicy`, `ContentVisibilityPolicy`, `ContentModerationPolicy`). Controllers e services consultam essas políticas e não reimplementam as regras. As decisões que elas aplicam estão na seção 5.1.

---

## 1. Stack

| Item | Escolha | Observação |
|---|---|---|
| Runtime | Java 25, Spring Boot **4.1.0** (Framework 7, Security 7, Hibernate 7, Jackson 3) | |
| Build | **Maven**, com wrapper (`mvnw` / `mvnw.cmd`, Maven 3.10.0) | Projeto de um módulo, sem lógica de build própria; o `spring-boot-starter-parent` gerencia as versões. `spring-boot:run` ativa o perfil `dev` (`spring-boot.run.profiles` no `pom.xml`). |
| Starters | `webmvc`, `data-jpa`, `security`, `oauth2-resource-server`, `validation`, `actuator`, `flyway`, `restclient`, `mail`, `spring-boot-docker-compose` (dev) | |
| JWT | `NimbusJwtEncoder` / `NimbusJwtDecoder` do Spring Security (HS256) | Sem biblioteca de terceiros. |
| Geo | PostGIS + `hibernate-spatial` + JTS | Coluna `geometry(Point,4326)`; raio sobre o cast para `geography`, área do mapa sobre a geometria. |
| Busca por texto | Extensão `pg_trgm` | Índices GIN de trigramas em `parties.search_text`, `users` (nome e username) e `venues.name`. |
| OpenAPI | springdoc-openapi 3.0.3 | |
| Mapper | Classes `@Component` escritas à mão em `mapper/` | MapStruct foi avaliado e descartado: não tinha suporte declarado ao JDK 25 e os mappers dependem de `MediaService`. |
| Rate limiting | Interface `RateLimiter` com duas implementações: Bucket4j 8.22.0 + Caffeine (memória) e contadores no Postgres | Escolha por `app.rate-limit.store`. |
| Retry | `@Retryable` nativo do Spring Framework 7, com `@EnableResilientMethods(proxyTargetClass = true)` | O proxy por classe é necessário: a anotação fica no método da implementação, e com proxy por interface ela seria ignorada. |
| E-mail | `MailService` com duas implementações: `LoggingMailService` (escreve no log) e `SmtpMailService` (`JavaMailSender`) | Escolha por `app.mail.mode` (`log` ou `smtp`). |
| Trava da importação | Índice único parcial em `sync_runs(provider) WHERE status = 'RUNNING'` | Vale entre instâncias. |
| Storage | Disco local (dev) ou AWS SDK v2 `s3` + `S3Presigner` (prod) | O `compose.yaml` só sobe o banco. |
| Testes | JUnit Jupiter, Mockito, AssertJ, `spring-boot-starter-webmvc-test`, `spring-boot-starter-security-test`, Testcontainers 2 (`postgis/postgis`), ArchUnit 1.4.1, H2 (só no `ContextSmokeTest`), JaCoCo 0.8.14 | |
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
├── FindPartyApplication.java                    (recusa subir sem perfil ativo)
├── controller/
│   ├── auth/AuthController                      (login, sessão, verificação de e-mail, recuperação de senha)
│   ├── user/{UserController, MeController (inclui pedidos para seguir), OrganizerRequestController}
│   ├── follow/FollowController                  (seguir e bloquear)
│   ├── feed/FeedController
│   ├── notification/NotificationController
│   ├── party/PartyController                    (CRUD, busca, listagens, adiar, remarcar, repetir, reivindicar, gêneros)
│   ├── interaction/PartyInteractionController   (like, favorito, presença, participantes)
│   ├── rating/RatingController                  (avaliação e resposta do organizador)
│   ├── post/PostController
│   ├── comment/CommentController
│   ├── venue/VenueController
│   ├── media/{UploadController, LocalFileController (só storage local, fora do prefixo /api/v1)}
│   ├── report/ReportController
│   └── admin/{AdminUserController, AdminSyncController, AdminReportController, AdminPartyClaimController, AdminAuditController}
├── service/
│   ├── auth/{AuthService, AccountService, RefreshTokenService, UserTokenService}
│   ├── user/{UserService, AccountLifecycleService (banir, reativar, excluir), OrganizerRequestService, CurrentUserService,
│   │         DataExportService, UsernamePolicy, EmailVerificationPolicy}
│   ├── follow/FollowService
│   ├── block/BlockService
│   ├── feed/{FeedService, ActivityRecorder}
│   ├── notification/{NotificationService, NotificationRecorder}
│   ├── party/{PartyService, PartySearchService, PartyClaimService, OrganizerPartiesService, PartyMaintenanceService, PartyLookup, DateRanges}
│   ├── venue/VenueService
│   ├── interaction/{PartyLikeService, FavoriteService, AttendanceService}
│   ├── rating/RatingService
│   ├── post/PostService
│   ├── comment/CommentService
│   ├── mention/MentionService                   (menções em comentários e posts)
│   ├── media/{StorageService, LocalStorageService, S3StorageService, MediaService, MediaCleanupService}
│   ├── mail/{MailService, LoggingMailService, SmtpMailService, MailMessage, MailDispatcher, AccountMailer}
│   ├── sync/{PartySyncService, PartyUpsertService, SyncRunService, SyncJobRunner, SyncMetrics, DatabaseProviderBudget}
│   ├── report/ReportService
│   ├── audit/AuditService
│   └── event/DomainEvent                        (sealed interface com um record por evento)
├── repository/
│   ├── user/{UserRepository, OrganizerRequestRepository, RefreshTokenRepository, UserTokenRepository, UserBlockRepository,
│   │         AccountCleanupRepository (JdbcClient: limpeza da conta excluída)}
│   ├── follow/{FollowRepository, FollowRequestRepository}
│   ├── party/{PartyRepository, PartySearchRepository, PartySearchRepositoryImpl, PartySearchCriteria, PartyClaimRepository, GenreRepository, GenreMappingRepository}
│   ├── venue/{VenueRepository, VenueFollowRepository}
│   ├── interaction/{PartyLikeRepository, FavoriteRepository, AttendanceRepository}
│   ├── rating/RatingRepository
│   ├── post/PostRepository
│   ├── comment/CommentRepository
│   ├── mention/MentionRepository
│   ├── feed/ActivityRepository
│   ├── notification/NotificationRepository
│   ├── audit/ModerationActionRepository
│   ├── sync/{SyncRunRepository, SyncRunErrorRepository, ProviderUsageRepository}
│   ├── media/MediaReferenceRepository
│   ├── export/DataExportRepository
│   ├── ratelimit/RateLimitRepository
│   └── report/ReportRepository
├── model/
│   ├── common/BaseEntity                        (id, createdAt, updatedAt, version)
│   ├── user/{User, Role, AccountState, AttendanceVisibility, OrganizerRequest, OrganizerRequestStatus, RefreshToken, UserToken,
│   │         UserTokenType, UserBlock}
│   ├── follow/{Follow, FollowRequest}
│   ├── party/{Party, PartyStatus, PartyOrigin, PriceType, AgeRating, Genre, GenreMapping, PartyClaim, PartyClaimStatus}
│   ├── venue/{Venue, VenueFollow}
│   ├── interaction/{PartyLike, Favorite, Attendance, AttendanceStatus}
│   ├── rating/Rating
│   ├── post/Post
│   ├── comment/Comment
│   ├── mention/Mention
│   ├── feed/{Activity, ActivityType}
│   ├── notification/{Notification, NotificationType}
│   ├── audit/{ModerationAction, ModerationActionType}
│   ├── sync/{SyncRun, SyncRunError, SyncRunStatus, SyncTrigger}
│   └── report/{Report, ReportTargetType, ReportReason, ReportStatus}
├── dto/
│   ├── request/   common/PageQuery, auth, user, party, attendance, rating, post, comment, venue, media, report, admin
│   └── response/  common/{PageResponse, CursorPageResponse, MentionResponse}, auth, user, party, rating, post, comment, feed, notification, venue, media, sync, report, audit
├── mapper/        UserMapper, PartyMapper, VenueMapper, RatingMapper, PostMapper, CommentMapper, ActivityMapper,
│                  NotificationMapper, SyncRunMapper, ReportMapper, AuditMapper
├── security/      JwtTokenService, JwtAuthConverter, AuthenticatedUser, CurrentUser, AdminAccessInterceptor, ProblemResponseWriter,
│                  políticas (seção 5.1): OrganizerPolicy, AccountStatePolicy, BlockPolicy, ContentVisibilityPolicy,
│                  ContentModerationPolicy,
│                  ratelimit/{RateLimitFilter, RateLimitPolicy, RateLimiter, InMemoryRateLimiter, PostgresRateLimiter}
├── config/        AppProperties, CoreConfig (Clock, @EnableAsync, @EnableScheduling, @EnableResilientMethods),
│                  SecurityConfig (inclui CORS), WebConfig, OpenApiConfig, HttpClientsConfig, AdminBootstrap
├── exception/     ApiException (base), NotFoundException, GoneException (410), ConflictException, ForbiddenActionException,
│                  BusinessRuleException, BadRequestException, UnauthorizedException, ExternalProviderException,
│                  GlobalExceptionHandler
├── integration/events/
│   ├── EventProvider, EventQuery, ExternalEvent, ProviderPage, ProviderBudget
│   └── ticketmaster/{TicketmasterClient, TicketmasterEventProvider, TicketmasterMapper, TicketmasterDtos}
├── scheduler/     PartySyncScheduler, PartyMaintenanceScheduler, RateLimitCleanupScheduler
└── util/          GeoUtils, TextUtils, Tokens, Mentions (extrai os @username de um texto)

src/main/resources/
├── application.yml, application-dev.yml, application-prod.yml
└── db/migration/  V1__extensions_and_users, V2__parties, V3__interactions, V4__posts_comments, V5__social, V6__sync,
                   V7__rate_limit, V8__reports, V9__accounts, V10__venues, V11__party_evolution, V12__notifications_audit,
                   V13__policies_and_private_accounts, V14__mentions_and_block_roles

src/test/java/com/findparty/api/   espelha as camadas; support/TestFixtures; integration/ com os testes Testcontainers
src/test/resources/application-test.yml
compose.yaml (PostGIS) · Dockerfile · mvnw, mvnw.cmd · .github/workflows/ci.yml · docs/{ARQUITETURA.md, http/flow.http, dominios/*.md (um documento por domínio)}
.claude/agents/findparty-maintainer.md   agente do Claude Code para manter código, testes e documentação em sincronia
```

**Regras de camada** (verificadas pelo `ArchitectureTest`):
- O controller valida a entrada (`@Valid`) e delega a um service. Não usa repository nem entidade e só devolve DTOs.
- **O controller entrega ao service o principal do token** (`@CurrentUser AuthenticatedUser`), nunca a entidade `User`. É o service que chama `CurrentUserService.require(principal)` (ou `optional`, nas rotas públicas). Uma regra do ArchUnit impede o controller de chamar qualquer método que receba ou devolva uma entidade.
- O service é transacional, aplica as regras de negócio e devolve DTOs. As entidades não saem dele.
- **Permissão e visibilidade vêm das políticas de `security/`** (seção 5.1). Um service não testa papel, dono, estado da conta, bloqueio ou conta privada por conta própria: pergunta à política. As consultas de listagem recebem da política o que precisam (`seesBanned`, `seesPrivate`, `viewerId`) e não decidem sozinhas.
- DTOs não referenciam entidades (enums do domínio são permitidos).
- **Paginação por `PageQuery`** (`?page=0&size=20`, máximo 100). Não existe `?sort=` livre: cada listagem define a sua ordem no service ou no repository.
- **Records de request não usam tipos primitivos** (`boolean`, `int`): o Jackson 3 rejeita o JSON quando o campo falta. Use `@Nullable Boolean` / `Integer`.

---

## 3. Modelo de dados (PostgreSQL + PostGIS + pg_trgm)

Convenções:
- PK `bigint` identity. `users`, `parties`, `venues`, `posts`, `comments` e `ratings` têm também `public_id uuid`, que é o id exposto na API. Solicitações, reivindicações, denúncias, execuções de sync e notificações expõem o id numérico.
- `created_at` / `updated_at timestamptz` e `version` (optimistic locking) nas tabelas mutáveis. Instantes em UTC.
- Cada festa guarda o seu `timezone`.

| Tabela | Colunas principais | Constraints / índices |
|---|---|---|
| `users` | public_id, name, username, email, password_hash, city, photo_key?, bio?, role, enabled, deleted_at?, birth_date?, terms_accepted_at?, terms_version?, email_verified_at?, username_changed_at?, failed_login_count, locked_until?, attendance_visibility (EVERYONE, FOLLOWERS, NOBODY; padrão FOLLOWERS), **private_account** | únicos parciais em `lower(username)` e `lower(email)` `WHERE deleted_at IS NULL`; índice em `city`; GIN de trigramas em `lower(username)` e `lower(name)`. O estado da conta (ATIVA, BANIDA, EXCLUIDA) é derivado de `enabled` e `deleted_at` |
| `organizer_requests` | user_id, message, status (PENDING, APPROVED, REJECTED, CANCELLED), decided_by?, decided_at?, decision_note? | único parcial `(user_id) WHERE status = 'PENDING'`; índice `(status, created_at)` |
| `refresh_tokens` | user_id, token_hash (SHA-256), family_id, expires_at, revoked_at?, replaced_by_id?, user_agent, ip | `UNIQUE (token_hash)`; índices em `user_id`, `family_id` e `expires_at` |
| `user_tokens` | user_id, type (EMAIL_VERIFICATION, PASSWORD_RESET, EMAIL_CHANGE), token_hash (SHA-256), payload? (novo e-mail), expires_at, used_at? | `UNIQUE (token_hash)`; índices `(user_id, type)` e `expires_at` |
| `user_blocks` | blocker_id, blocked_id, created_at | `UNIQUE (blocker_id, blocked_id)`, `CHECK (blocker_id <> blocked_id)`; índice em `blocked_id`. Só entre contas de papel USER: a V14 apagou os bloqueios que envolviam organizadores e administradores, e virar organizador ou ADMIN apaga os bloqueios da pessoa |
| `follows` | id, follower_id, followee_id, created_at | `UNIQUE (follower_id, followee_id)`, `CHECK (follower_id <> followee_id)`; índices por seguidor e por seguido |
| `follow_requests` | requester_id, target_id, created_at | `UNIQUE (requester_id, target_id)`, `CHECK (requester_id <> target_id)`; índice `(target_id, created_at)`. Pedido aceito vira linha em `follows` e sai daqui |
| `venues` | public_id, name, address?, city, city_normalized, **location geometry(Point,4326)**, description?, image_key?, created_by?, provider?, external_id?, follower_count | único parcial `(provider, external_id) WHERE external_id IS NOT NULL`; índice `(city_normalized, name)`; GIN de trigramas em `lower(name)` |
| `venue_follows` | user_id, venue_id, created_at | `UNIQUE (user_id, venue_id)`; índice em `venue_id` |
| `parties` | public_id, title, description, starts_at, ends_at, timezone, **venue_id?**, venue_name, address, city, city_normalized, **location geometry(Point,4326)**, **price_type** (FREE, PAID, UNKNOWN), price_min?, price_max?, currency, age_rating (LIVRE, CATORZE, DEZESSEIS, DEZOITO, NAO_INFORMADA), ticket_url?, organizer_id?, status (RASCUNHO, PUBLICADA, ADIADA, SUSPENSA, CANCELADA, ENCERRADA, REMOVIDA), status_reason?, suspended_from? (status anterior à suspensão), **series_id?**, **search_text**, **origin** (MANUAL, IMPORTADA), **provider?**, external_id?, external_url?, last_synced_at?, missed_syncs, sync_locked, like_count, favorite_count, going_count, rating_count, rating_sum, trending_score | checks de datas e de preço (`PAID` tem `price_min` e/ou `price_max`; os demais tipos não têm valores); check de que festa IMPORTADA tem `provider` e `external_id`; **único parcial `(provider, external_id)`**; **GIST em `(location::geography)`** (raio) e **GIST em `location`** (área do mapa); GIN de trigramas em `search_text`; índices por `(city_normalized, starts_at)`, por início e fim das publicadas, por `trending_score`, por organizador, `(venue_id, starts_at)` e `(series_id, starts_at)` |
| `genres`, `party_genres`, `genre_mappings` | gêneros (seed em V2), relação com a festa e de-para `(provider, external_name) → genre` | |
| `party_images` | party_id, position, image_ref (chave do storage ou URL externa) | PK `(party_id, position)`; posição 0 é a capa |
| `party_lineup` | party_id, position, artist_name | PK `(party_id, position)` |
| `party_claims` | party_id, user_id, message, status (PENDING, APPROVED, REJECTED, CANCELLED), decided_by?, decided_at?, decision_note? | único parcial `(party_id, user_id) WHERE status = 'PENDING'`; índice `(status, created_at)` |
| `party_likes`, `favorites` | id, user_id, party_id, created_at | `UNIQUE (user_id, party_id)`; índice `(party_id, created_at)` |
| `attendances` | user_id, party_id, status (GOING, ATTENDED), going_at?, attended_at?, reminded_for? (data de início para a qual o lembrete saiu) | `UNIQUE (user_id, party_id)` |
| `ratings` | public_id, user_id, party_id, score, text?, reply_text?, replied_at?, reply_outdated | `UNIQUE (user_id, party_id)`, `UNIQUE (public_id)`, `CHECK (score BETWEEN 1 AND 5)` |
| `posts`, `post_images` | public_id, author_id, party_id, text, comment_count, edited_at?, deleted_at?, hidden_by_reports | |
| `comments` | public_id, author_id, party_id?, post_id?, parent_id?, text, reply_count, edited_at?, deleted_at?, deleted_by_moderator, hidden_by_reports | `CHECK` de exatamente um alvo (festa ou post) |
| `mentions` | comment_id?, post_id?, mentioned_user_id, handle (como a pessoa foi escrita no texto, sem @ e em minúsculas), created_at | `CHECK` de exatamente um alvo (comentário ou post); únicos parciais `(comment_id, mentioned_user_id)` e `(post_id, mentioned_user_id)`; índice `(mentioned_user_id, created_at)`; apagadas em cascata com o comentário ou o post |
| `activities` | actor_id, type, party_id, ref_id?, created_at | índices `(actor_id, created_at DESC, id DESC)` e `(created_at)` |
| `notifications` | recipient_id, type, actor_id?, party_id?, target_public_id?, snapshot_title?, snapshot_starts_at?, created_at, read_at? | índices `(recipient_id, created_at DESC, id DESC)`, parcial `(recipient_id) WHERE read_at IS NULL` e `(created_at)` |
| `moderation_actions` | actor_id, action, target_type, target_id, details?, created_at | índices `(created_at DESC)` e `(target_type, target_id)` |
| `sync_runs`, `sync_run_errors` | provider, trigger_type, triggered_by?, cities, status, started_at, finished_at?, contadores, error_message? | único parcial `(provider) WHERE status = 'RUNNING'` |
| `provider_daily_usage` | provider, usage_date, calls | PK `(provider, usage_date)` |
| `rate_limit_counters` | bucket_key, window_start, hits | tabela UNLOGGED; PK `(bucket_key, window_start)` |
| `reports` | reporter_id, target_type (PARTY, COMMENT, POST, RATING), target_public_id, target_owner_id?, reason, details?, status (OPEN, RESOLVED, DISMISSED), resolved_by?, resolved_at?, resolution_note? | `UNIQUE (reporter_id, target_type, target_public_id)`; índices `(status, created_at)` e do alvo com denúncia aberta |

**Decisões do modelo:**
- **Contadores denormalizados** na festa são atualizados com `UPDATE ... SET x = x + :delta` atômico, na mesma transação. Na entidade `Party` eles são `insertable = false, updatable = false`. A média é `rating_sum / rating_count`, calculada em código. O mesmo vale para `venues.follower_count`, `posts.comment_count` e `comments.reply_count`.
- **Preço em três estados** (`price_type`): FREE, PAID e UNKNOWN. "Gratuita" é só `FREE`; festa importada sem faixa de preço é `UNKNOWN`, nunca gratuita.
- **Local**: a festa pode apontar para um `venue` cadastrado, mas sempre guarda uma cópia de nome, endereço, cidade e coordenadas, que é o que as buscas usam. Editar o local atualiza a cópia das festas futuras dele.
- **`search_text`** é mantido pela aplicação (`Party.refreshSearchText`): título, local, cidade, line-up e descrição, em minúsculas e sem acento. O backfill da V11 só coloca em minúsculas; uma festa antiga ganha o texto normalizado na próxima edição ou sincronização.
- **Contadores do perfil** (seguidores, seguindo, favoritos, avaliações) são `count(*)`.
- **Média sem contas banidas:** `rating_sum` e `rating_count` só contam avaliações de contas ativas. Banir, reativar ou excluir uma conta recalcula as médias das festas que ela avaliou (`PartyRepository.recomputeRatings`).
- **Exclusão da conta** (soft delete): está descrita na seção 5.1, item 5. As consultas filtram `deleted_at` explicitamente.
- **Rascunho de festa** é excluído fisicamente (não tem interações). Festa publicada é cancelada, adiada, suspensa (organizador banido) ou, pela moderação, removida.
- **Feed calculado na leitura** (fan-out on read), com paginação por cursor `(created_at, id)`.
- **Tokens enviados por e-mail** e refresh tokens: o banco guarda só o hash SHA-256.

---

## 4. Endpoints (prefixo `/api/v1`, JSON)

Acesso: **Pub** = anônimo, **Auth** = autenticado, **Org** = ORGANIZER ou ADMIN, **Dono** = autor ou dono do recurso, **Adm** = ADMIN.
Paginação: `?page=0&size=20` (máximo 100, sem `sort` livre), resposta `PageResponse{content, page, size, totalElements, totalPages, first, last}`. O feed usa `FeedResponse{content, nextCursor, hasNext, suggestions}`.

### Auth — `AuthController`
| Método | Rota | Acesso | Request → Response | Status |
|---|---|---|---|---|
| POST | /auth/register | Pub | RegisterRequest{name, username, email, password, city, bio?, birthDate, acceptTerms} → UserProfileResponse; envia o e-mail de verificação | 201, 400, 409, 422 (`under-age`) |
| POST | /auth/login | Pub | LoginRequest{login, password} → TokenResponse{accessToken, tokenType, expiresIn, refreshToken, refreshExpiresIn} | 200, 401, 429 |
| POST | /auth/refresh | Pub | RefreshRequest → TokenResponse (rotação) | 200, 401 |
| POST | /auth/logout | Auth | RefreshRequest | 204 |
| POST | /auth/logout-all | Auth | — | 204 |
| POST | /auth/verify-email | Pub | TokenRequest{token} | 204, 400 |
| POST | /auth/resend-verification | Auth | — | 204, 409 (já verificado), 429 |
| POST | /auth/forgot-password | Pub | ForgotPasswordRequest{email}; mesma resposta exista ou não a conta | 204, 429 |
| POST | /auth/reset-password | Pub | ResetPasswordRequest{token, newPassword} | 204, 400 |
| POST | /auth/confirm-email-change | Pub | TokenRequest{token} | 204, 400, 409 |

### Usuários — `UserController`, `MeController`, `OrganizerRequestController`
| Método | Rota | Acesso | Notas | Status |
|---|---|---|---|---|
| GET | /users?q= | Auth | busca por nome ou username (mínimo de 2 caracteres); Page de UserSummary; sem contas banidas e sem quem tem bloqueio comigo (nos dois sentidos) | 200, 400 |
| GET | /users/me | Auth | UserProfileResponse (com e-mail, `emailVerified`, papel, data de nascimento, `attendanceVisibility` e `privateAccount`) | 200 |
| PATCH | /users/me | Auth | UpdateProfileRequest{name?, city?, bio?, photoKey?, attendanceVisibility?, privateAccount?}; campos nulos são ignorados; reabrir a conta aceita os pedidos pendentes | 200 |
| PUT | /users/me/password | Auth | revoga os refresh tokens | 204, 400 |
| PUT | /users/me/username | Auth | ChangeUsernameRequest; uma troca a cada 30 dias | 200, 400, 409, 422 |
| POST | /users/me/email | Auth | ChangeEmailRequest{newEmail, password}; só vale após a confirmação pelo link | 202, 400, 409, 429 |
| GET | /users/me/export | Auth | UserDataExport: os dados pessoais do usuário (LGPD) | 200 |
| DELETE | /users/me | Auth | soft delete; exige a senha no body; o que é cancelado e removido está na seção 5.1, item 5 | 204, 400 |
| GET | /users/me/favorites?when=upcoming\|past\|all | Auth | favoritos são privados | 200 |
| GET | /users/me/attendances?status=&when=upcoming\|past\|all | Auth | padrão `all`; festa adiada conta como futura | 200, 400 |
| GET | /users/me/parties | Auth | festas que organizo, inclusive rascunhos | 200 |
| GET | /users/me/blocks | Auth | usuários que bloqueei | 200 |
| GET | /users/me/venues | Auth | locais que sigo | 200 |
| GET | /users/me/follow-requests | Auth | pedidos recebidos para seguir a minha conta privada, mais antigos primeiro | 200 |
| POST | /users/me/follow-requests/{username}/accept | Auth | as duas contas precisam estar ativas | 204, 404, 409 (`account-not-active`) |
| DELETE | /users/me/follow-requests/{username} | Auth | recusa (idempotente); quem pediu não é avisado | 204, 404 |
| DELETE | /users/me/followers/{username} | Auth | remove um seguidor (idempotente) | 204, 404 |
| GET | /users/{username} | Pub | PublicProfileResponse com contadores, `privateAccount`, `followedByMe`, `followStatus` (NONE, REQUESTED, FOLLOWING) e `followsMe`; conta banida → 404 (exceto para ADMIN); entre duas pessoas que se bloquearam, 404 nos dois sentidos | 200, 404 |
| GET | /users/{username}/parties?when=upcoming\|past | Pub | festas públicas do organizador; mesma regra do perfil (conta banida ou excluída, ou bloqueio em qualquer sentido → 404) | 200, 400, 404 |
| GET | /users/{username}/ratings · /posts | Pub | paginados; conta privada só para seguidores aprovados | 200, 403 (`private-account`), 404 |
| POST | /organizer-requests | Auth (USER) | OrganizerRequestCreate | 201, 409, 422 |
| GET | /organizer-requests/me | Auth | última solicitação | 200, 404 |

### Seguir, bloquear, feed e notificações — `FollowController`, `FeedController`, `NotificationController`
| Método | Rota | Acesso | Notas | Status |
|---|---|---|---|---|
| PUT | /users/{username}/follow | Auth | idempotente; FollowResponse{status}: `FOLLOWING` em conta aberta, `REQUESTED` em conta privada | 200, 400 (seguir a si mesmo), 404 (inclusive quem tem bloqueio comigo, em qualquer sentido) |
| DELETE | /users/{username}/follow | Auth | idempotente; também cancela um pedido pendente | 204, 404 |
| GET | /users/{username}/followers · /following | Pub | Page de UserSummary com `followedByMe`, `followStatus` e `privateAccount`; conta privada só para seguidores aprovados; quem tem bloqueio comigo não aparece nas listas | 200, 403, 404 |
| PUT / DELETE | /users/{username}/block | Auth (USER) | idempotentes; só entre usuários comuns; bloquear desfaz follows e pedidos para seguir nos dois sentidos | 204, 400 (bloquear a si mesmo), 403 (`block-not-allowed`: organizador ou ADMIN, de qualquer lado), 404 |
| GET | /feed?cursor=&size= | Auth | FeedResponse; `size` padrão 20, máximo 50; primeira página vazia traz `suggestions` | 200, 400 (cursor inválido) |
| GET | /notifications?unread= | Auth | Page de NotificationResponse{id, type, actor?, partyId?, partyTitle?, partyStartsAt?, targetId?, createdAt, read}; `partyId` vem nulo quando a festa não pode mais ser aberta | 200 |
| GET | /notifications/unread-count | Auth | `{unread}` | 200 |
| POST | /notifications/{id}/read · /notifications/read-all | Auth | | 204, 404 |

### Festas — `PartyController`
| Método | Rota | Acesso | Notas | Status |
|---|---|---|---|---|
| GET | /parties | Pub | filtros `city, from, to, lat, lng, radiusKm (máx. 100, padrão 25), minLat, minLng, maxLat, maxLng, genres, priceMax, free, ageRating, q, organizer, venueId`; `sort=date\|popularity\|rating\|distance`; só PUBLICADA; sem `from`, só futuras ou em andamento | 200, 400, 404 |
| GET | /parties/today · /this-weekend | Pub | exigem `city`, `lat`/`lng` ou a área do mapa; a janela é calculada no fuso de cada festa | 200, 400 |
| GET | /parties/trending | Pub | | 200 |
| GET | /parties/{id} | Pub | PartyResponse; com login traz `viewer{liked, favorited, attendance, myRating, myRatingText, canEdit, canMarkGoing, canMarkAttended, canRate}`; rascunho só para dono e ADMIN (404 para os demais); festa REMOVIDA só para dono e ADMIN (**410** `party-removed` para os demais, sem o motivo); CANCELADA e SUSPENSA continuam acessíveis com o status visível; organizador banido ou excluído, ou com bloqueio com quem está vendo (em qualquer sentido), vem como `organizer: null` | 200, 404, 410 |
| GET | /parties/{id}/series | Pub | datas da mesma série | 200, 404 |
| POST | /parties | Org | PartyCreateRequest (`venueId` **ou** `venueName`+`city`+`latitude`+`longitude`; `pricing` obrigatório; `lineup`; `publish` opcional) | 201 + Location, 400, 403 |
| PATCH | /parties/{id} | Dono/Adm | importada sem organizador: só ADMIN; `pricing: UNKNOWN` ou `FREE` apaga os valores; `PAID` com um valor substitui os dois; `ticketUrl` vazio apaga o link; mudar a data avisa quem ia (PARTY_RESCHEDULED) | 200, 400, 403, 409 |
| POST | /parties/{id}/publish | Dono/Adm | | 200, 403, 409, 422 |
| POST | /parties/{id}/postpone | Dono/Adm | PostponePartyRequest{reason?}; body opcional | 200, 403, 409 |
| POST | /parties/{id}/reschedule | Dono/Adm | ReschedulePartyRequest{startsAt, endsAt}; só para festa ADIADA | 200, 400, 403, 409 |
| POST | /parties/{id}/cancel | Dono/Adm | CancelPartyRequest{reason?}; body opcional; vale para festa publicada, adiada ou suspensa | 200, 403, 409 |
| POST | /parties/{id}/repeat | Dono/Adm | RepeatPartyRequest{frequency: WEEKLY\|BIWEEKLY\|MONTHLY, occurrences 1–12, publish?} → lista de PartySummaryResponse; festa importada sem organizador → 409 `not-repeatable` | 201, 403, 409 |
| POST | /parties/{id}/claims | Org | PartyClaimRequest{message}; só festa importada sem organizador | 201, 403, 409 |
| DELETE | /parties/{id} | Dono/Adm | só rascunho | 204, 409 |
| GET | /genres | Pub | | 200 |

"Dono" nas rotas de festa e de local é o dono **que ainda tem o papel ORGANIZER** (seção 5.1, item 3); um organizador rebaixado recebe 403 `organizer-role-required` em todas elas.

### Locais — `VenueController`
| Método | Rota | Acesso | Notas | Status |
|---|---|---|---|---|
| GET | /venues?q=&city= | Pub | os mais seguidos primeiro | 200 |
| POST | /venues | Org | VenueRequest{name, address?, city, latitude, longitude, description?, imageKey?} | 201 + Location, 400, 403 |
| GET | /venues/{venueId} | Pub | VenueResponse com `followerCount`, `followedByMe` e `canEdit` | 200, 404 |
| PATCH | /venues/{venueId} | quem cadastrou (ainda ORGANIZER)/Adm | local importado: só ADMIN | 200, 400, 403 |
| GET | /venues/{venueId}/parties?when=upcoming\|past | Pub | | 200, 400 |
| PUT / DELETE | /venues/{venueId}/follow | Auth | idempotentes | 204, 404 |

### Interações, avaliações, posts e comentários
| Método | Rota | Acesso | Notas | Status |
|---|---|---|---|---|
| PUT / DELETE | /parties/{id}/like | Auth | idempotente; `{liked, likeCount}`; rascunho → 404, festa removida → 410 (vale para todas as interações) | 200, 404, 410 |
| PUT / DELETE | /parties/{id}/favorite | Auth | idempotente; `{favorited, favoriteCount}` | 200 |
| PUT | /parties/{id}/attendance | Auth | `{status: GOING\|ATTENDED}` | 200, 409, 422 |
| DELETE | /parties/{id}/attendance | Auth | "fui" com avaliação → 409 | 204, 409 |
| GET | /parties/{id}/attendees?status=GOING | **Auth** | respeita a privacidade de cada pessoa (e conta privada só para seguidores); prioriza quem eu sigo; contas banidas não aparecem | 200, 401 |
| GET | /parties/{id}/ratings?sort=createdAt\|score | Pub | padrão `createdAt`; outro valor → 400 `invalid-sort`; avaliações de contas banidas não aparecem; as de quem eu bloqueei vêm com `hiddenByBlock: true` | 200 |
| PUT | /parties/{id}/ratings/me | Auth | cria (201) ou edita (200); editar com resposta já publicada marca a resposta como `outdated` | 201/200, 403, 422 |
| DELETE | /parties/{id}/ratings/me | Auth | | 204 |
| PUT / DELETE | /parties/{id}/ratings/{ratingId}/reply | quem gere a festa/Adm | RatingReplyRequest{text ≤ 1000}; resposta pública; editar limpa `outdated`; vale também para avaliações de quem o organizador bloqueou | 200 / 204, 403, 404 |
| GET / POST | /parties/{id}/posts | Pub / Auth | PostRequest{text ≤ 2000, imageKeys ≤ 4}; PostResponse traz `mentions` (seção 5.2, MentionService); posts de conta privada só para seguidores, para quem modera a festa e ADMIN; os de quem eu bloqueei vêm com `hiddenByBlock: true` | 200 / 201, 403 (`blocked`) |
| GET / PATCH / DELETE | /posts/{postId} | Pub / Dono / Dono, quem modera a festa ou Adm | | 200, 204, 404 |
| GET / POST | /parties/{id}/comments · /posts/{postId}/comments | Pub / Auth | lista só os de topo, com as 2 primeiras respostas; CommentRequest{text ≤ 1000, parentId?}; CommentResponse traz `mentions`; os de quem eu bloqueei vêm com `hiddenByBlock: true` | 200 / 201, 403 (`blocked`), 404 (inclusive post de quem me bloqueou), 422 |
| GET | /comments/{commentId} | Pub | um comentário com a prévia das respostas; todo CommentResponse traz `partyId` e `postId` | 200, 404 |
| GET | /comments/{commentId}/replies | Pub | | 200, 404 |
| PATCH / DELETE | /comments/{commentId} | Dono / Dono, quem modera a festa ou Adm | remoção é soft; editar refaz as menções | 200, 204 |

### Upload, denúncias e admin
| Método | Rota | Acesso | Notas | Status |
|---|---|---|---|---|
| POST | /uploads/presign | Auth | `{purpose: AVATAR\|PARTY_IMAGE\|POST_IMAGE\|VENUE_IMAGE, contentType, sizeBytes}` → `{uploadUrl, method, headers, key, expiresAt}` | 201, 400 |
| POST | /reports | Auth | ReportRequest{targetType: PARTY\|COMMENT\|POST\|RATING, targetId, reason, details?} | 201, 400, 404, 409 |
| GET | /admin/reports?status=&targetType= | Adm | fila de moderação (padrão OPEN); `content` traz o conteúdo denunciado, mesmo oculto | 200 |
| PATCH | /admin/reports/{id} | Adm | `{action: REMOVE_CONTENT\|DISMISS, note?}` | 200, 409 |
| GET | /admin/users?q= | Adm | | 200 |
| PATCH | /admin/users/{id}/role · /status | Adm | `/status {enabled:false}` bane (reversível): seção 5.1, item 4 | 200, 400 |
| DELETE | /admin/users/{id} | Adm | soft delete: seção 5.1, item 5 | 204 |
| GET | /admin/organizer-requests?status= | Adm | padrão PENDING, mais antigas primeiro; CANCELLED = conta excluída | 200 |
| POST | /admin/organizer-requests/{id}/approve · /reject | Adm | DecisionNoteRequest{note?}; body opcional; aprovar exige conta ativa | 200, 409 (`already-decided`, `account-not-active`) |
| GET | /admin/party-claims?status= | Adm | padrão PENDING, mais antigas primeiro; CANCELLED = conta excluída | 200 |
| POST | /admin/party-claims/{id}/approve · /reject | Adm | DecisionNoteRequest{note?}; body opcional; aprovar exige conta ativa e ainda organizadora | 200, 409 |
| DELETE | /admin/ratings/{ratingId} | Adm | `ratingId` é o UUID público | 204 |
| GET | /admin/audit-log?action=&targetType= | Adm | trilha de auditoria da moderação | 200 |
| POST | /admin/sync-runs | Adm | `{provider?, cities?}`; assíncrono | 202, 400, 409 |
| GET | /admin/sync-runs · /admin/sync-runs/{id} | Adm | histórico e detalhe com erros | 200 |

### Infra
`/actuator/health` e `/actuator/info` públicos; `/actuator/metrics` e `/actuator/prometheus` só para ADMIN (são os quatro endpoints expostos). `/v3/api-docs` e `/swagger-ui.html` abertos em dev e desligados em prod. `PUT /files/upload` e `GET /files/public/**` existem só com storage local.

---

## 5. Regras de negócio

### 5.1 Políticas de permissão e visibilidade (`security/`)

Toda checagem de permissão e de visibilidade mora numa destas classes. Controllers e services as consultam; nenhum deles reimplementa a regra.

| Política | Decide |
|---|---|
| `OrganizerPolicy` | Poderes de organizador sobre festas e locais: gerir, responder avaliações, moderar comentários e posts, ver a lista completa de quem vai |
| `AccountStatePolicy` | O que cada estado da conta (ATIVA, BANIDA, EXCLUIDA) permite ver; exige contas ativas nos fluxos de aprovação |
| `BlockPolicy` | Quem pode bloquear (só usuários comuns), o que quem foi bloqueado não pode fazer no que pertence a quem bloqueou, e se duas pessoas podem se mencionar |
| `ContentVisibilityPolicy` | Quem vê cada comentário, post e avaliação (banimento, conta privada, bloqueio); é aplicada em todas as listagens e no acesso direto |
| `ContentModerationPolicy` | Quem edita e quem remove comentários e posts |

Decisões tomadas com o dono do projeto para resolver regras que se contradiziam:

1. **Classificação etária.** A idade mínima de cadastro é configuração (`app.signup.min-age`, padrão 18). O bloqueio do "vou" pela classificação etária fica como **salvaguarda**: é validado no `AttendanceService` e coberto por teste com a idade mínima configurada abaixo de 18 (`AttendanceServiceTest`, `AgeRatingIntegrationTest`). Com o padrão, todo usuário tem a idade de qualquer festa e a classificação é **informativa**: aparece na festa e serve de filtro de busca. Não é código morto.
2. **Bloqueio: só entre usuários comuns** (decisão do dono do projeto). Organizador e ADMIN não bloqueiam ninguém e não podem ser bloqueados (403 `block-not-allowed`); virar organizador ou ADMIN desfaz os bloqueios que a pessoa fez e os que recebeu (`AccountLifecycleService.changeRole`). Se A bloqueia B:
   - **os perfis somem um para o outro, nos dois sentidos** (como no Instagram): o perfil responde 404, sem revelar que existe; cada um some da busca de pessoas e das listas de seguidores e seguindo do outro; seguir responde 404;
   - B não comenta nem responde em nada que pertença a A: comentar no post de A responde 404, como se ele não existisse, e responder a um comentário de A responde 403 (`blocked`). Se A for um ex-organizador rebaixado a USER, o 403 vale também para as festas que ele organizou;
   - **os dois não se mencionam** (`BlockPolicy.canMention`): o `@username` fica como texto comum, sem link e sem aviso, e nada revela o bloqueio. Uma menção a um deles feita por um terceiro aparece para todos, inclusive para o outro, mas o perfil não abre (404);
   - para A, **todo** conteúdo de B (comentário, post, avaliação) vem com `hiddenByBlock: true`, e o cliente o mostra recolhido como "conteúdo de usuário bloqueado", expansível. Nada é omitido, sem exceção por tipo;
   - para B, os comentários, posts e avaliações de A não aparecem (são omitidos, não recolhidos);
   - B continua avaliando as festas em que marcou "fui", e a avaliação conta na média: o bloqueio não esconde críticas;
   - não há notificações individuais entre os dois;
   - o bloqueio desfaz follows e pedidos para seguir nos dois sentidos;
   - quem bloqueou continua encontrando o bloqueado em `GET /users/me/blocks` e desbloqueia pelo username, mesmo que os dois tenham se bloqueado;
   - ADMIN vê tudo, inclusive o conteúdo e os perfis de quem se bloqueou.
3. **Organizador rebaixado.** Todo poder de organizador exige, ao mesmo tempo, o papel ORGANIZER ativo e ser o dono do recurso: editar, publicar, adiar, remarcar, repetir, cancelar e excluir rascunho das festas; editar os locais; responder avaliações; moderar comentários e posts das próprias festas; ver a lista completa de quem vai. ADMIN tem acesso total. Ao ser rebaixado, o organizador perde todos de uma vez; festas e locais dele ficam somente leitura e passam a ser geridos por ADMIN; festas futuras continuam publicadas; respostas já dadas continuam visíveis. Voltando a ser ORGANIZER, recupera os poderes sobre os mesmos recursos.
4. **Usuário banido** (`AccountStatePolicy`, `AccountLifecycleService.ban`):
   - revoga os tokens e bloqueia o login;
   - oculta tudo do usuário para os demais: perfil (404, sem revelar que a conta existe), posts, comentários, avaliações, presença em listas, seguidores, feed e busca. O ADMIN continua vendo tudo;
   - as avaliações dele saem da média enquanto durar o banimento (recalculada);
   - as festas futuras dele passam a **SUSPENSA**, e quem marcou "vou" ou favoritou recebe `PARTY_SUSPENDED`;
   - é reversível: ao reativar, o conteúdo volta, as médias são recalculadas e as festas suspensas voltam ao status anterior (`PARTY_RESUMED`).
5. **Conta excluída** (`AccountLifecycleService.delete`), tudo na mesma transação:
   - solicitações de organizador e reivindicações pendentes passam a CANCELLED;
   - follows (de usuários e de locais, nos dois sentidos), pedidos para seguir, bloqueios, likes, favoritos, presenças "vou", entradas do feed e menções à conta são removidos, com os contadores ajustados;
   - as notificações recebidas e os tokens enviados por e-mail são apagados, e as sessões (refresh tokens) revogadas;
   - comentários e posts ficam no ar, assinados por "Conta excluída", para preservar as conversas;
   - as avaliações são removidas e as médias recalculadas;
   - festas futuras (publicadas, adiadas ou suspensas) são canceladas, com aviso a quem ia; rascunhos são apagados;
   - dados pessoais anonimizados (LGPD): nome, e-mail, username (`deleted_<id>`), data de nascimento, foto e bio;
   - não há mais o 409 `has-upcoming-parties`: a exclusão cancela as festas em vez de ser impedida;
   - defesa extra: todo fluxo de aprovação (solicitação de organizador, reivindicação de festa, pedido para seguir) exige que todas as contas envolvidas estejam ATIVAS no momento da decisão (409 `account-not-active`).
6. **Festa removida pela moderação.** Status REMOVIDA, diferente de CANCELADA. Quem marcou "vou" ou favoritou recebe `PARTY_REMOVED` com uma cópia do título e da data guardada na própria notificação e **sem link**; o organizador recebe o seu aviso, com acesso à festa. GET na festa por qualquer outra pessoa responde **410 Gone** (`party-removed`), sem o motivo da moderação. Festa CANCELADA continua acessível com o status visível. Avisos antigos que apontavam para a festa também deixam de trazer o link.
7. **Resposta do organizador depois da edição da avaliação.** Se o autor muda a nota ou o texto, a resposta continua, marcada com `outdated: true` (o cliente a mostra como "resposta à versão anterior da avaliação"), e o organizador recebe `RATING_EDITED`. Editar a resposta limpa a marcação.
8. **Lembrete de festa remarcada.** A chave do lembrete é (usuário, festa, data de início): `attendances.reminded_for` guarda a data para a qual ele saiu. Mudar a data (remarcação de festa adiada, edição da data de festa publicada ou mudança de data vinda da importação) avisa quem marcou "vou" na hora (`PARTY_RESCHEDULED`) e permite um novo lembrete para a nova data. Não existe fila de lembretes: o job só considera festas PUBLICADA, então cancelar, remover ou suspender a festa descarta os lembretes pendentes.

**Contas privadas** (modelo do Instagram; `ContentVisibilityPolicy` e `FollowService`):
- seguir uma conta privada cria um pedido (`REQUESTED`); o dono aceita ou recusa em `/users/me/follow-requests`, e pode remover seguidores a qualquer momento;
- os dados do perfil (nome, foto, bio, contadores) continuam públicos; as listas do perfil (posts, avaliações, seguidores, seguindo) e os posts da pessoa só aparecem para seguidores aprovados, para ela mesma e para ADMIN (403 `private-account` nas listas). Quem modera a festa vê os posts feitos nela;
- comentários e avaliações continuam públicos: são participação em conversas e em médias que pertencem à festa;
- na lista de quem vai, uma conta privada aparece no máximo para os seus seguidores, mesmo com `attendanceVisibility = EVERYONE`;
- fechar a conta mantém os seguidores atuais; reabri-la aceita todos os pedidos pendentes;
- a busca de pessoas mostra contas privadas.

### 5.2 Regras por service

**AuthService / RefreshTokenService**
- Login por e-mail ou username. Falha sempre devolve o mesmo 401 (`invalid-credentials`), inclusive para conta bloqueada, banida ou inexistente.
- **Bloqueio por conta:** `app.auth.max-failed-logins` (5) senhas erradas seguidas bloqueiam o login por `app.auth.lock-duration` (15 min) e o dono recebe um e-mail. Um login correto ou a redefinição da senha zera a contagem. A transação do login não é desfeita no 401, para a contagem ser gravada.
- Usuário removido ou banido não faz login nem refresh.
- Rotação do refresh token a cada uso; reapresentar um token revogado revoga a família inteira. A busca do token usa lock pessimista.
- Trocar a senha, redefini-la ou mudar o papel (via admin) revoga os refresh tokens.

**AccountService / UserTokenService**
- Tokens enviados por e-mail têm 256 bits, uso único, tipo e validade próprios: verificação 48h, redefinição de senha 1h, troca de e-mail 24h. Emitir um novo apaga os anteriores não usados do mesmo tipo. Token inexistente, de outro tipo, usado ou expirado dá o mesmo 400 (`invalid-token`).
- **Verificação de e-mail:** enviada no cadastro; `POST /auth/resend-verification` reenvia.
- **Esqueci a senha:** resposta idêntica exista ou não a conta; conta banida não recebe o link. Redefinir troca a senha, encerra todas as sessões, desbloqueia a conta e marca o e-mail como verificado.
- **Troca de e-mail:** exige a senha; o e-mail só muda quando o link enviado ao novo endereço é confirmado (e a unicidade é conferida de novo nesse momento). O novo endereço já fica verificado.
- **Troca de username:** uma a cada `app.auth.username-change-interval` (30 dias); mesmas regras de formato e de nomes reservados do cadastro.

**CurrentUserService**
- Resolve o usuário do token e confere que a conta está ativa e que **o papel do JWT ainda é o papel no banco**. Se não for, 401 `token-stale` e o cliente renova o token. Em `/admin/**` isso é aplicado pelo `AdminAccessInterceptor`.

**UserService / UsernamePolicy / EmailVerificationPolicy / DataExportService**
- Username aceito com `[A-Za-z0-9._]{3,30}`, gravado em minúsculas; há lista de nomes reservados (`me`, `admin`, `root`, `support`...). E-mail em minúsculas. Senha de 8 a 72 caracteres, BCrypt com custo 12.
- **Cadastro exige data de nascimento e aceite dos termos.** Idade mínima `app.signup.min-age` (18), calculada no fuso padrão; abaixo disso, 422 `under-age`. A versão dos termos (`app.auth.terms-version`) e o instante do aceite ficam gravados.
- Unicidade com checagem prévia amigável; a constraint do banco é a fonte da verdade (409).
- `photoKey` precisa ser uma chave do próprio usuário (`public/avatar/{publicId}/...`) com upload concluído.
- **E-mail verificado** é exigido para comentar, postar, avaliar, denunciar e pedir para virar organizador quando `app.auth.require-verified-email=true` (padrão em prod; `false` em dev e test). Sem verificação: 403 `email-not-verified`.
- **Excluir a própria conta:** exige a senha; o resto está na seção 5.1, item 5 (`AccountLifecycleService`).
- **Busca de pessoas** (`GET /users?q=`): mínimo de 2 caracteres; não mostra contas banidas nem excluídas, nem quem tem bloqueio com quem busca (nos dois sentidos); mostra contas privadas.
- **Perfil público:** traz `followStatus` (NONE, REQUESTED, FOLLOWING) para quem está logado; conta banida → 404, exceto para ADMIN; entre duas pessoas que se bloquearam, 404 nos dois sentidos.
- **Admin:** banir e reativar seguem a seção 5.1, item 4; remover segue o item 5. Banir de novo uma conta já banida não faz nada. Um ADMIN não bane, remove nem rebaixa a si mesmo. Mudar o papel para ORGANIZER ou ADMIN apaga os bloqueios da pessoa (seção 5.1, item 2).
- **Exportação (LGPD):** perfil, quem segue e é seguido, bloqueios, locais seguidos, likes, favoritos, presenças, avaliações, posts, comentários e denúncias feitas.

**OrganizerRequestService**
- Só USER solicita virar organizador; uma solicitação pendente por vez; após rejeição, 7 dias de espera. Aprovar exige a conta ativa (409 `account-not-active`). A aprovação muda o papel na mesma transação e apaga os bloqueios da pessoa (organizador não participa de bloqueios); o token antigo passa a receber 401 `token-stale` e o refresh já traz o novo papel. O usuário é notificado da decisão.

**FollowService / BlockService**
- Não segue a si mesmo (400) nem usuário inexistente ou banido (404). `INSERT ... ON CONFLICT DO NOTHING`.
- Conta privada: seguir cria um pedido; aceitar exige as duas contas ativas; recusar e remover seguidor são idempotentes; deixar de seguir também cancela um pedido pendente (seção 5.1).
- Bloqueio: seção 5.1, item 2. Só entre usuários comuns (`BlockPolicy.requireCanBlock`, 403 `block-not-allowed`). Entre duas pessoas que se bloquearam, uma não existe para a outra: seguir, aceitar ou recusar pedido respondem 404, nos dois sentidos. Bloquear e desbloquear procuram o usuário sem o efeito do bloqueio (`UserService.requireExistingByUsername`), para dar para desbloquear mesmo num bloqueio mútuo.

**PartyService / PartyLookup / OrganizerPartiesService / PartyMaintenanceService**
- `endsAt > startsAt`, duração máxima de 72h, início no futuro (ADMIN pode criar no passado), link de ingresso em https, 1 a 5 gêneros existentes, até 10 imagens do próprio usuário, até 30 nomes no line-up.
- **Preço:** `pricing` é obrigatório na criação. PAID exige `priceMin` e/ou `priceMax` com valor maior que zero e `priceMin <= priceMax`; FREE e UNKNOWN não aceitam valores. No PATCH, mandar só um valor, sem `pricing`, mantém o outro (e transforma a festa em PAID); com `pricing: PAID` e algum valor, os dois são substituídos e o que não veio é apagado.
- **O que dá para fazer agora** (`viewer.canMarkGoing`, `canMarkAttended`, `canRate`): calculado com `Party.acceptsGoing` e `Party.isWithinWindowAfterEnd`, para o cliente não repetir estados e prazos. As regras da conta são conferidas só na ação.
- **Fuso:** o card (`PartySummaryResponse`) e o detalhe trazem o `timezone` da festa, no qual o cliente mostra as datas.
- **Classificação etária:** festa manual precisa informar (não aceita `NAO_INFORMADA`).
- **Local:** `venueId` (local cadastrado) **ou** os dados do local, nunca os dois.
- Estados: `RASCUNHO → PUBLICADA → (ADIADA → PUBLICADA) → CANCELADA | ENCERRADA`; `SUSPENSA` enquanto o organizador está banido (volta ao status anterior quando ele é reativado); `REMOVIDA` pela moderação. Transição inválida → 409. Rascunho é excluído, não cancelado.
- **Quem gerencia** (editar, publicar, adiar, remarcar, repetir, cancelar, excluir rascunho): `OrganizerPolicy` (seção 5.1, item 3). Festa importada sem organizador só é gerida por ADMIN.
- Festa ENCERRADA, CANCELADA, SUSPENSA ou REMOVIDA só é editada por ADMIN; a SUSPENSA ainda pode ser cancelada. Editar uma festa importada liga `sync_locked`.
- **Adiar** (`postpone`): só festa PUBLICADA que não terminou. A festa adiada sai das buscas, continua acessível pelo link, mantém as presenças e aceita "vou". A data só muda por `reschedule`, que a devolve a PUBLICADA.
- **Repetir** (`repeat`): cria de 1 a 12 cópias (semanal, quinzenal ou mensal, no mesmo horário local), todas com o mesmo `series_id` da original. Nascem como rascunho; com `publish=true` e a original publicada, nascem publicadas e o feed recebe uma única entrada. As cópias são festas MANUAIS do mesmo organizador. Festa importada sem organizador não é repetida (409 `not-repeatable`, decisão do dono do projeto): ela reflete a agenda do provedor; depois de reivindicada, pode ser. Como festa manual exige classificação etária, uma original importada com `NAO_INFORMADA` gera cópias com `DEZOITO`.
- **Festas de um organizador** (`GET /users/{username}/parties`): seguem a regra do perfil (`ContentVisibilityPolicy.isProfileVisibleTo`), então dão 404 também entre duas pessoas que se bloquearam (o que só ocorre com um ex-organizador rebaixado).
- Publicar, cancelar, adiar, remarcar e mudar data ou local de festa publicada geram eventos de domínio (feed e notificações). Mudar a data gera `PartyRescheduled`; mudar só o local gera `PartyScheduleChanged`. Edição e cancelamento feitos por quem não é o dono entram na auditoria.
- `PartyLookup` centraliza a visibilidade da festa: rascunho só existe para o dono e ADMIN (404); festa REMOVIDA também, e para os demais responde 410; interações nunca valem para elas.
- `OrganizerPartiesService` aplica às festas o estado da conta do organizador: suspende (banimento), retoma (reativação) e cancela (exclusão).
- Jobs: encerrar festas a cada 10 min; recalcular `trending_score` a cada 15 min (likes peso 1, "vou" 1,5, favoritos 2, últimos 7 dias, meia-vida de 48h); lembrete a cada 15 min para quem marcou "vou" em festa PUBLICADA que começa dentro de `app.attendance.reminder-lead` (24h), um por pessoa, festa e data de início (seção 5.1, item 8).

**PartyClaimService**
- Só ORGANIZER ou ADMIN reivindica, e só festa importada ainda sem organizador; uma reivindicação pendente por usuário e festa.
- Aprovar exige que o reivindicante esteja ativo e ainda seja organizador (409); entrega a festa a ele e rejeita as outras reivindicações pendentes dela. A decisão é auditada e notificada.

**VenueService**
- Só ORGANIZER ou ADMIN cadastra. Edita quem cadastrou e ainda é ORGANIZER, ou ADMIN (`OrganizerPolicy`); local importado, só ADMIN. Mudar nome, endereço, cidade ou coordenadas atualiza a cópia nas festas futuras do local (até 500).
- Seguir um local é idempotente e mantém `follower_count`; quem segue é notificado quando uma festa é publicada nele, inclusive quando a importação traz uma festa nova (publicada e futura) para o local (decisão do dono do projeto; o aviso sai sem autor).

**PartySearchService / PartySearchRepositoryImpl**
- SQL nativo montado só com fragmentos fixos e parâmetros nomeados. Só festas PUBLICADA.
- Raio com `ST_DWithin` e distância com `ST_Distance` (devolvida como `distanceKm`). Área do mapa com `ST_Intersects` sobre o envelope dos quatro cantos, que vêm juntos e com mínimo menor que máximo.
- Cidade comparada por `city_normalized`. Texto (`q`) comparado com `search_text` por `LIKE`, com índice de trigramas.
- `free=true` traz só `price_type = FREE`. `priceMax` traz as gratuitas e as pagas cujo menor preço cabe no valor; preço desconhecido fica de fora.
- Popularidade = `like_count + 2 * favorite_count + going_count`. **Ordenação por nota usa média bayesiana**: `(prior-weight × prior-mean + rating_sum) / (prior-weight + rating_count)`, com `app.rating.prior-mean` 3,5 e `prior-weight` 5; festas sem avaliação ficam por último.
- "Hoje" e "fim de semana" (sexta 18h a domingo 23h59) são calculados **no fuso de cada festa** (`DateRanges`).

**PartyLikeService / FavoriteService**
- Idempotentes; o contador só muda se o insert ou o delete afetou uma linha.
- **Diferença entre os dois:** o like é um sinal público (aparece no feed de quem me segue); o favorito é uma lista particular e pesa o dobro na popularidade e no "em alta". Quem favoritou é avisado quando a festa muda, é adiada ou cancelada.

**AttendanceService**
- GOING: festa PUBLICADA antes do término, ou ADIADA. A classificação etária é salvaguarda (seção 5.1, item 1): barra com 422 `age-restricted` quem informou uma idade abaixo da exigida, o que só acontece com `app.signup.min-age` abaixo de 18.
- ATTENDED: depois do término, até `app.attendance.attended-window` (30 dias); não vale para festa cancelada, adiada ou suspensa. Exige ter marcado "vou" **antes do início** ou uma conta com pelo menos `app.attendance.min-account-age` (3 dias); senão 422 `account-too-new`.
- GOING existente vira ATTENDED e `going_count` diminui. Remover ATTENDED com avaliação → 409.
- **Minhas presenças** (`when`): `upcoming` traz as que não terminaram e as adiadas, a mais próxima primeiro; `past`, as que já terminaram, a mais recente primeiro.
- **Lista de participantes** exige login. Cada pessoa aparece conforme o seu `attendanceVisibility`: EVERYONE (qualquer usuário logado), FOLLOWERS (padrão: só quem a segue) ou NOBODY; conta privada aparece no máximo para os seguidores. Quem gere a festa (`OrganizerPolicy`) e ADMIN veem todos; contas banidas e bloqueios nos dois sentidos escondem a pessoa.

**RatingService**
- Exige festa terminada, não cancelada, adiada nem suspensa, ATTENDED, e no máximo `app.rating.window` (60 dias) depois do término.
- **O organizador não avalia a própria festa** (403 `own-party`). Quem foi bloqueado pelo organizador avalia normalmente (seção 5.1, item 2).
- Upsert por `(user, party)`; ajusta `rating_sum` e `rating_count` pelo delta. Remover a avaliação de uma conta banida não desconta de novo (ela já saiu da média).
- Quem gere a festa (`OrganizerPolicy`) ou ADMIN publica **uma resposta** por avaliação; repetir substitui a anterior. O autor da avaliação é notificado. Resposta desatualizada: seção 5.1, item 7.

**PostService / CommentService**
- Post e comentário não valem para rascunho nem para festa removida; post não vale para festa cancelada.
- Quem foi bloqueado não comenta no post nem responde ao comentário de quem o bloqueou (`BlockPolicy`); nas festas, isso só acontece se o organizador for um ex-organizador rebaixado a USER.
- `parentId` precisa ser um comentário de topo do mesmo alvo e não removido (422).
- Listagens e acesso direto seguem a `ContentVisibilityPolicy` (banimento, conta privada, `hiddenByBlock`).
- Criar e editar passam o texto pelo `MentionService`; as respostas trazem `mentions` (abaixo). Comentário removido vem sem menções.
- Remoção é soft e **decrementa** `reply_count` e `comment_count`. Um comentário de topo removido só continua listado (como "[removido]", sem autor) enquanto tiver respostas.
- Edição só pelo autor; remoção pelo autor, por quem modera a festa ou por ADMIN (`ContentModerationPolicy`). Remoção feita por quem não é o autor entra na auditoria.

**MentionService / Mentions**
- `@username` em comentários e posts. `Mentions.extractHandles` segue o formato do username (`[A-Za-z0-9._]{3,30}`): o @ não pode vir colado a letra, número, ponto ou outro @ (`joao@email.com` não é menção), pontos no fim são pontuação (`@ana.` menciona `ana`) e valem até 10 pessoas distintas por texto; as seguintes ficam como texto comum.
- O texto é guardado como foi escrito. Cada menção válida vira uma linha em `mentions` e sai na resposta como `mentions: [{handle, username}]`: `handle` é o trecho do texto (sem @, em minúsculas), para o cliente transformá-lo em link; `username` é o username atual, para abrir o perfil.
- Só contas ativas são mencionadas. **Quem se bloqueou não se menciona**, nos dois sentidos: o trecho fica como texto comum, sem link e sem aviso (seção 5.1, item 2).
- As menções aparecem para todos que veem o conteúdo, sem filtro por quem está vendo. Se quem vê não pode abrir o perfil mencionado (bloqueio, conta banida), a menção aparece e o perfil responde 404.
- Quem é mencionado pela primeira vez num texto recebe `COMMENT_MENTION` ou `POST_MENTION`, desde que consiga ver o conteúdo (post de conta privada só avisa seguidores) e não receba já `COMMENT_REPLY` ou `POST_COMMENT` pelo mesmo comentário.
- Editar compara as menções do texto com as gravadas: mantém as que continuam (inclusive se o mencionado trocou de username depois), cria as novas, apaga as que saíram e só avisa as novas; se o texto passa a escrever a mesma pessoa pelo username novo, a menção é reaproveitada. As mantidas passam de novo pela regra do bloqueio.
- Conta excluída: as menções a ela são apagadas (o texto fica). Comentário ou post apagado fisicamente leva as menções junto (`ON DELETE CASCADE`).

**ReportService**
- Alvos: festa, comentário, post e avaliação. Uma denúncia por usuário e alvo; não se denuncia o próprio conteúdo; o alvo precisa estar visível para quem denuncia (`ContentVisibilityPolicy`).
- Comentário ou post com `app.reports.auto-hide-threshold` (5) denúncias abertas **de contas com pelo menos `app.reports.min-reporter-account-age` (7 dias)** é ocultado até a decisão. Festas e avaliações nunca são ocultadas automaticamente.
- A fila do ADMIN traz o conteúdo denunciado (`ReportResponse.content`), com uma consulta por tipo de alvo, inclusive o que está oculto ou removido: as rotas públicas dele respondem 404.
- A decisão fecha todas as denúncias abertas do alvo. REMOVE_CONTENT remove o comentário, o post ou a avaliação, ou **retira a festa do ar** (status REMOVIDA; avisos na seção 5.1, item 6). DISMISS restaura o que foi ocultado automaticamente, com os contadores e a atividade do feed.
- Toda decisão entra na auditoria.

**AuditService**
- `moderation_actions` registra quem fez o quê: mudança de papel, banimento, reativação e remoção de usuário, decisão de solicitação de organizador e de reivindicação, edição, cancelamento e remoção de festa por terceiros, remoção de comentário, post e avaliação, denúncias descartadas e disparo manual da importação.

**FeedService / ActivityRecorder**
- Os services publicam `DomainEvent`; o `ActivityRecorder` grava após o commit, de forma assíncrona. Desfazer a ação apaga a atividade; restaurar conteúdo ocultado por denúncias a recria com a data original.
- O feed ignora festas em rascunho ou removidas e atores excluídos ou banidos. O bloqueio desfaz os follows, então o conteúdo de quem foi bloqueado não chega ao feed. Atividades com mais de 90 dias são apagadas.
- O "vou" (`ATTENDING`) de quem escolheu `attendanceVisibility = NOBODY` não aparece no feed; o filtro é na leitura, então mudar a preferência vale também para as atividades antigas. Com FOLLOWERS e EVERYONE nada muda, porque o feed só mostra quem eu sigo.
- Eventos do sistema (ator `DomainEvent.SYSTEM`, a importação) não entram no feed: não há um usuário autor.
- Quando a primeira página vem vazia, `suggestions` traz até 10 festas em alta na cidade do usuário (ou de qualquer lugar, se não houver nenhuma).

**NotificationService / NotificationRecorder**
- O `NotificationRecorder` consome os mesmos eventos, após o commit e de forma assíncrona. Ninguém é notificado da própria ação, e não há notificação individual entre duas pessoas quando uma bloqueou a outra. Avisos em massa sobre uma festa chegam a todos que iam; se o organizador (um ex-organizador rebaixado a USER) bloqueou quem recebe, o `NotificationService` os entrega sem o autor.
- Tipos: `NEW_FOLLOWER`, `FOLLOW_REQUEST` (para o dono da conta privada), `FOLLOW_ACCEPTED` (para quem pediu), `COMMENT_REPLY`, `POST_COMMENT`, `COMMENT_MENTION` (`targetId` é o comentário de topo da conversa) e `POST_MENTION` (`targetId` é o post), `PARTY_RATED` e `RATING_EDITED` (para o organizador), `RATING_REPLY`, `PARTY_CHANGED` (local), `PARTY_RESCHEDULED` (data), `PARTY_POSTPONED`, `PARTY_CANCELLED`, `PARTY_SUSPENDED`, `PARTY_RESUMED` (para quem marcou "vou" ou favoritou), `PARTY_REMINDER`, `NEW_PARTY_AT_VENUE` (para quem segue o local), `PARTY_REMOVED` (para o organizador, com link; para quem ia, só com a cópia do título e da data), `ORGANIZER_REQUEST_APPROVED/REJECTED`, `PARTY_CLAIM_APPROVED/REJECTED`. O texto do pedido usou "FESTA_REMOVIDA" e "FESTA_REMARCADA": no código são `PARTY_REMOVED` e `PARTY_RESCHEDULED`, no padrão em inglês dos demais tipos.
- Na leitura, o link para a festa (`partyId`) só vem quando quem recebe ainda pode abri-la; um ator que foi banido ou excluído depois não é mostrado.
- As notificações ficam no app (`GET /notifications`); não há push nem e-mail. Notificações com mais de 90 dias são apagadas.

**MediaService / StorageService / MediaCleanupService**
- Presign aceita jpeg, png e webp; 5 MB para avatar e 10 MB para as demais. Chave `public/{avatar|party|post|venue}/{userPublicId}/{uuid}.{ext}`; a URL expira em 10 min.
- Em dev, `LocalStorageService` simula a URL assinada com HMAC (`app.storage.signing-secret`, obrigatório no storage local) e serve `/files/public/**`.
- A limpeza diária apaga arquivos com mais de `app.storage.orphan-retention` (24h) sem referência em `users.photo_key`, `venues.image_key`, `party_images` ou `post_images`.

**AccountMailer / MailDispatcher**
- E-mails: verificação da conta, redefinição de senha, confirmação de troca de e-mail e aviso de conta bloqueada. Os links apontam para `app.mail.link-base-url` (o app web): `/verify-email`, `/reset-password` e `/confirm-email`, com `?token=`. Cada um traz também o link do app do celular (`app.mail.app-link-base-url`, padrão `findparty://`; vazio desliga) e o código solto para colar no app.
- O envio acontece depois do commit, de forma assíncrona; uma falha de envio é registrada no log e não desfaz a operação.

---

## 6. Segurança

- **Perfil obrigatório:** não há perfil padrão. Sem `SPRING_PROFILES_ACTIVE` a aplicação não sobe; `app.jwt.secret` não tem valor padrão fora de `dev` e `test`.
- **Access token:** JWT HS256, 15 min. Claims: `sub` (public_id), `username`, `role`, `iss`, `iat`, `exp`, `jti`. O segredo (`app.jwt.secret`) precisa ter pelo menos 32 bytes.
- **Refresh token:** valor aleatório de 256 bits, 30 dias; o banco guarda só o hash SHA-256. Entregue no body para web e mobile.
- **SecurityFilterChain:** stateless, CSRF desligado, CORS por `app.cors.allowed-origins`. GETs públicos liberados por rota (festas, perfis, seguidores, posts, comentários, locais, gêneros); `/admin/**` exige ADMIN; o resto exige login, inclusive `GET /parties/{id}/attendees` e `GET /users?q=`. `@PreAuthorize` na criação de festa e de local e nos controllers de admin.
- **Autorização e visibilidade** nas políticas de `security/` (seção 5.1), consultadas pelos services. A URL só diz se a rota é pública, autenticada ou de ADMIN; quem pode o quê sobre cada recurso é decidido pelas políticas.
- **Rate limit** (`RateLimitFilter`, depois da autenticação): login 10/min por IP, cadastro 10/h por IP, refresh 30/min por IP, **e-mails de conta 5/h** (esqueci a senha por IP; reenvio da verificação e troca de e-mail por usuário), presign 20/min, denúncias 20/h e demais escritas 60/min por usuário. Resposta 429 com `Retry-After`. `app.rate-limit.store=memory` (uma instância) ou `postgres` (várias; padrão em prod; libera a requisição se o banco falhar).
- **Bloqueio de login por conta** depois de 5 senhas erradas (seção 5), complementar ao limite por IP.
- **IP do cliente:** em prod, `server.forward-headers-strategy=native` só aceita `X-Forwarded-For` de proxies confiáveis (redes privadas, por padrão). Fora de prod o header é ignorado.
- **Privacidade:** contas privadas; lista de participantes só para logados e conforme `attendanceVisibility`; favoritos privados; bloqueio entre usuários comuns, com os perfis invisíveis nos dois sentidos e sem menções entre os dois; conta banida invisível (404) para quem não é ADMIN; exportação dos próprios dados.
- Erros de autenticação e autorização também saem como Problem Details. DTOs com senha ou token mascaram o `toString`.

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
      │     PartyUpsertService.markMissing()                 (só se todas as páginas da cidade foram lidas)
      └─ SyncRunService.finish() + SyncMetrics.recordRun()
EventProvider ← TicketmasterEventProvider ← TicketmasterClient (@HttpExchange GET /discovery/v2/events.json)
```
- `EventProvider`: `id()`, `isEnabled()`, `fetch(query, page)`. Os providers são injetados como `List<EventProvider>`.
- **Mapeamento** (`TicketmasterMapper`): id, nome, `info`/`pleaseNote`, data de início (sem horário assume 22h; sem término assume 6h de duração), fuso, o primeiro local do evento (que precisa ter coordenadas e cidade) com o id dele no provedor, faixa de preço, gêneros via `genre_mappings` (sem mapeamento cai em "outros"), **line-up** (as `attractions`, sem repetição, até 30), até 3 imagens (prefere 16:9; guarda a URL externa), link do ingresso e **status** (`cancelled` → cancelado; `postponed` → adiado; os demais, inclusive `rescheduled`, ativo). Evento sem nome, local, coordenadas, cidade ou data é ignorado com motivo.
- **Upsert idempotente** em Java, chaveado por `(provider, external_id)`: atualiza se existe, cria se não. Festa com `sync_locked` não é sobrescrita.
  - Sem faixa de preço, a festa fica com `price_type = UNKNOWN`. Sem exigência de maioridade informada, a classificação fica `NAO_INFORMADA`.
  - Evento com id de local cria ou atualiza o `venue` importado e liga a festa a ele.
  - Cancelado no provedor cancela a festa; adiado a coloca em ADIADA; ativo de novo a remarca. Os avisos seguem as regras da edição manual, com o sistema como autor: cancelamento → `PARTY_CANCELLED`; adiamento → `PARTY_POSTPONED`; data nova ou reativação de festa adiada → `PartyRescheduled` (`PARTY_RESCHEDULED`, com novo lembrete); só o local mudou → `PartyScheduleChanged` (`PARTY_CHANGED`).
  - Festa nova, publicada e futura, num local do provedor publica `PartyPublished`: quem segue o local recebe `NEW_PARTY_AT_VENUE`. Não entra no feed.
- **Festa que some do provedor:** ao fim de uma busca completa da cidade, as festas futuras importadas que não vieram têm `missed_syncs` incrementado. Com `app.sync.stale-after-missed-runs` (3) faltas seguidas, o detalhe da festa vem com `stale: true` ("não confirmada"). A festa não é cancelada automaticamente.
- **Volume por execução:** cidades de `app.sync.cities` (hoje São Paulo, Rio de Janeiro e Belo Horizonte), eventos dos próximos `days-ahead` (60) dias, até `pages-per-city` (5) páginas de 100 eventos por cidade.
- **Falhas:** `@Retryable` (até 3 novas tentativas além da primeira, espera exponencial a partir de 1s, com jitter) para 429, 5xx e rede, respeitando `Retry-After` de até 10s; 401/403 abortam; outros 4xx não são repetidos; erro de evento vai para `sync_run_errors` e a execução segue (PARTIAL); erro de cidade passa para a próxima.
- **Limites:** 4 req/s (em memória, por instância) e **orçamento diário de chamadas contado no banco** (`provider_daily_usage`, `daily-budget` 4.000), que vale entre instâncias e reinícios. Cada tentativa, inclusive as de retry, conta.
- Execução presa em RUNNING por mais de 2h é marcada como FAILED. O disparo manual é auditado.
- **Métricas:** `findparty.sync.runs`, `findparty.sync.duration`, `findparty.sync.events`, `findparty.sync.last.success`, `findparty.provider.requests`.

---

## 8. Aspectos transversais

- **Erros (RFC 9457):** `ApiException` já carrega um `ProblemDetail` com `type` (`https://findparty.app/problems/<code>`) e `code`. O `GlobalExceptionHandler` trata validação (400 com `errors: [{field, message}]`), violação de integridade e edição concorrente (409), acesso negado (403) e erros do próprio Spring, sempre com `code`. Regra de negócio é 422; ação proibida para o usuário é 403.
- **Paginação:** `PageQuery` → `PageResponse.of(page, mapper)`. `size` acima de 100 é reduzido a 100; `page` negativa ou `size` zero dão 400.
- **Datas** em ISO-8601 (`Instant`), campos em camelCase, ids públicos em UUID.
- **Eventos de domínio:** `DomainEvent` (sealed). Consumidores após o commit e assíncronos: `ActivityRecorder` (feed), `NotificationRecorder` (notificações) e `MailDispatcher` (e-mails, por `MailMessage`). O ator `DomainEvent.SYSTEM` (-1) identifica ações da importação. Eventos de festa: publicada, curtida, avaliada, avaliação editada e respondida, local alterado (`PartyScheduleChanged`), data alterada (`PartyRescheduled`), adiada, cancelada, suspensa, retomada, removida, reivindicação decidida. Eventos de usuário: seguido, pedido para seguir, pedido aceito, solicitação de organizador decidida, mencionado (`UserMentioned`, num comentário ou post).
- **Observabilidade:** Actuator com probes de liveness e readiness, métricas Prometheus, logs estruturados ECS em prod, porta de management separada em prod.
- **Perfis:** `dev` sobe o `compose.yaml`, cria o ADMIN inicial (com os valores de dev de `app.bootstrap-admin`) e escreve os e-mails no log. O `AdminBootstrap` roda em qualquer perfil: em prod cria o primeiro ADMIN se `APP_ADMIN_EMAIL` e `APP_ADMIN_PASSWORD` estiverem definidos e ainda não houver nenhum; `test` é o dos testes; `prod` lê tudo de variáveis de ambiente (lista no `README.md`).
- **Jobs** (`scheduler/`): encerrar festas (10 min), trending (15 min), lembretes (15 min), limpeza diária às 04:30 (refresh tokens e tokens de e-mail expirados, atividades e notificações com mais de 90 dias, uso de provedores com mais de 30 dias, uploads órfãos), importação (`app.sync.cron`) e limpeza do rate limit (30 min).

---

## 9. Testes

| Tipo | Classes | Docker |
|---|---|---|
| Unitários de service | `AuthServiceTest`, `AccountServiceTest`, `UserTokenServiceTest`, `RefreshTokenServiceTest`, `UserServiceTest`, `AccountLifecycleServiceTest`, `CurrentUserServiceTest`, `FollowServiceTest`, `BlockServiceTest`, `PartyServiceTest`, `PartyLookupTest`, `DateRangesTest`, `AttendanceServiceTest`, `RatingServiceTest`, `CommentServiceTest`, `ReportServiceTest`, `MentionServiceTest`, `PartyUpsertServiceTest`, `MediaCleanupServiceTest`, `AccountMailerTest` | não |
| Políticas (`security/`) | `OrganizerPolicyTest`, `AccountStatePolicyTest`, `BlockPolicyTest`, `ContentModerationPolicyTest`, `ContentVisibilityPolicyTest` (a matriz abaixo) | não |
| Demais unitários | `PartyWindowsTest` (estados e prazos de "vou", "fui" e avaliação), `MentionsTest` (extração dos @username), `NotificationMapperTest`, `ActivityRecorderTest` (eventos do sistema fora do feed), `RateLimitFilterTest`, `PostgresRateLimiterTest`, `TicketmasterMapperTest`, `TicketmasterEventProviderTest` (retry com o `CoreConfig` real e cliente HTTP simulado) | não |
| Controller | `PartyControllerTest` (`@WebMvcTest` com a cadeia de segurança) | não |
| Contexto | `ContextSmokeTest`: sobe a aplicação inteira com H2 só como conexão (beans, segurança, JPA, JPQL, OpenAPI, proxy do provider) | não |
| Arquitetura | `ArchitectureTest` (ArchUnit) | não |
| Integração | base `AbstractIntegrationTest`; `AuthFlowIntegrationTest`, `PartyFlowIntegrationTest`, `PolicyRulesIntegrationTest`, `ClientStateIntegrationTest` (o que a API informa para o cliente mostrar o botão certo), `AgeRatingIntegrationTest` (`app.signup.min-age=16`), `SyncIdempotencyIntegrationTest`, `RateLimitRepositoryIntegrationTest` (PostGIS via Testcontainers) | **sim** |

Comandos: `./mvnw verify` roda tudo; `./mvnw test "-Dtest=!*IntegrationTest" "-Dsurefire.failIfNoSpecifiedTests=false"` roda só o que não precisa de Docker.

`TestFixtures` oferece `user(...)`, `banned(user)`, `party(...)`, `props()` e `props(idadeMínima)`, `principal(user)`, `currentUser(users...)` (um `CurrentUserService` falso que resolve o principal para os usuários informados) e as políticas reais sobre repositórios simulados (`blockPolicy`, `visibility`, `moderation`).

**Matriz de autorização e visibilidade.** `ContentVisibilityPolicyTest` gera todas as combinações de: estado da conta do autor (ATIVA, BANIDA, EXCLUIDA) × quem vê (anônimo, usuário, quem modera a festa, ADMIN) × quem vê bloqueou o autor (sim, não) × o autor bloqueou quem vê (sim, não) × conta privada (sim, não) × seguidor (sim, não) × tipo de conteúdo (comentário, post, avaliação), menos as que não existem (anônimo não bloqueia, não é bloqueado e não segue; organizador e ADMIN não participam de bloqueios): **234 casos**. As expectativas são a especificação da seção 5.1, escrita no teste de forma independente da política. Os poderes por papel e posse estão em `OrganizerPolicyTest`, e o estado da conta em `AccountStatePolicyTest`.

**Um teste de integração por caso da seção 5.1** (`PolicyRulesIntegrationTest`, salvo o item 1 com min-age 16, que fica no `AgeRatingIntegrationTest`):

| Caso | Teste |
|---|---|
| 1. Classificação etária | `withTheDefaultSignupAgeNobodyUnder18GetsAnAccount`; `AgeRatingIntegrationTest.sixteenYearOldCanSignUpButCannotMarkGoingOnAnAdultParty` |
| 2. Bloqueio e menções | `blockBetweenRegularUsersHidesProfilesBothWaysAndPreventsMentions`; `becomingOrganizerUndoesTheBlocks` |
| 3. Organizador rebaixado | `demotedOrganizerLosesEveryPowerAndRegainsThemWhenPromotedAgain` |
| 4. Usuário banido | `banHidesEverythingSuspendsPartiesAndIsReversible` |
| 5. Conta excluída | `deletingTheAccountCancelsPendingRequestsCleansUpAndKeepsConversationsAnonymized`; `approvalIsRefusedWhenTheRequesterIsNoLongerActive` |
| 6. Festa removida | `audienceOfARemovedPartyGetsANotificationWithoutALink`; `PartyFlowIntegrationTest.partyRemovedByModerationDisappearsForThePublicButNotForItsOwner` |
| 7. Resposta desatualizada | `replyBecomesOutdatedWhenTheRatingIsEditedAndEditingTheReplyClearsIt` |
| 8. Lembrete de festa remarcada | `rescheduledPartyWarnsTheAudienceAndGetsANewReminder` |
| Conta privada | `privateAccountTurnsFollowIntoARequestAndClosesItsContent` |

**Lacunas de teste:** contadores sob concorrência, feed com cursor e sugestões, `NotificationRecorder`, `VenueService`, `PartyClaimService`, `DataExportService`, busca (`PartySearchService`), demais controllers e todo o SQL nativo, que só os testes de integração exercitam.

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
| 9. Contas | verificação de e-mail, recuperação de senha, troca de e-mail e de username, bloqueio de login, data de nascimento e termos, exportação de dados | feito |
| 10. Festas, 2ª rodada | preço em três estados, locais, line-up, adiamento, séries, reivindicação de festa importada, busca por área do mapa e por texto indexado, média bayesiana, resposta do organizador | feito |
| 11. Convivência e moderação | notificações, bloqueio entre usuários, privacidade da lista de participantes, status REMOVIDA, denúncia de avaliação, trilha de auditoria | feito |
| 12. Políticas e contas privadas | regras de permissão e visibilidade centralizadas em `security/`, as 8 decisões da seção 5.1, status SUSPENSA, banimento reversível, exclusão completa da conta, contas privadas com pedidos para seguir | feito |
| 13. Menções e bloqueio entre usuários comuns | `@username` em comentários e posts com notificação, bloqueio restrito ao papel USER, perfis invisíveis nos dois sentidos entre quem se bloqueou | feito |

**Validação (02/01/2027, JDK 25, Maven 3.10.0, Docker):** os **517 testes sem Docker passam** (234 deles são os casos da matriz de visibilidade). Os **30 testes de integração** também passam contra um PostGIS real (rodados pela primeira vez em 29/12/2026). A aplicação também subiu com banco real e foi usada pelo app mobile (cadastro, busca, interações, posts com foto, denúncias, organizador e moderação).

O que essa primeira execução revelou:
- a V11 não aplicava em banco nenhum: `NAO_INFORMADA` não cabia no `VARCHAR(10)` de `parties.age_rating` (corrigido);
- buscar pessoas, contas ou locais com `_` ou `%` não achava nada, porque o `LIKE` do JPQL não tinha `escape` (corrigido);
- comentar no post de quem bloqueou responde 404, e não 403 `blocked` como estava documentado: o post já está oculto para quem foi bloqueado. O teste e a documentação passaram a seguir o código.

Ficam sem validação: a imagem do `Dockerfile`, o envio real de e-mail (SMTP), as chamadas reais à Ticketmaster e ao S3, e o SQL sob concorrência ou carga.

---

## 11. Riscos, limitações e perguntas em aberto

**Riscos**
1. O SQL nativo rodou contra um PostGIS real só com poucos dados (ver a validação acima); desempenho e concorrência não foram medidos.
2. Cobertura da Ticketmaster no Brasil não medida. Se for baixa, entra outro adapter (PredictHQ é pago).
3. Termos de uso da Ticketmaster (atribuição, cache, imagens) precisam de revisão antes de produção.
4. O feed calculado na leitura degrada para quem segue muita gente; a evolução é gravar o feed na escrita.
5. As migrations V1 e V9 executam `CREATE EXTENSION` (`postgis`, `pg_trgm`); em banco gerenciado o usuário precisa dessa permissão.
6. O wrapper `mvnw` / `mvnw.cmd` foi escrito à mão; para trocar pelos scripts oficiais, `mvn -N wrapper:wrapper`.

**Limitações conhecidas**
- Notificações só dentro do app: não há push nem e-mail de notificação.
- A idade é autodeclarada. Com a idade mínima de cadastro padrão (18) a classificação etária é só informativa (seção 5.1, item 1). Contas criadas antes da V9 (e o ADMIN inicial) não têm data de nascimento.
- Organizadores e administradores não têm como bloquear ninguém: contra assédio, o caminho é a denúncia e a moderação.
- Menções: no máximo 10 pessoas por texto; quando o mencionado troca de username, o texto antigo continua com o nome anterior (o link segue certo, pelo `username` da menção); a menção bloqueada não avisa quem escreveu que o @ ficou sem link.
- Reabrir uma conta privada aceita os pedidos pendentes sem avisar quem pediu.
- Quem é banido e reativado tem as festas suspensas de volta, mas uma festa que já terminou durante a suspensão só é encerrada pelo job seguinte.
- A busca por texto usa `LIKE '%termo%'` sobre um texto sem acento: não há ranking por relevância, sinônimos nem tolerância a erro de digitação.
- Festa adiada não aparece na busca, só pelo link, na página do organizador, na do local e na série.
- Festa que some do provedor é só sinalizada (`stale`), nunca cancelada automaticamente.
- O contador de avaliações do perfil conta também as de festas removidas pela moderação, que a lista não mostra.
- Token expirado em rota pública devolve 401.
- O limite de 4 req/s da Ticketmaster é por instância (o orçamento diário é compartilhado).
- O parâmetro `sort` de `/parties` aceita só `date`, `popularity`, `rating` e `distance`, e o de `/parties/{id}/ratings` só `createdAt` e `score` (outro valor → 400 `invalid-sort`); as outras listagens não têm ordenação escolhida pelo cliente.
- Fora do escopo: autocompletar de menções, menções em avaliações e respostas do organizador, verificação em duas etapas, check-in verificado (QR code), venda de ingressos.

**Decisões assumidas (podem mudar)**
- PUT/DELETE idempotentes para follow, bloqueio, like, favorito e seguir local.
- Like e favorito continuam separados (sinal público × lista particular).
- Janela de 30 dias para "fui" e de 60 dias para avaliar.
- Idade mínima de 18 anos para criar conta (`app.signup.min-age`).
- Lista de participantes exige login e, por padrão, cada pessoa só aparece para os seus seguidores (`FOLLOWERS`).
- Em conta privada, comentários e avaliações continuam públicos; só os posts e as listas do perfil fecham.
- Favoritos privados; likes e avaliações públicos.
- Festas importadas sem organizador até alguém reivindicar.
- Access token de 15 min e refresh de 30 dias.

**Perguntas em aberto**
1. No web, o refresh token deve ir em cookie HttpOnly ou continuar no body?
2. Notificações por push (FCM/APNs) e por e-mail entram no escopo?
3. Quais cidades a importação cobre no início, e há orçamento para um provedor pago?
4. Onde a produção vai rodar, e qual serviço de e-mail será usado?
