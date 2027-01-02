# Arquitetura do FindParty API

Este documento descreve o que o projeto faz e como está construído. O `CLAUDE.md` traz o mesmo conteúdo em forma de plano (estrutura de pastas, tabelas, endpoints e regras por service) e deve ser mantido em sincronia com este documento e com o código. Cada domínio tem um documento próprio, com a arquitetura e as regras dele, em [`docs/dominios/`](dominios/README.md).

## 1. O que o sistema faz

É o backend (API REST, JSON) de um app para descobrir festas na cidade, consumido por um app web e um app mobile. Não há telas aqui.

| Quem | O que pode fazer |
|---|---|
| Visitante (sem login) | Buscar festas e locais, ver detalhes, comentários, posts, avaliações e perfis públicos |
| USER | Tudo acima, mais: seguir pessoas e locais, fechar a própria conta (conta privada), bloquear outros usuários comuns, curtir, favoritar, marcar "vou" e "fui", ver quem vai, avaliar, comentar, publicar posts, mencionar pessoas (@username), denunciar, receber notificações, pedir para virar organizador, exportar os próprios dados |
| ORGANIZER | Tudo acima, mais: cadastrar locais; criar, editar, publicar, adiar, remarcar, repetir e cancelar as próprias festas; reivindicar uma festa importada; responder às avaliações e moderar comentários e posts das próprias festas. Esses poderes valem enquanto o usuário for ORGANIZER: rebaixado, ele perde todos de uma vez |
| ADMIN | Tudo acima, mais: moderar usuários e conteúdo, aprovar organizadores e reivindicações, decidir denúncias, editar qualquer festa, consultar a trilha de auditoria, disparar e acompanhar a importação |

As festas têm duas origens: **MANUAL** (criadas por organizadores) e **IMPORTADA** (trazidas periodicamente da Ticketmaster). Uma festa importada não tem organizador até alguém reivindicá-la.

## 2. Stack

- Java 25, Spring Boot 4.1 (Spring Framework 7, Spring Security 7, Hibernate 7, Jackson 3)
- PostgreSQL com PostGIS (busca por raio e por área do mapa) e `pg_trgm` (busca por texto), migrations com Flyway
- JWT assinado pelo próprio Spring Security (HS256), sem biblioteca de terceiros
- springdoc (Swagger), Actuator + Micrometer/Prometheus, Bucket4j (rate limit), AWS SDK v2 (S3), Spring Mail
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
    S -. eventos de domínio .-> NR[NotificationRecorder] --> DB
    S -. MailMessage .-> MD[MailDispatcher] --> SMTP[Log / SMTP]
