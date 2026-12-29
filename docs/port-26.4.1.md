# Port to Minecraft 26.4.1

[Version française](port-26.4.1.fr.md)

This describes the port of Immersive Portals from the upstream 1.21.3 snapshot (the `main` branch) to Minecraft Java 26.4.1 with Fabric. The upstream version is the reference for the behavior.

## Versions

| Component | Version |
| --- | --- |
| Minecraft | 26.4.1 |
| Java | 25 |
| Fabric Loader | 0.20.1 |
| Fabric API | 0.170.1+26.4.1 |
| Sodium (optional) | 0.9.4 |
| Iris (optional) | 1.12.5 |
| Gravity Changer, unofficial port (optional) | 1.5.4-beta.1 |
| Presence Footsteps (optional) | 1.15.0+26.4 |
| Sound Physics Remastered (optional) | 1.5.5+26.4.1 |
| LambDynamicLights (optional) | 4.14.1+26.4 |
| Footprint Particle (optional) | 0.7.1+26.4 |

Other versions of Sodium, Iris and LambDynamicLights are rejected by the loader, because the compatibility code depends on their internals.

## Vulkan and OpenGL

Minecraft 26.4.1 can render with Vulkan (the default) or OpenGL. The mod only uses the graphics API of the game, so it supports both of them. There is nothing to configure.

Upstream uses the stencil buffer and OpenGL calls, which are not available there. Every portal view is now rendered into its own framebuffer, with a depth mask instead of the stencil, and is then drawn on the portal area. The code is in `qouteall.imm_ptl.core.render`:

- `MyGameRenderer` renders a nested view. `LayerRenderContext` holds the objects of the game that can only be used by one view at a time.
- `RendererUsingLayers` renders the portals before the translucent objects of the outer view.
- `FrontClipping` moves the near plane of the projection to the portal plane.
- `FeatureClipping` cuts the entities that are halfway through a portal.
- `TerrainBufferSize` reduces the video memory that is used by every additional dimension.

## Changes compared to upstream

- DimLib is part of the source code (`qouteall.dimlib`), because it has no release for this version. It has the same author and license.
- The Gravity Changer integration uses the unofficial port. The original mod has no release for this version. `/portal` and the API stay the same.
- The example data pack uses the block tag `minecraft:supports_bamboo`, which replaces `bamboo_plantable_on`.
- An upstream bug is fixed: when the server finishes breaking a block with a delay, it now uses the dimension of this block. Before, a block that was mined through a portal could stay, and the block at the same position in the dimension of the player could be broken instead.

### Going through a portal is not noticeable

Upstream interrupts some movements, animations and sounds when something goes through a portal. This is changed, also in third person and for what other players see:

- Players, mobs, vehicles, items and projectiles keep their position, speed and animation. Other players and entities are no longer interpolated from the old position or created again.
- Projectiles no longer hit what is hidden behind a portal, and no longer skip what is right behind it on the other side.
- Entities can be attacked and used through several portals.
- Sounds come from where their source is seen. Playing sounds move with the listener. Presence Footsteps and Sound Physics Remastered use the same positions, and the latter sees the blocks as the player sees them.
- A portal can be exactly on a wall. It does not flicker, and the wall behind it does not push the player. The portal property `flickersOnBlocks` turns the flickering on.
- Particles go through portals. The ones that touch a portal are drawn on both sides, and the blocks behind the portal do not stop them. The code is in `qouteall.imm_ptl.core.render.particle`.
- Light shines through portals, and the blocks next to a portal are shaded like the ones that are seen there. The code is in `qouteall.imm_ptl.core.render.lighting`. The option `enableLightThroughPortals` turns it off.
- The brightness of a wall no longer changes in a portal that rotates the view. After going through it, the shading slowly returns to normal, in 20 seconds.
- LambDynamicLights has separate light sources for every dimension, and they shine through up to 2 portals. With a one-way portal, the light of an item that is held in front of the portal is visible in the view of the portal, but not for those who stand at the destination. After going through the portal, the view of the portal changes into the normal one in about one second. The light in the view of a one-way portal is computed in another thread, so it can follow the item one or two frames later.
- A portal appears together with the terrain. A large portal appears part by part, every part together with the blocks that it is on. For that, the server loads the destination before it sends the chunk with the portal, and the client waits until the sections behind the portal are built, for up to 2 seconds. So a wall with a portal appears a bit later than without. The code is in `PortalArrival` and `PlayerChunkLoading`.
- When the server sets the position of a player, for example with `/tp`, the player no longer goes through the portals between the old and the new position.
- The blocks directly behind the destination of a portal are ignored when a player points through it.
- Portals that are saved in structures follow the structure. See [structures with impossible geometry](non-euclidean-structures.md).

