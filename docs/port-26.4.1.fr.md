# Portage vers Minecraft 26.4.1

[English version](port-26.4.1.md)

Ce document décrit le portage d'Immersive Portals depuis l'instantané amont 1.21.3 (la branche `main`) vers Minecraft Java 26.4.1 avec Fabric. La version amont est la référence pour le comportement.

## Versions

| Composant | Version |
| --- | --- |
| Minecraft | 26.4.1 |
| Java | 25 |
| Fabric Loader | 0.20.1 |
| Fabric API | 0.170.1+26.4.1 |
| Sodium (facultatif) | 0.9.4 |
| Iris (facultatif) | 1.12.5 |
| Gravity Changer, portage non officiel (facultatif) | 1.5.4-beta.1 |
| Presence Footsteps (facultatif) | 1.15.0+26.4 |
| Sound Physics Remastered (facultatif) | 1.5.5+26.4.1 |
| LambDynamicLights (facultatif) | 4.14.1+26.4 |
| Footprint Particle (facultatif) | 0.7.1+26.4 |

Le chargeur refuse les autres versions de Sodium, d'Iris et de LambDynamicLights, car le code de compatibilité dépend de leur fonctionnement interne.

## Vulkan et OpenGL

Minecraft 26.4.1 peut afficher avec Vulkan (par défaut) ou OpenGL. Le mod n'utilise que l'API graphique du jeu et prend donc en charge les deux. Il n'y a rien à configurer.

La version amont utilise le tampon de stencil et des appels OpenGL, qui n'y sont pas disponibles. Chaque vue de portail est désormais rendue dans son propre tampon d'image, avec un masque de profondeur à la place du stencil, puis dessinée sur la surface du portail. Le code se trouve dans `qouteall.imm_ptl.core.render` :

- `MyGameRenderer` rend une vue imbriquée. `LayerRenderContext` contient les objets du jeu qui ne peuvent servir qu'à une vue à la fois.
- `RendererUsingLayers` rend les portails avant les objets translucides de la vue extérieure.
- `FrontClipping` déplace le plan proche de la projection sur le plan du portail.
- `FeatureClipping` coupe les entités qui sont à moitié passées dans un portail.
- `TerrainBufferSize` réduit la mémoire vidéo utilisée par chaque dimension supplémentaire.

## Différences avec la version amont

- DimLib fait partie du code source (`qouteall.dimlib`), car aucune version n'est publiée pour cette version du jeu. L'auteur et la licence sont les mêmes.
- L'intégration de Gravity Changer utilise le portage non officiel. Le mod d'origine n'est pas publié pour cette version. `/portal` et l'API restent identiques.
- Le paquet de données d'exemple utilise l'étiquette de blocs `minecraft:supports_bamboo`, qui remplace `bamboo_plantable_on`.
- Un défaut de la version amont est corrigé : lorsque le serveur termine en différé la destruction d'un bloc, il utilise désormais la dimension de ce bloc. Auparavant, un bloc miné à travers un portail pouvait rester en place, et le bloc situé à la même position dans la dimension de la personne qui joue pouvait être cassé à sa place.

### Le passage d'un portail est indiscernable

La version amont interrompt certains mouvements, animations et sons lors du passage d'un portail. C'est changé, y compris à la troisième personne et pour ce que voient les autres :

