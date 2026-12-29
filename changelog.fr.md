[English version](changelog.md)

Cette version affiche les portails comme une partie du terrain et permet des structures avec de nombreux portails.

- **Les portails apparaissent avec le terrain :** chaque partie d'un portail apparaît dans la même image que les blocs sur lesquels elle repose, et le monde situé derrière est déjà là.
- **De nombreux portails :** les portails cachés par des blocs ne sont plus rendus, et seule la partie visible des autres l'est. Dans un labyrinthe de 128 portails, le jeu rend en moyenne moins d'une vue de portail par image au lieu de 160, sans aucune différence visible.
- **Plus de portails vides :** le monde d'un portail est préparé avant qu'on le regarde pour la première fois. Le serveur charge jusqu'à 100 destinations différentes, et les portails ne sont plus vides quand le jeu est lent.
- **Lumière dynamique (LambDynamicLights) avec un portail à sens unique :** la lumière d'une torche devant le portail est visible partout dans l'image du portail. À la destination, rien ne révèle cette lumière tant qu'elle n'a pas traversé le portail. Déplacer la torche ne provoque plus d'à-coups.
- **Lumière et ombres :** il n'y a plus de trace visible aux portails qui font pivoter la vue, et les murs y gardent leur luminosité. Après le passage d'un portail, l'image change lentement et non d'un coup.
- **Fins liserés :** le bord des blocs situés derrière la destination et le mur situé derrière un grand portail ne sont plus visibles par instants.
- **`/tp` :** une personne téléportée ne traverse plus les portails situés sur le trajet.

Le client et le serveur doivent utiliser la même version du mod.

Cette version est expérimentale. Voir [les notes du portage](docs/port-26.4.1.fr.md) pour les limitations connues et [le guide](docs/non-euclidean-structures.fr.md) pour les structures à géométrie impossible.
