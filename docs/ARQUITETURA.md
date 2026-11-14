# Arquitetura do FindParty API

Este documento descreve o que o projeto faz e como está construído. O `CLAUDE.md` traz o mesmo conteúdo em forma de plano (estrutura de pastas, tabelas, endpoints e regras por service) e deve ser mantido em sincronia com este documento e com o código.

## 1. O que o sistema faz

É o backend (API REST, JSON) de um app para descobrir festas na cidade, consumido por um app web e um app mobile. Não há telas aqui.

| Quem | O que pode fazer |
|---|---|
| Visitante (sem login) | Buscar festas, ver detalhes, comentários, posts, avaliações e perfis públicos |
| USER | Tudo acima, mais: seguir pessoas, curtir, favoritar, marcar "vou" e "fui", avaliar, comentar, publicar posts, denunciar, pedir para virar organizador |
| ORGANIZER | Tudo acima, mais: criar, editar, publicar e cancelar as próprias festas, e moderar comentários e posts das próprias festas |
| ADMIN | Tudo acima, mais: moderar usuários e conteúdo, aprovar organizadores, decidir denúncias, editar qualquer festa, disparar e acompanhar a importação |

As festas têm duas origens: **MANUAL** (criadas por organizadores) e **IMPORTADA** (trazidas periodicamente da Ticketmaster).

## 2. Stack

- Java 25, Spring Boot 4.1 (Spring Framework 7, Spring Security 7, Hibernate 7, Jackson 3)
- PostgreSQL com PostGIS (busca por raio), migrations com Flyway
- JWT assinado pelo próprio Spring Security (HS256), sem biblioteca de terceiros
- springdoc (Swagger), Actuator + Micrometer/Prometheus, Bucket4j (rate limit), AWS SDK v2 (S3)
- Testes: JUnit, Mockito, AssertJ, ArchUnit, Testcontainers
- Build: Maven, com wrapper (`mvnw` / `mvnw.cmd`)

## 3. Visão em camadas (MVC)

```mermaid
flowchart LR
    C[Cliente web/mobile] --> F[Filtros: JWT, rate limit, CORS]
    F --> CT[controller]
    CT --> S[service]
    S --> R[repository]
    R --> DB[(PostgreSQL + PostGIS)]
    S --> M[mapper] --> CT
    S --> ST[StorageService] --> S3[(Disco local / S3)]
    SCH[scheduler] --> S
    S --> INT[integration: EventProvider] --> TM[Ticketmaster API]
    S -. eventos de domínio .-> AR[ActivityRecorder] --> DB
```

Pacote base: `com.findparty.api`. Cada camada é uma pasta, com subpacotes por domínio (`auth`, `user`, `follow`, `party`, `interaction`, `rating`, `post`, `comment`, `feed`, `media`, `sync`, `report`).

| Pasta | Responsabilidade |
|---|---|
| `controller/` | Recebe a requisição, valida a entrada (`@Valid`) e chama um service. Não tem regra de negócio e só devolve DTOs. |
| `service/` | Regras de negócio e transações. Recebe e devolve DTOs; as entidades não saem daqui. |
| `repository/` | Spring Data JPA. SQL nativo só onde é necessário: busca geográfica, contadores atômicos, inserts idempotentes, rate limit. |
| `model/` | Entidades JPA e enums do domínio. |
| `dto/request`, `dto/response` | Records de entrada (com Bean Validation) e de saída (a "View" da API). |
| `mapper/` | Conversão entidade → DTO (classes `@Component` escritas à mão). |
| `security/` | Emissão e leitura do JWT, usuário autenticado, autorização por dono do recurso, rate limit. |
| `config/` | Segurança, CORS, prefixo da API, OpenAPI, clientes HTTP, propriedades tipadas (`AppProperties`). |
| `exception/` | Exceções de negócio e o handler global (Problem Details, RFC 9457). |
| `integration/` | Porta `EventProvider` e o adapter da Ticketmaster. |
| `scheduler/` | Jobs agendados. |
| `util/` | `GeoUtils` (pontos WGS84) e `TextUtils`. |

