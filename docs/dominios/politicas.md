# Políticas de permissão e visibilidade (`security/`)

Domínio transversal. Toda decisão de "quem pode fazer o quê" e "quem vê o quê" mora em cinco classes de
`security/`. Controllers e services as consultam e não reimplementam as regras; as consultas de listagem
recebem delas os parâmetros de que precisam (`seesBanned`, `blockFilterId`, `seesAll`...).

## Arquitetura

| Classe | Depende de | Decide |
|---|---|---|
| `OrganizerPolicy` | — | Poderes de organizador sobre festas e locais |
| `AccountStatePolicy` | — | O que cada estado da conta (ATIVA, BANIDA, EXCLUIDA) permite ver; contas ativas nos fluxos de aprovação |
| `BlockPolicy` | `UserBlockRepository` | Quem pode bloquear, o que o bloqueado não pode fazer, quem pode mencionar quem |
| `ContentVisibilityPolicy` | `BlockPolicy`, `FollowRepository`, `AccountStatePolicy`, `OrganizerPolicy` | Quem vê cada perfil, comentário, post e avaliação |
| `ContentModerationPolicy` | `OrganizerPolicy` | Quem edita e quem remove comentários e posts |

Também em `security/`: `JwtTokenService` (emite e lê o JWT), `JwtAuthConverter`, `AuthenticatedUser` (o
principal), `@CurrentUser`, `AdminAccessInterceptor` (confere o papel no banco em `/admin/**`),
`ProblemResponseWriter` e o rate limit (`ratelimit/`), descritos em [auth.md](auth.md).

O estado da conta é derivado de `users.enabled` e `users.deleted_at` (`User.accountState()`):
`deleted_at` preenchido → EXCLUIDA; `enabled = false` → BANIDA; senão ATIVA.

## OrganizerPolicy

- `hasOrganizerRole(user)`: ORGANIZER ou ADMIN. Necessário para criar festa e local e reivindicar festa importada.
- `isActingOrganizer(user, party)`: papel ORGANIZER **e** dono da festa, ao mesmo tempo.
- `canManageParty`: ADMIN ou organizador em exercício. Vale para editar, publicar, adiar, remarcar, repetir,
  cancelar e excluir rascunho. Os demais poderes (`canReplyToRatings`, `canModerateContent`,
  `seesAllAttendees`) são o mesmo teste.
- `requireCanManageParty`: se o usuário é dono mas perdeu o papel, responde 403 `organizer-role-required`.
  Festa importada sem organizador: só ADMIN.
- `canSeeHidden`: rascunho e festa REMOVIDA são vistos pelo dono (mesmo rebaixado, somente leitura) e por ADMIN.
- `canManageVenue`: ADMIN, ou quem cadastrou o local e ainda é ORGANIZER. Local importado (sem `created_by`): só ADMIN.

**Rebaixamento** (decisão 3 do dono do projeto): o organizador perde todos os poderes de uma vez, e festas e
locais dele ficam somente leitura, geridos por ADMIN. Como a posse não muda, voltar a ser ORGANIZER devolve
os poderes sobre os mesmos recursos.

## AccountStatePolicy

| Estado | Perfil | Conteúdo (comentários, posts, avaliações) | Média das festas |
|---|---|---|---|
| ATIVA | visível | visível | conta |
| BANIDA | só ADMIN | só ADMIN | não conta (`countsTowardRatings`) |
| EXCLUIDA | ninguém | visível, anonimizado ("Conta excluída") | avaliações apagadas |

`requireAllActive(users...)` é a defesa dos fluxos de aprovação (solicitação de organizador, reivindicação de
festa, pedido para seguir): qualquer conta envolvida que não esteja ATIVA dá 409 `account-not-active`.

## BlockPolicy

- `canBeInBlock(user)`: só papel USER participa de bloqueios. `requireCanBlock` responde 403
  `block-not-allowed` se quem bloqueia ou o alvo é ORGANIZER ou ADMIN.
- `requireNotBlockedBy(actor, owners...)`: quem foi bloqueado não age sobre o que pertence a quem bloqueou
  (403 `blocked`). O post de quem bloqueou nem chega aqui: já está oculto e responde 404. Donos nulos (festa importada sem organizador) são ignorados.
- `canMention(author, mentioned)`: falso se houver bloqueio em qualquer sentido.
- `blockedBy(id)` e `blockersOf(id)`: os conjuntos que o `Viewer` carrega para as listagens.

## ContentVisibilityPolicy

Monta, uma vez por requisição, um `Viewer(user, blockedIds, blockerIds)`:

- `seesBanned()`: só ADMIN, que também não é afetado por bloqueios;
- `blockFilterId()`: id usado nas consultas para filtrar bloqueios; `-1` (`ANONYMOUS_ID`) para ADMIN e anônimo;
- `hasBlocked(author)`: o conteúdo desse autor vem com `hiddenByBlock: true` (recolhido, nunca omitido);
- `isBlockedBy(author)`: o autor bloqueou quem vê; o conteúdo dele é omitido.

Regras:

| Pergunta | Resposta |
|---|---|
| `isProfileVisibleTo(subject, viewer)` | Estado da conta permite **e** não há bloqueio em nenhum sentido (exceto ADMIN e a própria pessoa) |
| `canSeeComment`, `canSeeRating` | Autor visível pelo estado da conta e não bloqueou quem vê. Conta privada não fecha comentários nem avaliações |
| `canSeePost` | Como acima, e, se o autor tem conta privada: seguidor aprovado, a própria pessoa, ADMIN ou quem modera a festa do post |
| `canSeeProfileLists` | Conta aberta; ou, se privada, seguidor aprovado, a própria pessoa ou ADMIN. Senão 403 `private-account` |

## ContentModerationPolicy

- Editar comentário ou post: só o autor (`requireAuthor`).
- Remover: autor, quem modera a festa (`OrganizerPolicy.canModerateContent`, inclusive em comentários de
  posts da festa) ou ADMIN.

## Testes

- `OrganizerPolicyTest`, `AccountStatePolicyTest`, `BlockPolicyTest`, `ContentModerationPolicyTest`.
- `ContentVisibilityPolicyTest`: matriz de **234 casos** (estado do autor × quem vê × bloqueios nos dois
  sentidos × conta privada × seguidor × tipo de conteúdo, menos as combinações impossíveis), com as
  expectativas escritas de forma independente da política. Mais 3 testes avulsos.
- `PolicyRulesIntegrationTest`: um teste de integração por decisão da seção 5.1 do `CLAUDE.md` (exige Docker;
  rodado em 29/12/2026, passa).