- Les joueurs, créatures, véhicules, objets et projectiles gardent leur position, leur vitesse et leur animation. Les autres joueurs et entités ne sont plus interpolés depuis l'ancienne position ni recréés.
- Les projectiles ne touchent plus ce qui est caché derrière un portail, et ne sautent plus ce qui se trouve juste après, de l'autre côté.
- On peut attaquer et utiliser les entités à travers plusieurs portails.
- Les sons viennent de l'endroit où l'on voit leur source. Les sons en cours suivent la personne qui écoute. Presence Footsteps et Sound Physics Remastered utilisent les mêmes positions, et ce dernier perçoit les blocs tels qu'on les voit.
- Un portail peut être posé exactement sur un mur. Il ne scintille pas, et le mur derrière lui ne repousse personne. La propriété `flickersOnBlocks` du portail active le scintillement.
- Les particules traversent les portails. Celles qui touchent un portail sont affichées des deux côtés, et les blocs situés derrière le portail ne les arrêtent pas. Le code se trouve dans `qouteall.imm_ptl.core.render.particle`.
- La lumière traverse les portails, et les blocs voisins d'un portail sont ombrés comme ceux que l'on y voit. Le code se trouve dans `qouteall.imm_ptl.core.render.lighting`. L'option `enableLightThroughPortals` la désactive.
- La luminosité d'un mur ne change plus dans un portail qui fait pivoter la vue. Après le passage, l'ombrage revient lentement à la normale, en 20 secondes.
- LambDynamicLights a des sources de lumière séparées pour chaque dimension, et elles éclairent à travers 2 portails au plus. Avec un portail à sens unique, la lumière d'un objet tenu devant le portail est visible dans l'image du portail, mais pas pour ceux qui se trouvent à la destination. Après le passage, l'image du portail se fond dans l'image normale en une seconde environ. La lumière dans l'image d'un portail à sens unique est calculée dans un autre fil d'exécution : elle peut suivre l'objet avec une ou deux images de retard.
- Un portail apparaît en même temps que le terrain. Un grand portail apparaît partie par partie, chacune avec les blocs sur lesquels elle repose. Pour cela, le serveur charge la destination avant d'envoyer le tronçon qui contient le portail, et le client attend que les sections situées derrière le portail soient construites, pendant 2 secondes au plus. Un mur avec un portail apparaît donc un peu plus tard que sans portail. Le code se trouve dans `PortalArrival` et `PlayerChunkLoading`.
- Quand le serveur fixe la position d'un joueur, par exemple avec `/tp`, celui-ci ne traverse plus les portails situés entre l'ancienne et la nouvelle position.
- Les blocs situés juste derrière la destination d'un portail sont ignorés quand on vise à travers lui.
- Les portails enregistrés dans des structures suivent la structure. Voir [les structures à géométrie impossible](non-euclidean-structures.fr.md).

### De nombreux portails

La version amont demande à la carte graphique si un portail est visible. L'API graphique du jeu ne le permet pas. `PortalOcclusion` cherche donc quelle partie d'un portail est cachée par des blocs pleins et opaques :

- Un portail entièrement caché n'est pas rendu. Si une partie est visible, seul le monde situé derrière cette partie est rendu.
- Une partie n'est considérée comme cachée que si elle l'est depuis toutes les positions proches des yeux : rien de visible ne manque. Les feuilles, le verre, les escaliers et les entités ne cachent jamais un portail. Les portails globaux, les portails en forme de boîte, ceux avec l'option « fuse view » et ceux de plus de 64 blocs sont toujours rendus.
- Seules les sections de tronçon visibles sont construites. `PortalPreparation` rend donc le monde des portails cachés sans l'afficher, un portail par image au plus, jusqu'à ce qu'il soit construit. Le portail n'est ainsi pas vide quand on arrive au coin d'un couloir.
- `/imm_ptl_client_debug portal_occlusion_culling_disable` désactive ce tri pour comparer.

Résultats moyens dans un labyrinthe (Radeon RX 7900 XTX, Vulkan, 1280×720, 16 positions aléatoires) :

| Labyrinthe | Vues de portail rendues par image | Durée d'une image |
| --- | --- | --- |
| 60 portails | 70 → 1,1 | 7,8 ms → 0,7 ms |
| 128 portails | 160 → 0,6 | 16,2 ms → 0,9 ms |

Le chargement des destinations a aussi changé :

- Le serveur charge au plus 100 destinations différentes par joueur, les plus proches d'abord. La version amont ne charge plus qu'une seule destination s'il y a plus de 100 portails.
- Quand le jeu est lent, le terrain visible dans un portail s'étend au moins jusqu'à 4 tronçons derrière le portail, et les destinations des portails vus à travers d'autres portails restent chargées. Auparavant, ces portails étaient vides.
- Les premières secondes après l'entrée dans un monde ne comptent pas pour mesurer la vitesse du jeu, car il est toujours lent à ce moment-là.

