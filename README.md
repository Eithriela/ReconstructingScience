Reconstructing Science adds various missing features to my modpack attempting to recreate the game No Man's Sky inside Minecraft
99% vibecoded using Claude. Only the block models and textures were made by me in Blockbench and Libresprite.

Blocks:
Flatscreen monitor - a modern looking version of the advanced monitor from CC: Tweaked with 4x the resolution. Fully adjustable direction. Right click with a Create wrench to rotate horizontally, shift right click with a Create wrench to tilt vertically.

Holo-projector - capable of projecting a hologram in the 3x3 area above it. Works with the same CC API as the monitor, just has an extra Z dimension for the cursor position.

Titanium ore that spawns only in space and on other planets.
Metallic Hydrogen also spawns only in space as Create: Ore Excavation veins. Every ice asteroid has one.

Stabilised Metallic Hydrogen can be made in a Pressure Stabilisation Chamber powered by four Magnetic Particle Stabilisers on the sides.
Iridium doesn't generate anywhere. Put crushed platinum from Create: Propulsion Simulated in a Pressure Stabilisation Chamber to get a platinum ingot and one raw iridium. Smelting raw iridium gives one nugget, crushing and then washing it gives two.
Ilirium Alloy is pressed in a basin from a platinum, a titanium and an iridium ingot. It goes into Aerospace-grade Plating and Superconductor Chips.
The Pressure Stabilisation Chamber also turns Substrate Precursor (a slimeball and a snowball) into Substrate.
If Create: Electro Energetics is installed, the stabilisers can be powered by voltage. A few of the recipes also use wires instead of sheets if Electro Energetics is installed.

Colored light bulb variants from Create: Electro Energetics, but their colored light is only visible when using the shader with Advanced Color Tracing turned on.

Solar Panel - generates 40 FE/t in the overworld. Power output scales realistically with distance and star luminosity.

Power cable - simple FE transfer.

Electromagnetic Field Generator - stops hostile mobs from spawning in the 5x5 chunks around it while it is powered, also on a moving ship. Uses 20,000 FE/t from any side. With Create: Electro Energetics it can run on voltage instead: at least 1 kV across its two pins (10 Ω). Mob spawners stop too. Raids and trial spawners still work.

Particle Collider - turns two items into one in 10 seconds. Place a Particle Collider Interface and four Particle Collider Sections around it in a cross, each two blocks away (one block of gap) and facing it, so that they close into a ring. Each section needs 20,000 FE/t from any side. With Create: Electro Energetics they can run on voltage instead: 10 to 20 kV across the two pins on the outer side (1 kΩ), above 20 kV they explode. Put items in with a hopper, funnel or chute from any side, only finished items come out.
Stabilised Metallic Hydrogen + Iridium Ingot = Helium-3
Ilirium Alloy Ingot + Phosphophyllite Crystal = Composite Crystal Lattice
Substrate + Composite Crystal Lattice = Ender Pearl
Stabilised Metallic Hydrogen + Helium-3 = Antimatter
Stabilised Metallic Hydrogen + Antimatter = Higgs Boson

Physics Chestplate - lets you fly like in creative mode while you wear it. Protects like a netherite chestplate and never breaks. Crafted from 8 Physics Crystals.

Control Terminal - essentially acts as a flight control computer that has two modes - anti-gravity and pilot mode. Press R to enable Pilot mode and steer a ship. Anti-gravity just keeps a ship steady in the air. Any thruster from Create: Propulsion Simulated can be linked to the Control Terminal.
Control Seat - can be linked to the Control Terminal. Pilot mode is only active while seated in a linked Control Seat.
Linker - right click thrusters, weapons, a seat or a Warp Core and then the Control Terminal to link them together
Mining Laser - fires a steady beam in a straight line, up to 400 blocks far. Uses 20,000 FE/t. The blocks it breaks go into its inventory, extract them with a hopper, funnel or chute.
Photon Cannon - fires single shots, up to 400 blocks far. Uses 40,000 FE per shot. The blocks it breaks go into its inventory too. In Pilot mode it shoots where you look, otherwise straight ahead.
Both weapons store 1,000,000 FE and fire with a redstone signal. Link them to a Control Terminal to fire them with left click in Pilot mode: one shot per click for the cannon, hold it for the laser. Redstone doesn't fire them while someone is piloting. They never break blocks of the ship they are on.
Warp Core - warps the sublevel to other star systems. A jump uses as much fuel as its distance on the star map, squared: 4 for 2 units, 9 for 3 units. The star map shows the cost of each jump. One Stabilised Metallic Hydrogen inserted with a hopper, funnel or chute is 1 fuel and a Compressed Stabilised Metallic Hydrogen block is 9, up to 100. Right click it with a Fuel Tank Upgrade to raise that by 1, or sneak and right click to use the whole stack, up to 100,000. The core keeps its upgrades when you break it. Right click it to pick a star on the star map, or link it to the Control Terminal and press M in the linked Control Seat. It's also a CC: Tweaked peripheral (warp_core) with getFuelLevel(), getDestination() and setDestination(name), and a wired modem fits on any side.

And a few building blocks.
Space travel:
Fly upwards to go to space and explore many new worlds and new star systems. Space has realistic orbital mechanics.
Space is intended to work with the shader. Without it, the planets and stars don't render at all.
Objects in space are defined in a datapack. They sit in data/reconstructingscience/reconstructingscience/celestial_body.
The shader draws up to 8 bodies in a star system, including the stars.
Systems with more than one star are supported.
Planets have atmospheres, clouds and ring systems rendered by the shader.
The planet surfaces are generated by the shader.
Optional nebulae also rendered by the shader with an option to be turned off in the settings.
Objects in space are static (for now). 
Asteroids made of blocks, 10 to 50 blocks wide, generate close together in one or two flat belts around each star, with a few scattered in between. Stone, deepslate and blackstone asteroids are full of ore. Ice asteroids have a Metallic Hydrogen vein (with Create: Ore Excavation). Which types are common depends on the distance from the star, scaled by its luminosity. The server log lists where the belts are. They only generate in new chunks.
Different star systems are also defined in the datapack as separate dimensions, but tagged as reconstructingscience:space
Their positions on the Warp Core's star map are in data/reconstructingscience/reconstructingscience/star_map.json. A star system that isn't in it doesn't show up on the map.
Currently the mod doesn't add any other planet as a separate dimension so if you travel to another planet besides the overworld and enter the atmosphere nothing will happen and you'll fall through the planet. Dimensions for each planet are also defined in the datapack so feel free to do whatever you want.

Complementary Unbound patch - works on top of the EuphoriaPatches patched version and needs Solas v3.3 to get a Milky Way texture.
Works with 5.10.1 + EP 1.11.7 and v5.9.3 + EP 1.10.5 (simply because I like the old version better)

Coming soon:

Black holes

Actual tech progression and proper survival implementation.