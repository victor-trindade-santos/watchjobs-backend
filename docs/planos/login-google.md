# Plano: cadastro e login com conta Google (Gmail)

> Plano pronto para implementar. Cobre **backend** (`watchjobs-backend`) e **frontend** (`watchjobs-frontend`, KMP: Web wasmJs + Android + Desktop).
> Este arquivo é idêntico nos dois repositórios (`docs/planos/login-google.md`). Entrega: **backend primeiro**, depois frontend, em commits separados (seção 7).
> Convenções: PT-BR, tarefas numeradas e verificáveis (`B*` backend, `F*` frontend), sem perguntas em aberto.

## 1. Objetivo e critérios de aceite

**Objetivo:** permitir cadastro e login com a conta Google por um botão "Continuar com Google" nas telas Login e Cadastro, nas três plataformas. Conta nova é criada automaticamente; conta existente com o mesmo e-mail é vinculada.

**Critérios de aceite (todos verificáveis):**

1. `POST /auth/google` com ID token válido de e-mail novo responde **201** com `AuthResponse` (+ `newUser=true`) e cria `core.users` (sem senha, sem data de nascimento, `email_verified_at` preenchido), `core.user_identity` e as preferências de notificação padrão.
2. Repetir o login com o mesmo token/`sub` responde **200**, não cria linhas novas e atualiza `last_login_at`.
3. ID token com e-mail já cadastrado (conta de senha) e `email_verified=true` vincula a identidade à conta existente e responde **200**; a senha original continua funcionando.
4. Token inválido/expirado/`aud` fora de `GOOGLE_CLIENT_IDS`/`iss` errado → **401 `INVALID_GOOGLE_TOKEN`**. `email_verified=false` → **403 `GOOGLE_EMAIL_NOT_VERIFIED`** (inclusive no vínculo).
5. `POST /signin` de conta sem senha → **401 `ACCOUNT_USES_GOOGLE`** com mensagem orientando usar o Google ou "Esqueci minha senha"; a conta Google consegue criar senha por `POST /password/forgot` + `/password/reset` e depois usar `/signin`.
6. `DELETE /me` de conta sem senha exige `{ "email": "<e-mail da conta>" }`; de conta com senha continua exigindo `{ "password": "..." }`. Todas as tabelas com `users_id` ficam vazias após a exclusão (inclui `user_identity`).
7. Conta Google nova cai no **assistente de perfil** e este **exige a data de nascimento** antes de concluir.
8. Nenhum código quebra com `password`/`birth_date` nulos (perfil, `/me`, guard filter, notificações, mapeadores).
9. No frontend: botão com padrão de marca Google, divisor "ou", PT/EN, funcionando em Web, Android e Desktop; no **modo demo** o botão simula o Google sem abrir nada externo (Web e Desktop).
10. `LegalStrings.kt` (Política de Privacidade) cita o Google e os dados recebidos.
11. `./gradlew build` (backend) e `:shared:jvmTest :desktopApp:compileKotlin :webApp:compileKotlinWasmJs :androidApp:assembleDebug` (frontend) passam; checklist manual com Google real executado (seção 6.3).

## 2. Decisões (Pergunta → Decisão)

| Pergunta | Decisão |
|---|---|
| Plataformas? | Web (wasmJs), Android e Desktop. |
| Como obter o ID token no Web? | Google Identity Services (`https://accounts.google.com/gsi/client`), interop wasmJs (`js()`). |
| No Android? | Credential Manager (`androidx.credentials` + `googleid`, `GetSignInWithGoogleOption`); exige SHA-1 + Web Client ID. |
| No Desktop (sem webview)? | Navegador do sistema + redirect loopback `http://127.0.0.1:<porta>` + PKCE (S256); troca o `code` por `id_token` em `oauth2.googleapis.com/token` e envia ao mesmo endpoint. |
| Onde fica o botão? | "Continuar com Google" em Login e Cadastro, abaixo do formulário, com divisor "ou"; marca Google; PT/EN em `Strings.kt`. Cria conta se não existir. |
| Fluxo backend? | Cliente envia `POST /auth/google {idToken}` (pública). Backend valida com `google-api-client` (`GoogleIdTokenVerifier`: assinatura, `aud ∈ GOOGLE_CLIENT_IDS`, `iss`, `exp`) e exige `email_verified`. |
| Resposta? | Mesmo `AuthResponse` do `/signin` (JWT + refresh via `RefreshTokenService`) + campo `newUser`. **201** se criou conta, **200** nos demais casos. Atualiza `last_login_at`. |
| E-mail já existente? | Vincula automaticamente se `email_verified=true`; senão **403 `GOOGLE_EMAIL_NOT_VERIFIED`**. |
| Banco? | Flyway **V21** (V20 já existe): `core.users.password` e `birth_date` anuláveis; nova `core.user_identity`. |
| Dados do Google? | `given_name`, `family_name`, e-mail, `sub`. Sem foto. `email_verified_at` preenchido. Preferências de notificação padrão. |
| Pós-login de conta nova? | Assistente de perfil (`entryScreen()`), que passa a exigir data de nascimento. |
| DELETE /me sem senha? | Confirmar digitando o e-mail (400 `BUSINESS_RULE` se não confere). |
| "Esqueci a senha" para conta Google? | Funciona como está e define a primeira senha (`PasswordResetService.reset` já serve; só testar). |
| `/signin` de conta só-Google? | **401 `ACCOUNT_USES_GOOGLE`** antes de autenticar (texto na seção 5). |
| Config? | `GOOGLE_CLIENT_IDS` (lista por vírgula) em `application.properties`, `.env.example`, `deploy.yml`, RUNBOOK. Frontend: `BuildEnv` via gradle properties/env (como `API_URL`/FCM). |
| Rate limit? | Nenhum novo; reutilizar padrões existentes. |
| Modo demo? | `FakeBackendTransport` simula `POST /auth/google`; botão usa um provedor "demo" em Web/Desktop. Android não tem modo demo próprio. |
| LGPD? | Atualizar a Política em `LegalStrings.kt`. |
| Testes? | Backend: unitário + integração Postgres com verificador mockado. Frontend: ViewModel + UI no demo. Google real: checklist manual. |
| Entrega? | Backend primeiro, depois frontend, commits por etapa. |
| Campo `googleLinked` em `UserResponse`? | **Não** (sem uso na UI). Só `hasPassword`. |

