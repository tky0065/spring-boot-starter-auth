## Agent skills

Pipeline EnokFactory : `/enok` (orchestrateur) → grilling + docs du domaine → tickets → `gii` / `gii-frontier` → bilan.

### Issue tracker

GitHub issues sur `tky0065/spring-boot-starter-auth`, via la CLI `gh`. See `docs/agents/issue-tracker.md`.

### Triage labels

Labels canoniques (`needs-triage`, `needs-info`, `ready-for-agent`, `ready-for-human`, `wontfix`), plus `P0`–`P3`, `frontend` et `area:*`. See `docs/agents/triage-labels.md`.

### Domain docs

Single-context : `GLOSSARY.md` + `docs/adr/` à la racine. See `docs/agents/domain.md`.

### EnokFactory

Autonomie `autopilot`, intégration `branch`, frontend `no`. See `docs/agents/enokfactory.md`.

`gii` peut fusionner dans la branche principale après revue par un autre modèle et contrôles verts, sans force-push, puis supprimer la branche de l'issue.
