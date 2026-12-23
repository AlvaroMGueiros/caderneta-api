# Segurança

Achou uma falha? Não abra uma issue pública. Use **Security > Report a vulnerability** neste repositório, que chega só para quem mantém o projeto.

## O que o servidor já faz

- **Separação entre negócios:** o negócio vem da sessão, e o PostgreSQL aplica a regra em cada linha (row level security).
- **Login:** senha com BCrypt, sessão sorteada com 256 bits e guardada só como resumo, cookie `HttpOnly`, `Secure` e `SameSite=Lax`. Trocar a senha derruba todas as sessões.
- **Rota nova nasce fechada:** tudo em `/api` pede login, e um teste percorre todas as rotas para conferir.
- **Abuso:** freio por origem em login, cadastro, leitura pública e marcação. Corpo acima de 16 KB é recusado antes de ser lido.
- **Página pública:** nunca devolve cliente, telefone, sobrenome de profissional nem comissão.
- **Dependências:** Dependabot toda semana e CodeQL a cada mudança.

## O que ainda falta

- A página pública não confirma o WhatsApp de quem marca. Alguém pode marcar com o número de outra pessoa.
- O freio fica na memória de um servidor só e depende do IP que a hospedagem repassa. Confira isso no primeiro deploy.
- Não há segundo fator, recuperação de senha nem registro de quem mudou o quê.
- Exclusão de dados pessoais a pedido (LGPD) ainda não existe para quem já tem histórico.
