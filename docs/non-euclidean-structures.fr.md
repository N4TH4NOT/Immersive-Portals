# Structures à géométrie impossible

[English version](non-euclidean-structures.md)

Ce guide explique comment construire des structures générées avec le terrain et contenant des portails que personne ne peut remarquer : maisons plus grandes à l'intérieur, couloirs qui se replient sur eux-mêmes, etc.

## Exemple

`examples/folded_house` est un paquet de données avec une petite maison dont la pièce est bien plus grande. Copiez le dossier dans le dossier `datapacks` d'un nouveau monde, puis utilisez `/locate structure folded_house:folded_house` ou `/place structure folded_house:folded_house`.

La maison et sa pièce sont dans le même fichier de structure. La pièce est 9 blocs sous la maison, sous terre. Les blocs situés entre les deux ne font pas partie du fichier, le terrain y reste donc en place.

## Construire votre propre structure

1. Construisez la partie visible et la partie cachée près l'une de l'autre, par exemple la pièce sous la maison. Un bloc de structure enregistre au plus 48×48×48 blocs.
2. Créez le portail entre les deux, par exemple avec `/portal make_portal`, puis utilisez `/portal complete_bi_way_portal`. Le portail doit fonctionner dans les deux sens. Sinon, on ne peut ni se voir soi-même, ni revenir en arrière.
3. Placez des vides structurels là où le terrain doit rester.
4. Enregistrez avec un bloc de structure en activant l'option qui inclut les entités.
5. Utilisez le fichier dans une structure à puzzle (« jigsaw ») d'un paquet de données, comme dans l'exemple.

Quand la structure est générée, ses portails la suivent. Ils fonctionnent aussi quand la structure est pivotée ou inversée en miroir.

Si la destination est dans la boîte enregistrée et dans la même dimension, elle se déplace avec la structure. Sinon, elle reste aux mêmes coordonnées du monde. Pour choisir vous-même, regardez le portail et utilisez l'une de ces commandes :

- `/portal nbt {structureDestination:"relative"}` déplace la destination avec la structure, même si elle est hors de la boîte ou dans une autre dimension.
- `/portal nbt {structureDestination:"absolute"}` conserve toujours la destination.

## Rendre les portails indiscernables

- **Ne faites pas pivoter la vue.** Préférez les portails qui ne font que déplacer. Le jeu ombre différemment les faces nord, est, supérieure, etc. des blocs : la luminosité d'un mur change donc dans un portail pivoté. Construisez la partie cachée dans le sens où elle est vue.
- **Utilisez le même éclairage des deux côtés.** La lumière ne traverse pas les portails. Près du portail, le niveau de lumière doit être identique des deux côtés.
- **Laissez un bloc d'air derrière le portail**, des deux côtés. Un portail peut être exactement sur un mur, mais un bloc plein juste derrière assombrit un peu les blocs voisins.
- **Utilisez le même sol des deux côtés**, car le son des pas en dépend.
- **Ne changez pas l'échelle.** La taille de la personne qui traverse changerait.

## Portails qui scintillent

Un portail posé exactement sur la surface d'un bloc s'affiche sans scintillement. Pour obtenir ce scintillement, regardez le portail et utilisez `/portal nbt {flickersOnBlocks:true}`.

## Ce qui trahit encore un portail

- Les coordonnées de l'écran F3, les cartes, les boussoles et la barre de localisation.
- L'ombrage dans les portails pivotés et la lumière près des portails, comme décrit ci-dessus.
- Le contour lumineux des entités n'est pas visible à travers un portail.
- Les mods de discussion vocale utilisent les positions réelles.
- Les positions de départ et d'arrivée d'un portail animé suivent une structure pivotée, mais les autres réglages d'animation ne sont pas modifiés.
- Les portails du Nether et les miroirs qui se cassent avec leur cadre retiennent la position d'origine de ce cadre. Utilisez des portails normaux dans les structures.
