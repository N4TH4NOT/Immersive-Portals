# Mod Immersive Portals

[English version](README.md)

C'est un mod Minecraft qui ajoute des portails transparents et une téléportation sans coupure. Il permet aussi de créer des espaces « non euclidiens ».

![immptl.png](https://i.loli.net/2021/09/30/chHMG45dsnZNqep.png)

[Sur CurseForge](https://www.curseforge.com/minecraft/mc-mods/immersive-portals-mod)     [Sur Modrinth](https://modrinth.com/mod/immersiveportals)     [Site web](https://qouteall.fun/immptl/)

Ce mod modifie beaucoup de mécanismes internes de Minecraft. Le client peut charger plusieurs dimensions en même temps et reçoit les informations des mondes distants (blocs, entités). Il peut afficher des portails dans des portails. Il fonctionne avec Vulkan et avec OpenGL. Le rendu des portails est globalement compatible avec certaines versions de Sodium et d'Iris. Un portail peut changer la taille de la personne qui joue et la direction de sa gravité. [Détails d'implémentation](https://qouteall.fun/immptl/wiki/Implementation-Details)

(Ceci est la version Fabric d'Immersive Portals. [La version Forge](https://github.com/iPortalTeam/ImmersivePortalsModForNeo))

## Minecraft 26.4.1

Cette branche cible Minecraft Java 26.4.1 avec Fabric. Les [notes du portage](docs/port-26.4.1.fr.md) indiquent les versions prises en charge, les limitations connues et les tests.

Pour générer des structures plus grandes à l'intérieur, voir [les structures à géométrie impossible](docs/non-euclidean-structures.fr.md).

## API

Ce mod fournit aussi une API pour :

* gérer des portails transparents
* ajouter des dimensions dynamiquement
* synchroniser des tronçons distants vers le client
* afficher le monde dans une interface
* d'autres utilitaires

[Description de l'API](https://qouteall.fun/immptl/wiki/API-for-Other-Mods.html).

## Comment lancer ce code
https://fabricmc.net/wiki/tutorial:setup

## Autres liens

[Wiki](https://qouteall.fun/immptl/wiki/)

[Serveur Discord](https://discord.gg/BZxgURK)

[Soutenir qouteall sur Patreon](https://www.patreon.com/qouteall)
