# Domínios do FindParty API

Um documento por domínio, com a arquitetura (classes de cada camada, tabelas, eventos) e as regras de negócio.
São um recorte por domínio do que está no `CLAUDE.md` (plano completo) e no `docs/ARQUITETURA.md` (visão
narrativa). Se os três divergirem, o código é a fonte da verdade: corrija o documento.

Validado contra o código em 23/11/2026.

## Índice

| Domínio | Documento | Pacote (`controller/`, `service/`, `repository/`, `model/`) |
|---|---|---|
| Políticas de permissão e visibilidade (transversal) | [politicas.md](politicas.md) | `security/` |
| Autenticação e sessão | [auth.md](auth.md) | `auth` |
| Usuários e contas | [usuarios.md](usuarios.md) | `user` |
| Seguir e contas privadas | [seguir.md](seguir.md) | `follow` |
| Bloqueio | [bloqueio.md](bloqueio.md) | `block` (service), `user` (model e repository) |
| Festas | [festas.md](festas.md) | `party` |
| Locais | [locais.md](locais.md) | `venue` |
| Interações (like, favorito, presença) | [interacoes.md](interacoes.md) | `interaction` |
| Avaliações | [avaliacoes.md](avaliacoes.md) | `rating` |
| Posts | [posts.md](posts.md) | `post` |
| Comentários | [comentarios.md](comentarios.md) | `comment` |
| Menções | [mencoes.md](mencoes.md) | `mention` |
| Feed | [feed.md](feed.md) | `feed` |
| Notificações | [notificacoes.md](notificacoes.md) | `notification` |
| Upload de imagens | [midia.md](midia.md) | `media` |
| E-mail | [email.md](email.md) | `mail` |
| Importação de festas | [importacao.md](importacao.md) | `sync`, `integration/events` |
| Denúncias e moderação | [denuncias.md](denuncias.md) | `report` |
| Auditoria | [auditoria.md](auditoria.md) | `audit` |

## Como os domínios se ligam

```mermaid
flowchart TB
    subgraph security[security/ — políticas]
        OP[OrganizerPolicy] & ASP[AccountStatePolicy] & BP[BlockPolicy] & CVP[ContentVisibilityPolicy] & CMP[ContentModerationPolicy]
    end
    AUTH[auth] --> USER[user]
    USER --> FOLLOW[follow] & BLOCK[block]
    PARTY[party] --> VENUE[venue]
    INT[interaction] & RATING[rating] & POST[post] & COMMENT[comment] --> PARTY
    COMMENT --> POST
    POST & COMMENT --> MENTION[mention]
    REPORT[report] --> PARTY & POST & COMMENT & RATING
    SYNC[sync] --> PARTY & VENUE
    USER & PARTY & POST & COMMENT & RATING & REPORT & SYNC --> AUDIT[audit]
    USER & PARTY & POST & COMMENT & INT & RATING & FOLLOW & MENTION & SYNC -. DomainEvent .-> FEED[feed] & NOTIF[notification]
    AUTH -. MailMessage .-> MAIL[mail]
    USER & PARTY & POST & VENUE --> MEDIA[media]
    USER & PARTY & POST & COMMENT & RATING & FOLLOW & BLOCK & INT --> security
```

## Convenções que valem para todos os domínios

- **Camadas** (verificadas pelo `ArchitectureTest`): o controller valida a entrada e entrega ao service o
  principal do token (`@CurrentUser AuthenticatedUser`), nunca a entidade. O service resolve o usuário com
  `CurrentUserService.require(principal)` (ou `optional` nas rotas públicas), é transacional e devolve DTOs.
- **Permissão e visibilidade** nunca são decididas no service: ele pergunta às políticas de `security/`.
- **Ids expostos:** UUID (`public_id`) para usuários, festas, locais, posts, comentários e avaliações; id
  numérico para solicitações, reivindicações, denúncias, execuções de importação e notificações.
- **Paginação:** `PageQuery` (`?page=0&size=20`, máximo 100), sem `?sort=` livre. O feed usa cursor.
- **Erros:** Problem Details (RFC 9457) com `code` estável. 400 entrada inválida, 401, 403 ação proibida,
  404, 409 conflito de estado, 410 festa removida, 422 regra de negócio, 429.
- **Eventos de domínio:** os services publicam `DomainEvent` (sealed interface); `ActivityRecorder`,
  `NotificationRecorder` e `MailDispatcher` consomem depois do commit, de forma assíncrona. Uma falha neles
  nunca desfaz a ação do usuário.
- **Contadores denormalizados** são alterados com `UPDATE ... SET x = x + :delta`, só quando o insert ou o
  delete afetou uma linha.