```

Pacote base: `com.findparty.api`. Cada camada é uma pasta, com subpacotes por domínio (`auth`, `user`, `follow`, `block`, `party`, `venue`, `interaction`, `rating`, `post`, `comment`, `feed`, `notification`, `media`, `mail`, `sync`, `report`, `audit`).

| Pasta | Responsabilidade |
|---|---|
| `controller/` | Recebe a requisição, valida a entrada (`@Valid`) e chama um service, entregando a ele o usuário do token (`AuthenticatedUser`). Não tem regra de negócio e só devolve DTOs. |
| `service/` | Regras de negócio e transações. Carrega o usuário a partir do token, recebe e devolve DTOs; as entidades não saem daqui. |
| `repository/` | Spring Data JPA. SQL nativo só onde é necessário: busca geográfica e por texto, contadores atômicos, inserts idempotentes, notificações em lote, rate limit. |
| `model/` | Entidades JPA e enums do domínio. |
| `dto/request`, `dto/response` | Records de entrada (com Bean Validation) e de saída (a "View" da API). |
| `mapper/` | Conversão entidade → DTO (classes `@Component` escritas à mão). |
| `security/` | Emissão e leitura do JWT, usuário autenticado, rate limit e as **políticas** de permissão e visibilidade (seção 3.1). |
| `config/` | Segurança, CORS, prefixo da API, OpenAPI, clientes HTTP, propriedades tipadas (`AppProperties`). |
| `exception/` | Exceções de negócio e o handler global (Problem Details, RFC 9457). |
| `integration/` | Porta `EventProvider` e o adapter da Ticketmaster. |
| `scheduler/` | Jobs agendados. |
| `util/` | `GeoUtils` (pontos WGS84), `TextUtils` (normalização de texto) e `Tokens` (valores aleatórios e hash). |

As regras de dependência entre camadas são verificadas por teste (`ArchitectureTest`): controller não usa repository nem entidade, e não chama nenhum método que receba ou devolva uma entidade; DTO não referencia entidade; repository não usa service.

### 3.1 Políticas de permissão e visibilidade

Quem pode fazer o quê e quem vê o quê fica num lugar só: cinco classes em `security/`. Os services perguntam a elas e não reimplementam a regra; as consultas de listagem recebem delas o que precisam (por exemplo, "quem está vendo enxerga contas banidas?").

| Política | Responde |
|---|---|
| `OrganizerPolicy` | Este usuário gere esta festa ou este local? (papel ORGANIZER ativo **e** dono, ou ADMIN) |
| `AccountStatePolicy` | O que uma conta ATIVA, BANIDA ou EXCLUIDA permite ver? As contas de um pedido ainda estão ativas para ele ser aprovado? |
| `BlockPolicy` | Quem pode bloquear (só usuários comuns), quem foi bloqueado pode agir sobre isto, e os dois podem se mencionar? |
| `ContentVisibilityPolicy` | Quem está vendo enxerga este comentário, post ou avaliação, e ele deve vir recolhido por bloqueio? |
| `ContentModerationPolicy` | Quem edita e quem remove comentários e posts? |

A combinação de todas elas (estado da conta × papel × bloqueio nos dois sentidos × conta privada × tipo de conteúdo) é testada por uma matriz de 234 casos que roda sem banco.

### Eventos de domínio

Quando algo relevante acontece, o service publica um `DomainEvent` (festa publicada, curtida, comentário criado, festa adiada, usuário seguido...). Três componentes consomem esses eventos **depois do commit e de forma assíncrona**, então uma falha neles nunca desfaz a ação do usuário:

| Consumidor | O que faz |
|---|---|
| `ActivityRecorder` | Grava ou apaga a linha do feed |
| `NotificationRecorder` | Cria as notificações |
| `MailDispatcher` | Envia os e-mails de conta (por um evento próprio, `MailMessage`) |

## 4. Domínios e regras principais

### Autenticação e conta
- Cadastro com username e e-mail únicos (sem diferenciar maiúsculas), senha com BCrypt (custo 12), **data de nascimento e aceite dos termos**. Idade mínima de 18 anos, configurável em `app.signup.min-age`.
- Login devolve **access token** (JWT, 15 min, com id público, username e papel) e **refresh token** (valor aleatório, 30 dias; o banco guarda só o hash SHA-256).
- Cada uso do refresh token gera um novo e invalida o anterior. Se um token já usado for reapresentado, todos os tokens daquela sessão são revogados (sinal de roubo).
- Erro de login é sempre o mesmo 401, sem revelar se o usuário existe. **Depois de 5 senhas erradas seguidas a conta fica bloqueada por 15 minutos** e o dono é avisado por e-mail.
- **Verificação de e-mail:** o cadastro envia um link. Em produção, só contas verificadas comentam, postam, avaliam, denunciam e pedem para virar organizador.
- **Esqueci a senha:** a resposta é a mesma exista ou não a conta. O link vale 1 hora e só pode ser usado uma vez; redefinir encerra todas as sessões e desbloqueia a conta.
- **Troca de e-mail** só vale depois de confirmada pelo link enviado ao novo endereço. **Troca de username:** uma a cada 30 dias.
- Os tokens enviados por e-mail são aleatórios, de uso único, e o banco guarda só o hash.
- **Excluir a conta** (pelo dono ou por ADMIN) acontece numa transação só: solicitações de organizador e reivindicações pendentes são canceladas; festas que ainda iam acontecer são canceladas, com aviso a quem ia; follows (de pessoas e de locais), pedidos para seguir, bloqueios, likes, favoritos, presenças "vou", menções à conta e entradas do feed somem, com os contadores ajustados; as notificações recebidas e os tokens enviados por e-mail são apagados e as sessões revogadas; as avaliações são removidas e as médias recalculadas; comentários e posts ficam no ar, assinados por "Conta excluída", para não quebrar as conversas; os dados pessoais são anonimizados.
- **Exportação de dados (LGPD):** `GET /users/me/export` devolve tudo o que o usuário gerou.
- **Papel no token:** a cada requisição autenticada, o `CurrentUserService` confere no banco que a conta está ativa e que o papel do token ainda é o atual. Se mudou, responde 401 `token-stale` e o cliente deve chamar `/auth/refresh`. Em `/admin/**` isso é garantido por um interceptor (`AdminAccessInterceptor`).
- Virar organizador: o usuário envia uma solicitação, um ADMIN aprova ou rejeita. Após rejeição, nova solicitação só depois de 7 dias.
- **Estados da conta:** ATIVA, BANIDA ou EXCLUIDA. Todo fluxo de aprovação (solicitação de organizador, reivindicação de festa, pedido para seguir) só aprova se todas as contas envolvidas estiverem ativas naquele momento.
- **Banimento (reversível):** encerra as sessões e bloqueia o login; para os demais, tudo do usuário some (perfil com 404, posts, comentários, avaliações, presença em listas); as avaliações dele saem das médias; as festas futuras dele ficam **SUSPENSAS** e quem ia é avisado. ADMIN continua vendo tudo. Ao reativar, o conteúdo volta, as médias são recalculadas e as festas voltam ao ar.

### Seguir, contas privadas, bloqueio e feed
- Seguir e deixar de seguir são idempotentes (repetir não dá erro nem duplica). Não é possível seguir a si mesmo.
- **Conta privada** (como no Instagram): seguir vira um pedido, que o dono aceita ou recusa; ele também pode remover seguidores. O perfil (nome, foto, bio, contadores) continua visível, mas os posts e as listas do perfil (posts, avaliações, seguidores, seguindo) só abrem para quem foi aceito. Comentários e avaliações continuam públicos, porque pertencem à conversa e à média da festa. Reabrir a conta aceita os pedidos pendentes.
- **Bloqueio, só entre usuários comuns.** Organizador e ADMIN não bloqueiam ninguém e não podem ser bloqueados; quem vira organizador ou ADMIN perde os bloqueios que fez e os que recebeu. Se A bloqueia B: os perfis somem um para o outro, nos dois sentidos, como no Instagram (404, fora da busca e das listas de seguidores); B não comenta no post de A nem responde aos comentários de A; os dois não se mencionam; para A, o conteúdo de B vem marcado para aparecer recolhido ("conteúdo de usuário bloqueado", expansível); para B, o conteúdo de A não aparece; B continua avaliando as festas em que esteve, e a avaliação conta na média (o bloqueio não esconde críticas); não há notificações entre os dois; o bloqueio desfaz follows e pedidos nos dois sentidos. ADMIN vê tudo.
- **Menções** (`@username`) em comentários e posts. O texto fica como foi escrito, e a resposta traz `mentions: [{handle, username}]` para o cliente transformar o trecho em link. Só contas ativas são mencionadas, até 10 pessoas por texto. Quem é mencionado é avisado, se conseguir ver o conteúdo. Quem se bloqueou não se menciona: o @ fica como texto comum, sem link e sem aviso. Uma menção feita por um terceiro aparece para todos; se quem vê não pode abrir aquele perfil (bloqueio, conta banida), o perfil responde 404.
- Busca de pessoas por nome ou username (`GET /users?q=`), só para quem está logado. Contas banidas e quem tem bloqueio com quem busca não aparecem; contas privadas, sim.
- O feed é montado na leitura: atividades de quem eu sigo (curtiu, avaliou, comentou, postou, vai, publicou festa), mais recentes primeiro, com paginação por cursor. Desfazer a ação apaga a atividade. O "vou" de quem escolheu não aparecer em listas de presença (`NOBODY`) também não aparece no feed. Ações da importação não entram no feed. Se o feed está vazio, a resposta traz como sugestão as festas em alta na cidade do usuário. Atividades com mais de 90 dias são apagadas.

### Notificações
Ficam dentro do app (`GET /notifications`, com contagem de não lidas); não há push nem e-mail.

| Quem recebe | Quando |
|---|---|
| Quem foi seguido | Ganhou um seguidor |
| Dono de conta privada | Recebeu um pedido para seguir |
| Quem pediu para seguir | O pedido foi aceito |
| Autor do comentário ou do post | Recebeu uma resposta ou um comentário |
| Quem foi mencionado | Foi mencionado num comentário ou num post que consegue ver |
| Organizador | A festa dele foi avaliada, uma avaliação que ele respondeu foi editada, ou a festa foi retirada do ar pela moderação |
| Autor da avaliação | O organizador respondeu |
| Quem marcou "vou" ou favoritou | A festa mudou de local, foi remarcada, adiada, cancelada, suspensa ou voltou ao ar, ou foi retirada do ar (neste caso o aviso traz só o título e a data, sem link) |
| Quem marcou "vou" | Lembrete quando faltam até 24h para a festa (um por data: se a festa for remarcada, sai um novo) |
| Quem segue um local | Uma festa foi publicada nele (inclusive uma festa nova trazida pela importação) |
| Quem pediu | Decisão da solicitação de organizador ou da reivindicação de festa |

Ninguém é notificado da própria ação.

### Festas
- Estados: `RASCUNHO → PUBLICADA → (ADIADA → PUBLICADA) → CANCELADA | ENCERRADA`, mais `SUSPENSA` enquanto o organizador está banido e `REMOVIDA` quando a moderação retira a festa do ar. Rascunho só é visto pelo dono e por ADMIN (para os demais, 404). Festa removida também, e para os demais responde **410 Gone**, sem expor o motivo da moderação. Festa cancelada ou suspensa continua acessível, com o status visível. Um job marca como ENCERRADA quando o horário de término passa.
- **Adiar** tira a festa das buscas sem cancelá-la: ela continua acessível pelo link, mantém as presenças e avisa quem ia. **Remarcar** dá a nova data e a devolve às buscas.
- **Repetir** cria de 1 a 12 cópias da festa (semanal, quinzenal ou mensal), agrupadas numa série. As cópias são festas manuais do mesmo organizador. Uma festa importada sem organizador não pode ser repetida (ela reflete a agenda do provedor); depois de reivindicada, pode.
- Gere a festa (edita, publica, adia, remarca, repete, cancela, exclui rascunho) o dono **que ainda é organizador**, ou um ADMIN. Um organizador rebaixado perde todos esses poderes de uma vez, inclusive sobre os locais, as respostas a avaliações e a moderação de comentários: as festas e os locais dele ficam somente leitura, continuam publicados e passam a ser geridos por ADMIN. Se voltar a ser organizador, recupera tudo. Festa importada sem organizador só é editada por ADMIN, e essa edição a "trava" para a importação não sobrescrever.
- **Mudar a data** de uma festa publicada (ou remarcar uma adiada, ou a importação trazer uma data nova) avisa na hora quem marcou "vou" e libera um novo lembrete para a nova data.
- **Preço em três estados:** gratuita, paga (com faixa de preço) ou não informado. Uma festa importada sem faixa de preço não é tratada como gratuita.
- **Classificação etária:** livre, 14, 16, 18 ou não informada (só em festas importadas). Com a idade mínima de cadastro padrão (18) ela é **informativa**: aparece na festa e serve de filtro de busca. A regra que barra o "vou" de quem não tem a idade da festa existe como salvaguarda e passa a valer se `app.signup.min-age` for configurada abaixo de 18 (há teste para isso).
- **Line-up:** lista de até 30 atrações, que também entra na busca por texto.
- Validações: término depois do início, no máximo 72h de duração, início no futuro (ADMIN pode criar no passado), de 1 a 5 gêneros, até 10 imagens, link de ingresso em https.
- **Busca** (`GET /parties`): cidade, período, raio a partir de uma coordenada, **área visível do mapa**, gêneros, preço máximo, gratuitas, classificação etária, texto, organizador e local. Ordenação por data, popularidade, nota ou distância. O raio usa PostGIS (`ST_DWithin` sobre `geography`); a área do mapa, `ST_Intersects` sobre a geometria; o texto, um índice de trigramas.
- **Ordenação por nota:** média bayesiana, que puxa para 3,5 a nota de quem tem poucas avaliações. Uma festa com uma única nota 5 não passa na frente de uma com cem notas 4,8.
- Listagens prontas: hoje e este fim de semana (sexta 18h a domingo 23h59), **calculados no fuso de cada festa**, e em alta (pontuação recalculada a cada 15 min com likes, favoritos e "vou" dos últimos 7 dias, com peso que cai pela metade a cada 48h).

### Locais
- Um local (casa noturna, espaço de eventos) tem página própria, com as festas futuras e passadas. Organizadores cadastram; a importação cria os que vêm do provedor.
- A festa pode apontar para um local cadastrado ou trazer os dados do local direto. Em qualquer caso ela guarda uma cópia do endereço, usada nas buscas; editar o local atualiza as festas futuras dele.
- Usuários seguem um local e são avisados quando uma festa é publicada nele, inclusive quando a importação traz uma festa nova para o local.

### Reivindicação de festa importada
Um organizador pode pedir para assumir uma festa importada. Se um ADMIN aprovar, ele passa a geri-la como se a tivesse criado, e as outras reivindicações pendentes da mesma festa são rejeitadas.

### Interações
- **Like e favorito:** um por usuário por festa, idempotentes. O like é público (aparece no feed de quem me segue); o favorito é uma lista particular, pesa o dobro na popularidade e faz o usuário ser avisado das mudanças na festa. Os contadores na festa são atualizados com `UPDATE ... SET contador = contador + 1`, só quando a linha foi de fato inserida ou removida.
- **Presença:** "vou" antes do término de uma festa publicada, ou em festa adiada. "Fui" só depois do término, até 30 dias, sem verificação (autodeclarado). Para dificultar contas criadas só para avaliar, "fui" exige ter marcado "vou" antes do início **ou** uma conta com pelo menos 3 dias.
- **Quem vai:** a lista exige login. Cada pessoa escolhe quem a vê nela: todos, só os seus seguidores (padrão) ou ninguém; uma conta privada aparece no máximo para os seguidores. O organizador da festa e ADMIN veem todos.
- **Avaliação:** nota de 1 a 5 com texto opcional, uma por usuário por festa, editável. Só depois do término, até 60 dias, e só para quem marcou "fui". O organizador não avalia a própria festa, mas pode publicar uma resposta a cada avaliação. Se o autor edita a avaliação depois, a resposta continua, marcada como "resposta à versão anterior", e o organizador é avisado; editar a resposta tira a marcação.
- **Posts:** texto e até 4 imagens sobre uma festa. Edita o autor; remove o autor, o organizador da festa ou ADMIN.
- **Comentários:** na festa ou em um post, com respostas de 1 nível. Edita o autor; remove o autor, o organizador da festa ou ADMIN. Remover diminui os contadores; um comentário removido que ainda tem respostas aparece como "[removido]".

### Denúncias e moderação
- Qualquer usuário denuncia festa, comentário, post ou avaliação, uma vez por conteúdo, e não pode denunciar o próprio.
- Comentários e posts com 5 denúncias abertas (configurável) ficam ocultos até a decisão. Só contam denúncias de contas com pelo menos 7 dias, para um grupo de contas novas não derrubar conteúdo. Festas e avaliações nunca são ocultadas automaticamente.
- A fila mostra o conteúdo denunciado (texto, autor, imagens, festa), inclusive o que já está oculto.
- A decisão do ADMIN vale para todas as denúncias abertas daquele conteúdo: remover (o comentário, o post ou a avaliação; a festa é retirada do ar, status `REMOVIDA`) ou descartar (o que restaura o que estava oculto, inclusive contadores e feed).
- Banir um usuário suspende as festas futuras dele; remover a conta as cancela. Nos dois casos quem ia é avisado.
- **Trilha de auditoria:** toda ação de moderação (quem, o quê, em qual alvo) fica em `GET /admin/audit-log`.

### Upload de imagens
1. O cliente chama `POST /uploads/presign` com a finalidade (avatar, festa, post ou local), o tipo e o tamanho (jpeg, png ou webp; 5 MB para avatar, 10 MB para as demais).
2. Recebe uma URL assinada, válida por 10 min, e faz `PUT` do arquivo direto nela.
3. Usa a `key` devolvida no perfil, na festa, no post ou no local. O service confere que a chave pertence ao usuário e que o arquivo existe.

Em dev os arquivos ficam em `./uploads`, o upload assinado é recebido em `PUT /files/upload` e as imagens são servidas em `/files/public/**`; em prod vão para um bucket S3 compatível. Arquivos com mais de 24h que ninguém referencia são apagados na limpeza diária.

### Importação de festas
- `EventProvider` é a porta: qualquer fonte nova implementa `id()`, `isEnabled()` e `fetch(query, página)`. Hoje existe o adapter `TicketmasterEventProvider` (cliente HTTP declarativo com `@HttpExchange`).
- O `PartySyncService` percorre as cidades configuradas (`app.sync.cities`), busca páginas de eventos e grava cada um com `PartyUpsertService`: se já existe uma festa com o mesmo `(provider, external_id)` ela é atualizada, senão é criada. Há índice único no banco para essa chave, então rodar duas vezes não duplica.
- Do evento vêm também o **line-up**, o **local** (que vira um local importado) e o **status**: cancelado no provedor cancela a festa, adiado a coloca em ADIADA, e ativo de novo a remarca. Quem ia é avisado com as mesmas regras da edição manual: data nova (ou volta de uma festa adiada) é remarcação, com novo lembrete; só o local mudou é mudança de local. Uma festa nova num local do provedor avisa quem segue o local.
- Sem faixa de preço o preço fica "não informado"; sem exigência de maioridade a classificação fica "não informada".
- **Festa que some do provedor:** depois de 3 execuções completas sem ela, o detalhe passa a trazer `stale: true` ("não confirmada"). Ela não é cancelada sozinha.
- Falhas: 429, 5xx e erro de rede são repetidos até 3 vezes com espera crescente; erro em um evento é registrado e a execução segue; erro em uma cidade passa para a próxima; chave recusada (401/403) aborta.
- Limites: 4 requisições por segundo e orçamento diário de chamadas, contado no banco para valer entre instâncias e reinícios.
- Cada execução vira uma linha em `sync_runs` (com contadores e status), e os erros vão para `sync_run_errors`. Um índice único impede duas execuções simultâneas do mesmo provedor.
- Disparo: agendado (`app.sync.cron`, a cada 6h, quando `app.sync.enabled=true`) ou manual por um ADMIN (`POST /admin/sync-runs`, assíncrono e auditado).

## 5. Modelo de dados

Migrations em `src/main/resources/db/migration` (V1 a V14).

| Tabela | Conteúdo |
|---|---|
| `users`, `refresh_tokens`, `organizer_requests` | Contas, sessões e pedidos de organizador |
| `user_tokens` | Tokens de uso único enviados por e-mail (verificação, redefinição de senha, troca de e-mail) |
| `follows`, `user_blocks` | Quem segue e quem bloqueou quem (par único, nunca a si mesmo) |
| `venues`, `venue_follows` | Locais e quem os segue |
| `parties`, `genres`, `party_genres`, `party_images`, `party_lineup`, `genre_mappings` | Festas, gêneros, imagens, line-up e o de-para de gêneros dos provedores |
| `party_claims` | Reivindicações de festas importadas |
| `party_likes`, `favorites`, `attendances`, `ratings` | Interações (uma linha por usuário e festa) |
| `posts`, `post_images`, `comments` | Posts e comentários (o comentário aponta para a festa **ou** para o post) |
| `mentions` | Menções a usuários em comentários e posts |
| `follow_requests` | Pedidos para seguir contas privadas, à espera da decisão do dono |
| `activities` | Entradas do feed |
| `notifications` | Notificações |
| `moderation_actions` | Trilha de auditoria da moderação |
| `sync_runs`, `sync_run_errors`, `provider_daily_usage` | Histórico da importação e contagem diária de chamadas aos provedores |
| `rate_limit_counters` | Contadores do rate limit compartilhado |
| `reports` | Denúncias |

Convenções: chave interna `bigint`; nas entidades expostas (`users`, `parties`, `venues`, `posts`, `comments`, `ratings`) a API usa um `public_id` UUID. Datas em UTC (`timestamptz`). Tabelas mutáveis têm `version` para detectar edição concorrente (409).

## 6. API

Prefixo `/api/v1`. Documentação interativa em `/swagger-ui.html`; um roteiro de chamadas está em `docs/http/flow.http`.

| Controller | Rotas |
|---|---|
| `AuthController` | `/auth/register`, `/auth/login`, `/auth/refresh`, `/auth/logout`, `/auth/logout-all`, `/auth/verify-email`, `/auth/resend-verification`, `/auth/forgot-password`, `/auth/reset-password`, `/auth/confirm-email-change` |
| `UserController`, `MeController` | `/users` (busca de pessoas), `/users/me` (perfil e conta privada, senha, username, e-mail, exportação, exclusão, favoritos, presenças, minhas festas, bloqueados, locais seguidos, pedidos para seguir, remover seguidor), `/users/{username}` (perfil público, festas, avaliações, posts) |
| `OrganizerRequestController` | `/organizer-requests`, `/organizer-requests/me` |
| `FollowController` | `/users/{username}/follow`, `/users/{username}/followers`, `/users/{username}/following`, `/users/{username}/block` |
| `FeedController` | `/feed` |
| `NotificationController` | `/notifications`, `/notifications/unread-count`, `/notifications/{id}/read`, `/notifications/read-all` |
| `PartyController` | `/parties` (busca e criação), `/parties/today`, `/parties/this-weekend`, `/parties/trending`, `/parties/{id}` (detalhe, edição, exclusão de rascunho), `/parties/{id}/series`, `/parties/{id}/publish`, `/parties/{id}/postpone`, `/parties/{id}/reschedule`, `/parties/{id}/cancel`, `/parties/{id}/repeat`, `/parties/{id}/claims`, `/genres` |
| `VenueController` | `/venues` (busca e cadastro), `/venues/{venueId}`, `/venues/{venueId}/parties`, `/venues/{venueId}/follow` |
| `PartyInteractionController` | `/parties/{id}/like`, `/parties/{id}/favorite`, `/parties/{id}/attendance`, `/parties/{id}/attendees` |
| `RatingController` | `/parties/{id}/ratings`, `/parties/{id}/ratings/me`, `/parties/{id}/ratings/{ratingId}/reply` |
| `PostController`, `CommentController` | `/parties/{id}/posts`, `/posts/{postId}`, `/parties/{id}/comments`, `/posts/{postId}/comments`, `/comments/{commentId}` (abre uma conversa pelo id), `/comments/{commentId}/replies` |
| `UploadController` | `/uploads/presign` |
| `ReportController` | `/reports` |
| `AdminUserController`, `AdminSyncController`, `AdminReportController`, `AdminPartyClaimController`, `AdminAuditController` | `/admin/users`, `/admin/organizer-requests`, `/admin/ratings`, `/admin/sync-runs`, `/admin/reports`, `/admin/party-claims`, `/admin/audit-log` |

Padrões:
- **Paginação:** `?page=0&size=20` (máximo 100), resposta `{content, page, size, totalElements, totalPages, first, last}`. O cliente não escolhe a ordenação por `?sort=`: cada listagem tem a sua. A exceção é o `sort` de `/parties` (`date`, `popularity`, `rating`, `distance`) e o de `/parties/{id}/ratings` (`createdAt`, `score`); nos dois, um valor desconhecido dá 400 `invalid-sort`. O feed usa cursor: `{content, nextCursor, hasNext, suggestions}`, com `size` de no máximo 50.
- **Erros:** Problem Details com `type`, `title`, `status`, `detail` e um `code` estável (por exemplo `validation-error`, `not-found`, `invalid-credentials`, `token-stale`, `email-not-verified`, `blocked`, `block-not-allowed`, `private-account`, `organizer-role-required`, `account-not-active`, `party-removed`, `rate-limited`). Erros de validação trazem `errors: [{field, message}]`.
- **Status usados:** 400 (entrada inválida), 401, 403, 404, 409 (conflito de estado ou duplicidade), 410 (festa retirada do ar), 422 (regra de negócio), 429.
- **Seguir** responde `{status}`: `FOLLOWING` em conta aberta, `REQUESTED` em conta privada.
- Comentários, posts e avaliações trazem `hiddenByBlock`, para o cliente recolher o conteúdo de quem o usuário bloqueou. Comentários e posts trazem também `mentions`.

## 7. Segurança

- **Perfil obrigatório:** sem `SPRING_PROFILES_ACTIVE` a aplicação não sobe, e o segredo do JWT não tem valor padrão fora de dev e test. Isso evita subir em produção com valores de desenvolvimento.
- API sem sessão. Leituras públicas são liberadas por rota em `SecurityConfig`; `/admin/**` exige ADMIN; o resto exige login.
- Quem pode o quê sobre cada recurso, e quem vê cada conteúdo, é decidido pelas políticas da seção 3.1, consultadas pelos services.
- **Rate limit** por requisição de escrita e de autenticação: login 10/min por IP, cadastro 10/h por IP, refresh 30/min, e-mails de conta (esqueci a senha, reenvio da verificação, troca de e-mail) 5/h, presign 20/min, denúncias 20/h e demais escritas 60/min por usuário. Os contadores ficam em memória (`app.rate-limit.store=memory`) ou no Postgres (`postgres`, padrão em prod, para várias instâncias).
- **Bloqueio de login por conta**, além do limite por IP: 5 erros seguidos bloqueiam por 15 minutos.
- **IP do cliente:** em prod o `X-Forwarded-For` só é aceito de proxies em redes privadas (`server.forward-headers-strategy=native`).
- CORS por configuração (`app.cors.allowed-origins`).
- Em prod o Swagger fica desligado e o Actuator em porta separada.

## 8. Jobs agendados

| Job | Frequência | O que faz |
|---|---|---|
| Encerrar festas | 10 min | PUBLICADA com término no passado vira ENCERRADA |
| Em alta | 15 min | Recalcula `trending_score` |
| Lembretes | 15 min | Notifica quem marcou "vou" em festa publicada que começa nas próximas 24h, uma vez por data de início |
| Limpeza | diária, 04:30 | Refresh tokens e tokens de e-mail expirados, atividades e notificações com mais de 90 dias, contagem de uso de provedores com mais de 30 dias, uploads órfãos |
| Importação | `app.sync.cron` (6h) | Sincroniza com os provedores, se habilitada |
| Rate limit | 30 min | Apaga janelas antigas (só com `store=postgres`) |

Todos são idempotentes; a importação tem trava no banco. Com `spring.threads.virtual.enabled=true`, requisições, `@Async` e jobs rodam em virtual threads.

## 9. Configuração e observabilidade

- Perfis: `dev` (sobe o `compose.yaml` com o PostGIS, cria um ADMIN inicial, escreve os e-mails no log), `test` e `prod` (tudo por variável de ambiente; ver `README.md`). O ADMIN inicial é criado em qualquer perfil em que `app.bootstrap-admin.email` e `password` estejam definidos e ainda não exista um ADMIN; em prod, por `APP_ADMIN_*`.
- Propriedades próprias ficam em `app.*` e são tipadas em `AppProperties`. Os limites de negócio são configuráveis: idade mínima, bloqueio de login, prazos de "fui" e de avaliação, média bayesiana, limiar de denúncias, antecedência do lembrete.
- E-mail: `app.mail.mode=log` (padrão) escreve o e-mail no log; `smtp` envia por `spring.mail.*`.
- `/actuator/health` e `/actuator/info` são públicos. Métricas em `/actuator/prometheus` (só ADMIN): `findparty.sync.*`, `findparty.provider.requests`, `findparty.media.orphans.removed`.
- Logs estruturados (ECS) em prod.

## 10. Testes e estado da validação

| Tipo | Onde | Precisa de Docker |
|---|---|---|
| Unitários de service e de regras | `src/test/.../service`, `security`, `mapper`, `integration/events` | Não |
| Matriz de visibilidade | `ContentVisibilityPolicyTest`: 234 combinações de estado da conta × quem vê × bloqueio nos dois sentidos × conta privada × seguidor × tipo de conteúdo | Não |
| Controller (`@WebMvcTest`) | `PartyControllerTest` | Não |
| Contexto completo (`ContextSmokeTest`) | Sobe a aplicação inteira com H2 só como conexão: beans, segurança, mapeamentos JPA, todas as queries JPQL, OpenAPI | Não |
| Arquitetura (ArchUnit) | `ArchitectureTest` | Não |
| Integração (`*IntegrationTest`) | Banco real com PostGIS: migrations, SQL nativo, busca por raio, fluxo de login, festa removida e adiada, um teste por regra das políticas (bloqueio e menções, rebaixamento, banimento, exclusão, festa removida, resposta desatualizada, lembrete, classificação etária, conta privada), importação sem duplicar, rate limit | **Sim** |

Validação feita em 29/12/2026 com JDK 25, Maven 3.10.0 e Docker:
- Os **517 testes que não dependem de Docker passam** (234 são os casos da matriz).
- Os **30 testes de integração** passam contra um PostGIS real.
- A aplicação subiu com banco real e foi usada pelo app mobile. Ficam sem validação: a imagem do `Dockerfile`, o envio real de e-mail e as chamadas reais à Ticketmaster e ao S3.

Problemas encontrados e corrigidos nas validações:
1. A versão do Bucket4j no `pom.xml` não existia (trocada para 8.22.0).
2. O teste de controller precisava do `spring-boot-starter-security-test` (no Boot 4 a segurança dos testes de slice fica nesse módulo).
3. Criar festa sem o campo `publish` era rejeitado: no Jackson 3 um `boolean` primitivo ausente invalida o JSON. O campo virou opcional. O mesmo risco existia em `width`/`height` das imagens da Ticketmaster.
4. Erros gerados pelo próprio Spring (JSON ilegível, método não suportado) vinham sem `code`; agora seguem o mesmo padrão.
5. Um ADMIN rebaixado mantinha acesso de admin até o token expirar; agora o papel é conferido no banco.
6. O teste de idempotência da importação tinha uma expectativa errada.
7. O caminho das imagens locais em dev podia sair com barra dupla.
8. **O retry da Ticketmaster não acontecia.** O `@Retryable` fica no método da classe, mas o proxy era criado pela interface `EventProvider`, onde a anotação não existe; a primeira falha de rede ou 5xx já derrubava a busca da cidade. Corrigido com proxy por classe (`@EnableResilientMethods(proxyTargetClass = true)`) e coberto por `TicketmasterEventProviderTest` e pelo `ContextSmokeTest`.
9. Festa retirada do ar pela moderação ainda aparecia no feed, nas listas públicas de posts e avaliações de um usuário e nas listas pessoais de favoritos e presenças. As consultas passaram a excluí-la.
10. A importação avisava mudança de data como mudança de local (`PARTY_CHANGED` em vez de `PARTY_RESCHEDULED`) e não avisava mudança só de local; agora segue as regras da edição manual.
11. O "vou" de quem escolheu `NOBODY` aparecia no feed dos seguidores; o feed passou a respeitar a preferência.
12. Festas importadas novas não avisavam quem segue o local; agora avisam (sem entrar no feed).
13. `repeat` de uma festa importada sem organizador criava cópias com o ADMIN como organizador; agora responde 409 `not-repeatable`.
14. A lista de festas de um organizador (`GET /users/{username}/parties`) ignorava o bloqueio; agora segue a regra do perfil.
15. `GET /parties/{id}/ratings` aceitava qualquer `sort` e caía em silêncio na ordem por data; agora um valor desconhecido dá 400 `invalid-sort`, como em `/parties`.
16. A migration V11 não aplicava: `NAO_INFORMADA` não cabia no `VARCHAR(10)` de `parties.age_rating`. A coluna passou a `VARCHAR(20)`.
17. Buscar pessoas, contas ou locais com `_` ou `%` não achava nada: faltava `escape` no `LIKE` do JPQL.
18. O teste de integração do bloqueio e a documentação esperavam 403 ao comentar no post de quem bloqueou; a API responde 404, porque o post já está oculto. Os dois passaram a seguir o código.

## 11. Limitações e inconsistências conhecidas

- **Desempenho e concorrência não medidos:** o SQL nativo rodou contra um banco real só com poucos dados (ver a seção 10).
- **Notificações só no app:** não há push nem e-mail de notificação.
- **Idade autodeclarada:** com a idade mínima de cadastro padrão a classificação etária é só informativa.
- **Organizadores e administradores não bloqueiam:** contra assédio, o caminho é a denúncia e a moderação.
- **Menções:** no máximo 10 pessoas por texto; sem autocompletar; quando o mencionado troca de username, o texto antigo mantém o nome anterior (o link segue certo); quem escreve não é avisado de que uma menção ficou sem link por bloqueio.
- **Reabrir uma conta privada** aceita os pedidos pendentes sem avisar quem pediu.
- **Busca por texto simples:** `LIKE '%termo%'` sobre texto sem acento, sem ranking por relevância nem tolerância a erro de digitação.
- **Festa adiada** não aparece na busca; só pelo link, na página do organizador, na do local e na série.
- **Festa que some do provedor** é só sinalizada (`stale`), não cancelada.
- **Contador de avaliações do perfil** conta também as de festas removidas pela moderação, que a lista não mostra.
- **Token expirado em rota pública:** responde 401. O cliente deve renovar o token ou repetir sem o header.
- **Limite de 4 req/s da Ticketmaster:** por instância (o orçamento diário é compartilhado).
- **Extensões do banco:** as migrations V1 e V9 executam `CREATE EXTENSION` (`postgis`, `pg_trgm`); em banco gerenciado o usuário precisa dessa permissão, ou as extensões devem ser criadas antes.
- **Fora do escopo atual:** menções em avaliações e respostas do organizador, verificação em duas etapas, check-in verificado e venda de ingressos. A cobertura da Ticketmaster no Brasil ainda não foi medida.
