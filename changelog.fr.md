[English version](changelog.md)

Cette version améliore les portails à sens unique et les blocs qui touchent un portail.

- **Portails à sens unique :** les blocs situés de l'autre côté ne sont plus assombris le long du portail, et on ne voit plus à travers les blocs que le portail coupe. Cette correction n'existe que dans l'image vue à travers le portail : de l'autre côté, rien ne révèle le portail.
- **Ombres autour d'un portail :** l'ombre au pied du mur qui entoure un portail ne s'arrête plus d'un coup aux coins du portail.
- **Lumière dynamique (LambDynamicLights) :** elle suit la même règle que la lumière des blocs. Elle vient de la destination vers le côté d'où l'on voit à travers le portail, et pas l'inverse.
- **Pose de blocs :** un bloc posé contre une face qui touche le portail arrive devant le portail, du côté du joueur. Auparavant, il était posé dans l'espace caché derrière la destination.
- **Contour :** le contour du bloc visé et les fissures d'un bloc en train d'être cassé sont visibles, même si le bloc touche le portail ou est coupé par lui.

Le client et le serveur doivent utiliser la même version du mod.

Cette version est expérimentale. Voir [les notes du portage](docs/port-26.4.1.fr.md) pour les limitations connues et [le guide](docs/non-euclidean-structures.fr.md) pour les structures à géométrie impossible.
