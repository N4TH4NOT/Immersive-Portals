[Version française](changelog.fr.md)

This version displays portals like a part of the terrain and supports structures with many portals.

- **Portals appear with the terrain:** every part of a portal appears in the same frame as the blocks that it is on, and the world behind it is already there.
- **Many portals:** portals that are hidden by blocks are no longer rendered, and only the visible part of the other ones is. In a labyrinth with 128 portals, the game renders less than 1 portal view per frame instead of 160 on average, without any visible difference.
- **No empty portals:** the world in a portal is prepared before the player looks at it for the first time. The server loads the destinations of up to 100 different places, and portals are no longer empty when the game is slow.
- **Dynamic light (LambDynamicLights) with one-way portals:** the light of a torch in front of the portal is visible everywhere in the view of the portal. At the destination, nothing shows the light until it has gone through the portal. Moving the torch no longer interrupts the rendering.
- **Light and shadows:** there is no longer a visible line at portals that rotate the view, and walls keep their brightness in them. After going through a portal, the view changes slowly and not suddenly.
- **Thin lines:** the edge of the blocks behind the destination and the wall behind a large portal are no longer visible for a moment.
- **`/tp`:** a player who is teleported no longer goes through the portals on the way.

The client and the server must use the same version of the mod.

This version is experimental. See [the notes of the port](docs/port-26.4.1.md) for the known limitations and [the guide](docs/non-euclidean-structures.md) for structures with impossible geometry.
