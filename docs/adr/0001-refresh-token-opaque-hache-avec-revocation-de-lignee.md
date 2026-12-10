# Refresh token opaque, haché en base, rotation avec révocation de la lignée

Le refresh token est une valeur aléatoire opaque dont seul le hash est stocké en base, et non un JWT : la base fait foi de toute façon pour la rotation et la révocation, et une fuite de la base ne livre pas de tokens utilisables. Chaque usage fait une rotation ; la réutilisation d'un token déjà utilisé révoque toute la lignée (session) pour neutraliser un voleur qui aurait déjà fait sa rotation. Le logout révoque seulement la lignée courante ; l'access token restant expire seul (15 min max), sans liste noire.

## Considered Options

- JWT signé comme refresh token : rejeté, la vérification de signature est redondante avec la recherche en base, et il faudrait quand même stocker l'état.
- Liste noire des access tokens au logout : rejetée, durée de vie courte suffisante et coût d'une recherche à chaque requête.

## Consequences

- Expiration glissante : chaque refresh token issu d'une rotation vaut `refresh-token-ttl` (7 j par défaut) à partir de son émission ; une lignée utilisée régulièrement n'a donc pas de durée de vie absolue (pas de plafond en 2.0, ajout possible plus tard).
- Deux refresh simultanés du même token sont traités comme une réutilisation : la lignée est révoquée et l'appelant légitime doit se reconnecter.
- Le dernier token d'une lignée révoquée reste en base (marqué révoqué) jusqu'à la purge par l'application hôte.
- Le logout ne révoque que la lignée d'un refresh token appartenant à l'utilisateur authentifié ; un refresh token inconnu ou d'un autre utilisateur ne révoque rien (200, idempotent). Sans refresh token dans le corps : 400.
- La réinitialisation du mot de passe révoque toutes les lignées de l'utilisateur. Un utilisateur désactivé ou verrouillé voit son refresh refusé (401) sans que son refresh token soit consommé ni révoqué : la session reprend si le compte est réactivé avant expiration.