## Limitations connues

- Les options `visibilityPrediction` et `useDepthClampForPortalRendering` n'ont aucun effet.
- Avec Sodium, les vues à l'intérieur des portails ne choisissent les sections de tronçons que selon le champ de vision. L'élagage des grottes n'y est pas appliqué.
- Avec des packs de shaders :
  - les portails avec l'option « fuse view » sont rendus comme des portails normaux ;
  - le voile des portails du Nether n'est pas rendu, pas plus que les moitiés d'entités qui traversent un portail (comme dans la version amont) ;
  - les effets qui utilisent l'image précédente peuvent laisser des traces dans les portails, et les effets en espace écran peuvent montrer un fin liseré au bord des portails.
- Le moteur de rendu expérimental des portails pour Iris n'est pas porté, car il a besoin du tampon de stencil.
- Le contour lumineux des entités n'est pas rendu à l'intérieur des portails (comme dans la version amont).
- Tout près d'un portail, en regardant le long de celui-ci, une partie du contour du bloc visé derrière le portail peut manquer.
- La lumière qui traverse un portail est seulement affichée. Les règles du jeu, comme l'apparition des monstres, utilisent le vrai niveau de lumière.
- La lumière et les particules ne traversent ni les miroirs ni les portails globaux. La lumière va seulement de la destination vers le côté d'où l'on voit à travers le portail.
- Un bloc coupé par un portail n'est refermé que si le portail suit la grille des blocs. Les formes irrégulières, comme les escaliers et les barrières, restent ouvertes à la coupe.
- Dans l'image d'un portail à sens unique, l'ombrage le long du portail n'est pas corrigé pour les fluides et les blocs translucides, comme l'eau et le verre teinté, et les lumières mobiles situées devant le portail ne les éclairent pas.
- Un objet qui n'est pas un bloc, un porte-armure ou un coussin, par exemple un cadre, arrive derrière le portail s'il est posé contre une face qui touche le portail.
- Les sources de lumière que d'autres mods définissent avec l'API de LambDynamicLights n'éclairent pas à travers les portails. L'option de ce mod qui ne reconstruit que les tronçons visibles n'a aucun effet, car les tronçons situés derrière les portails manqueraient.
- Les sons traversent au plus 3 portails, situés à 64 blocs au maximum.
- Une section de tronçon qui entre pour la première fois dans une vue peut manquer un court instant, le temps d'être compilée. Le jeu fait de même sans portail.

Ces défauts de la version amont ne sont pas corrigés par le portage :

- Le champ `reversible` de la génération personnalisée de portails n'a aucun effet.
- `/portal tp <entités> <dimension> <position>` ignore la dimension. Utilisez `/execute in <dimension> run portal tp …` à la place.

## Tests

| Commande | Contenu |
| --- | --- |
| `./gradlew test` | Tests unitaires |
| `./gradlew runGameTest` | Tests sur un serveur, sans affichage |
| `./gradlew runClientGameTest` | Tests dans le vrai client. Ils contrôlent des captures d'écran, les positions et la synchronisation avec le serveur |

Options de `runClientGameTest` :

- `-PtestFilter=<regex>` sélectionne des classes de test, par exemple `PortalRenderingTest`.
- `-PtestScenes=<regex>` sélectionne des scènes de ces classes, par exemple `mirror`.
- `-PgraphicsBackend=vulkan` ou `-PgraphicsBackend=opengl`
- `-PallowSoftwareVulkan` autorise les pilotes Vulkan qui s'exécutent sur le processeur.
- `-Penable_sodium=true`, `-Penable_iris=true` et `-Penable_gravity_changer=true` installent ces mods. `-Penable_sound_mods=true` installe Presence Footsteps et Sound Physics Remastered. `-Penable_effect_mods=true` installe LambDynamicLights et Footprint Particle.

