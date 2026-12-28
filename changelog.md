[Version française](changelog.fr.md)

This version makes portals harder to notice, above all when players see each other or themselves in third person.

- **Players:** the whole body stays visible in every frame while going through a portal.
- **Items:** thrown items keep their rotation and stay visible.
- **Particles:** they go through portals, are drawn on both sides and no longer collide with the wall behind a portal. This includes the particles of other mods, such as Footprint Particle.
- **Light:** it shines through portals that work in both directions. The option `enableLightThroughPortals` turns it off. It only changes what is displayed, not where monsters spawn.
- **LambDynamicLights 4.14.1 is supported:** the light of players, items and entities shines through portals and stays on when they go to another dimension.
- **Interaction:** blocks can be used through a portal that has a wall directly behind it. Before, the hidden wall was used instead.

This version is experimental. See [the notes of the port](docs/port-26.4.1.md) for the known limitations and [the guide](docs/non-euclidean-structures.md) for structures with impossible geometry.