As regras de dependência entre camadas são verificadas por teste (`ArchitectureTest`): controller não usa repository nem entidade, DTO não referencia entidade, repository não usa service.

## 4. Domínios e regras principais

### Autenticação e usuários
- Cadastro com username e e-mail únicos (sem diferenciar maiúsculas), senha com BCrypt (custo 12).
- Login devolve **access token** (JWT, 15 min, com id público, username e papel) e **refresh token** (valor aleatório, 30 dias; o banco guarda só o hash SHA-256).
- Cada uso do refresh token gera um novo e invalida o anterior. Se um token já usado for reapresentado, todos os tokens daquela sessão são revogados (sinal de roubo).
- Erro de login é sempre o mesmo 401, sem revelar se o usuário existe.
- Excluir a conta é um soft delete com anonimização: nome, e-mail e username são trocados, os follows são removidos e as sessões encerradas. E-mail e username ficam livres para novo cadastro.
- **Papel no token:** a cada requisição autenticada, o `CurrentUserService` confere no banco que a conta está ativa e que o papel do token ainda é o atual. Se mudou, responde 401 `token-stale` e o cliente deve chamar `/auth/refresh`. Em `/admin/**` isso é garantido por um interceptor (`AdminAccessInterceptor`).
- Virar organizador: o usuário envia uma solicitação, um ADMIN aprova ou rejeita. Após rejeição, nova solicitação só depois de 7 dias.

### Seguir e feed
- Seguir e deixar de seguir são idempotentes (repetir não dá erro nem duplica). Não é possível seguir a si mesmo.
- Os services publicam **eventos de domínio** (`DomainEvent`). Depois do commit, o `ActivityRecorder` grava de forma assíncrona uma linha em `activities` (curtiu, avaliou, comentou, postou, vai, publicou festa). Desfazer a ação apaga a atividade.
- O feed é montado na leitura: atividades de quem eu sigo, mais recentes primeiro, com paginação por cursor. Atividades com mais de 90 dias são apagadas.

### Festas
- Estados: `RASCUNHO → PUBLICADA → CANCELADA | ENCERRADA`. Rascunho só é visto pelo dono e por ADMIN (para os demais, 404) e pode ser excluído; festa publicada só pode ser cancelada. Um job marca como ENCERRADA quando o horário de término passa.
- Só o dono ou um ADMIN edita. Festa importada só é editada por ADMIN, e essa edição a "trava" para a importação não sobrescrever.
- Validações: término depois do início, no máximo 72h de duração, início no futuro (ADMIN pode criar no passado), de 1 a 5 gêneros, até 10 imagens, link de ingresso em https.
- **Busca** (`GET /parties`): cidade, período, raio a partir de uma coordenada, gêneros, preço máximo, gratuitas, classificação etária e texto. Ordenação por data, popularidade, nota (só festas com 3 ou mais avaliações) ou distância. O raio usa PostGIS (`ST_DWithin` sobre `geography`, com índice GIST).
- Listagens prontas: hoje, este fim de semana (sexta 18h a domingo 23h59) e em alta (pontuação recalculada a cada 15 min com likes, favoritos e "vou" dos últimos 7 dias, com peso que cai pela metade a cada 48h).

### Interações
- **Like e favorito:** um por usuário por festa, idempotentes. Os contadores na festa são atualizados com `UPDATE ... SET contador = contador + 1`, só quando a linha foi de fato inserida ou removida.
- **Presença:** "vou" só antes do término de uma festa publicada. "Fui" só depois do término, até 30 dias, sem exigir "vou" antes e sem verificação (autodeclarado).
- **Avaliação:** nota de 1 a 5 com texto opcional, uma por usuário por festa, editável. Só depois do término e só para quem marcou "fui". A festa guarda soma e quantidade; a média é calculada a partir delas.
- **Posts:** texto e até 4 imagens sobre uma festa. Edita o autor; remove o autor, o organizador da festa ou ADMIN.
- **Comentários:** na festa ou em um post, com respostas de 1 nível. Edita o autor; remove o autor, o organizador da festa ou ADMIN. Comentário removido aparece como "[removido]" e as respostas continuam visíveis.

