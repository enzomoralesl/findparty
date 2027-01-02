# findparty

API REST para descobrir festas na cidade. Ela é consumida pelos apps web e mobile, e o usuário pode:

- buscar festas por cidade, data, raio ou área do mapa, gênero, preço, organizador e local;
- seguir pessoas e locais (com contas privadas, em que seguir vira um pedido), mencionar pessoas (`@username`) em comentários e posts, bloquear outros usuários comuns, curtir, favoritar e marcar "vou" e "fui";
- avaliar festas, comentar, publicar posts e denunciar conteúdo;
- receber notificações (resposta a comentário, festa adiada ou cancelada, lembrete da festa, novo seguidor).

Organizadores cadastram festas e locais, repetem uma festa em várias datas, adiam, remarcam e respondem às avaliações. As festas também são importadas da Ticketmaster, e o organizador pode reivindicar uma festa importada.

Stack: Java 25, Spring Boot 4.1 (Spring Framework 7, Spring Security 7 com JWT), PostgreSQL + PostGIS, Flyway, springdoc e Testcontainers. A arquitetura e o que o sistema faz estão em [`docs/ARQUITETURA.md`](docs/ARQUITETURA.md). O plano detalhado (pastas, tabelas, endpoints e regras por service) está em [`CLAUDE.md`](CLAUDE.md), e um documento por domínio em [`docs/dominios/`](docs/dominios/README.md).

## Requisitos

- JDK 25
- Docker (PostgreSQL com PostGIS em dev, Testcontainers nos testes de integração)
- Maven não é necessário: o wrapper (`./mvnw` / `mvnw.cmd`) baixa o Maven 3.10.0 na primeira execução. No Linux/macOS ele precisa de `curl` ou `wget` e de `unzip`; no Windows, do PowerShell.

## Rodando localmente

```bash
./mvnw spring-boot:run       # Windows: mvnw.cmd spring-boot:run
```

O comando ativa o perfil `dev`, que sobe o `compose.yaml` (só o banco) e cria o ADMIN inicial. Se o `./mvnw` perder a permissão de execução no checkout, use `sh ./mvnw ...`.

**Não há perfil padrão.** Fora do `spring-boot:run` (por exemplo `java -jar`), defina `SPRING_PROFILES_ACTIVE=dev` ou `prod`; sem perfil a aplicação se recusa a subir, para nunca rodar em produção com valores de desenvolvimento.

- Swagger UI: http://localhost:8080/swagger-ui.html
- Health: http://localhost:8080/actuator/health
- ADMIN inicial (só no perfil dev): `admin@findparty.local` / `Admin@12345`
- Fluxo de exemplo: [`docs/http/flow.http`](docs/http/flow.http)

Em dev:

- **Imagens** ficam em `./uploads`. O cliente pede uma URL em `POST /api/v1/uploads/presign`, faz `PUT` do arquivo nela e depois usa a `key` retornada.
- **E-mails não são enviados**: com `app.mail.mode=log` o conteúdo (inclusive o link com o token de verificação ou de redefinição de senha) é escrito no log da aplicação. Copie o token de lá para testar `POST /auth/verify-email` e `POST /auth/reset-password`.
- **E-mail não verificado não bloqueia nada** (`app.auth.require-verified-email=false`). Em prod o padrão é exigir a verificação para comentar, postar, avaliar, denunciar e pedir para virar organizador.

## Testes

```bash
./mvnw verify                                  # tudo; os *IntegrationTest precisam de Docker
./mvnw test "-Dtest=!*IntegrationTest" "-Dsurefire.failIfNoSpecifiedTests=false"   # só o que roda sem Docker
```

## Operação

- **Métricas** (`/actuator/prometheus`, acesso ADMIN ou porta de management em prod):
  - `findparty.sync.runs`, `findparty.sync.duration`, `findparty.sync.events{outcome}`;
  - `findparty.sync.last.success`: alerte se ficar velho;
  - `findparty.provider.requests{outcome}` (`ok`, `retryable`, `auth`, `client`, `budget`);
  - `findparty.media.orphans.removed`.
- **Jobs:** encerrar festas (10 min), recalcular "em alta" (15 min), lembrete para quem marcou "vou" (15 min, `app.attendance.reminder-lead` de antecedência), importação (`app.sync.cron`) e limpeza do rate limit (30 min).
- **Limpeza diária (04:30, no fuso `app.default-timezone`):**
  - refresh tokens e tokens de e-mail expirados;
  - atividades do feed e notificações com mais de 90 dias;
  - contagem de uso dos provedores com mais de 30 dias;
  - uploads órfãos com mais de `app.storage.orphan-retention` (24h).
