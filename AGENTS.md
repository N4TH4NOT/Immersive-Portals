# Consignes de contribution

Ces consignes s'appliquent à tout le dépôt.

- Écrire le code, les commentaires, les messages de commit, les notes de version et les autres contributions en anglais.
- Respecter le format de commit `action(scope) : description`, avec une description en anglais.
- Garder `main` identique à la version amont. Travailler sur la branche par défaut `port-<version de Minecraft>` et y pousser directement les commits.
- Publier une version en changeant `mod_version` et `changelog.md` : GitHub Actions crée la release une fois les tests réussis.
- Rédiger les documents en anglais et maintenir leur traduction française dans un fichier `<nom>.fr.md`, avec des liens réciproques. Conserver ce fichier `AGENTS.md` en français.
- Exécuter les compilations, les tests, les validations automatisées et les scénarios de jeu d'abord dans l'environnement local. Une fois qu'ils réussissent, envoyer les commits pour que GitHub Actions les exécute à son tour, et vérifier le résultat.
- Préserver les licences, les attributions et l'historique des sources réutilisées. Ne pas présenter une compilation réussie comme une preuve de fonctionnement en jeu.
- Cibler Minecraft Java 26.4.1 et Fabric. Prendre la version amont 1.21.3 (`main`) comme référence de comportement ; préserver ses fonctionnalités et documenter précisément toute limitation restante.