### Denúncias
- Qualquer usuário denuncia festa, comentário ou post, uma vez por conteúdo, e não pode denunciar o próprio.
- Comentários e posts com 5 denúncias abertas (configurável) ficam ocultos até a decisão. Festas nunca são ocultadas automaticamente.
- A decisão do ADMIN vale para todas as denúncias abertas daquele conteúdo: remover (ou cancelar a festa) ou descartar (o que restaura o que estava oculto).

### Upload de imagens
1. O cliente chama `POST /uploads/presign` com tipo e tamanho (jpeg, png ou webp; 5 MB para avatar, 10 MB para as demais).
2. Recebe uma URL assinada, válida por 10 min, e faz `PUT` do arquivo direto nela.
3. Usa a `key` devolvida no perfil, na festa ou no post. O service confere que a chave pertence ao usuário e que o arquivo existe.

Em dev os arquivos ficam em `./uploads`, o upload assinado é recebido em `PUT /files/upload` e as imagens são servidas em `/files/public/**`; em prod vão para um bucket S3 compatível. Arquivos com mais de 24h que ninguém referencia são apagados na limpeza diária.

### Importação de festas
- `EventProvider` é a porta: qualquer fonte nova implementa `id()`, `isEnabled()` e `fetch(query, página)`. Hoje existe o adapter `TicketmasterEventProvider` (cliente HTTP declarativo com `@HttpExchange`).
- O `PartySyncService` percorre as cidades configuradas (`app.sync.cities`), busca páginas de eventos e grava cada um com `PartyUpsertService`: se já existe uma festa com o mesmo `(provider, external_id)` ela é atualizada, senão é criada. Há índice único no banco para essa chave, então rodar duas vezes não duplica.
- Falhas: 429, 5xx e erro de rede são repetidos até 3 vezes com espera crescente; erro em um evento é registrado e a execução segue; erro em uma cidade passa para a próxima; chave recusada (401/403) aborta.
- Limites: 4 requisições por segundo e orçamento diário de chamadas.
- Cada execução vira uma linha em `sync_runs` (com contadores e status), e os erros vão para `sync_run_errors`. Um índice único impede duas execuções simultâneas do mesmo provedor.
- Disparo: agendado (`app.sync.cron`, a cada 6h, quando `app.sync.enabled=true`) ou manual por um ADMIN (`POST /admin/sync-runs`, assíncrono).

## 5. Modelo de dados

Migrations em `src/main/resources/db/migration` (V1 a V8).

| Tabela | Conteúdo |
|---|---|
| `users`, `refresh_tokens`, `organizer_requests` | Contas, sessões e pedidos de organizador |
| `follows` | Quem segue quem (par único, sem seguir a si mesmo) |
| `parties`, `genres`, `party_genres`, `party_images`, `genre_mappings` | Festas, gêneros, imagens e o de-para de gêneros dos provedores |
| `party_likes`, `favorites`, `attendances`, `ratings` | Interações (uma linha por usuário e festa) |
| `posts`, `post_images`, `comments` | Posts e comentários (o comentário aponta para a festa **ou** para o post) |
| `activities` | Entradas do feed |
| `sync_runs`, `sync_run_errors` | Histórico da importação |
| `rate_limit_counters` | Contadores do rate limit compartilhado |
| `reports` | Denúncias |

Convenções: chave interna `bigint`; nas entidades expostas (`users`, `parties`, `posts`, `comments`) a API usa um `public_id` UUID. Datas em UTC (`timestamptz`). Tabelas mutáveis têm `version` para detectar edição concorrente (409).

## 6. API

Prefixo `/api/v1`. Documentação interativa em `/swagger-ui.html`; um roteiro de chamadas está em `docs/http/flow.http`.

