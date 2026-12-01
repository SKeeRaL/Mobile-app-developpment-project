# SplitTrip — lancer la v1 en autonomie (guide, en français)

## Ce que c'est
Un kit qui permet de lancer des sessions Claude Code **sans toi devant l'écran**, en boucle, jusqu'à ce que la v1 soit finie :
serveur Ktor + app Android (Compose) + tests + données de démo + APK. Tout l'état est dans git et dans `docs/PROGRESS.md`,
donc tu peux couper et relancer quand tu veux : ça reprend là où le repo en est.

- `CLAUDE.md` : règles du projet (contraintes du cours, règles d'argent, façon de travailler)
- `docs/SPEC.md` : produit, API, base, algos (section 4 = loi) · `docs/DESIGN.md` : design noir/blanc/bleu, écrans
- `docs/PLAN.md` : 8 jalons M0→M7 (M5 = démo possible, tag `demo-ready`) · `docs/PROGRESS.md` : l'état courant
- `docs/reference/reference.py` + `docs/test-vectors/vectors.json` : oracle indépendant du calcul de dettes (le code Kotlin doit le reproduire exactement)
- `.claude/` : permissions, hook de contrôle, deux relecteurs (code, UI) · `scripts/` : doctor, check, runner · `prompts/` : le prompt de chaque session

## Ce soir (≈ 20 min, une seule fois)
1. **Android Studio** installé (il apporte le SDK). Dedans : SDK Manager → onglet *SDK Tools* → cocher *Android SDK Command-line Tools* → Apply.
2. Variables : `export ANDROID_HOME=$HOME/Android/Sdk` (à mettre dans ton `~/.bashrc` ou `~/.zshrc`) et un **JDK 17 ou 21** (`java -version`).
3. Licences : avec le nouvel outil Android, `sdkmanager --licenses` n'est plus nécessaire (il le dit lui-même). Si le premier build Gradle se plaint de licences, accepte-les dans Android Studio (SDK Manager).
4. **Approuver le dossier une fois** (indispensable) : `cd ~/delivery/appDev/Mobile-app-developpment-project`, tape `claude`,
   accepte la question « Do you trust the files in this folder? », puis `/exit`.
   Sans ça, les sessions headless **ignorent** les règles de `.claude/settings.json` et refusent toutes les commandes (je l'ai vu en test).
5. `bash scripts/doctor.sh --live` → corrige les lignes `[!!]` jusqu'à « Ready ». (`--live` fait un petit appel Claude pour prouver que ta connexion marche.)
6. Branche l'ordinateur sur secteur. Lance dans `tmux` ou `screen` si tu peux (sinon un terminal ouvert suffit).

## Lancer
```bash
# démo le 8/12 :
scripts/run-autonomous.sh --deadline "2026-12-07 18:00"
# démo le 15/12 :
scripts/run-autonomous.sh --deadline "2026-12-14 18:00"
```
Options utiles : `--model opus` (meilleure qualité, consomme plus) · `--once` (une seule session, pour tester) ·
`--dry-run` (affiche ce qui serait lancé) · `--allow-push` (autorise seulement `git push origin claude/v1`).

Au premier lancement, le runner crée la branche `claude/v1` et y commit le kit. **`main` n'est jamais touchée.**
Je te conseille de faire d'abord `--once` : tu vérifies que M0 (bootstrap Gradle) passe avant de laisser tourner toute la nuit.

## Suivre
- `tail -f logs/autonomous/run.log` : une ligne par session (tours, coût estimé, résumé)
- `git log --oneline` et `docs/PROGRESS.md` : ce qui est fait, ce qui bloque
- `docs/screenshots/` : captures des écrans, générées par les tests (c'est ce que le relecteur UI regarde)

## Arrêter / reprendre
`Ctrl+C` puis relance la même commande. Si tu atteins ta limite d'usage, le runner attend 30 min puis réessaie (5 échecs d'affilée → il s'arrête) ;
tu peux aussi le relancer plus tard. `STATUS: BLOCKED` dans `docs/PROGRESS.md` = il a besoin de toi (lis *Blockers*).

## Quand c'est fini
1. `scripts/check.sh --full` · lis `docs/PROGRESS.md`, `docs/SELF_EVALUATION.md`, `README.md`.
2. `scripts/demo.sh` puis installe `dist/SplitTrip-v1.apk` sur ton téléphone (ou l'émulateur) et déroule `docs/DEMO_SCRIPT.md`.
3. Relis le code (voir plus bas), puis : `git push -u origin claude/v1` et ouvre une Pull Request vers `main` pour Noah et 리쥔이.

## Les garde-fous, et leurs limites (à savoir)
- Les sessions tournent en mode `dontAsk` : tout ce qui n'est pas explicitement autorisé dans `.claude/settings.json` est **refusé** (jamais de question bloquante).
  Interdits : `git push` (sauf `--allow-push`), `reset --hard`, `rm -r`, `sudo`, `curl`/`wget` (les téléchargements passent par `scripts/fetch.sh`, qui n'accepte que quelques hôtes), lecture de `~/.ssh` etc., modification des garde-fous eux-mêmes et de l'oracle de tests.
- Un hook empêche Claude de s'arrêter tant que `scripts/check.sh` échoue ou que du travail n'est pas commité (3 essais max).
- **Ce n'est pas un bac à sable.** Les règles Bash filtrent des commandes, elles ne sont pas une frontière de sécurité (Gradle exécute du code, par exemple).
  Lance-le sur ta machine de travail habituelle, pas sur une machine avec des secrets sensibles ; pour plus de sécurité, utilise une VM ou un conteneur.
- Les versions (Gradle, Kotlin, Compose, Ktor…) ne sont pas figées dans le kit : Claude les cherche au moment du run et les note dans `docs/DECISIONS.md`.

## À décider toi-même (important pour le cours)
- **Politique sur l'IA** : le brief ne dit rien, mais tes diapos et ton script disent « write the core logic ourselves ». Si Claude écrit le code, demande au prof ce qui est accepté
  et sois transparent dans la présentation. Ne présente pas comme « écrit à la main » ce qui ne l'est pas.
- **Savoir expliquer ce qu'on montre** : `docs/TEAM_BRIEFING.md` (généré en M7) donne à chacun ses fichiers à lire, 10 questions probables et 3 modifications à faire en direct.
  Toi : `core/` (calcul des dettes). Noah : `server/`. 리쥔이 : `app/`. Prévois une vraie relecture à trois avant la démo.
- **Travail d'équipe (10 points)** : l'historique git sera à ton nom. Passe par une PR et des relectures de Noah et 리쥔이, et mets vos rôles réels dans `docs/SELF_EVALUATION.md`.
- **Hypothèses que j'ai prises** : périmètre = tout (serveur + app + tests + données de démo) ; date de démo inconnue → le plan garde un état démontrable dès M5 et la deadline se règle au lancement.
  Pour réduire le périmètre, supprime des cases dans `docs/PLAN.md` (M6 en premier) avant de lancer.
- **Durée et quota** : je ne peux pas chiffrer précisément. Compte plusieurs sessions longues pour les jalons lourds (M3 à M6). Surveille ton quota avec `/usage` dans Claude Code.

## Dépannage rapide
| Symptôme | Que faire |
|---|---|
| `doctor.sh` : SDK / licences | étapes 1 à 3 ci-dessus |
| La 1re session ne produit rien | `logs/autonomous/*.err` et `*.json` ; souvent : pas connecté (`claude` puis `/login`), ou limite d'usage |
| `STATUS: BLOCKED` | lis *Blockers* dans `docs/PROGRESS.md`, corrige ou précise, remets `STATUS: IN_PROGRESS`, relance |
| Trop lent / trop de quota | `--model sonnet`, ou retire M6 du plan |
| L'app n'atteint pas le serveur | émulateur : `http://10.0.2.2:8080/` ; téléphone en USB : `adb reverse tcp:8080 tcp:8080` ; sinon l'IP du PC sur le même Wi-Fi |