### Many portals

Upstream uses the graphics card to find out whether a portal is visible. The graphics API of the game does not support this. Instead, `PortalOcclusion` checks which part of a portal is hidden by full opaque blocks:

- A portal that is completely hidden is not rendered. If a part of it is visible, only the world behind this part is rendered.
- A part only counts as hidden if it is hidden from every position near the eyes, so nothing visible is missing. Leaves, glass, stairs and entities never hide a portal. Global portals, box portals, portals with the "fuse view" option and portals that are larger than 64 blocks are always rendered.
- Only visible chunk sections are built. `PortalPreparation` therefore renders the world in hidden portals without displaying it, at most one portal per frame, until it is built. So the portal is not empty when the player comes around a corner.
- `/imm_ptl_client_debug portal_occlusion_culling_disable` turns it off for comparison.

Average results in a labyrinth (Radeon RX 7900 XTX, Vulkan, 1280×720, 16 random positions):

| Labyrinth | Rendered portal views per frame | Time per frame |
| --- | --- | --- |
| 60 portals | 70 → 1.1 | 7.8 ms → 0.7 ms |
| 128 portals | 160 → 0.6 | 16.2 ms → 0.9 ms |

The loading of the destinations also changed:

- The server loads up to 100 different destinations per player, the nearest ones first. Upstream only loads one single destination if there are more than 100 portals.
- When the game is slow, the terrain in a portal is displayed at least up to 4 chunks behind the portal, and the destinations of portals that are seen through other portals stay loaded. Before, these portals were empty.
- The first seconds after joining a world are not used to measure the speed of the game, because it is always slow then.

## Known limitations

- The options `visibilityPrediction` and `useDepthClampForPortalRendering` have no effect.
- With Sodium, the views inside portals only use the view frustum to select chunk sections. There is no cave culling in them.
- With shader packs:
  - the portals with the "fuse view" option are rendered like normal portals;
  - the overlay of nether portals is not rendered, and neither are the halves of entities that are going through a portal (same as upstream);
  - effects that use the previous frame can leave traces in portals, and effects in screen space can show a thin line at the edge of portals.
- The experimental Iris portal renderer of upstream is not ported, because it needs the stencil buffer.
- The glowing outline of entities is not rendered inside portals (same as upstream).
- When a player is close to a portal and looks along it, a part of the outline of the targeted block behind the portal can be missing.
- Light through portals is only displayed. The game rules, such as the spawning of monsters, use the real light level.
- Light and particles do not go through mirrors and global portals. Light only goes from the destination to the side from which players look through the portal.
- A block that is cut by a portal is only closed if the portal follows the grid of the blocks. Irregular shapes, such as stairs and fences, stay open at the cut.
- In the view of a one-way portal, the shading along the portal is not corrected for fluids and translucent blocks, such as water and stained glass, and moving lights in front of the portal do not shine on them.
- An item that is not a block, an armor stand or a cushion, for example an item frame, goes behind the portal if it's placed against a face that touches the portal.
- The light sources that other mods define with the API of LambDynamicLights do not shine through portals. Its option for rebuilding only the visible chunks has no effect, because the chunks behind portals would be missing.
- Sounds go through up to 3 portals, and only through portals that are up to 64 blocks away.
- A chunk section that comes into a view for the first time can be missing for a moment, until it is compiled. The game does the same without portals.

These upstream bugs are not fixed by the port:

- The field `reversible` of custom portal generation has no effect.
- `/portal tp <entities> <dimension> <position>` ignores the dimension. Use `/execute in <dimension> run portal tp …` instead.

## Tests

| Command | Content |
| --- | --- |
| `./gradlew test` | Unit tests |
| `./gradlew runGameTest` | Tests on a server, without graphics |
| `./gradlew runClientGameTest` | Tests in the real client. They check screenshots, positions and the synchronization with the server |

