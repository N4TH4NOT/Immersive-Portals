[English version](changelog.md)

Cette version corrige les portails qui passent au milieu des blocs, comme ceux de la commande `/portal make_portal` et souvent ceux de la baguette.

- **Lumière :** elle ne change plus brusquement au niveau du portail quand les deux côtés sont éclairés différemment. Un bloc coupé en deux par un portail a la même lumière des deux côtés.
- **Blocs coupés :** quand les deux moitiés ne vont pas ensemble, par exemple de la pierre d'un côté et de l'air de l'autre, la face de coupe est maintenant dessinée. Auparavant, on voyait à travers le bloc, mais c'était lui qui était visé et cassé.
- **Interaction :** le bloc visé est toujours celui qui est visible, y compris juste au bord du portail.

Cette version est expérimentale. Voir [les notes du portage](docs/port-26.4.1.fr.md) pour les limitations connues et [le guide](docs/non-euclidean-structures.fr.md) pour les structures à géométrie impossible.
