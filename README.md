# findparty

API REST para descobrir festas na cidade. Ela é consumida pelos apps web e mobile, e o usuário pode:

- buscar festas por cidade, data, raio, gênero e preço;
- seguir pessoas, curtir, favoritar e marcar "vou" e "fui";
- avaliar festas, comentar e publicar posts.

As festas também podem ser importadas da Ticketmaster.

Stack: Java 25, Spring Boot 4.1 (Spring Framework 7, Spring Security 7 com JWT), PostgreSQL + PostGIS, Flyway, springdoc e Testcontainers. A arquitetura e o que o sistema faz estão em [`docs/ARQUITETURA.md`](docs/ARQUITETURA.md). O plano detalhado (pastas, tabelas, endpoints e regras por service) está em [`CLAUDE.md`](CLAUDE.md).

## Requisitos

- JDK 25
- Docker (Postgres/PostGIS e MinIO em dev, Testcontainers nos testes)
- Maven não é necessário: o wrapper (`./mvnw` / `mvnw.cmd`) baixa o Maven 3.10.0 na primeira execução. No Linux/macOS ele precisa de `curl` ou `wget` e de `unzip`; no Windows, do PowerShell.

## Rodando localmente

```bash
./mvnw spring-boot:run       # Windows: mvnw.cmd spring-boot:run — perfil "dev" sobe o compose.yaml
```

Se o `./mvnw` perder a permissão de execução no checkout, use `sh ./mvnw ...`.

- Swagger UI: http://localhost:8080/swagger-ui.html
- Health: http://localhost:8080/actuator/health
- ADMIN inicial (só no perfil dev): `admin@findparty.local` / `Admin@12345`
- Fluxo de exemplo: [`docs/http/flow.http`](docs/http/flow.http)

Em dev, as imagens ficam em `./uploads`. O cliente pede uma URL em `POST /api/v1/uploads/presign`, faz `PUT` do arquivo nela e depois usa a `key` retornada.

## Testes

```bash
./mvnw verify                                  # tudo; os *IntegrationTest precisam de Docker
./mvnw test "-Dtest=!*IntegrationTest"         # só o que roda sem Docker
```

## Operação

- **Métricas** (`/actuator/prometheus`, acesso ADMIN ou porta de management em prod):
  - `findparty.sync.runs`, `findparty.sync.duration`, `findparty.sync.events{outcome}`;
  - `findparty.sync.last.success`: alerte se ficar velho;
  - `findparty.provider.requests{outcome}`;
  - `findparty.media.orphans.removed`.
- **Limpeza diária (04:30):**
  - refresh tokens expirados;
  - atividades do feed com mais de 90 dias;
  - uploads órfãos com mais de `app.storage.orphan-retention` (24h).
- **Rate limit:** `app.rate-limit.store=memory` serve para uma instância. Com várias instâncias, use `postgres` (padrão no perfil prod): os contadores ficam na tabela `rate_limit_counters`, compartilhada entre as instâncias.
- **Denúncias:**
  - `POST /api/v1/reports` registra a denúncia; `GET` e `PATCH /api/v1/admin/reports` formam a fila de moderação.
  - Comentários e posts com `app.reports.auto-hide-threshold` denúncias abertas (padrão 5) ficam ocultos até a decisão.

## Produção (perfil `prod`)

| Variável | Uso |
|---|---|
| `APP_JWT_SECRET` | segredo HS256, com pelo menos 32 bytes |
| `DATABASE_URL`, `DATABASE_USERNAME`, `DATABASE_PASSWORD` | PostgreSQL com PostGIS |
| `APP_PUBLIC_BASE_URL` | URL pública da API |
| `APP_CORS_ORIGINS` | origens permitidas, separadas por vírgula |
| `S3_BUCKET`, `S3_REGION`, `S3_ENDPOINT`, `S3_PUBLIC_BASE_URL`, `S3_ACCESS_KEY`, `S3_SECRET_KEY` | storage S3 compatível (AWS S3, R2, MinIO) |
| `TICKETMASTER_API_KEY` | chave da Discovery API |
| `APP_SYNC_ENABLED`, `TICKETMASTER_ENABLED` | ligam a sincronização agendada (`app.sync.cron`) |
| `APP_ADMIN_EMAIL`, `APP_ADMIN_PASSWORD` | criam o primeiro ADMIN, se ainda não existir nenhum |
| `APP_DOCS_ENABLED` | expõe o Swagger em prod (padrão: `false`) |
| `APP_RATE_LIMIT_STORE` | `postgres` (padrão em prod, várias instâncias) ou `memory` |

Build da imagem: `docker build -t findparty-api .`
