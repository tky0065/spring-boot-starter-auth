# Issue #3 — Sécurité remplaçable et chemins publics : plan

> **For agentic workers:** superpowers:executing-plans (une tâche cohérente, exécution native).

**Goal:** chaque bean du starter cède la place à celui de l'application hôte, y compris la chaîne de sécurité ; seuls les chemins publics de la spec sont ouverts, extensibles par `spring-boot-starter-auth.security.public-paths`.

**Architecture:** les composants (`@Service`/`@Component`) deviennent des `@Bean @ConditionalOnMissingBean` d'`AuthAutoConfiguration` ; les classes de configuration existantes restent importées mais chaque `@Bean` est conditionnel. `AuthAutoConfiguration` passe avant `ServletWebSecurityAutoConfiguration`, `UserDetailsServiceAutoConfiguration`, `OAuth2ClientWebSecurityAutoConfiguration` et `ManagementWebSecurityAutoConfiguration` pour que leurs beans par défaut ne priment pas. Point d'entrée d'authentification : 401.

**Spec:** `docs/specs/2026-12-10-version-2-0-0.md`, issue #3.

## Global Constraints

- Chemins publics par défaut : `POST /api/auth/login`, `/api/auth/register`, `/api/auth/refresh`, `/api/auth/confirm-email`, `/api/auth/forgot-password`, `/api/auth/reset-password`, `/oauth2/**`, Swagger (`/v3/api-docs`, `/v3/api-docs/**`, `/swagger-ui/**`, `/swagger-ui.html`), plus `/error` (sinon une erreur 400/404 devient 401 — choix de l'implémenteur).
- Supprimés : `/api/v1/auth/**`, `/api/test/**`, `/authenticate`, `/api/users/**`, `/api/auth/**`, `/v2/api-docs`, `/swagger-resources/**`, `/configuration/**`, `/webjars/**`.
- `security.public-paths` **ajoute** des motifs (liste, défaut vide).

## Review Focus

- Requête sans token vers un endpoint protégé : 401 (pas 403, pas redirection OAuth2).
- Token invalide/expiré : 401, pas 500.
- Application hôte avec sa propre `SecurityFilterChain` : un seul `SecurityFilterChain` dans le contexte, celui de l'hôte.
- Le filtre JWT ne s'exécute pas en double (enregistrement servlet automatique désactivé).
- Requête vers un chemin inexistant non public : 401 (on ne révèle pas l'existence).

### Task 1

- [ ] Tests rouges (`com.example.host`) : `ProtectedEndpointsTest` (401 sans token sur utilisateur courant, profil, historique, logout ; 200 sur utilisateur courant avec token ; 401 avec token invalide), `PublicPathsTest` (login/confirm-email/forgot/reset/refresh/register ≠ 401 ; `/api/custom/hello` 401 par défaut, 200 avec `security.public-paths=/api/custom/**`), `com.example.customsecurity.CustomSecurityChainTest` (chaîne de l'hôte seule, login → 403 par `denyAll`), `ConditionalBeansTest` (chaque méthode `@Bean` du starter porte `@ConditionalOnMissingBean`).
- [ ] Implémentation : `AuthProperties.Security.publicPaths` ; `AuthAutoConfiguration` (beans conditionnels + `FilterRegistrationBean` désactivé pour `JwtAuthFilter`) ; `SecurityConfig` (liste publique, entry point 401, conditionnel) ; stéréotypes retirés des classes devenues `@Bean`.
- [ ] `mvn clean verify` (JDK 25) vert ; commit `feat(auth): replaceable beans and configurable public paths (refs #3)`.
