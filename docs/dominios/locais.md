# Locais (`venue`)

Casas noturnas e espaços de eventos, com página própria, festas futuras e passadas e seguidores.

## Arquitetura

| Camada | Classes |
|---|---|
| Controller | `VenueController` (`/venues/**`), `MeController` (`/users/me/venues`) |
| Service | `VenueService` |
| Políticas | `OrganizerPolicy.canManageVenue` |
| Repository | `VenueRepository`, `VenueFollowRepository` |
| Model | `Venue` (manual com `created_by`, ou importado com `provider` + `external_id`), `VenueFollow` |
| Mapper | `VenueMapper` |
| DTOs | `VenueRequest`, `VenueUpdateRequest` → `VenueResponse` (com `followerCount`, `followedByMe` e `canEdit`) |

Tabelas: `venues` (`location geometry(Point,4326)`, `city_normalized`, `follower_count` denormalizado, único
parcial em `(provider, external_id)`, GIN de trigramas no nome) e `venue_follows` (par único).

## Endpoints

| Método | Rota | Acesso | Notas |
|---|---|---|---|
| GET | `/venues?q=&city=` | Pub | Por nome e/ou cidade; os mais seguidos primeiro |
| POST | `/venues` | Org | 201 + Location |
| GET | `/venues/{venueId}` | Pub | `followedByMe` e `canEdit` só com login |
| PATCH | `/venues/{venueId}` | Quem cadastrou (ainda ORGANIZER) / Adm | Local importado: só ADMIN |
| GET | `/venues/{venueId}/parties?when=upcoming\|past` | Pub | 400 `invalid-filter` |
| PUT / DELETE | `/venues/{venueId}/follow` | Auth | 204, idempotentes |
| GET | `/users/me/venues` | Auth | Locais que sigo |

## Regras de negócio

- Só ORGANIZER ou ADMIN cadastra. A imagem (`imageKey`) precisa ser uma chave de local do próprio usuário com
  upload concluído.
- Edita quem cadastrou e ainda é ORGANIZER, ou ADMIN; local importado (sem `created_by`), só ADMIN. Latitude e
  longitude vão juntas. `canEdit` diz ao cliente se quem está vendo pode editar; vem nulo na busca de locais, que não
  considera quem está vendo.
- Mudar nome, endereço, cidade ou coordenadas atualiza a cópia do local (e o `search_text`) nas festas futuras
  dele, até 500 festas por edição.
- Seguir é idempotente e mantém `follower_count`. Quem segue recebe `NEW_PARTY_AT_VENUE` quando uma festa é
  publicada no local, inclusive quando a importação traz uma festa nova (publicada e futura) para ele; nesse
  caso o aviso vem sem autor.
- A importação cria ou atualiza o local do provedor pelo id externo (`upsertImported`) e liga a festa a ele.

## Testes

Sem teste unitário (`VenueService` está nas lacunas do `CLAUDE.md`).

## Pontos de atenção

- Festas importadas avisam quem segue o local, mas não entram no feed (não há um usuário autor).
- Se o local tiver mais de 500 festas futuras, as seguintes ficam com o endereço antigo.
