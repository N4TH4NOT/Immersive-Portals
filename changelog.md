[Version française](changelog.fr.md)

This version fixes portals that go through the middle of blocks, like the ones of the command `/portal make_portal` and many of the ones of the wand.

- **Light:** it no longer changes suddenly at the portal when both sides are lit differently. A block that a portal cuts in half has the same light on both sides.
- **Cut blocks:** when both halves don't fit together, for example stone on one side and air on the other side, the surface of the cut is now drawn. Before, players could see through the block, but it was still the one that was targeted and broken.
- **Interaction:** the targeted block is always the visible one, also directly at the edge of the portal.

This version is experimental. See [the notes of the port](docs/port-26.4.1.md) for the known limitations and [the guide](docs/non-euclidean-structures.md) for structures with impossible geometry.
