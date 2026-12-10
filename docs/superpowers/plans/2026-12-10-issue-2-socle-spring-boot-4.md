# Issue #2 — Socle Spring Boot 4 : plan d'implémentation

> **For agentic workers:** REQUIRED SUB-SKILL: superpowers:executing-plans (exécution native, une seule tâche cohérente). Steps use checkbox (`- [ ]`) syntax.

**Goal:** le starter se charge dans une application hôte Spring Boot 4.2.0 par auto-configuration, sans être lui-même une application, et refuse de démarrer sans `jwt.secret` solide.

**Architecture:** une seule classe `AuthAutoConfiguration` déclarée dans `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`, qui importe explicitement les composants du starter (plus de `@ComponentScan`) et enregistre les paquets d'entités/dépôts via `AutoConfigurationPackages` (pas d'`@EntityScan`/`@EnableJpaRepositories`, qui désactiveraient ceux de l'application hôte). La rendue remplaçable bean par bean est l'issue #3.

**Tech Stack:** Spring Boot 4.2.0, Java 17 (bytecode) testé sur JDK 25, springdoc 3.x, JJWT 0.13 + `jjwt-gson`, H2 en test.

**Spec:** `docs/specs/2026-12-10-version-2-0-0.md`, issue #2, ADR-0002.

## Global Constraints

- Spring Boot `4.2.0` (décision utilisateur, remplace 4.1.x de la spec initiale) ; `maven.compiler.release` = `17` ; version `2.0.0-SNAPSHOT`.
- Pas de `jackson-databind` déclaré ; pas de Jackson 2 tiré par JJWT (choix : `jjwt-gson`).
- Secret : propriété `spring-boot-starter-auth.jwt.secret`, sans défaut, chaîne brute encodée en UTF-8, ≥ 32 octets (256 bits) ; sinon échec du démarrage avec un message citant la propriété.
- Aucun changement volontaire de comportement fonctionnel (inscription, login, OAuth2).

## Review Focus

- Application hôte sans serveur SMTP (`spring.mail.host` absent) : doit démarrer ; l'envoi d'e-mail est journalisé et ignoré.
- Application hôte qui a ses propres entités/dépôts JPA : ses entités et ceux du starter coexistent.
- Secret base64 de 1.x (44 caractères) : accepté tel quel en tant que chaîne (≥ 32 octets), mais clé différente → les anciens tokens deviennent invalides (à noter pour la migration, #9).
- Propriétés `app.email.from`, `app.base-url`, `app.support.email` absentes : valeurs par défaut, pas d'échec.
- Signature : la clé vient de la propriété, plus de clé codée en dur dans `JwtService` (faille 1.x).

---

### Task 1: Socle Spring Boot 4

**Files:**
- Modify: `pom.xml` (parent 4.2.0, version, release 17, `spring-boot-starter-webmvc`, springdoc 3.x, jjwt 0.13.0 + gson, retirer `jackson-databind` et `jakarta.servlet-api`, h2 en `test`, starters de test Boot 4)
- Delete: `SpringBootStarterAuthApplication.java`, `src/main/resources/application.properties`, `src/main/resources/META-INF/spring.factories`, `config/OAuth2Config.java`, tests `SpringBootStarterAuthApplicationTests.java`, `config/TestConfig.java`
- Create: `src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`
- Modify: `config/AuthAutoConfiguration.java`, `config/AuthProperties.java` (secret sans défaut), `services/JwtService.java` (clé et expiration depuis `AuthProperties`, validation au démarrage), `services/EmailService.java` + `services/AuthService.java` (`JavaMailSender` optionnel, défauts `@Value`), retirer `@Component` des classes `@ConfigurationProperties`
- Test: `src/test/java/com/example/host/HostApplication.java`, `HostApplicationStartupTest.java`, `JwtSecretValidationTest.java`, `StarterArtifactTest.java`; `src/test/resources/application.properties`

**Interfaces:**
- Produces: `AuthAutoConfiguration` (seul point d'entrée) ; `AuthProperties.Jwt#getSecret()` ; `JwtService(AuthProperties)` ; application de test `com.example.host.HostApplication` réutilisable par #3–#8.

- [ ] **Step 1: tests rouges** — `HostApplicationStartupTest.loginEndpointIsExposed` : `POST /api/auth/login` avec identifiants inconnus → statut ≠ 404. `JwtSecretValidationTest` : démarrage sans secret → exception dont le message contient `spring-boot-starter-auth.jwt.secret` ; secret de 31 octets → idem ; secret de 32 octets → démarre. `StarterArtifactTest` : aucune classe `@SpringBootApplication` sous `com.enokdev.spring_boot_starter_auth`, ni `application.properties` ni `META-INF/spring.factories` dans `target/classes`, et `AutoConfiguration.imports` liste `AuthAutoConfiguration`.
- [ ] **Step 2:** `mvn test` (JDK 25) → échec attendu.
- [ ] **Step 3:** pom + suppressions + auto-configuration + JwtService/EmailService/AuthService.
- [ ] **Step 4:** `mvn verify` sur JDK 25 → vert ; `javap -v` d'une classe → `major version: 61`.
- [ ] **Step 5:** commit `feat(auth): Spring Boot 4.2 socle ... (refs tky0065/spring-boot-starter-auth#2)`.
