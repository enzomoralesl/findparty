# Menções (`mention`)

`@username` em comentários e posts: a menção vira link para o perfil e avisa quem foi mencionado.

## Arquitetura

| Camada | Classes |
|---|---|
| Service | `MentionService` (chamado por `CommentService` e `PostService` ao criar e editar) |
| Util | `Mentions.extractHandles` (extração dos handles do texto) |
| Políticas | `BlockPolicy.canMention`, `ContentVisibilityPolicy.canSeePost` (quem é avisado) |
| Repository | `MentionRepository`; `UserRepository.findMentionable` (só contas ativas) |
| Model | `Mention` (`comment_id` **ou** `post_id`, `mentioned_user_id`, `handle`) |
| DTO | `MentionResponse{handle, username}` (em `dto/response/common`) |

Tabela `mentions` (V14): `CHECK` de exatamente um alvo, únicos parciais `(comment_id, mentioned_user_id)` e
`(post_id, mentioned_user_id)`, índice `(mentioned_user_id, created_at)`, `ON DELETE CASCADE` com o
comentário ou o post.

Não há endpoint próprio: as menções saem dentro de `CommentResponse` e `PostResponse`.

## Regras de negócio

**Extração (`Mentions`)**
- Segue o formato do username (`[A-Za-z0-9._]{3,30}`). O @ não pode vir colado a letra, número, ponto ou outro
  @ (`joao@email.com` não é menção). Pontos no fim são pontuação (`@ana.` menciona `ana`).
- Handles distintos, em minúsculas, na ordem do texto, no máximo 10 por texto; os seguintes ficam como texto.

**Gravação (`MentionService.sync`)**
- O texto é guardado como foi escrito. Cada menção válida vira uma linha; a resposta traz
  `mentions: [{handle, username}]`: `handle` é o trecho do texto, `username` é o atual (para abrir o perfil).
- Só contas ativas são mencionadas.
- **Quem se bloqueou não se menciona**, nos dois sentidos: o trecho fica como texto comum, sem link e sem aviso,
  e nada revela o bloqueio.
- **Edição:** compara as menções do texto com as gravadas. Mantém as que continuam (resolvidas pelo handle
  gravado, então sobrevivem a uma troca de username), cria as novas, apaga as que saíram e só avisa as novas.
  Se o texto passa a escrever a mesma pessoa pelo username novo, a menção é reaproveitada sem novo aviso. As
  mantidas passam de novo pela regra do bloqueio.

**Aviso**
- Quem é mencionado pela primeira vez num texto recebe `COMMENT_MENTION` (`targetId` = comentário de topo da
  conversa) ou `POST_MENTION` (`targetId` = post), desde que:
  - consiga ver o conteúdo (post de conta privada só avisa quem pode vê-lo, inclusive quando a menção está num
    comentário desse post);
  - não receba já `COMMENT_REPLY` ou `POST_COMMENT` pelo mesmo comentário.

**Leitura:** as menções aparecem para todos que veem o conteúdo, sem filtro por quem está vendo. Se quem vê
não pode abrir o perfil (bloqueio, conta banida), a menção aparece e o perfil responde 404. Comentário
removido vem sem menções. Conta excluída tem as menções apagadas (o texto fica).

## Eventos publicados

`UserMentioned(actorId, partyId, mentionedUserId, inPost, targetPublicId)`.

## Testes

`MentionsTest`, `MentionServiceTest`; integração em `blockBetweenRegularUsersHidesProfilesBothWaysAndPreventsMentions`
(rodado em 29/12/2026, falha no ponto descrito em [bloqueio](bloqueio.md)).

## Limitações

Sem autocompletar; no máximo 10 pessoas por texto; quando o mencionado troca de username o texto antigo
continua com o nome anterior (o link segue certo); quem escreveu não é avisado de que um @ ficou sem link por
bloqueio; não há menções em avaliações nem em respostas do organizador.
