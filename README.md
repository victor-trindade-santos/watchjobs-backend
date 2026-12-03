# WatchJobs: backend

Backend (Kotlin + Spring Boot + Spring Security + JWT) da entrega final do Laboratório de Desenvolvimento Multiplataforma (FATEC DSM, AV2).

## Sumário

1. [Nome do projeto](#1-nome-do-projeto)
2. [Integrante](#2-integrante)
3. [Tema escolhido](#3-tema-escolhido)
4. [Problema resolvido](#4-problema-resolvido)
5. [Entidades implementadas](#5-entidades-implementadas)
6. [Instruções para execução](#6-instruções-para-execução)
7. [Variáveis de ambiente](#7-variáveis-de-ambiente)
8. [Usuários e senhas para teste](#8-usuários-e-senhas-para-teste)
9. [Divisão de responsabilidades](#9-divisão-de-responsabilidades)
10. [Autoria e uso de IA](#10-autoria-e-uso-de-ia)
11. [Rotas principais e Swagger](#11-rotas-principais-e-swagger)
12. [IoT: listener MQTT (Parte 3c)](#12-iot-listener-mqtt-parte-3c)
13. [Testes](#13-testes)
14. [Camadas e pastas](#14-camadas-e-pastas)
15. [Funcionalidades extras](#15-funcionalidades-extras)

## 1. Nome do projeto

**WatchJobs** (grupo individual). Repositórios:

- Backend: https://github.com/victor-trindade-santos/watchjobs-backend
- Frontend: https://github.com/victor-trindade-santos/watchjobs-frontend
- IoT (ESP32 + broker Aedes): projeto `watchjobs-iot`, entregue em `iot.zip`

## 2. Integrante

| Nome completo | Papel |
|---|---|
| Victor Trindade dos Santos | Único integrante (grupo individual) |

## 3. Tema escolhido

Acompanhamento de busca de emprego: vagas salvas e candidaturas (kanban/etapas do processo seletivo).

## 4. Problema resolvido

Quem procura emprego perde o controle de quais vagas lhe interessaram, onde já se candidatou, em que etapa está cada processo e quando é a próxima entrevista. O WatchJobs centraliza isso: registra as vagas de interesse e as candidaturas, com etapa, status, datas e entrevistas, e tem busca nas duas listas.

Regras principais:

- Cada usuário só vê e altera os próprios registros. Um registro de outro usuário responde **404**.
- Cada vaga tem no máximo **uma** candidatura.
- O status da vaga é a fonte da verdade e é copiado para a candidatura. Criar a candidatura leva a vaga para `APPLIED`.
- Excluir a vaga apaga a candidatura junto. Excluir só a candidatura devolve a vaga para `SAVED`.

## 5. Entidades implementadas

Os dois CRUDs exigidos (2 entidades para 1 integrante) são **SavedJob** e **Application**. Há ainda `User` (autenticação), `ApplicationStage` (6 etapas fixas, só leitura em `GET /application-stages`) e `BoxReading` (IoT, seção 12).

| | **SavedJob** (vaga salva, tabela `core.saved_job`) | **Application** (candidatura, tabela `core.application`) |
|---|---|---|
| Arquivo | [`entity/SavedJob.kt`](src/main/kotlin/com/watchjobs/entity/SavedJob.kt) | [`entity/Application.kt`](src/main/kotlin/com/watchjobs/entity/Application.kt) |
| Representa | Uma oportunidade que chamou a atenção (pode nem ter sido aplicada) | O processo seletivo iniciado para uma vaga **já salva** |
| Campos | `id` (Long), cargo, empresa, URL, cidade, estado, país, modo de trabalho, nível, tipo de contrato, salário mínimo e máximo, moeda, status, notas, `favorite`, `savedAt`, `statusUpdatedAt` | `id` (Int), vaga, etapa, status, `startDate`, `endDate`, `interviewAt`, notas, feedback |
| Tipos | `String`, `Double`, `Boolean` (`favorite`, migration V26), enums e `OffsetDateTime` | `String`, `LocalDate`, `LocalDateTime` e relações |

Todas têm `@Entity`, `@Table`, `@Id` com `@GeneratedValue(IDENTITY)` e `@Column(length = ...)` nos textos. O Hibernate roda com `ddl-auto=validate`, então as entidades precisam bater com o banco criado pelo Flyway.

Relação: 1 vaga → no máximo 1 candidatura.

1. **Salvar a vaga** (`POST /saved-jobs`): nasce com status `SAVED` ou `PLANNING_TO_APPLY`.
2. **Candidatar-se** (`POST /applications`): a candidatura é criada e a vaga passa para `APPLIED`.
3. **Acompanhar** (`PUT /applications/{id}`): etapa, entrevista e status (`IN_PROCESS`, `OFFER_RECEIVED`, `ACCEPTED`, `REJECTED`, `WITHDRAWN`); o status é copiado para a vaga.
4. **Remover a candidatura** (`DELETE /applications/{id}`): a vaga continua salva e volta para `SAVED`.
5. **Excluir a vaga** (`DELETE /saved-jobs/{id}`): a candidatura sai junto (`ON DELETE CASCADE`).

**Bean Validation (≥ 2 regras por entidade):** `SavedJobRequest` (`@NotBlank`, `@Size`, `@Pattern`, `@PositiveOrZero`, `@NotNull`), `ApplicationRequest` (`@NotNull`, `@Positive`, `@NotBlank`, `@Pattern`, `@PastOrPresent`, `@Size`) e `SignupRequest` (`@NotBlank`, `@Email`, `@Past`, `@Size`, `@Pattern`). Requisição inválida responde 400 `{ "code": "VALIDATION_ERROR", "message": ..., "details": { campo: mensagem } }`.

## 6. Instruções para execução

Pré-requisitos: **Java 21** (`java -version`) e **Docker Desktop** (para o PostgreSQL 17) ou um PostgreSQL 17 já instalado. Nas duas formas a API fica em **http://localhost:8081**.

```powershell
git clone https://github.com/victor-trindade-santos/watchjobs-backend.git
cd watchjobs-backend
```

### 6.1 Com Docker (forma principal)

Com o Docker Desktop aberto:

```powershell
.\gradlew.bat bootRun
```

O `bootRun` sobe o PostgreSQL e o Mailpit do [`compose.yaml`](compose.yaml) sozinho (Docker Compose Support) e o Flyway aplica as migrations. Espere aparecer `Tomcat started on port 8081`.

### 6.2 Com um PostgreSQL já instalado (sem Docker)

Crie o banco `watchjobs` e rode:

```powershell
$env:DB_URL = "jdbc:postgresql://localhost:5432/watchjobs"
$env:DB_USERNAME = "watchjobs"
$env:DB_PASSWORD = "watchjobs"
.\gradlew.bat bootRun --args='--spring.docker.compose.enabled=false'
```

### 6.3 Rodar junto com o frontend

1. Suba o backend (6.1 ou 6.2) e crie os usuários de teste (seção 8).
2. No repositório `watchjobs-frontend`, rode o app desktop ou web. O frontend usa `http://localhost:8081` por padrão (emulador Android: `http://10.0.2.2:8081`). A versão web em `http://localhost:8080` já está liberada no CORS; para outra origem, use `APP_CORS_ALLOWED_ORIGINS`.
3. Entre com `teste.frontend@example.com` / `Teste1234`.

### 6.4 Gerar o jar

```powershell
.\gradlew.bat bootJar   # build\libs\app.jar
```

### 6.5 Testar a API sem o frontend

- **Swagger:** http://localhost:8081/swagger-ui.html (seção 11).
- **REST Client (VS Code):** abra [`requests.http`](requests.http) (extensão `humao.rest-client`) e clique em *Send Request*. O roteiro tem cadastro, login, CRUD das duas entidades, buscas, regras de status, renovação de sessão, logout e casos de erro.
- O Mailpit (e-mails locais, como o código de "esqueci a senha") fica em http://localhost:8025.

## 7. Variáveis de ambiente

Nenhuma é obrigatória para rodar localmente (todas têm padrão de desenvolvimento). Segredos locais podem ficar num `.env` na raiz (fora do Git): copie o [`.env.example`](.env.example). O perfil `prod` não tem padrões e exige `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET`, `APP_CORS_ALLOWED_ORIGINS`, `MAIL_HOST`, `MAIL_FROM` e `PUBLIC_BASE_URL`.

| Variável | Padrão | Para que serve |
|---|---|---|
| `DB_URL` | `jdbc:postgresql://localhost:5432/watchjobs` | Conexão JDBC com o PostgreSQL |
| `DB_USERNAME` / `DB_PASSWORD` | `watchjobs` / `watchjobs` | Usuário e senha do banco |
| `JWT_SECRET` | valor de desenvolvimento | Chave HMAC do JWT (Base64). **Troque em produção** |
| `APP_CORS_ALLOWED_ORIGINS` | `http://localhost:8080` | Origens aceitas pelo CORS, separadas por vírgula |
| `SEED_TEST_USERS` | `false` | `true` cria os usuários de teste da seção 8 ao subir |
| `IOT_ENABLED` / `MQTT_ENABLED` | `false` | `true` liga o listener MQTT (sinônimos; `MQTT_ENABLED` tem precedência) |
| `MQTT_BROKER_URL` | `tcp://localhost:1883` | Broker MQTT |
| `MQTT_TOPIC_SENSOR` | `watchjobs/fatec/caixa` | Tópico assinado |
| `GOOGLE_CLIENT_IDS` | vazio | Client IDs do login Google (vazio: `/auth/google` responde 503) |
| `MAIL_HOST`, `MAIL_PORT`, `MAIL_FROM`, `MAIL_MODE` | Mailpit local | Envio de e-mail |
| `PROFILE_SETUP_ENFORCE` | `false` (`true` no `prod`) | Bloqueia rotas até concluir o perfil |
| `ADZUNA_APP_ID`, `ADZUNA_APP_KEY`, `JOOBLE_API_KEY`, `GUPY_FEED_KEY` | vazio | Fontes de vagas (motor de ingestão, opcional) |
| `OPENAI_API_KEY`, `OPENAI_MODEL`, `OPENAI_BASE_URL` | vazio | Currículo/cover letter por IA (opcional; sem chave responde 503) |
| `FCM_PROJECT_ID`, `FCM_CREDENTIALS_JSON` | vazio | Push no Android (opcional) |

## 8. Usuários e senhas para teste

| Uso | E-mail | Senha |
|---|---|---|
| Frontend / Swagger | `teste.frontend@example.com` | `Teste1234` |
| IoT | `teste.iot@example.com` | `Teste1234` |

O banco começa vazio: **crie os usuários** de uma destas formas.

**a) Automático (opcional):** suba o backend com `SEED_TEST_USERS=true`. Se os e-mails já existirem, nada é alterado; desligado por padrão. Use só em desenvolvimento, pois as senhas são públicas.

```powershell
$env:SEED_TEST_USERS = "true"
.\gradlew.bat bootRun
```

**b) Manual, por `/register`:**

```powershell
curl.exe -X POST http://localhost:8081/register -H "Content-Type: application/json" -d '{\"firstName\":\"Teste\",\"lastName\":\"Frontend\",\"birthDate\":\"2000-01-01\",\"email\":\"teste.frontend@example.com\",\"password\":\"Teste1234\",\"confirmPassword\":\"Teste1234\"}'
curl.exe -X POST http://localhost:8081/register -H "Content-Type: application/json" -d '{\"firstName\":\"Teste\",\"lastName\":\"IoT\",\"birthDate\":\"2000-01-01\",\"email\":\"teste.iot@example.com\",\"password\":\"Teste1234\",\"confirmPassword\":\"Teste1234\"}'
```

(Ou use as requisições 0a e 0b do [`requests.http`](requests.http) ou o Swagger.) Depois, `POST /login` devolve o token:

```powershell
curl.exe -X POST http://localhost:8081/login -H "Content-Type: application/json" -d '{\"email\":\"teste.frontend@example.com\",\"password\":\"Teste1234\"}'
```

Regras da senha: 8 a 255 caracteres, ao menos uma letra e um número.

## 9. Divisão de responsabilidades

Grupo individual: **Victor Trindade dos Santos** é responsável por todas as partes do backend: entidades `SavedJob` e `Application`, repositórios, serviços, controllers, autenticação (`/login`, `/register`, JWT, Spring Security), Bean Validation, documentação Swagger e o listener MQTT da Parte 3c, além do frontend e do dispositivo IoT, entregues em seus próprios projetos.

## 10. Autoria e uso de IA

Declaração de transparência: **o código deste backend foi gerado e adaptado com o GitHub Copilot (IA generativa) e revisado pelo aluno.** Isso inclui, entre outros, as entidades, repositórios, serviços, controllers, a autenticação com JWT, os testes e esta documentação. O aluno não deve ser tratado como autor manual do código.

Para o avaliador: a regra da atividade permite IA generativa apenas como apoio conceitual. Este uso vai além disso e está declarado aqui de forma explícita, para que a avaliação e a defesa levem isso em conta.

## 11. Rotas principais e Swagger

**Swagger / OpenAPI:** com a API no ar, abra **http://localhost:8081/swagger-ui.html** (especificação em http://localhost:8081/v3/api-docs). Faça `POST /login` no próprio Swagger, copie o `token`, clique em **Authorize** e cole **só o token** (sem `Bearer`). No perfil `prod` o Swagger fica desligado.

**Capturas de tela do Swagger (entregável do `backend.zip`)**, em [`docs/swagger/`](docs/swagger/), feitas contra o backend rodando localmente:

| Arquivo | Conteúdo |
|---|---|
| `01-visao-geral-endpoints.png` | Todos os endpoints documentados |
| `02-post-login-200.png` | `POST /login` com o usuário de teste |
| `03-authorize-jwt.png` | Autorização com o token JWT |
| `04-post-saved-jobs-400-validacao.png` | Bean Validation (cargo vazio, 400) |
| `05` a `07` | `POST` (201), `GET` (200) e `PUT` (200) de `/saved-jobs` |
| `08` a `10` | `POST` (201), `GET` (200) e `PUT` (200) de `/applications` |
| `11` e `12` | `DELETE` de `/applications/{id}` e de `/saved-jobs/{id}` (204) |
| `13-get-iot-readings-200.png` | `GET /iot/readings` |

`/login` e `/register` são os caminhos principais; `/signin` e `/signup` continuam funcionando como aliases idênticos.

| Método | Caminho | Auth | Resposta |
|---|---|---|---|
| POST | `/register` (alias `/signup`) | Pública | 201 com o `User` (sem token) / 400 / 409 |
| POST | `/login` (alias `/signin`) | Pública | 200 com `{ token, tokenType, expiresAt, user, refreshToken }` / 400 / 401 |
| POST | `/auth/refresh` | Pública | 200 com novo par de tokens / 400 / 401 |
| POST | `/auth/logout` | Token | 204 / 400 / 401 |
| POST | `/auth/google` | Pública | 200 / 201 (conta nova) / 400 / 401 / 403 / 409 / 503 |
| POST | `/password/forgot`, `/password/reset` | Pública | 202 / 204 / 400 |
| GET, DELETE | `/me` | Token | 200 / 204 |
| GET | `/saved-jobs?q=` | Token | 200 (com `q`, busca por cargo ou empresa) |
| POST | `/saved-jobs` | Token | 201 / 400 |
| GET, PUT, DELETE | `/saved-jobs/{id}` | Token | 200 / 200 / 204, ou 404 |
| GET | `/applications?q=` | Token | 200 (com `q`, busca em notas, feedback, cargo ou empresa) |
| POST | `/applications` | Token | 201 / 400 / 404 / 409 |
| GET, PUT, DELETE | `/applications/{id}` | Token | 200 / 200 / 204, ou 404 |
| GET | `/application-stages` | Token | 200 |
| GET | `/iot/readings?limit=` | Token | 200 com as leituras mais recentes da caixa (seção 12) |

Há ainda rotas extras (contatos, `/jobs/*`, `/profile/*`, notificações etc.; ver seção 15 e o Swagger).

Rotas protegidas exigem `Authorization: Bearer <token>`; sem token ou com token inválido a resposta é 401 `{ "code": "UNAUTHORIZED", ... }`. Erros seguem sempre `{ code, message, details }`. O access token vale 15 minutos e o refresh vale 30 dias (renovação com rotação; refresh reaproveitado revoga a família). Datas de sessão e de vaga salva saem em UTC com offset.

**Segurança (Parte 2, e–g):**

- [`AuthController`](src/main/kotlin/com/watchjobs/controller/AuthController.kt): `/register` e `/login` (e os aliases).
- [`AuthService.signin`](src/main/kotlin/com/watchjobs/service/AuthService.kt) valida pelo Spring Security: `authenticationManager.authenticate(UsernamePasswordAuthenticationToken(...))`; o `signup` grava a senha em BCrypt.
- [`JwtUtil`](src/main/kotlin/com/watchjobs/security/JwtUtil.kt): `generateToken`, `isValid` e `extractUsername` (lê o usuário do token validado).
- [`SecurityConfig`](src/main/kotlin/com/watchjobs/config/SecurityConfig.kt): beans `PasswordEncoder` (BCrypt) e `AuthenticationManager`, o `JwtAuthenticationFilter` e a `SecurityFilterChain` stateless: `POST /login`, `/register` (e `/signin`, `/signup`) públicas e todas as demais rotas autenticadas.

## 12. IoT: listener MQTT (Parte 3c)

Um ESP32 com sensor HC-SR04 (projeto `watchjobs-iot`) publica `{"dispositivo","distanciaCm","preenchimentoPct"}` no tópico `watchjobs/fatec/caixa`. O backend assina o tópico e grava cada leitura válida em `core.box_reading` (migration V22): entidade [`BoxReading`](src/main/kotlin/com/watchjobs/iot/BoxReading.kt), [`BoxReadingRepository`](src/main/kotlin/com/watchjobs/iot/BoxReadingRepository.kt), [`BoxReadingService`](src/main/kotlin/com/watchjobs/iot/BoxReadingService.kt), [`MqttListener`](src/main/kotlin/com/watchjobs/iot/MqttListener.kt) e [`MqttConfig`](src/main/kotlin/com/watchjobs/iot/MqttConfig.kt). Payload inválido ou fora de faixa só vai para o log. As leituras saem em `GET /iot/readings` (com token).

**O listener vem DESLIGADO por padrão** (`IOT_ENABLED`/`MQTT_ENABLED` = `false`): sem isso, nenhuma conexão com o broker é aberta e o backend sobe normalmente sem broker. **Para a demonstração do IoT, ligue-o:**

1. Suba o broker **Aedes** do projeto `watchjobs-iot` (pasta `broker/`, porta **1883**, acesso anônimo):

   ```powershell
   cd watchjobs-iot\broker
   npm install
   node broker.js
   ```

2. Suba o backend com o listener ligado:

   ```powershell
   $env:IOT_ENABLED = "true"          # ou MQTT_ENABLED = "true"
   $env:MQTT_BROKER_URL = "tcp://localhost:1883"
   $env:MQTT_TOPIC_SENSOR = "watchjobs/fatec/caixa"
   .\gradlew.bat bootRun
   ```

3. Com o ESP32 (ou Wokwi) publicando, consulte `GET /iot/readings` autenticado como `teste.iot@example.com`.

A conexão é sem usuário, senha ou TLS (só para a demo), a sessão MQTT é limpa (leituras publicadas com o backend fora do ar se perdem) e as variáveis `MQTT_*` não estão no `deploy.yml`, então em produção o listener fica desligado. A leitura é global: qualquer usuário autenticado vê os dados do dispositivo.

## 13. Testes

```powershell
.\gradlew.bat build
```

- **Sem banco** (rodam em qualquer máquina): testes da camada web (`AuthControllerWebTest`, `BoxReadingControllerWebTest`), `MqttConfigTest`, `TestUserSeederTest`, `JwtSecretsTest`, `GoogleAuthServiceTest`, conectores e normalizadores da ingestão.
- **Com PostgreSQL** (classes `*PostgresTest`, que aplicam as migrations e exercitam as rotas de verdade): exigem o banco no ar. Com o Docker Desktop aberto, `docker compose up -d postgres` antes de `.\gradlew.bat test`. Use banco de desenvolvimento, nunca de produção; os testes usam `DB_URL`, `DB_USERNAME` e `DB_PASSWORD`. Sem banco, essas classes falham por conexão (não por erro de código).

Para só os testes de autenticação: `.\gradlew.bat test --tests "com.watchjobs.controller.AuthControllerWebTest"`. Relatórios em `build/reports/tests/test/index.html`.

## 14. Camadas e pastas

Código em `src/main/kotlin/com/watchjobs/`:

| Camada | Pasta | O que tem |
|---|---|---|
| Apresentação (API) | `controller/` | `AuthController`, `SavedJobController`, `ApplicationController`, `ApplicationStageController` |
| Contrato | `dto/request/`, `dto/response/` | DTOs de entrada (com Bean Validation) e de saída |
| Conversão | `mapper/` | `SavedJobMapper`, `ApplicationMapper`, `ApplicationStageMapper`, `UserMapper` |
| Negócio | `service/` | `AuthService`, `SavedJobService`, `ApplicationService`, `ApplicationStageService` (CRUD: criar, listar, buscar por id, atualizar, remover) |
| Persistência | `repository/` | Repositórios Spring Data JPA, com consultas JPQL e `LIKE` nas buscas |
| Domínio | `entity/` | Entidades JPA e enums |
| Segurança | `security/`, `config/` | `JwtUtil`, `JwtAuthenticationFilter`, `AppUserDetails`, `AppUserDetailsService`, `SecurityConfig`, `OpenApiConfig` |
| Erros | `exception/` | Exceções e `GlobalExceptionHandler` (formato `{ code, message, details }`) |
| IoT | `iot/` | `BoxReading`, repositório, serviço, controller e listener MQTT |
| Banco | `src/main/resources/db/migration/` | Migrations do Flyway |

Tecnologias: Kotlin 2.3, Spring Boot 4.1 (Web MVC, Data JPA, Validation, Security), JJWT 0.13, springdoc-openapi 3.2 (Swagger), Spring Integration MQTT (Paho), PostgreSQL 17, Flyway, Docker Compose e Gradle (Kotlin DSL), com Java 21. O banco é sempre PostgreSQL (o schema `discovery` usa partições e PL/pgSQL).

## 15. Funcionalidades extras

O projeto também inclui funcionalidades além do exigido pela atividade, mantidas por decisão do aluno: login com Google, renovação e revogação de sessão, recuperação de senha por e-mail, contatos das vagas, busca no corpus de vagas (`/jobs/*`), perfil, preferências e matching, notificações (e-mail e push), geração de currículo/cover letter por IA e o **motor de ingestão** de vagas (perfil `ingestion`, executado como programa à parte, nunca dentro da API). A operação dessas partes está no [`RUNBOOK.md`](RUNBOOK.md). Para a avaliação da AV2, o essencial são as seções 5 a 12.