Options of `runClientGameTest`:

- `-PtestFilter=<regex>` selects test classes, for example `PortalRenderingTest`.
- `-PtestScenes=<regex>` selects scenes of these classes, for example `mirror`.
- `-PgraphicsBackend=vulkan` or `-PgraphicsBackend=opengl`
- `-PallowSoftwareVulkan` allows Vulkan drivers that run on the CPU.
- `-Penable_sodium=true`, `-Penable_iris=true` and `-Penable_gravity_changer=true` install these mods. `-Penable_sound_mods=true` installs Presence Footsteps and Sound Physics Remastered. `-Penable_effect_mods=true` installs LambDynamicLights and Footprint Particle.

`SeamlessnessTest` goes through a corridor with and without a portal. It compares every picture, position, animation and sound position. `SmoothnessTest` runs through portals several times and compares four frames per tick with the same run without portal: the player in all views, another player, a thrown item, particles and moving lights. There are solid walls directly behind these portals. `CaveTest` connects two irregular caves: it compares the targeted block with the visible one, and the light on both sides of the portal. It also checks that the destination of a one-way portal looks the same from outside, that a block that touches the portal can be used, and that a tunnel looks the same if its second half has another direction. `ParticleTest` checks the particles of the game and of other mods. `StructureTest` visits houses that were generated with the terrain. `PortalArrivalTest` checks that a portal appears in the same frame as the blocks that it is on. `LabyrinthTest` visits a labyrinth with 60 portals, compares every picture with and without hiding the portals, and measures the time.

The title of the window shows the test and the scene.

The screenshots are in `build/run/clientGameTest/screenshots`. Run the complete tests locally before pushing.

The workflow `.github/workflows/build.yml` runs the build, the unit tests, the server tests and only the most important client tests, in a single job with software drivers. It only uploads an artifact when it fails, and deletes it after 3 days.

### Releases

After the tests succeed on the default branch, the workflow publishes a release with the jar file if the version is new. To publish a release, change `mod_version` in `gradle.properties` and update `changelog.md`. The tag is `v<mod_version>-mc<minecraft_version>`. Versions with a suffix such as `-alpha.8` are marked as pre-releases.

### What was checked

The tests were run on Linux with an AMD Radeon RX 7900 XTX (Mesa RADV):

| Configuration | Vulkan | OpenGL |
| --- | --- | --- |
| Without other mods | all client tests | `PortalRenderingTest`, `StructureTest`, `LabyrinthTest`, a part of `SeamlessnessTest`, `SmoothnessTest`, `CaveTest` and `PortalArrivalTest` |
| Sodium | rendering, teleportation, interaction, global portals, dimension stack, wand, screens, `SeamlessnessTest`, `ParticleTest`, `CaveTest`, `LabyrinthTest`, `PortalArrivalTest`, a part of `SmoothnessTest` | `PortalRenderingTest` |
| Iris without shader pack | `PortalRenderingTest`, `StructureTest`, a part of `LabyrinthTest` and `CaveTest` | not tested |
| Iris with Complementary Reimagined r5.10.1 | `PortalRenderingTest`, `PortalTeleportationTest`, `ClientFeatureTest`, a part of `LabyrinthTest` and `PortalArrivalTest` | a part of `PortalRenderingTest` |
| Presence Footsteps and Sound Physics Remastered | `CrossPortalSoundTest`, a part of `SeamlessnessTest` | not tested |
| LambDynamicLights, also with Sodium | the scenes of `SmoothnessTest` and `CaveTest` with moving lights | not tested |
| Footprint Particle | `ParticleTest` | not tested |
| Gravity Changer | `GravityChangerTest`, `PortalTeleportationTest` | not tested |

Gravity Changer was also tested alone. It gives the same positions, collisions and camera with and without Immersive Portals, in all 6 directions.

The Vulkan validation layers report no error that comes from the mod. A world from Minecraft 1.21.1 with global portals can be upgraded.

Windows, macOS, NVIDIA and Intel graphics cards, other shader packs and long multiplayer sessions were not tested. The light, the particles and LambDynamicLights near portals were not tested with shader packs.
