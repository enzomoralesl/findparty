# Usuários e contas (`user`)

Cadastro, perfil, busca de pessoas, ciclo de vida da conta (banir, reativar, excluir), papéis, solicitação
para virar organizador e exportação de dados (LGPD).

## Arquitetura

| Camada | Classes |
|---|---|
| Controller | `UserController` (`/users`, `/users/me`, `/users/{username}`), `MeController` (listas pessoais e pedidos para seguir), `OrganizerRequestController`, `AdminUserController` (`/admin/users`, `/admin/organizer-requests`, `/admin/ratings`) |
| Service | `UserService` (cadastro, perfil, busca, admin), `AccountLifecycleService` (banir, reativar, excluir, mudar papel), `OrganizerRequestService`, `CurrentUserService`, `DataExportService`, `UsernamePolicy`, `EmailVerificationPolicy` |
| Repository | `UserRepository`, `OrganizerRequestRepository`, `AccountCleanupRepository` (JdbcClient, limpeza da conta excluída), `DataExportRepository` |
| Model | `User`, `Role` (USER, ORGANIZER, ADMIN), `AccountState`, `AttendanceVisibility`, `OrganizerRequest`, `OrganizerRequestStatus` |
| Mapper | `UserMapper` |
| Config | `AdminBootstrap` (cria o primeiro ADMIN se `app.bootstrap-admin.email/password` estiverem definidos e não houver nenhum) |

Tabelas: `users` (únicos parciais em `lower(username)` e `lower(email)` `WHERE deleted_at IS NULL`, GIN de
trigramas em nome e username) e `organizer_requests` (uma PENDING por usuário).

## Endpoints

| Método | Rota | Acesso | Notas |
|---|---|---|---|
| GET | `/users?q=` | Auth | Busca por nome ou username, mínimo 2 caracteres (400 `query-too-short`) |
| GET / PATCH | `/users/me` | Auth | Perfil completo; PATCH ignora campos nulos |
| PUT | `/users/me/password` | Auth | 204; revoga as sessões |
| GET | `/users/me/export` | Auth | `UserDataExport` |
| DELETE | `/users/me` | Auth | Exige a senha no body |
| GET | `/users/me/favorites`, `/attendances`, `/parties`, `/blocks`, `/venues` | Auth | Listas pessoais (cada uma descrita no seu domínio) |
| GET | `/users/{username}` | Pub | `PublicProfileResponse` com contadores, `followStatus` e `followsMe` |
| GET | `/users/{username}/parties`, `/ratings`, `/posts` | Pub | Ver [festas.md](festas.md), [avaliacoes.md](avaliacoes.md), [posts.md](posts.md) |
| POST | `/organizer-requests` | Auth (USER) | 201; 409 `already-organizer`/`request-pending`; 422 `retry-too-soon` |
| GET | `/organizer-requests/me` | Auth | Última solicitação; 404 se não houver |
| GET | `/admin/users?q=` | Adm | Busca por username, e-mail ou nome |
| PATCH | `/admin/users/{id}/role` | Adm | Muda o papel |
| PATCH | `/admin/users/{id}/status` | Adm | `{enabled}`: bane ou reativa |
| DELETE | `/admin/users/{id}` | Adm | Exclui a conta |
| GET | `/admin/organizer-requests?status=` | Adm | Padrão PENDING, mais antigas primeiro |
| POST | `/admin/organizer-requests/{id}/approve` · `/reject` | Adm | 409 `already-decided`/`account-not-active` |

## Regras de negócio

**Cadastro**
- Username `[A-Za-z0-9._]{3,30}`, gravado em minúsculas; nomes reservados (`me`, `admin`, `root`, `support`,
  `findparty`, `deleted`...) e o prefixo `deleted_` são recusados (400 `username-reserved`).
- E-mail em minúsculas; senha de 8 a 72 caracteres, BCrypt custo 12.
- Data de nascimento e aceite dos termos obrigatórios. Idade mínima `app.signup.min-age` (18), calculada no
  fuso padrão; abaixo dela, 422 `under-age`. A versão dos termos e o instante do aceite ficam gravados.
- Unicidade checada antes (409 `username-taken`/`email-taken`); a constraint do banco é a fonte da verdade.
- O cadastro já envia o e-mail de verificação.

