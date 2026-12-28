[English version](changelog.md)

Cette version rend les portails plus difficiles à remarquer, surtout quand les joueurs se voient entre eux ou se voient à la troisième personne.

- **Joueurs :** le corps entier reste visible à chaque image pendant le passage d'un portail.
- **Objets :** les objets jetés gardent leur rotation et restent visibles.
- **Particules :** elles traversent les portails, sont affichées des deux côtés et ne heurtent plus le mur situé derrière un portail. Cela vaut aussi pour les particules d'autres mods, comme Footprint Particle.
- **Lumière :** elle traverse les portails qui fonctionnent dans les deux sens. L'option `enableLightThroughPortals` la désactive. Seul l'affichage change, pas les endroits où les monstres apparaissent.
- **LambDynamicLights 4.14.1 est pris en charge :** la lumière des joueurs, des objets et des entités traverse les portails et reste allumée lors d'un changement de dimension.
- **Interaction :** on peut utiliser les blocs à travers un portail adossé à un mur. Auparavant, c'était le mur caché qui était visé.

Cette version est expérimentale. Voir [les notes du portage](docs/port-26.4.1.fr.md) pour les limitations connues et [le guide](docs/non-euclidean-structures.fr.md) pour les structures à géométrie impossible.
