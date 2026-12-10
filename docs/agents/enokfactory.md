# EnokFactory — configuration du dépôt

Lu par `enok`, `enok-grill`, `enok-tickets`, `gii`, `gii-frontier` et `enok-status`. Modifiable à la main.

## Autonomie

**autonomy: autopilot**

- `manual` : chaque étape s'arrête et propose la suivante sans la lancer.
- `checkpoints` (défaut) : le grilling reste interactif ; un seul point de validation après la proposition des tickets (avant publication) et un avant le lancement de l'implémentation. Ensuite tout s'enchaîne jusqu'à un blocage.
- `autopilot` : après le grilling, publication des tickets et implémentation de la frontière sans s'arrêter, sauf blocage, conflit, contrôle échoué ou décision hors périmètre.

Les validations de spécification et de plan exigées par `superpowers:brainstorming` / `writing-plans` restent soumises au même niveau : en `autopilot`, une spec issue d'un ticket `ready-for-agent` publié après grilling compte comme approuvée.

## Frontend

**frontend: no**

Aucun frontend détecté : bibliothèque Spring Boot (Java) ; seuls des modèles d'e-mail Thymeleaf existent dans `src/main/resources/templates/`.

Quand `frontend: yes`, `gii` appelle le skill `impeccable` pour toute issue étiquetée `frontend` ou qui touche des fichiers d'interface.

## Parallélisme

**parallelism: 3** (nombre maximal d'issues traitées en même temps par `gii-frontier`)

## Intégration

**integration: branch**

- `branch` : chaque issue est développée sur sa propre branche/worktree ; après revue par un autre modèle et contrôles verts, `gii` la fusionne dans la branche principale, pousse la branche principale (sans force-push), ferme l'issue puis supprime le worktree et la branche (locale et distante). Seule la branche principale reste.
- `pr` : chaque issue ouvre une PR ; l'issue reste ouverte tant que la PR n'est pas fusionnée par un humain. Après fusion : clôture et suppression du worktree et de la branche.
- `merge-main` : ancien nom, traité comme `branch`.

## Labels

Priorités : `P0` (critique) → `P3` (faible). Domaines : `area:<nom>` (`area:config`, `area:security`, `area:oauth2`, `area:api`, `area:persistence`, `area:email`). Type d'interface : `frontend`. Rôles de triage : voir `docs/agents/triage-labels.md`.
