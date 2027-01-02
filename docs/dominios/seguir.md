# Seguir e contas privadas (`follow`)

Seguir pessoas, pedidos para seguir contas privadas e as listas de seguidores e seguindo. Seguir locais fica
em [locais.md](locais.md).

## Arquitetura

| Camada | Classes |
|---|---|
| Controller | `FollowController` (`/users/{username}/follow`, `/followers`, `/following`; também `/block`, ver [bloqueio.md](bloqueio.md)), `MeController` (`/users/me/follow-requests`, `/users/me/followers/{username}`) |
| Service | `FollowService` |
| Políticas | `ContentVisibilityPolicy` (perfil visível, listas de conta privada), `AccountStatePolicy` (aceitar exige contas ativas) |
| Repository | `FollowRepository`, `FollowRequestRepository` |
| Model | `Follow`, `FollowRequest` |
| DTOs | `FollowResponse{status}`, `FollowStatus` (NONE, REQUESTED, FOLLOWING), `UserSummary` |

Tabelas: `follows` e `follow_requests`, ambas com par único e `CHECK` contra seguir a si mesmo. Um pedido
aceito vira linha em `follows` e sai de `follow_requests`. Inserts com `ON CONFLICT DO NOTHING`.

## Endpoints

| Método | Rota | Acesso | Resultado |
|---|---|---|---|
| PUT | `/users/{username}/follow` | Auth | 200 `{status}`: FOLLOWING (conta aberta) ou REQUESTED (privada); 400 `cannot-follow-self`; 404 |
| DELETE | `/users/{username}/follow` | Auth | 204; também cancela o pedido pendente |
| GET | `/users/{username}/followers` · `/following` | Pub | Page de `UserSummary` com `followedByMe` e `followStatus`; 403 `private-account`; 404 |
| GET | `/users/me/follow-requests` | Auth | Pedidos recebidos, mais antigos primeiro |
| POST | `/users/me/follow-requests/{username}/accept` | Auth | 204; 404 sem pedido; 409 `account-not-active` |
| DELETE | `/users/me/follow-requests/{username}` | Auth | 204, recusa idempotente |
| DELETE | `/users/me/followers/{username}` | Auth | 204, remove o seguidor (idempotente) |

## Regras de negócio

- Não se segue a si mesmo (400) nem usuário inexistente, excluído ou banido (404).
- Seguir e deixar de seguir são idempotentes; o evento só sai quando a linha foi de fato inserida.
- **Conta privada** (modelo do Instagram):
  - seguir cria um pedido; o dono aceita ou recusa; quem pediu não é avisado da recusa;
  - aceitar exige as duas contas ativas no momento;
  - o dono pode remover um seguidor a qualquer momento; numa conta privada ele precisa pedir de novo;
  - as listas de seguidores e seguindo só abrem para seguidores aprovados, a própria pessoa e ADMIN;
  - reabrir a conta aceita todos os pedidos pendentes (em `UserService.updateMe`).
- **Bloqueio:** entre duas pessoas que se bloquearam, uma não existe para a outra. Seguir, deixar de seguir,
  aceitar, recusar e remover seguidor respondem 404, nos dois sentidos. Nas listas de seguidores e seguindo,
  quem tem bloqueio com quem está vendo não aparece. O bloqueio desfaz follows e pedidos ([bloqueio.md](bloqueio.md)).
- `followedByMe` e `followStatus` (que distingue o pedido pendente, REQUESTED) são preenchidos com duas consultas por
  página (`UserService.withFollowStatus`, usado também na busca de pessoas e na lista de participantes).

## Eventos publicados

| Evento | Quando | Efeito |
|---|---|---|
| `UserFollowed` | Seguiu uma conta aberta | `NEW_FOLLOWER` |
| `FollowRequested` | Pediu para seguir conta privada | `FOLLOW_REQUEST` para o dono |
| `FollowRequestAccepted` | Pedido aceito | `FOLLOW_ACCEPTED` para quem pediu |

## Testes

`FollowServiceTest`; integração: `privateAccountTurnsFollowIntoARequestAndClosesItsContent` em
`PolicyRulesIntegrationTest` (rodado em 29/12/2026, passa).
