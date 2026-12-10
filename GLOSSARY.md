# Spring Boot Starter Auth

Starter Spring Boot qui fournit à une application hôte l'authentification de ses utilisateurs : inscription, login, JWT, refresh token, OAuth2, e-mails de compte.

## Language

**Application hôte**:
L'application Spring Boot qui ajoute le starter comme dépendance et l'utilise pour authentifier ses utilisateurs.
_Avoid_: client app, consommateur, projet utilisateur

**Utilisateur**:
Une personne qui possède un compte géré par le starter dans l'application hôte.
_Avoid_: account, compte, AuthUser (nom de classe)

**Access token**:
JWT court qui prouve l'identité de l'utilisateur à chaque requête vers l'application hôte.
_Avoid_: token, JWT (seul), bearer

**Refresh token**:
Valeur opaque à longue durée de vie, à usage unique, qui permet d'obtenir une nouvelle paire access token + refresh token sans se reconnecter.
_Avoid_: token de rafraîchissement long JWT, session token

**Rotation**:
Remplacement d'un refresh token par un nouveau à chaque usage ; l'ancien devient inutilisable.

**Lignée**:
La suite des refresh tokens issus d'un même login par rotations successives ; elle représente une session sur un appareil.
_Avoid_: famille, chaîne, session (seul)

**Réutilisation**:
Présentation d'un refresh token déjà utilisé ; elle signale un vol possible et révoque toute la lignée.
_Avoid_: replay

**Révocation**:
Invalidation définitive d'une lignée (logout, réutilisation détectée) ; ses refresh tokens sont ensuite rejetés.

**Confirmation d'e-mail**:
Preuve qu'un utilisateur d'un compte local possède son adresse e-mail, apportée par le lien envoyé à l'inscription ; exigée par défaut avant le login et le refresh. Distincte de l'activation du compte (`enabled`), qui reste décidée par l'application hôte.
_Avoid_: activation, validation du compte

**Chemins publics**:
Les chemins HTTP accessibles sans access token.
_Avoid_: whitelist, liste blanche

**Inscription libre**:
Création d'un compte par n'importe qui via l'endpoint d'inscription ; désactivable par l'application hôte.
_Avoid_: signup ouvert
