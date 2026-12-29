# Bloqueio (`block`)

Bloqueio entre usuários comuns. O service só grava e desfaz o bloqueio; os efeitos sobre perfis, conteúdo,
menções e notificações são aplicados pelas políticas ([politicas.md](politicas.md)) em cada domínio.

## Arquitetura

| Camada | Classes |
|---|---|
| Controller | `FollowController` (`PUT`/`DELETE /users/{username}/block`), `MeController` (`GET /users/me/blocks`) |
| Service | `BlockService` |
| Políticas | `BlockPolicy` (quem bloqueia, o que o bloqueado não faz, menções), `ContentVisibilityPolicy` (o que cada lado vê) |
| Repository | `UserBlockRepository` (em `repository/user`) |
| Model | `UserBlock` (em `model/user`) |

Tabela `user_blocks`: par `(blocker_id, blocked_id)` único, `CHECK` contra bloquear a si mesmo. A V14 apagou
os bloqueios que envolviam organizadores e administradores.

## Endpoints

| Método | Rota | Acesso | Resultado |
|---|---|---|---|
| PUT | `/users/{username}/block` | Auth (USER) | 204; 400 `cannot-block-self`; 403 `block-not-allowed`; 404 |
| DELETE | `/users/{username}/block` | Auth (USER) | 204 (idempotente) |
| GET | `/users/me/blocks` | Auth | Page de quem eu bloqueei |

## Regras de negócio (decisão 2 do dono do projeto)

- **Só entre usuários comuns.** Organizador e ADMIN não bloqueiam nem são bloqueados (403
  `block-not-allowed`). Virar organizador ou ADMIN apaga os bloqueios da pessoa (`AccountLifecycleService.changeRole`).
- Bloquear é idempotente e, quando cria a linha, desfaz os follows e os pedidos para seguir nos dois sentidos.
- Bloquear e desbloquear procuram o alvo **sem** o filtro de bloqueio (`UserService.requireExistingByUsername`),
  para dar para desbloquear mesmo num bloqueio mútuo.

Efeitos de "A bloqueou B", aplicados nos outros domínios:

| Onde | Efeito |
|---|---|
| Perfis | Somem um para o outro, nos dois sentidos: 404, fora da busca de pessoas e das listas de seguidores e seguindo |
| Seguir | 404 nos dois sentidos |
| Conteúdo de B para A | Comentários, posts e avaliações vêm com `hiddenByBlock: true` (recolhidos, nunca omitidos) |
| Conteúdo de A para B | Omitido |
| Ações de B | Não comenta nem responde nos posts e comentários de A, nem posta ou comenta nas festas de A se A for ex-organizador rebaixado (403 `blocked`) |
| Avaliações | B continua avaliando as festas em que esteve, e a nota conta na média |
| Menções | Nenhum dos dois menciona o outro: o @ fica como texto comum, sem aviso |
| Notificações | Nenhuma notificação individual entre os dois; avisos em massa sobre uma festa chegam, sem o autor |
| Organizador da festa | `organizer: null` no detalhe da festa quando há bloqueio entre o organizador (ex-organizador rebaixado) e quem vê, em qualquer sentido |
| ADMIN | Vê tudo |

## Testes

`BlockServiceTest`, `BlockPolicyTest`, a matriz do `ContentVisibilityPolicyTest`; integração:
`blockBetweenRegularUsersHidesProfilesBothWaysAndPreventsMentions` e `becomingOrganizerUndoesTheBlocks`
(rodados em 29/12/2026). O segundo passa. O primeiro falha: espera 403 `blocked` quando quem foi bloqueado comenta no
post ou responde ao comentário de quem o bloqueou, mas a API responde 404, porque a visibilidade é conferida antes e
esconde o conteúdo. Falta decidir qual dos dois vale.

## Pontos de atenção

- Organizadores e administradores não têm como bloquear ninguém: contra assédio, o caminho é a denúncia.
- `GET /users/{username}/parties` segue a regra do perfil: com um ex-organizador rebaixado, a lista das festas
  dele também dá 404 para quem tem bloqueio com ele.