`SeamlessnessTest` parcourt un couloir avec et sans portail, et compare chaque image, position, animation et position de son. `SmoothnessTest` traverse plusieurs fois des portails en courant et compare quatre images par tick avec le même parcours sans portail : la personne qui joue dans toutes les vues, un autre joueur, un objet jeté, des particules et des lumières mobiles. Des murs pleins se trouvent juste derrière ces portails. `CaveTest` relie deux grottes irrégulières : il compare le bloc visé à celui qui est visible, et la lumière des deux côtés du portail. Il vérifie aussi que la destination d'un portail à sens unique reste identique vue de l'extérieur, que l'on peut utiliser un bloc qui touche le portail, et qu'un tunnel reste identique si sa seconde moitié est orientée autrement. `ParticleTest` contrôle les particules du jeu et d'autres mods. `StructureTest` visite des maisons générées avec le terrain. `PortalArrivalTest` vérifie qu'un portail apparaît dans la même image que les blocs sur lesquels il repose. `LabyrinthTest` visite un labyrinthe de 60 portails, compare chaque image avec et sans le tri des portails cachés, et mesure la durée.

Le titre de la fenêtre indique le test et la scène.

Les captures d'écran se trouvent dans `build/run/clientGameTest/screenshots`. Lancez les tests complets en local avant d'envoyer les commits.

Le workflow `.github/workflows/build.yml` lance la compilation, les tests unitaires, les tests serveur et seulement les tests client les plus importants, dans une seule tâche avec des pilotes logiciels. Il n'envoie un artefact qu'en cas d'échec, et celui-ci est supprimé après 3 jours.

### Releases

Une fois les tests réussis sur la branche par défaut, le workflow publie une release avec le fichier jar si la version est nouvelle. Pour publier une release, modifiez `mod_version` dans `gradle.properties` et mettez à jour `changelog.md`. Le tag est `v<mod_version>-mc<minecraft_version>`. Les versions avec un suffixe comme `-alpha.8` sont marquées comme préversions.

### Ce qui a été vérifié

Les tests ont été lancés sous Linux avec une AMD Radeon RX 7900 XTX (Mesa RADV) :

| Configuration | Vulkan | OpenGL |
| --- | --- | --- |
| Sans autre mod | tous les tests client | `PortalRenderingTest`, `StructureTest`, `LabyrinthTest`, une partie de `SeamlessnessTest`, `SmoothnessTest`, `CaveTest` et `PortalArrivalTest` |
| Sodium | rendu, téléportation, interaction, portails globaux, empilement de dimensions, baguette, écrans, `SeamlessnessTest`, `ParticleTest`, `CaveTest`, `LabyrinthTest`, `PortalArrivalTest`, une partie de `SmoothnessTest` | `PortalRenderingTest` |
| Iris sans pack de shaders | `PortalRenderingTest`, `StructureTest`, une partie de `LabyrinthTest` et de `CaveTest` | non testé |
| Iris avec Complementary Reimagined r5.10.1 | `PortalRenderingTest`, `PortalTeleportationTest`, `ClientFeatureTest`, une partie de `LabyrinthTest` et de `PortalArrivalTest` | une partie de `PortalRenderingTest` |
| Presence Footsteps et Sound Physics Remastered | `CrossPortalSoundTest`, une partie de `SeamlessnessTest` | non testé |
| LambDynamicLights, y compris avec Sodium | les scènes de `SmoothnessTest` et de `CaveTest` avec des lumières mobiles | non testé |
| Footprint Particle | `ParticleTest` | non testé |
| Gravity Changer | `GravityChangerTest`, `PortalTeleportationTest` | non testé |

Gravity Changer a aussi été testé seul. Les positions, les collisions et la caméra sont identiques avec et sans Immersive Portals, dans les 6 directions.

Les couches de validation Vulkan ne signalent aucune erreur venant du mod. Un monde de Minecraft 1.21.1 avec des portails globaux peut être mis à niveau.

Windows, macOS, les cartes graphiques NVIDIA et Intel, les autres packs de shaders et les longues sessions multijoueur n'ont pas été testés. La lumière, les particules et LambDynamicLights près des portails n'ont pas été testés avec des packs de shaders.
