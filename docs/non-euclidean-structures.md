# Structures with impossible geometry

[Version française](non-euclidean-structures.fr.md)

This explains how to build structures that are generated with the terrain and contain portals that players cannot notice: houses that are larger on the inside, corridors that lead back into themselves and so on.

## Example

`examples/folded_house` is a data pack with a small house whose room is much larger. Copy the folder into the `datapacks` folder of a new world, then use `/locate structure folded_house:folded_house` or `/place structure folded_house:folded_house`.

The house and its room are in the same structure file. The room is 9 blocks below the house, under the ground. The blocks between them are not part of the file, so the terrain stays there.

## Build your own structure

1. Build the visible part and the hidden part close to each other, for example the room below the house. A structure block can save up to 48×48×48 blocks.
2. Create the portal between them, for example with `/portal make_portal`, then use `/portal complete_bi_way_portal`. The portal must work in both directions. Otherwise the players cannot see themselves and cannot go back.
3. Put structure voids where the terrain should stay.
4. Save it with a structure block with "Include entities" turned on.
5. Use it in a jigsaw structure of a data pack, as in the example.

When the structure is generated, its portals follow it. They also work when the structure is rotated or mirrored.

If the destination is inside the saved box and in the same dimension, it moves with the structure. Otherwise it stays at the same coordinates of the world. To choose it yourself, look at the portal and use one of these commands:

- `/portal nbt {structureDestination:"relative"}` moves the destination with the structure, even if it is outside of the box or in another dimension.
- `/portal nbt {structureDestination:"absolute"}` always keeps the destination.

## Make the portals unnoticeable

- **Prefer portals that do not rotate the view.** The game shades the sides of blocks differently for north, east, up and so on. The mod keeps the shading in a rotated portal, and the shading slowly returns to normal after going through. But the sun, the clouds and the textures of some blocks still show that the direction has changed.
- **Use as many portals as you need.** Portals that are hidden by full opaque blocks are not rendered. Leaves, glass and stairs do not hide a portal. In a labyrinth, walls that are one block thick are enough.
- **Keep the same render distance in portals.** Below 50 frames per second on average, or if there is little memory left, the mod shows less terrain through portals, so the horizon may change. To avoid it, disable the option `enableClientPerformanceAdjustment` in the configuration of the mod.
- **Choose the direction of the portal.** With a portal that only works in one direction, light comes from the destination to the side from which players look through the portal. The destination stays as it is: it doesn't receive light and nothing there tells that there is a portal. With a portal that works in both directions, light and particles go through in both directions. A portal can also be exactly on a wall.
- **Use the same blocks at both ends.** A portal that is created by a command goes through the middle of blocks. Then each block that it cuts consists of two halves, one from each side. They are two real blocks: when a player breaks the first one, the other half remains. To avoid that, put the portal exactly between two blocks.
- **Use dimensions with the same kind of light.** The Nether and the End display the same light level with other colors.
- **Use the same floor on both sides**, because the sound of footsteps depends on it.
- **Do not scale.** The size of the player would change.

## Flickering portals

A portal that is exactly on the surface of a block is displayed without flickering. If you want the flickering, look at the portal and use `/portal nbt {flickersOnBlocks:true}`.

## What still reveals a portal

- The coordinates on the F3 screen, maps, compasses and the locator bar.
- The direction of the sun and the clouds after a rotated portal, and the colors of light in other dimensions, as described above.
- Light through portals is only displayed. Monsters and plants still use the real light level of their side.
- The glowing outline of entities is not visible through a portal.
- Voice chat mods use the real positions of the players.
- The start and end pose of an animated portal follow a rotated structure, but other animation settings are not changed.
- Nether portals and mirrors that break with their frame remember the original position of the frame. Use normal portals in structures.