- **Rate limit:** `app.rate-limit.store=memory` serve para uma instância. Com várias instâncias, use `postgres` (padrão no perfil prod): os contadores ficam na tabela `rate_limit_counters`, compartilhada entre as instâncias.
- **Login:** depois de `app.auth.max-failed-logins` (5) senhas erradas seguidas, a conta fica bloqueada por `app.auth.lock-duration` (15 min) e o dono é avisado por e-mail. Redefinir a senha desbloqueia.
- **Moderação:**
  - `POST /api/v1/reports` registra a denúncia; `GET` e `PATCH /api/v1/admin/reports` formam a fila.
  - Comentários e posts com `app.reports.auto-hide-threshold` (5) denúncias abertas de contas com pelo menos `app.reports.min-reporter-account-age` (7 dias) ficam ocultos até a decisão. Festas e avaliações nunca são ocultadas automaticamente.
  - Toda ação de moderação fica em `GET /api/v1/admin/audit-log`.
  - Banir (`PATCH /api/v1/admin/users/{id}/status` com `{"enabled":false}`) é reversível: o conteúdo do usuário some para os demais, as avaliações dele saem das médias e as festas futuras ficam suspensas; reativar devolve tudo.
  - Excluir uma conta (pelo dono ou pelo ADMIN) cancela as festas futuras e as solicitações pendentes dela e não tem volta.
- **Idade mínima de cadastro:** `app.signup.min-age` (18). Abaixo de 18, a classificação etária das festas passa a barrar o "vou" de quem não tem a idade exigida; com 18 ela é só informativa.
- **Importação:** o orçamento diário de chamadas à Ticketmaster (`app.sync.ticketmaster.daily-budget`) é contado na tabela `provider_daily_usage`, então vale para todas as instâncias e sobrevive a reinícios.
- **Proxy:** em prod, `server.forward-headers-strategy=native` só aceita `X-Forwarded-For` de proxies em redes privadas. Se o balanceador tiver IP público, ajuste `server.tomcat.remoteip.internal-proxies`; do contrário o rate limit por IP enxerga o IP do balanceador.

## Produção (perfil `prod`)

| Variável | Uso |
|---|---|
| `SPRING_PROFILES_ACTIVE` | `prod` (a imagem Docker já define) |
| `APP_JWT_SECRET` | segredo HS256, com pelo menos 32 bytes |
| `DATABASE_URL`, `DATABASE_USERNAME`, `DATABASE_PASSWORD` | PostgreSQL com PostGIS e `pg_trgm` |
| `APP_PUBLIC_BASE_URL` | URL pública da API |
| `APP_MOBILE_LINK_BASE_URL` | Opcional: base dos links que abrem o app do celular nos e-mails (padrão `findparty://`; vazio = só o link web) |
| `APP_WEB_BASE_URL` | URL do app web; base dos links enviados por e-mail (`/verify-email`, `/reset-password`, `/confirm-email`, com `?token=`) |
| `APP_CORS_ORIGINS` | origens permitidas, separadas por vírgula |
| `APP_MAIL_FROM` | remetente dos e-mails |
| `APP_MAIL_MODE` | `smtp` (padrão em prod) ou `log` |
| `SMTP_HOST`, `SMTP_PORT`, `SMTP_USERNAME`, `SMTP_PASSWORD`, `SMTP_AUTH`, `SMTP_STARTTLS` | servidor SMTP (porta padrão 587, autenticação e STARTTLS ligados) |
| `APP_REQUIRE_VERIFIED_EMAIL` | exige e-mail verificado para publicar conteúdo (padrão em prod: `true`) |
| `S3_BUCKET`, `S3_REGION`, `S3_ENDPOINT`, `S3_PUBLIC_BASE_URL`, `S3_ACCESS_KEY`, `S3_SECRET_KEY` | storage S3 compatível (AWS S3, R2 e outros) |
| `TICKETMASTER_API_KEY` | chave da Discovery API |
| `APP_SYNC_ENABLED`, `TICKETMASTER_ENABLED` | ligam a sincronização agendada (`app.sync.cron`) |
| `APP_ADMIN_EMAIL`, `APP_ADMIN_PASSWORD`, `APP_ADMIN_USERNAME` | criam o primeiro ADMIN, se ainda não existir nenhum (username padrão: `admin`) |
| `APP_STORAGE_SIGNING_SECRET` | assina as URLs de upload do storage local; obrigatório só com `app.storage.type=local` (não usado com S3) |
| `APP_DOCS_ENABLED` | expõe o Swagger em prod (padrão: `false`) |
| `APP_RATE_LIMIT_STORE` | `postgres` (padrão em prod, várias instâncias) ou `memory` |

O usuário do banco precisa poder criar as extensões `postgis` (migration V1) e `pg_trgm` (V9); em banco gerenciado, crie-as antes ou dê essa permissão.

Build da imagem: `docker build -t findparty-api .`