## 3. Backend (`C:\poc\watchjobs-backend`, Kotlin/Spring Boot, pacote `com.watchjobs`)

Caminhos relativos a `src\main\kotlin\com\watchjobs\` salvo indicação.

### Desenho

- `GoogleIdTokenValidator` (interface, `security\`): `fun verify(idToken: String): GoogleIdentity`; `data class GoogleIdentity(sub, email, emailVerified, givenName, familyName, name)`. Lança `AuthFlowException`. Implementação `GoogleIdTokenVerifierAdapter` usa `GoogleIdTokenVerifier.Builder(NetHttpTransport(), GsonFactory.getDefaultInstance()).setAudience(clientIds).build()` (issuers padrão `accounts.google.com` e `https://accounts.google.com`). Os testes substituem a interface com `@MockitoBean`.
- `GoogleProperties` (`config\`, `@ConfigurationProperties("app.google")`): `clientIds: List<String>` (de `app.google.client-ids=${GOOGLE_CLIENT_IDS:}`). Lista vazia ou falha de rede ao buscar as chaves do Google (`IOException`/`GeneralSecurityException`) → `ServiceUnavailableException` (**503**, "Login com Google indisponível no momento").
- `GoogleAuthService` (`service\`): orquestra o fluxo abaixo, em uma transação; reutiliza `RefreshTokenService`, `JwtService`/`authResponse()` e `notifications.createDefaultPreference(userId)` como o `AuthService.signup`.
- `UserIdentity` (`entity\`) + `UserIdentityRepository` (`repository\`): `findByProviderAndProviderSubject`, `existsByUserIdAndProvider`.
- `AuthFlowException(code, message, status)` (`exception\ApiExceptions.kt`) tratada em `GlobalExceptionHandler` → `ErrorResponse(code, message, details=null)`.

**Fluxo `GoogleAuthService.signIn(idToken)`:**
1. `identity = validator.verify(idToken)`; se `!emailVerified` → 403 `GOOGLE_EMAIL_NOT_VERIFIED`. E-mail normalizado com `trim().lowercase()`.
2. Busca `user_identity(provider='GOOGLE', provider_subject=sub)`. Achou → carrega o usuário, atualiza `lastLoginAt`, emite tokens, **200**.
3. Não achou: busca usuário por e-mail (`lower(email)`). Achou → se já tem outra identidade GOOGLE → **409 `GOOGLE_IDENTITY_CONFLICT`**; senão insere `user_identity`, preenche `emailVerifiedAt` se nulo, atualiza `lastLoginAt`, emite tokens, **200**.
4. Não achou: cria `User(firstName=given_name ?: name ?: parte local do e-mail, lastName=family_name ?: "", email, password=null, birthDate=null, emailVerifiedAt=now)` (truncar a 60/80 caracteres; **verificar no V1 se `last_name` aceita vazio**, senão usar `"-"`), insere `user_identity`, `createDefaultPreference`, `lastLoginAt`, tokens, **201** com `newUser=true`.
5. Corrida (login simultâneo): capturar `DataIntegrityViolationException` na criação/vínculo e repetir o passo 2 uma vez.

### Tarefas

**B1. Dependência e configuração.** Arquivos: `build.gradle.kts` (`implementation("com.google.api-client:google-api-client:2.9.2")`), `config\GoogleProperties.kt` (novo, registrar em `@EnableConfigurationProperties`/`@ConfigurationPropertiesScan` conforme o padrão do projeto), `src\main\resources\application.properties` (`app.google.client-ids=${GOOGLE_CLIENT_IDS:}`), `application-prod.properties` (`app.google.client-ids=${GOOGLE_CLIENT_IDS}`), `.env.example` (`GOOGLE_CLIENT_IDS=` com comentário: ids separados por vírgula, Web + Desktop). *Aceite:* `./gradlew compileKotlin` passa; o contexto sobe sem a variável (dev/teste).

**B2. Migração `V21__google_identity.sql`.** Em `src\main\resources\db\migration\` (confirmado: última existente é V20). Conteúdo:
```sql
ALTER TABLE core.users ALTER COLUMN password DROP NOT NULL;
ALTER TABLE core.users ALTER COLUMN birth_date DROP NOT NULL;
CREATE TABLE core.user_identity (
    user_identity_id bigint GENERATED ALWAYS AS IDENTITY,
    users_id int4 NOT NULL,
    provider varchar(20) NOT NULL,
    provider_subject varchar(255) NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT user_identity_pkey PRIMARY KEY (user_identity_id),
    CONSTRAINT user_identity_provider_subject_key UNIQUE (provider, provider_subject),
    CONSTRAINT user_identity_user_provider_key UNIQUE (users_id, provider),
    CONSTRAINT user_identity_provider_check CHECK (provider IN ('GOOGLE')),
    CONSTRAINT fk_user_identity_users_id FOREIGN KEY (users_id) REFERENCES core.users (users_id) ON DELETE CASCADE
);
-- Seguir o bloco DO $grants$ de V20 (GRANT ... TO watchjobs_app se o papel existir).
```
Conferir se há `CHECK` em `birth_date`/`password` nas migrações anteriores e ajustar. Atualizar o comentário/asserts de `FlywayMigrationPostgresTest` (V1..V21; checar `version = '21'`). *Aceite:* a migração aplica em banco vazio e sobre dados existentes (usuários atuais intactos).

**B3. Entidades, UserDetails, mapper e DTOs com campos anuláveis.** `entity\User.kt` (`password: String?`, `birthDate: LocalDate?`, ambas `nullable = true`), `entity\UserIdentity.kt` e `repository\UserIdentityRepository.kt` (novos), `security\AppUserDetails.kt` (`getPassword()` devolve `user.password ?: ""`; o `/signin` nunca chega ao `authenticate` com senha nula, ver B9; confirmar compilação com Spring Security 7/JSpecify), `mapper\UserMapper.kt` (`toResponse` com `birthDate` anulável e `hasPassword = password != null`), `dto\response\AuthResponses.kt` (`UserResponse(..., birthDate: LocalDate?, hasPassword: Boolean)`; `AuthResponse` ganha `newUser: Boolean = false`). Ajustar `JwtAuthenticationFilter`/`passwordChangedAt` só se houver dependência da senha. *Aceite:* compila; `AuthControllerWebTest`, `WatchjobsBackendApplicationTests` e `ThirtyDayRetentionPostgresTest` continuam passando.

**B4. Perfil e assistente com data de nascimento opcional.** `profile\ProfileDtos.kt` (`PersonalResponse.birthDate: LocalDate?`), `profile\ProfileRepository.kt` (`personal()` já usa `getObject(..., LocalDate::class.java)`: tratar `null`), `profile\ProfileSetupService.kt` (`SetupRequirements` ganha `birthDate: Boolean`; `met` e `missing` incluem "Informar a data de nascimento"; `birthDate = users.birth_date IS NOT NULL`). `PersonalRequest.birthDate` já é opcional (COALESCE no UPDATE): validar que a data é passada. *Aceite:* conta Google nova sem data de nascimento não conclui o assistente (400/lista `missing` com a mensagem) e conclui depois de `PUT` do `personal` com a data; contas existentes (com data) não são afetadas.

**B5. Varredura de suposições `password`/`birth_date` não nulos.** Rodar `grep -rn "birthDate\|birth_date\|\.password\|!!" src\main` e corrigir cada ocorrência (serviços de notificação/e-mail, exportações, `SetupService`, mapeadores, SQL em repositórios). Listar no commit o que foi alterado. *Aceite:* nenhuma `NullPointerException`/`!!` em `birthDate`/`password`; teste de integração percorre `/me`, `/profile`, `/profile/setup`, notificações com conta Google.

**B6. Exceção com código.** `exception\ApiExceptions.kt` (`AuthFlowException(code, message, status: HttpStatus)`), `exception\GlobalExceptionHandler.kt` (handler → `ErrorResponse(code, message, null)`). *Aceite:* teste de unidade do handler (status e `code`).

**B7. Validador do token.** `security\GoogleIdTokenValidator.kt` (interface + `GoogleIdentity`) e `security\GoogleIdTokenVerifierAdapter.kt` (`@Component`). `verify` devolve `null` do Google → 401 `INVALID_GOOGLE_TOKEN`; sem client ids → 503; `payload.emailVerified` ausente = `false`. *Aceite:* teste unitário do adaptador sem rede (ids vazios → 503; token mal formado → 401).

**B8. `GoogleAuthService`.** `service\GoogleAuthService.kt` (fluxo acima). Resultado: `GoogleAuthResult(response: AuthResponse, created: Boolean)`. *Aceite:* testes de B12/B13.

**B9. `/signin` de conta só-Google.** `service\AuthService.kt` (`signin`: antes de `authenticationManager.authenticate`, buscar por e-mail; se existe e `password == null` → `AuthFlowException("ACCOUNT_USES_GOOGLE", ..., 401)`; e-mail inexistente mantém o fluxo atual para não vazar existência além do que já ocorre). *Aceite:* teste da seção 6.

**B10. Endpoint e segurança.** `controller\AuthController.kt` (`@PostMapping("/auth/google")` com `@Valid GoogleAuthRequest`; `ResponseEntity.status(201|200)`), `dto\request\AuthRequests.kt` (`GoogleAuthRequest(@field:NotBlank @field:Size(max = 4096) idToken)`), `config\SecurityConfig.kt` (`permitAll` para `POST /auth/google`; arquivo tem alterações não commitadas de outra feature, ver risco R2). `ProfileSetupGuardFilter` já libera o prefixo `/auth`: sem mudança. *Aceite:* chamada sem `Authorization` chega ao controller; sem rate limit novo.

**B11. `DELETE /me` sem senha.** `dto\request\AuthRequests.kt` (`DeleteAccountRequest(val password: String? = null, val email: String? = null)`, sem `@NotBlank`), `controller\AuthController.kt`, `service\AuthService.kt` (`deleteAccount(user, request)`: com senha → exige `password` (ausente → 400 `VALIDATION_ERROR`; errada → 401 `INVALID_CREDENTIALS` "Senha incorreta", como hoje); sem senha → exige `email` igual ao da conta ignorando caixa/espaços, senão 400 `BUSINESS_RULE` "O e-mail digitado não confere com o da conta"). *Aceite:* testes da seção 6; `user_identity` é apagada por cascata.

**B12. Testes unitários.** `src\test\kotlin\com\watchjobs\service\GoogleAuthServiceTest.kt` (Mockito: sub conhecido, vínculo, criação, e-mail não verificado, corrida de unicidade) e testes do `GlobalExceptionHandler`/`ProfileSetupService` (requisito `birthDate`).

**B13. Testes de integração Postgres.** `src\test\kotlin\com\watchjobs\controller\AuthGooglePostgresTest.kt` seguindo `AuthSessionPostgresTestSupport` (`@SpringBootTest` + `@AutoConfigureMockMvc`, `@MockitoBean GoogleIdTokenValidator`). Cenários na seção 6.1. Estender `AuthAccountPostgresTest` com `DELETE /me` sem senha.

**B14. Documentação e deploy.** `.github\workflows\deploy.yml` (passo "Publicar no Azure Container Apps": adicionar `GOOGLE_CLIENT_IDS=${{ vars.GOOGLE_CLIENT_IDS }}` em `--set-env-vars`; não é segredo; incluir no passo "Migrations" apenas se o contexto exigir), `RUNBOOK.md` (variável, onde cadastrar `vars.GOOGLE_CLIENT_IDS`, como rotacionar, sintoma 503 quando vazia, passo a passo da seção 9), `README.md` (tabela de endpoints: `POST /auth/google`; linha do `DELETE /me`; regras de autorização), `requests.http` (exemplos de `/auth/google` com token colado e `DELETE /me` por e-mail), `.env.example` (B1). *Aceite:* documentação coerente com o contrato da seção 5.

## 4. Frontend (`C:\poc\watchjobs-frontend`, KMP)

Caminhos relativos a `shared\src\commonMain\kotlin\com\watchjobs\` (`common`), `shared\src\androidMain\...` (`android`), `shared\src\jvmMain\...` (`jvm`), `shared\src\wasmJsMain\...` (`wasm`).

### Desenho por plataforma (expect/actual)

Novo pacote `platform\google\`:
```kotlin
sealed interface GoogleSignInResult {
    data class Token(val idToken: String) : GoogleSignInResult
    data object Cancelled : GoogleSignInResult
    data object NotConfigured : GoogleSignInResult          // Client ID vazio no BuildEnv
    data class Failed(val message: String?) : GoogleSignInResult
}
interface GoogleSignIn { suspend fun signIn(): GoogleSignInResult }
expect fun platformGoogleSignIn(): GoogleSignIn            // Android, Jvm, Wasm
class DemoGoogleSignIn : GoogleSignIn                      // common: devolve Token("demo-google-token:<e-mail>")
```
`AppContainer` expõe `googleSignIn`: `DemoGoogleSignIn` quando `platformDemoMode()` e `platformGoogleSignIn()` caso contrário.

- **Android** (`GoogleSignIn.android.kt`): `CredentialManager.create(activity)`, `GetCredentialRequest` com `GetSignInWithGoogleOption.Builder(BuildEnv.GOOGLE_WEB_CLIENT_ID)`; `GoogleIdTokenCredential.createFrom(...).idToken`. `GetCredentialCancellationException` → `Cancelled`. Precisa de **Activity** (hoje `AndroidPlatform.context` é o `applicationContext`): adicionar `AndroidPlatform.currentActivity` (`WeakReference<Activity>`) preenchido em `MainActivity.onCreate`/limpo em `onDestroy`. Dependências em `gradle\libs.versions.toml` e `androidMain`: `androidx.credentials:credentials:1.6.0`, `androidx.credentials:credentials-play-services-auth:1.6.0`, `com.google.android.libraries.identity.googleid:googleid:1.2.1`.
- **Web** (`GoogleSignIn.wasmJs.kt` + `index.html`): carregar `<script src="https://accounts.google.com/gsi/client" async defer></script>` em `webApp\src\wasmJsMain\resources\index.html`. Escolha: **botão oficial do GIS** (`google.accounts.id.initialize({client_id, callback, ux_mode:'popup'})` + `renderButton(div, {type:'standard', theme:'outline', text:'continue_with', shape:'rectangular', locale, width})`) renderizado em um `div` HTML posicionado sobre o espaço reservado no canvas Compose (via `onGloballyPositioned`), pois um clique programático não atravessa o iframe do GIS. Isso é feito por `@Composable expect fun GoogleButtonSlot(...)` (actual real só em wasm; Android/JVM desenham o botão Compose). O callback entrega `credential` (ID token). **Spike com limite de 1 dia (F5):** se o overlay ficar instável, fallback para botão Compose + `google.accounts.id.prompt()` (One Tap/FedCM), registrando a limitação de cooldown.
- **Desktop** (`GoogleSignIn.jvm.kt`): `HttpServer` do JDK em `127.0.0.1` com porta efêmera; gerar `state`, `code_verifier` (43–128 chars) e `code_challenge` S256; abrir `https://accounts.google.com/o/oauth2/v2/auth?client_id=...&redirect_uri=http://127.0.0.1:<porta>&response_type=code&scope=openid%20email%20profile&code_challenge=...&code_challenge_method=S256&state=...` com `java.awt.Desktop.browse`; callback valida `state`, responde HTML simples ("Login concluído, pode fechar esta janela") e troca o `code` em `https://oauth2.googleapis.com/token` (`client_id`, `client_secret`, `code_verifier`, `redirect_uri`, `grant_type=authorization_code`) → `id_token`. O `client_secret` de app Desktop **não é confidencial** (Google exige no token endpoint); injetado via `BuildEnv`. Timeout de 3 min e fechamento do servidor ao cancelar a coroutine. Se `Desktop.isDesktopSupported()` for falso: `Failed`.
  O Client ID do Desktop também precisa estar em `GOOGLE_CLIENT_IDS` no backend (o `aud` do token é o Desktop).

### Tarefas

**F1. Configuração de build.** `shared\build.gradle.kts` (task `generateBuildEnv`: `GOOGLE_WEB_CLIENT_ID`, `GOOGLE_DESKTOP_CLIENT_ID`, `GOOGLE_DESKTOP_CLIENT_SECRET`, lidos de `-Pwatchjobs.google.webClientId`/`...desktopClientId`/`...desktopClientSecret` ou env `WATCHJOBS_GOOGLE_WEB_CLIENT_ID` etc., padrão idêntico ao FCM; vazio por padrão), `gradle\libs.versions.toml` + dependências do `androidMain` (versões acima), `.github\workflows\web.yml` (`-Pwatchjobs.google.webClientId=${{ vars.GOOGLE_WEB_CLIENT_ID }}`), `ci.yml` (sem ids; o botão mostra "não configurado"). *Aceite:* `generateBuildEnv` gera as constantes; `ci.yml` continua verde.

**F2. DTOs, modelo, `ApiClient`, repositório.** `data\dto\Dtos.kt` (`GoogleAuthRequest(idToken)`; `AuthResponse.newUser: Boolean = false`; `DeleteAccountRequest(password: String? = null, email: String? = null)`; `Personal.birthDate: String? = null`), `model\Application.kt` (`User.birthDate: LocalDate? = null`, `hasPassword: Boolean = true`), `data\remote\ApiClient.kt` (**`isPublic` inclui `/auth/google`**: senão um 401 tenta refresh/derruba a sessão), `data\repository\Repositories.kt` (`AuthRepository.googleSignin(idToken): GoogleLoginResult(user, newUser)`, persistindo token/refresh/usuário como `signin`; `deleteAccount(password: String?, email: String?)`). Ajustar todos os usos de `birthDate` (`grep birthDate`) para nulo. *Aceite:* compila; JSON do backend com `null` explícito decodifica (`ApiJson` não tem `coerceInputValues`).

**F3. Contrato `GoogleSignIn` + demo.** `platform\google\GoogleSignIn.kt` (common: tipos, `expect`, `DemoGoogleSignIn`), `app\AppContainer` (ou onde o container é montado: `grep class AppContainer`) expõe `googleSignIn`. *Aceite:* `:shared:compileKotlinJvm` passa com actuals stub.

**F4. Android actual.** `androidMain\...\GoogleSignIn.android.kt`, `AndroidPlatform` (activity atual), `androidApp\...\MainActivity.kt`, `libs.versions.toml`. `NotConfigured` se `GOOGLE_WEB_CLIENT_ID` vazio. *Aceite:* `:androidApp:assembleDebug` verde; teste manual (6.3).

**F5. Web actual.** `wasmJsMain\...\GoogleSignIn.wasmJs.kt` (interop `js()`, `suspendCancellableCoroutine` esperando o callback; `GoogleButtonSlot` com overlay), `webApp\src\wasmJsMain\resources\index.html` (script GSI). Idioma do botão (`locale`) = `I18n.language.tag`. Remover/ocultar o `div` ao sair da tela. *Aceite:* `:webApp:compileKotlinWasmJs` verde; login real em `http://localhost:8080` e no GitHub Pages (6.3).

**F6. Desktop actual.** `jvmMain\...\GoogleSignIn.jvm.kt` conforme o desenho (JDK `HttpServer` + `java.net.http.HttpClient`). Separar funções puras (`buildAuthUrl`, `pkceChallenge`, `parseCallback`) para teste unitário. *Aceite:* testes unitários das funções puras; login real em 6.3.

**F7. ViewModel.** `viewmodel\AuthViewModels.kt`: `GoogleSignInViewModel(auth: AuthRepository, google: GoogleSignIn)` com `state: loading/error`, `signIn(onSuccess: (newUser: Boolean) -> Unit)`: `Token` → `googleSignin`; `Cancelled` → sem erro; `NotConfigured`/`Failed` → mensagem; erros da API mapeados por `code` (`GOOGLE_EMAIL_NOT_VERIFIED`, `INVALID_GOOGLE_TOKEN`, 503). `LoginViewModel`: erro `ACCOUNT_USES_GOOGLE` → `strings.accountUsesGoogle`. *Aceite:* testes de F15.

**F8. Strings PT/EN.** `i18n\Strings.kt` (padrão `t("pt","en")`): `continueWithGoogle` ("Continuar com Google"/"Continue with Google"), `orDivider` ("ou"/"or"), `googleCancelled`, `googleUnavailable`, `googleNotConfigured`, `googleEmailNotVerified`, `invalidGoogleToken`, `accountUsesGoogle` (PT: "Esta conta usa o login com Google. Entre com o Google ou use \"Esqueci minha senha\" para criar uma senha." / EN: "This account uses Google sign-in. Sign in with Google or use \"Forgot password\" to create a password."), `forgotPasswordGoogleHint` ("Conta criada com o Google? Defina uma senha aqui."/"Created your account with Google? Set a password here."), textos de confirmação por e-mail da exclusão (F12) e `accountCreatedWelcome` já existente para conta nova. *Aceite:* nenhuma string nova fora de `Strings.kt`.

**F9. UI do botão.** `ui\auth\GoogleSignInButton.kt` (botão padrão de marca: fundo branco `#FFFFFF`, borda `#747775`, texto `#1F1F1F`, logotipo "G" multicolor desenhado em `Canvas`/`ImageVector`, variante escura `#131314`/`#8E918F`/`#E3E3E3` conforme `ThemeMode`, altura 40–48dp, tag `googleButton`) e `AuthDivider` ("ou", tag `authDivider`); inserir abaixo do formulário em `LoginScreen` e `SignupScreen` (`ui\auth\AuthScreens.kt`) e dica em `ForgotPasswordScreen`. Estado `loading` desabilita o botão. *Aceite:* telas mostram o botão em PT/EN e nos dois temas; tags presentes.

**F10. Navegação.** `App.kt`: `LoginScreen`/`SignupScreen` recebem `onGoogleSuccess(newUser)` → `navigate(container.entryScreen())`; se `newUser` mostra `strings.accountCreatedWelcome` como no cadastro. `entryScreen()` leva ao assistente se `setupStatus` incompleto (comportamento existente). *Aceite:* conta nova → assistente; conta existente → destino habitual.

**F11. Assistente de perfil: data de nascimento.** `model\Profile.kt` (`SetupRequirements.birthDate: Boolean = true`; `SetupStep.SUMMARY.done = summary && birthDate`), `ui\profile\ProfileSetupScreen.kt` (`SummaryStep`: mostrar o campo `setupBirthDate` dd/mm/aaaa, com `parseBrDate`, quando a data de nascimento faltar; envia `PersonalRequest(objective, birthDate ISO)` via `savePersonal`), `viewmodel\ProfileSetupViewModel.kt`. *Aceite:* conta sem data não avança no passo "Resumo" sem informá-la; contas com data não veem o campo.

**F12. Exclusão de conta sem senha.** `viewmodel\AuthViewModels.kt` (`DeleteAccountViewModel`: ao abrir carrega `authRepository.me()` com fallback `currentUser()` para `hasPassword`; `submit` envia senha **ou** e-mail), `ui\auth\AuthScreens.kt` (`DeleteAccountDialog`: sem senha mostra o campo `deleteAccountEmail` com "Digite seu e-mail (<e-mail>) para confirmar"; tags existentes mantidas), `App.kt` (~linha 525, construção do VM). *Aceite:* conta Google exclui digitando o e-mail; e-mail errado mostra o erro 400; conta com senha inalterada.

**F13. Demo (`FakeBackendTransport`).** `data\remote\FakeBackendTransport.kt`: rota `POST /auth/google` (pública, antes de `authenticatedUser`): token `demo-google-token:<email>`; e-mail existente → vincula e responde 200; novo → cria `StoredUser` com `password` nulo (tornar `StoredUser.password` `String?`), `birthDate=null`, responde 201 com `newUser=true`; `signin` de conta sem senha → 401 `ACCOUNT_USES_GOOGLE`; `reset` define a senha; `deleteAccount` aceita `email` quando sem senha; `UserResponse` devolve `hasPassword`. O e-mail demo padrão do botão: `google.demo@watchjobs.com`. Comportamento do botão em demo: **Web e Desktop** → `DemoGoogleSignIn` (sem abrir o Google, `GoogleButtonSlot` não é montado); **Android** → não há modo demo próprio, usa o Credential Manager real. *Aceite:* testes F15.

**F14. LGPD.** `i18n\LegalStrings.kt`: em "1. Dados que coletamos" acrescentar "Login com Google: se você escolher entrar com o Google, recebemos do Google seu nome, sobrenome, e-mail e identificador da conta Google (sem foto); usamos para criar e acessar sua conta" (PT/EN); em "4. Compartilhamento" citar o Google como provedor de autenticação (Google LLC; política do Google) e atualizar `updated`. *Aceite:* texto PT e EN presentes.

**F15. Testes e docs.** Ver seção 6.2. `README.md` (nova subseção em 7.x "Login com Google": propriedades gradle `watchjobs.google.*`, vars do GitHub, demo, link para este plano).

## 5. Contrato da API

### `POST /auth/google` (pública)

Request: `{ "idToken": "<JWT do Google>" }` (`@NotBlank`, máx. 4096).

Sucesso (**201** conta criada / **200** login ou vínculo):
```json
{ "token": "...", "refreshToken": "...", "tokenType": "Bearer", "expiresAt": "2026-07-01T12:00:00",
  "newUser": true,
  "user": { "id": 1, "firstName": "Maya", "lastName": "Rendell", "email": "maya@gmail.com", "birthDate": null, "hasPassword": false } }
```

| Status | `code` | Quando |
|---|---|---|
| 400 | `VALIDATION_ERROR` | `idToken` vazio ou > 4096 |
| 401 | `INVALID_GOOGLE_TOKEN` | assinatura, `aud`, `iss` ou `exp` inválidos; token malformado |
| 403 | `GOOGLE_EMAIL_NOT_VERIFIED` | `email_verified=false` |
| 409 | `GOOGLE_IDENTITY_CONFLICT` | e-mail já vinculado a outra conta Google |
| 503 | `SERVICE_UNAVAILABLE` | `GOOGLE_CLIENT_IDS` vazio ou chaves do Google inacessíveis |

### Alterações em endpoints existentes

- `POST /signin`: conta sem senha → **401 `ACCOUNT_USES_GOOGLE`**, `message` PT "Esta conta usa o login com Google. Entre com o Google ou use \"Esqueci minha senha\" para criar uma senha."; EN mapeado no frontend pelo `code` (`Strings.accountUsesGoogle`). Demais erros inalterados (`INVALID_CREDENTIALS`).
- `AuthResponse`: novo `newUser: Boolean` (sempre presente; `false` fora de `/auth/google`). `UserResponse` (em `/signup`, `/signin`, `/auth/refresh`, `/me`): `birthDate` agora anulável e novo `hasPassword: Boolean`.
- `DELETE /me`: body `{ "password"?: string, "email"?: string }`. Com senha na conta: exige `password` (ausente → 400 `VALIDATION_ERROR`; errada → 401 `INVALID_CREDENTIALS` "Senha incorreta"). Sem senha na conta: exige `email` (ignora caixa/espaços); divergente → 400 `BUSINESS_RULE` "O e-mail digitado não confere com o da conta". Sucesso 204.
- `GET/PUT /profile` (pessoal): `birthDate` pode ser `null`. `GET /profile/setup`: `requirements` ganha `birthDate: boolean`; `missing` pode incluir "Informar a data de nascimento".
- `POST /password/forgot` e `/password/reset`: sem mudança de contrato; funcionam para conta sem senha (cria a primeira senha, revoga refresh tokens).

## 6. Plano de testes

### 6.1 Backend

- **Unitário** (`GoogleAuthServiceTest`, `ProfileSetupServiceTest`, handler): cada ramo do fluxo (sub conhecido, vínculo, criação, `email_verified=false`, conflito de identidade, retry em corrida), requisito `birthDate`.
- **Integração Postgres** (`AuthGooglePostgresTest`, validador mockado via `@MockitoBean`), com `cleanupUsers`:
  1. token válido + e-mail novo → 201, linhas em `users`/`user_identity`/preferências, `email_verified_at` preenchido, `password`/`birth_date` nulos;
  2. token inválido → 401 `INVALID_GOOGLE_TOKEN`; `aud` errado (validador lança) → 401; sem client ids → 503;
  3. `email_verified=false` → 403 (conta nova e vínculo, nada é gravado);
  4. vínculo com conta de senha existente → 200, mesma `users_id`, senha antiga ainda loga;
  5. idempotência: segunda chamada → 200, sem duplicar linhas, `last_login_at` avança;
  6. `/signin` de conta só-Google → 401 `ACCOUNT_USES_GOOGLE`; após `forgot`+`reset` o `/signin` funciona;
  7. `DELETE /me` sem senha: e-mail correto → 204 e todas as tabelas com `users_id` vazias (inclui `user_identity`); e-mail errado → 400;
  8. `/me`, `/profile`, `/profile/setup` com conta Google (sem NPE; `missing` traz data de nascimento) e conclusão após informar a data;
  9. refresh token emitido pelo Google funciona em `/auth/refresh`.
- `FlywayMigrationPostgresTest`: V21 aplica; `FlywayMigrationPostgresTest` e a suíte completa (`./gradlew build`) verdes.

### 6.2 Frontend

- **ViewModel (commonTest):** `GoogleSignInViewModelTest` com `GoogleSignIn` fake e `FakeBackendTransport`: Token → sessão salva; Cancelled → sem erro; NotConfigured → mensagem; erros por `code`; `LoginViewModel` com `ACCOUNT_USES_GOOGLE`; `DeleteAccountViewModel` no modo e-mail.
- **UI no demo (jvmTest, `runDesktopComposeUiTest`, padrão de `StartupFlowTest`/`AppIntegrationTest`):** botão `googleButton` visível em Login e Cadastro; clicar → assistente de perfil, passo Resumo exige `setupBirthDate`; excluir conta pelo `deleteAccountEmail`; `signin` do e-mail Google sem senha mostra `accountUsesGoogle`.
- **Unitários desktop:** PKCE (`code_challenge` conhecido do RFC 7636), `buildAuthUrl`, `parseCallback` (state errado rejeitado).
- **Build:** `:shared:jvmTest :desktopApp:compileKotlin :webApp:compileKotlinWasmJs :androidApp:assembleDebug`.

### 6.3 Checklist manual com Google real (após backend publicado com `GOOGLE_CLIENT_IDS`)

- [ ] Web local (`http://localhost:8080`) e GitHub Pages: criar conta nova, sair, entrar de novo (200), conta existente com senha vincula.
- [ ] Android (emulador com Google Play e dispositivo): idem; conferir SHA-1 debug e release.
- [ ] Desktop: navegador abre, login conclui, janela fecha; cancelar/timeout não trava o app.
- [ ] Conta Google nova → assistente exige data de nascimento.
- [ ] `/signin` com e-mail Google → mensagem; "Esqueci minha senha" cria senha e login por senha funciona.
- [ ] Excluir conta Google digitando o e-mail; excluir conta de senha continua pedindo senha.
- [ ] PT e EN; tema claro e escuro; Política de Privacidade cita o Google.

## 7. Riscos e ordem de execução

**Ordem:** B1 → B2 → B3 → B4 → B5 → B6 → B7 → B8 → B9 → B10 → B11 → B12/B13 → B14 → (publicar backend com `GOOGLE_CLIENT_IDS`) → F1 → F2 → F3 → F8 → F7 → F9 → F10 → F11 → F12 → F13 → F14 → F4/F5/F6 (em paralelo) → F15 → checklist manual.

**Commits (backend, depois frontend):**
1. BE `feat(db): V21 com identidades externas e senha/nascimento opcionais` (B2, B3, B4, B5 + testes de regressão).
2. BE `feat(auth): login e cadastro com Google em POST /auth/google` (B1, B6–B10, B12, B13 casos 1–6, 8–9).
3. BE `feat(auth): exclusão de conta sem senha confirmada por e-mail` (B11 + teste 7).
4. BE `docs(deploy): GOOGLE_CLIENT_IDS, RUNBOOK e README do login com Google` (B14).
5. FE `feat(auth): DTOs, repositório e configuração do login com Google` (F1, F2, F3).
6. FE `feat(auth): login com Google em Android, Web e Desktop` (F4, F5, F6).
7. FE `feat(auth): botão Continuar com Google, demo e mensagens PT/EN` (F7–F10, F13).
8. FE `feat(profile): data de nascimento no assistente e exclusão de conta por e-mail` (F11, F12).
9. FE `docs(legal): Política de Privacidade cita o Google; README e testes` (F14, F15).
Cada commit deve compilar e passar nos testes. O plano (este arquivo) vai em commit próprio `docs(planos): plano do login com Google` em cada repositório.

**Riscos:**
- **R1 Pre-hijacking de conta:** o cadastro por senha não verifica o e-mail (`email_verified_at` nulo). Com vínculo automático, quem cadastrou o e-mail de outra pessoa mantém a senha. Aceito pela decisão; mitigação futura: verificação de e-mail no signup (fora do escopo).
- **R2 Working trees sujos:** backend tem alterações da feature "motor de sites" (V20, `SecurityConfig.kt`, `application.properties`, `.env.example`, README, RUNBOOK, `build.gradle.kts`) e o frontend da feature Discover. Commitar/guardar essas antes de começar e usar `git add -p` nos arquivos compartilhados.
- **R3 GIS no canvas wasm:** overlay do botão oficial pode desalinhar/falhar; fallback `prompt()` (FedCM/One Tap com cooldown, bloqueio de popup).
- **R4 Android:** exige Activity (não o `applicationContext`), SHA-1 correto por variante (debug/release) e Play Services; sem eles, erro `NoCredentialException`.
- **R5 Desktop:** `client_secret` não confidencial no binário; `aud` do token é o Client ID Desktop (precisa estar em `GOOGLE_CLIENT_IDS`); firewall/porta loopback.
- **R6 `ApiClient.isPublic`:** esquecer `/auth/google` faz um 401 disparar refresh/`clearSession`.
- **R7 JSON com `null` explícito:** campos anuláveis no frontend (`birthDate`) sem `coerceInputValues`; DTO não nulo quebra a decodificação.
- **R8 Nome/sobrenome:** `family_name` pode faltar; confirmar a restrição de `last_name` no V1.
- **R9 Observação pré-existente (não corrigir aqui):** `DELETE /me` com senha errada devolve 401 e `/me` não é público, então o `ApiClient` pode tentar refresh e limpar a sessão; verificar durante F12 e registrar.
- **R10 Spring Security 7/JSpecify:** `getPassword()` anulável pode não compilar; usar `?: ""` (B3).

## 8. Fora de escopo

Foto de perfil do Google; outros provedores (Apple, GitHub); desvincular Google ou tela "Contas conectadas"; verificação de e-mail no cadastro por senha; novo rate limit; login Google em iOS; Google One Tap automático ao abrir o app; reautenticação por Google no DELETE /me; migração de i18n do `DeleteAccountDialog` além dos textos novos; correção do item R9.

## 9. Premissas assumidas

- Próxima migração é **V21** (V1..V20 existem; `R__seed_*` repetíveis).
- Backend publicado no Azure Container Apps (`deploy.yml`); site em `https://victor-trindade-santos.github.io/watchjobs-frontend/` com rotas por hash; dev web em `http://localhost:8080`; `applicationId` Android `com.watchjobs`.
- Um único Client ID Web serve ao Web e ao `serverClientId` do Android (o `aud` do token Android é o Web Client ID); o Client ID Desktop é separado. `GOOGLE_CLIENT_IDS` = Web,Desktop (o Android Client ID pode ser acrescentado, não é exigido).
- `GOOGLE_CLIENT_IDS` não é segredo (vai em `vars`); `GOOGLE_DESKTOP_CLIENT_SECRET` não é confidencial.
- Escopos usados: `openid email profile` (não sensíveis, sem verificação extra do Google além da marca).
- `PasswordResetService.forgot/reset` não filtram por `password IS NOT NULL` (confirmar no teste 6).
- `/me` já existe e devolve `UserResponse`; o frontend o usa em `AuthRepository.me()`.
- `User.profileSetupCompletedAt` continua sendo gravado só pelo `ProfileSetupService` (SQL).

## 10. Passo a passo no Google Cloud

1. **Projeto:** <https://console.cloud.google.com> → novo projeto "WatchJobs" (ou existente).
2. **Tela de consentimento (Google Auth Platform → Branding/Audience):** tipo **Externo**; nome do app "WatchJobs"; e-mail de suporte; logotipo (opcional); domínio autorizado `github.io` não é aceito como domínio próprio, então informe os links da aplicação e da Política de Privacidade (página do app com a Política) e o e-mail de contato. Escopos (Data Access): `openid`, `.../auth/userinfo.email`, `.../auth/userinfo.profile` (todos não sensíveis). Enquanto estiver em **Teste**, cadastrar os e-mails de teste (limite de 100); para qualquer usuário, **Publicar o app** (Em produção).
3. **Client ID Web (Clients → Criar → Aplicativo da Web):** nome "WatchJobs Web". *Origens JavaScript autorizadas* (somente esquema+host+porta, **sem caminho**, sem barra final): `https://victor-trindade-santos.github.io` e `http://localhost:8080`. O subcaminho `/watchjobs-frontend/` e as rotas por hash (`#/login`) não entram na configuração. *URIs de redirecionamento:* não necessários para o GIS em modo popup. Copiar o **Client ID** → `watchjobs.google.webClientId` (frontend, `vars.GOOGLE_WEB_CLIENT_ID`) e `GOOGLE_CLIENT_IDS` (backend). O mesmo ID é o `serverClientId` do Android.
4. **Client ID Android (Criar → Android):** nome "WatchJobs Android"; *Nome do pacote* `com.watchjobs`; *SHA-1* do certificado de assinatura: debug (`./gradlew :androidApp:signingReport` ou `keytool -list -v -keystore %USERPROFILE%\.android\debug.keystore -alias androiddebugkey -storepass android`) e, depois, o da release/Play App Signing. Criar um cliente por SHA-1 se necessário. Não há valor para copiar no app (o Google casa pacote+SHA-1); o app usa o Web Client ID.
5. **Client ID Desktop (Criar → Aplicativo para computador):** nome "WatchJobs Desktop". Clientes Desktop aceitam redirect loopback `http://127.0.0.1:<porta qualquer>` sem cadastrar URIs. Copiar **Client ID** e **Client secret** → `watchjobs.google.desktopClientId` e `watchjobs.google.desktopClientSecret` (gradle properties/env `WATCHJOBS_GOOGLE_DESKTOP_*`) e adicionar o Client ID Desktop ao `GOOGLE_CLIENT_IDS` do backend.
6. **Backend:** definir `GOOGLE_CLIENT_IDS=<webId>,<desktopId>` no `.env` local, em `vars.GOOGLE_CLIENT_IDS` do repositório (GitHub Actions) e no Azure Container Apps (via `deploy.yml`); registrar no RUNBOOK. Sem a variável o endpoint responde 503.
7. **Frontend:** definir `vars.GOOGLE_WEB_CLIENT_ID` (workflow `web.yml`); localmente, `-Pwatchjobs.google.webClientId=...` (e `desktopClientId`/`desktopClientSecret`) ou `gradle.properties` do usuário (fora do Git).
8. **Validar:** rodar o checklist da seção 6.3. Mudanças de origens/SHA-1 podem levar de minutos a algumas horas para propagar.
