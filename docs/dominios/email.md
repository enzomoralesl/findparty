# E-mail (`mail`)

Envio dos e-mails de conta. Não há e-mail de notificação.

## Arquitetura

| Classe | Papel |
|---|---|
| `AccountMailer` | Monta os e-mails e publica um `MailMessage` |
| `MailMessage` | Record `(to, subject, body)`, publicado como evento de aplicação |
| `MailDispatcher` | `@Async @TransactionalEventListener(fallbackExecution = true)`: envia depois do commit, fora da requisição |
| `MailService` | Interface, com `LoggingMailService` (`app.mail.mode=log`, padrão em dev) e `SmtpMailService` (`smtp`, padrão em prod, via `JavaMailSender`) |

## E-mails

| E-mail | Disparado por | Link |
|---|---|---|
| Verificação da conta | Cadastro e `POST /auth/resend-verification` | `/verify-email?token=` |
| Redefinição de senha | `POST /auth/forgot-password` | `/reset-password?token=` |
| Confirmação de troca de e-mail (enviado ao novo endereço) | `POST /users/me/email` | `/confirm-email?token=` |
| Conta bloqueada temporariamente | 5 senhas erradas seguidas no login | — |

Os links apontam para o app web (`app.mail.link-base-url`, `APP_WEB_BASE_URL` em prod), que lê o token e
chama o endpoint da API.

## Regras

- O envio acontece depois do commit e de forma assíncrona: uma falha de SMTP só é registrada no log e nunca
  desfaz nem atrasa a operação; o usuário pode pedir o reenvio.
- `fallbackExecution = true` também envia quando não há transação ativa.
- Em dev os e-mails (com o token) aparecem no log da aplicação.
- Rate limit: 5 e-mails de conta por hora (por usuário ou, sem login, por IP).

## Testes

Coberto indiretamente pelos testes de `AccountService` e `AuthService`. O envio real por SMTP nunca foi validado.
