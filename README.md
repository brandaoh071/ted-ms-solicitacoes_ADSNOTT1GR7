# ted-ms-solicitacoes

Microsserviço **MS Solicitações** do TED: gerencia as solicitações dos discentes.

| Item | Valor |
|---|---|
| Nome no Eureka | `ms-solicitacoes` |
| Porta | `8085` (**provisória** — trocar pela porta da tabela em `application.yml` ou via `SERVER_PORT`) |
| Path base | `/api/solicitacoes` (mesmo do monólito) |
| Banco | PostgreSQL próprio (`ms_solicitacoes`), tabelas `solicitacao` e `item_solicitacao` (Flyway) |
| Java / Spring Boot / Spring Cloud | 17 / 3.5.6 / 2025.0.0 |

> **Versões:** o Spring Boot tem que ser o mesmo do monólito. Se for outro, troque no `pom.xml`
> e ajuste `spring-cloud.version` pela tabela que está no comentário do próprio `pom.xml`.

## Endpoints

Mesmo contrato do módulo `solicitacoes` do monólito (o front não muda). Todos exigem `Authorization: Bearer` (401 sem token).

| Método | Path | O que faz | Perfil (`perfis` do token) |
|---|---|---|---|
| `GET` | `/api/solicitacoes/semestre` | `{ semestreReferencia, jaSolicitado }` do próximo semestre | `USUARIO` |
| `POST` | `/api/solicitacoes` | Discente envia `{ "itens": [{ "disciplinaId": 1, "prioridade": 5 }] }` → 201 `Solicitacao` (`AGUARDANDO`) | `USUARIO` |
| `GET` | `/api/solicitacoes/minhas?page=&size=` | Página das solicitações do discente logado | `USUARIO` |
| `GET` | `/api/solicitacoes?status=&semestre=&page=&size=` | Fila por ordem de recebimento (colaborador vê só o seu centro acadêmico) | `ADMIN`, `COLABORADOR` |
| `GET` | `/api/solicitacoes/{id}` | Uma solicitação (dono, admin ou colaborador do centro) | qualquer |
| `PATCH` | `/api/solicitacoes/{id}/aprovar` | Aprova a mais antiga da fila → `MATRICULADA` | `ADMIN`, `COLABORADOR` |
| `PATCH` | `/api/solicitacoes/{id}/lista-espera` | Corpo opcional `{ "observacao": "..." }` → `LISTA_ESPERA` | `ADMIN`, `COLABORADOR` |

`Solicitacao`: `id, discenteId, discenteMatricula, discenteNome, cursoId, cursoSigla, semestreReferencia,
dataSolicitacao, status, itens[{disciplinaId, sigla, descricao, cargaHoraria, prioridade}], validadoPor,
dataValidacao, observacao, proximaDaFila`. Páginas: `{ conteudo, pagina, tamanho, totalElementos, totalPaginas }`.

Status: `AGUARDANDO` → `MATRICULADA` | `LISTA_ESPERA`; `LISTA_ESPERA` → `MATRICULADA`; `MATRICULADA` é final.

Regras do envio (todas verificadas juntas): 2 a 9 disciplinas, sem repetir, prioridade 1 a 5, no máximo 2 com
prioridade 5, só disciplinas ativas, uma solicitação por semestre (o semestre é sempre o subsequente).
A validação segue a ordem de recebimento por centro acadêmico.

Erros em ProblemDetail (`type, title, status, detail, instance`), como no monólito: 400 (`errors[{campo, mensagem}]`),
401, 403, 404, 409 (conflito de versão), 422 (regra de negócio, com `violacoes[]` no envio).

## Dados de outros serviços

Lidos pelo Gateway (`GATEWAY_URL`) com `RestClient`, repassando o `Authorization` de quem chamou:

| Dado | Endpoint |
|---|---|
| Discente logado | `GET /api/discentes/me` |
| Docente logado (centro do colaborador) | `GET /api/docentes/me` |
| Discente por id | `GET /api/discentes/{id}` |
| Curso (sigla, centro acadêmico) | `GET /api/cursos/{id}` |
| Disciplina (sigla, ativa, carga) | `GET /api/disciplinas/{id}` |
| Auditoria (envio e validação) | `POST /api/auditoria/eventos` (falha só gera aviso no log) |

> Limitação: `GET /api/discentes/{id}` só aceita `ADMIN`/`COLABORADOR`; para o discente (`USUARIO`) as respostas
> saem com `discenteMatricula`/`discenteNome` nulos.

## JWT

- O segredo vem **só** de variável de ambiente: `JWT_SECRET` (o mesmo de todos os serviços). Sem ela o serviço não sobe.
- O Gateway valida o token; aqui ele é lido do header `Authorization: Bearer ...` repassado pelo Gateway
  para saber quem é o usuário (`sub`) e seus perfis (`perfis`). A assinatura é conferida de novo com o mesmo segredo (HS256/384/512).
- Se o monólito tratava o segredo como Base64 (ex.: jjwt com `Decoders.BASE64.decode(secret)`), defina
  `JWT_SECRET_BASE64=true`. Se usava `secret.getBytes()` ou `Algorithm.HMAC256(secret)` (auth0), deixe `false`.

## Variáveis de ambiente

| Variável | Padrão local |
|---|---|
| `JWT_SECRET` | **obrigatória** |
| `JWT_SECRET_BASE64` | `false` |
| `SPRING_DATASOURCE_URL` | `jdbc:postgresql://localhost:5432/ms_solicitacoes` |
| `SPRING_DATASOURCE_USERNAME` | `postgres` |
| `SPRING_DATASOURCE_PASSWORD` | `postgres` |
| `EUREKA_CLIENT_SERVICEURL_DEFAULTZONE` | `http://localhost:8761/eureka` |
| `SERVER_PORT` | `8085` |
| `GATEWAY_URL` | `http://localhost:8080` |

## Rodar local

1. Banco (se tiver Docker): `docker compose -f docker-compose.dev.yml up -d`
   (ou crie o banco `ms_solicitacoes` no seu PostgreSQL).
2. Suba o Eureka do professor (porta 8761).
3. Defina o segredo e rode:

   **PowerShell**
   ```powershell
   $env:JWT_SECRET="o-mesmo-segredo-do-grupo"
   mvn spring-boot:run
   ```
   **Bash**
   ```bash
   JWT_SECRET="o-mesmo-segredo-do-grupo" mvn spring-boot:run
   ```
4. Abra http://localhost:8761 e confira **MS-SOLICITACOES** como **UP**.
5. Saúde do serviço: http://localhost:8085/actuator/health

## Docker

```bash
docker build -t ted-ms-solicitacoes .
docker run -p 8085:8085 \
  -e JWT_SECRET=o-mesmo-segredo-do-grupo \
  -e SPRING_DATASOURCE_URL=jdbc:postgresql://host.docker.internal:5432/ms_solicitacoes \
  -e EUREKA_CLIENT_SERVICEURL_DEFAULTZONE=http://host.docker.internal:8761/eureka \
  ted-ms-solicitacoes
```

## Repositório novo (sem histórico do monólito)

```bash
git init
git add .
git commit -m "MS Solicitações: projeto inicial"
git branch -M main
git remote add origin https://github.com/<usuario-ou-org>/ted-ms-solicitacoes.git
git push -u origin main
```
# ted-ms-solicitacoes_ADSNOTT1GR7 -   Rafael
# ted-ms-solicitacoes_ADSNOTT1GR7 - Rafael