| Controller | Rotas |
|---|---|
| `AuthController` | `/auth/register`, `/auth/login`, `/auth/refresh`, `/auth/logout`, `/auth/logout-all` |
| `UserController`, `MeController` | `/users/me` (perfil, senha, exclusão, favoritos, presenças, minhas festas), `/users/{username}` (perfil público, avaliações, posts) |
| `OrganizerRequestController` | `/organizer-requests`, `/organizer-requests/me` |
| `FollowController` | `/users/{username}/follow`, `/users/{username}/followers`, `/users/{username}/following` |
| `FeedController` | `/feed` |
| `PartyController` | `/parties` (busca e criação), `/parties/today`, `/parties/this-weekend`, `/parties/trending`, `/parties/{id}` (detalhe, edição, exclusão de rascunho), `/parties/{id}/publish`, `/parties/{id}/cancel`, `/genres` |
| `PartyInteractionController` | `/parties/{id}/like`, `/parties/{id}/favorite`, `/parties/{id}/attendance`, `/parties/{id}/attendees` |
| `RatingController` | `/parties/{id}/ratings`, `/parties/{id}/ratings/me` |
| `PostController`, `CommentController` | `/parties/{id}/posts`, `/posts/{postId}`, `/parties/{id}/comments`, `/posts/{postId}/comments`, `/comments/{commentId}`, `/comments/{commentId}/replies` |
| `UploadController` | `/uploads/presign` |
| `ReportController` | `/reports` |
| `AdminUserController`, `AdminSyncController`, `AdminReportController` | `/admin/users`, `/admin/organizer-requests`, `/admin/ratings`, `/admin/sync-runs`, `/admin/reports` |

Padrões:
- **Paginação:** `?page=0&size=20` (máximo 100), resposta `{content, page, size, totalElements, totalPages, first, last}`. O feed usa cursor: `{content, nextCursor, hasNext}`, com `size` de no máximo 50.
- **Erros:** Problem Details com `type`, `title`, `status`, `detail` e um `code` estável (por exemplo `validation-error`, `not-found`, `invalid-credentials`, `token-stale`, `rate-limited`). Erros de validação trazem `errors: [{field, message}]`.
- **Status usados:** 400 (entrada inválida), 401, 403, 404, 409 (conflito de estado ou duplicidade), 422 (regra de negócio), 429.

## 7. Segurança

- API sem sessão. Leituras públicas são liberadas por rota em `SecurityConfig`; `/admin/**` exige ADMIN; o resto exige login.
- A permissão por dono do recurso fica nos services, centralizada em `ResourceAuthorization`.
- **Rate limit** por requisição de escrita e de autenticação: login 10/min por IP, cadastro 10/h por IP, refresh 30/min, presign 20/min, denúncias 20/h e demais escritas 60/min por usuário. Os contadores ficam em memória (`app.rate-limit.store=memory`) ou no Postgres (`postgres`, padrão em prod, para várias instâncias).
- CORS por configuração (`app.cors.allowed-origins`).
- Em prod o Swagger fica desligado e o Actuator em porta separada.

## 8. Jobs agendados

| Job | Frequência | O que faz |
|---|---|---|
| Encerrar festas | 10 min | PUBLICADA com término no passado vira ENCERRADA |
| Em alta | 15 min | Recalcula `trending_score` |
| Limpeza | diária, 04:30 | Refresh tokens expirados, atividades antigas, uploads órfãos |
| Importação | `app.sync.cron` (6h) | Sincroniza com os provedores, se habilitada |
| Rate limit | 30 min | Apaga janelas antigas (só com `store=postgres`) |

Todos são idempotentes; a importação tem trava no banco. Com `spring.threads.virtual.enabled=true`, requisições, `@Async` e jobs rodam em virtual threads.

## 9. Configuração e observabilidade