**Perfil**
- `photoKey` precisa ser uma chave de avatar do próprio usuário com upload concluído ([midia.md](midia.md)).
- `attendanceVisibility` (EVERYONE, FOLLOWERS, NOBODY; padrão FOLLOWERS) controla quem o vê na lista de
  participantes ([interacoes.md](interacoes.md)).
- `privateAccount`: fechar mantém os seguidores; reabrir aceita todos os pedidos pendentes, sem avisar quem pediu.
- **E-mail verificado** é exigido para comentar, postar, avaliar, denunciar e pedir para virar organizador quando
  `app.auth.require-verified-email=true` (padrão em prod): 403 `email-not-verified`.

**Perfil público e busca**
- Perfil: 404 para conta excluída, para conta banida (exceto ADMIN) e entre duas pessoas que se bloquearam, nos
  dois sentidos. Contadores (seguidores, seguindo, favoritos, avaliações) são `count(*)`. `followStatus`
  (NONE, REQUESTED, FOLLOWING) e `followsMe` (essa pessoa me segue) só para quem está logado.
- Busca de pessoas: só contas ativas; esconde quem tem bloqueio com quem busca, nos dois sentidos; mostra
  contas privadas.

**Ciclo de vida (`AccountLifecycleService`)**
- **Banir** (reversível): `enabled = false`, revoga as sessões, suspende as festas futuras do usuário
  (SUSPENSA, com `PARTY_SUSPENDED` para quem ia) e recalcula as médias das festas que ele avaliou, que deixam
  de contar as avaliações dele. Para os demais, perfil e conteúdo somem; ADMIN continua vendo.
- **Reativar:** as festas suspensas voltam ao status anterior (`PARTY_RESUMED`) e as médias são recalculadas.
- **Excluir** (pelo dono, com a senha, ou por ADMIN), tudo numa transação:
  - solicitações de organizador e reivindicações pendentes → CANCELLED;
  - festas publicadas, adiadas e suspensas → canceladas, com aviso; rascunhos apagados;
  - likes, favoritos, presenças "vou", follows de locais, atividades do feed e menções à conta são apagados,
    com os contadores ajustados;
  - avaliações apagadas e médias recalculadas;
  - follows e pedidos para seguir (nos dois sentidos), bloqueios, tokens de e-mail e as notificações
    recebidas são apagados; as sessões são revogadas;
  - dados pessoais anonimizados (nome, e-mail, username `deleted_<id>`, nascimento, foto, bio); comentários e
    posts ficam no ar, assinados por "Conta excluída".
- **Mudar papel:** virar ORGANIZER ou ADMIN apaga os bloqueios que a pessoa fez e recebeu (só USER participa de
  bloqueios). Também revoga as sessões. Perder o papel ORGANIZER tira os poderes sobre festas e locais
  ([politicas.md](politicas.md)).
- Um ADMIN não rebaixa, não bane e não exclui a si mesmo (400 `self-demotion`, `self-ban`, `self-delete`).
  Banir uma conta já banida não faz nada. Todas essas ações entram na auditoria.

**Solicitação para virar organizador (`OrganizerRequestService`)**
- Só USER solicita, com e-mail verificado; mensagem de 20 a 1000 caracteres; uma pendente por vez; depois de
  uma rejeição, 7 dias de espera (422 `retry-too-soon`).
- Aprovar exige a conta ativa e muda o papel na mesma transação (e apaga os bloqueios); o token antigo passa a
  receber 401 `token-stale`. O usuário recebe `ORGANIZER_REQUEST_APPROVED` ou `_REJECTED`, sem o nome do admin.

**Exportação (LGPD):** perfil, aceite dos termos, quem segue e é seguido, bloqueios, locais seguidos, likes,
favoritos, presenças, avaliações, posts, comentários e denúncias feitas.

## Eventos publicados

`OrganizerRequestDecided`. Os demais efeitos (festas suspensas, canceladas) saem pelo `OrganizerPartiesService`.

## Testes

`UserServiceTest`, `AccountLifecycleServiceTest`, `CurrentUserServiceTest`; integração em
`PolicyRulesIntegrationTest` (itens 3, 4 e 5 da seção 5.1). Sem teste: `DataExportService`, `OrganizerRequestService`.

## Pontos de atenção

- O `AdminBootstrap` roda em qualquer perfil, não só em dev: em prod ele usa `APP_ADMIN_*` e só age se ainda
  não houver nenhum ADMIN.
- Contas criadas antes da V9 (e o ADMIN inicial) não têm data de nascimento.
