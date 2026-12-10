# Refresh token opaque, haché en base, rotation avec révocation de la lignée

Le refresh token est une valeur aléatoire opaque dont seul le hash est stocké en base, et non un JWT : la base fait foi de toute façon pour la rotation et la révocation, et une fuite de la base ne livre pas de tokens utilisables. Chaque usage fait une rotation ; la réutilisation d'un token déjà utilisé révoque toute la lignée (session) pour neutraliser un voleur qui aurait déjà fait sa rotation. Le logout révoque seulement la lignée courante ; l'access token restant expire seul (15 min max), sans liste noire.

## Considered Options

- JWT signé comme refresh token : rejeté, la vérification de signature est redondante avec la recherche en base, et il faudrait quand même stocker l'état.
- Liste noire des access tokens au logout : rejetée, durée de vie courte suffisante et coût d'une recherche à chaque requête.
