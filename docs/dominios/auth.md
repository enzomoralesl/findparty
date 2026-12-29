# Autenticação e sessão (`auth`)

Login, tokens, sessões e os fluxos de conta que dependem de um link enviado por e-mail (verificação,
redefinição de senha, troca de e-mail) e a troca de username.

## Arquitetura

| Camada | Classes |
|---|---|
| Controller | `AuthController` (`/auth/**`); parte das rotas de conta fica em `UserController` (`/users/me/username`, `/users/me/email`) |
| Service | `AuthService` (login, refresh, logout), `RefreshTokenService` (rotação), `AccountService` (fluxos por e-mail, username), `UserTokenService` (tokens de uso único) |
| Segurança | `JwtTokenService` (HS256 com `NimbusJwtEncoder`/`Decoder`), `JwtAuthConverter`, `AuthenticatedUser`, `CurrentUserService` (em `service/user`), `AdminAccessInterceptor`, `RateLimitFilter` |
| Repository | `UserRepository`, `RefreshTokenRepository`, `UserTokenRepository` |
| Model | `RefreshToken`, `UserToken`, `UserTokenType` (EMAIL_VERIFICATION, PASSWORD_RESET, EMAIL_CHANGE) |
| DTOs | `LoginRequest`, `RefreshRequest`, `TokenRequest`, `ForgotPasswordRequest`, `ResetPasswordRequest`, `ChangeEmailRequest`, `ChangeUsernameRequest` → `TokenResponse` |

Tabelas: `refresh_tokens` (hash SHA-256, `family_id`, `replaced_by_id`, user agent, IP) e `user_tokens`
(hash SHA-256, tipo, `payload` com o novo e-mail, validade, `used_at`). O banco nunca guarda o valor do token.

## Endpoints

| Método | Rota | Acesso | Resultado |
|---|---|---|---|
| POST | `/auth/register` | Pub | 201 `UserProfileResponse` (delegado ao `UserService`, ver [usuarios.md](usuarios.md)) |
| POST | `/auth/login` | Pub | 200 `TokenResponse`; 401 `invalid-credentials` |
| POST | `/auth/refresh` | Pub | 200 `TokenResponse` (rotação); 401 `invalid-refresh-token` |
| POST | `/auth/logout` | Auth | 204; revoga a sessão (a família) do token informado |
| POST | `/auth/logout-all` | Auth | 204; revoga todos os refresh tokens do usuário |
| POST | `/auth/verify-email` | Pub | 204; 400 `invalid-token` |
| POST | `/auth/resend-verification` | Auth | 204; 409 `already-verified` |
| POST | `/auth/forgot-password` | Pub | 204 sempre |
| POST | `/auth/reset-password` | Pub | 204; 400 `invalid-token` |
| POST | `/auth/confirm-email-change` | Pub | 204; 400 `invalid-token`; 409 `email-taken` |
| POST | `/users/me/email` | Auth | 202; 400 `invalid-password`/`same-email`; 409 `email-taken` |
| PUT | `/users/me/username` | Auth | 200; 400 `username-reserved`; 409 `username-taken`; 422 `username-change-too-soon` |

## Regras de negócio

**Login (`AuthService.login`)**
- Por e-mail ou username. Toda falha devolve o mesmo 401 `invalid-credentials`: usuário inexistente, conta
  bloqueada, banida ou senha errada. Quando o usuário não existe, compara a senha com um hash fictício para
  gastar o mesmo tempo.
- Bloqueio por conta: `app.auth.max-failed-logins` (5) senhas erradas seguidas bloqueiam o login por
  `app.auth.lock-duration` (15 min), e o dono recebe um e-mail. Login correto zera a contagem. A transação
  usa `noRollbackFor = UnauthorizedException` para a contagem ser gravada mesmo com o 401.

**Tokens**
- Access token: JWT HS256, 15 min, claims `sub` (public_id), `username`, `role`, `iss`, `iat`, `exp`, `jti`.
  O segredo `app.jwt.secret` precisa de 32 bytes ou mais e não tem valor padrão fora de dev e test.
- Refresh token: 256 bits aleatórios, 30 dias. Cada login abre uma família nova.
- **Rotação:** cada refresh revoga o token atual (lock pessimista) e emite outro da mesma família. Reapresentar
  um token já revogado revoga a família inteira (sinal de roubo). Conta inativa também revoga a família.
- Trocar ou redefinir a senha, mudar o papel e banir revogam todos os refresh tokens.

**Papel no token (`CurrentUserService`)**
- A cada requisição autenticada confere que a conta está ativa (senão 401 `account-inactive`) e que o papel
  do JWT ainda é o do banco. Se não for, 401 `token-stale`: o cliente chama `/auth/refresh`, que já traz o
  papel novo. Em `/admin/**` a checagem é feita pelo `AdminAccessInterceptor`.

**Tokens enviados por e-mail (`UserTokenService`)**
- 256 bits, uso único, hash SHA-256 no banco. Validade: verificação 48h, redefinição de senha 1h, troca de
  e-mail 24h (`app.auth.*-ttl`). Emitir um novo apaga os não usados do mesmo tipo.
- Inexistente, de outro tipo, usado ou expirado: sempre 400 `invalid-token`.

**Fluxos (`AccountService`)**
- Verificação: enviada no cadastro; reenvio só se ainda não verificado.
- Esqueci a senha: resposta idêntica exista ou não a conta; conta banida não recebe o link.
- Redefinir: troca a senha, zera as falhas de login (desbloqueia), marca o e-mail como verificado e encerra
  todas as sessões.
- Troca de e-mail: exige a senha; o link vai para o novo endereço; a unicidade é conferida no pedido e de novo
  na confirmação. O novo endereço já fica verificado.
- Troca de username: no máximo uma a cada `app.auth.username-change-interval` (30 dias); mesmo formato e mesma
  lista de nomes reservados do cadastro (`UsernamePolicy`). Mandar o username atual não conta como troca.

**Rate limit (`RateLimitFilter` + `RateLimitPolicy`)**

| Política | Limite | Chave |
|---|---|---|
| LOGIN | 10/min | IP |
| REGISTER | 10/h | IP |
| REFRESH | 30/min | IP |
| ACCOUNT_MAIL (esqueci a senha, reenvio da verificação, troca de e-mail) | 5/h | usuário, ou IP sem login |
| PRESIGN | 20/min | usuário |
| REPORT | 20/h | usuário |
| WRITE (demais escritas) | 60/min | usuário |

GET, HEAD e OPTIONS não são limitados. Resposta 429 com `Retry-After`. Armazenamento por
`app.rate-limit.store`: `memory` (Bucket4j + Caffeine, uma instância) ou `postgres` (tabela UNLOGGED
`rate_limit_counters`, padrão em prod; se o banco falhar, a requisição passa). Em prod o IP vem de
`X-Forwarded-For` apenas de proxies confiáveis.

## Testes

`AuthServiceTest`, `RefreshTokenServiceTest`, `AccountServiceTest`, `UserTokenServiceTest`,
`CurrentUserServiceTest`, `RateLimitFilterTest`, `PostgresRateLimiterTest`; integração: `AuthFlowIntegrationTest`,
`RateLimitRepositoryIntegrationTest` (rodados em 29/12/2026, passam).

## Pontos de atenção

- `POST /auth/logout` revoga a família inteira do token (a sessão daquele dispositivo), não só o token informado.
- Token expirado numa rota pública responde 401: o cliente renova ou repete sem o header.