- Perfis: `dev` (sobe o `compose.yaml` com PostGIS e MinIO e cria um ADMIN inicial), `test` e `prod` (tudo por variável de ambiente; ver `README.md`).
- Propriedades próprias ficam em `app.*` e são tipadas em `AppProperties`.
- `/actuator/health` e `/actuator/info` são públicos. Métricas em `/actuator/prometheus` (só ADMIN): `findparty.sync.*`, `findparty.provider.requests`, `findparty.media.orphans.removed`.
- Logs estruturados (ECS) em prod.

## 10. Testes e estado da validação

| Tipo | Onde | Precisa de Docker |
|---|---|---|
| Unitários de service e de regras | `src/test/.../service`, `security`, `integration/events` | Não |
| Controller (`@WebMvcTest`) | `PartyControllerTest` | Não |
| Contexto completo (`ContextSmokeTest`) | Sobe a aplicação inteira com H2 só como conexão: beans, segurança, mapeamentos JPA, todas as queries JPQL, OpenAPI | Não |
| Arquitetura (ArchUnit) | `ArchitectureTest` | Não |
| Integração (`*IntegrationTest`) | Banco real com PostGIS: migrations, SQL nativo, busca por raio, fluxo de login, importação sem duplicar, rate limit | **Sim** |

Validação feita em 14/11/2026 com JDK 25.0.5 e Maven 3.10.0 (instalado e pelo wrapper):
- O projeto compila e os **63 testes que não dependem de Docker passam**.
- Os **testes de integração e a execução real (`spring-boot:run`) não foram rodados**, porque a máquina não tinha Docker nem PostgreSQL. Ficam sem validação: as migrations Flyway, o SQL nativo (busca geográfica, contadores, upserts), o mapeamento da coluna `geometry` e as chamadas reais à Ticketmaster e ao S3.

Problemas encontrados e corrigidos nessa validação:
1. A versão do Bucket4j no `pom.xml` não existia (trocada para 8.22.0).
2. O teste de controller precisava do `spring-boot-starter-security-test` (no Boot 4 a segurança dos testes de slice fica nesse módulo).
3. Criar festa sem o campo `publish` era rejeitado: no Jackson 3 um `boolean` primitivo ausente invalida o JSON. O campo virou opcional. O mesmo risco existia em `width`/`height` das imagens da Ticketmaster.
4. Erros gerados pelo próprio Spring (JSON ilegível, método não suportado) vinham sem `code`; agora seguem o mesmo padrão.
5. Um ADMIN rebaixado mantinha acesso de admin até o token expirar; agora o papel é conferido no banco.
6. O teste de idempotência da importação tinha uma expectativa errada.
7. O caminho das imagens locais em dev podia sair com barra dupla.

## 11. Limitações e inconsistências conhecidas

- **Fuso de "hoje" e "fim de semana":** usa o fuso padrão da aplicação (`app.default-timezone`), não o da cidade pesquisada.
- **Parâmetro `sort` em `/parties`:** tem o mesmo nome do `sort` da paginação padrão. Funciona (só os valores `date`, `popularity`, `rating` e `distance` são aceitos), mas aparece duplicado no Swagger.
- **Comentários removidos:** continuam listados como "[removido]" mesmo sem respostas, e `reply_count` / `comment_count` não diminuem na remoção.
- **Token expirado em rota pública:** responde 401. O cliente deve renovar o token ou repetir sem o header.
- **Rate limit de login:** só por IP; não há limite por conta, então tentativas contra um mesmo login vindas de vários IPs não são barradas.
- **Orçamento diário da Ticketmaster:** contado em memória, por instância.
- **Extensão PostGIS:** a migration V1 executa `CREATE EXTENSION postgis`; em banco gerenciado o usuário precisa dessa permissão, ou a extensão deve ser criada antes.
- **Restaurar conteúdo ocultado por denúncias** não recria as atividades do feed.
- **Fora do escopo atual:** verificação de e-mail, recuperação de senha, notificações e contas privadas. A cobertura da Ticketmaster no Brasil ainda não foi medida.
