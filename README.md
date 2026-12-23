# caderneta-api

Servidor da Caderneta: agenda, clientes e caixa para negócios locais. Um servidor e um banco atendem vários negócios, e cada um só enxerga os próprios dados.

Java 21, Spring Boot 4.2, PostgreSQL 17 e Flyway. As telas ficam em [caderneta-web](https://github.com/AlvaroMGueiros/caderneta-web).

## Rodar no computador

```bat
.\banco.cmd ligar
mvn -DskipTests package
java -jar target\caderneta-api.jar --spring.profiles.active=local
```

O servidor abre em http://127.0.0.1:8090. O banco fica na pasta `.banco`, na porta 5434, separado de outros PostgreSQL da máquina. Para desligar: `.\banco.cmd desligar`.

Se o PostgreSQL estiver em outra pasta, defina `PG_BIN` antes.

## Testes

```bat
.\banco.cmd ligar
mvn test
```

Os testes falam com o servidor por HTTP e usam o banco `caderneta_teste`.

## Como os dados ficam separados

- O negócio vem da sessão de quem entrou, nunca do que a tela envia.
- Cada consulta roda dentro de `Banco.no(negocio, ...)`, e o PostgreSQL só mostra as linhas desse negócio (row level security). Se alguém esquecer de dizer o negócio, a consulta volta vazia.
- O app usa o papel `caderneta_app`, que não é dono das tabelas e por isso obedece a essas regras.
- As chaves incluem o negócio, então um horário não consegue apontar para o cliente de outro.

Dois horários ao mesmo tempo com o mesmo profissional são recusados por uma regra da própria tabela `horas`.

O que protege o servidor, e o que ainda falta, está em [SECURITY.md](SECURITY.md).

## Rotas

Erros vêm como `{"erro": "texto que pode ir pra tela"}`.

| Rota | Para quê |
|---|---|
| `POST /api/conta`, `/api/entrar`, `/api/sair` | conta e sessão, em cookie `HttpOnly` |
| `POST /api/senha` | troca a senha e derruba as outras sessões |
| `GET /api/base` | tudo o que o painel mostra |
| `PATCH /api/negocio` | nome, horário de funcionamento e meta |
| `POST` e `PUT /api/clientes`, `/servicos`, `/profissionais` | cadastros |
| `DELETE /api/clientes/{id}` | só quem ainda não tem horário |
| `POST /api/horas`, `PUT` e `DELETE /api/horas/{id}` | marcar, remarcar, desfazer |
| `PUT /api/horas/{id}/status` | chegou, concluído, faltou, cancelado |
| `POST /api/gastos`, `DELETE /api/gastos/{id}` | gastos |
| `GET /api/publico/{link}` | página de marcação do negócio |
| `GET /api/publico/{link}/vagas?servico=&prof=` | horários livres em 14 dias |
| `POST /api/publico/{link}/marcar` | o cliente marca sozinho |
| `GET /api/saude` | verificação da hospedagem |

## Configuração em produção

| Variável | Valor |
|---|---|
| `BANCO_URL`, `BANCO_USUARIO`, `BANCO_SENHA` | conexão direta com o PostgreSQL. Não use a conexão com pooler: o app troca de papel ao conectar |
| `ENDERECO` | `0.0.0.0` |
| `PORT` | normalmente a hospedagem já define |
| `CADASTRO_ABERTO` | `false` por padrão. Com `true`, qualquer pessoa cria conta |

O usuário do banco precisa poder criar papéis e a extensão `btree_gist`.

## Limites conhecidos

- `GET /api/base` devolve o histórico inteiro. Com 2.775 horários deu 841 KB antes da compressão.
- O freio contra tentativas de senha fica na memória, então vale para um servidor só.
- Ainda não há recuperação de senha, vários usuários por negócio nem exclusão de cliente com histórico.
