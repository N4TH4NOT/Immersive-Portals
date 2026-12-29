[Version française](changelog.fr.md)

This version improves portals that only work in one direction and blocks that touch a portal.

- **One-way portals:** the blocks on the other side are no longer darker along the portal, and players can't see through the blocks that the portal cuts. This correction only exists in the view through the portal: on the other side, nothing tells that there is a portal.
- **Shadows around a portal:** the shadow at the bottom of the wall around a portal no longer ends suddenly at the corners of the portal.
- **Dynamic light (LambDynamicLights):** it follows the same rule as the light of blocks. It comes from the destination to the side from which players look through the portal, and not in the other direction.
- **Placing blocks:** a block that is placed against a face that touches the portal is placed in front of the portal, on the side of the player. Before, it was placed in the hidden space behind the destination.
- **Outline:** the outline of the targeted block and the cracks of a block that is being broken are visible, also if the block touches the portal or is cut by it.

The client and the server must use the same version of the mod.

This version is experimental. See [the notes of the port](docs/port-26.4.1.md) for the known limitations and [the guide](docs/non-euclidean-structures.md) for structures with impossible geometry.
