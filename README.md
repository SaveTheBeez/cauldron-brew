# Cauldron Brew

A mod inspired by the Hands On series that Overhauls the potion brewing system, letting you brew potions by hand in a cauldron, for Minecraft 1.21.1 on NeoForge.

Craft a **Brewing Cauldron**, fill it with water and light a fire under it, with flint and steel or a campfire.
Heat it with blaze powder and keep the thermometer in the marked zone by holding Space. Then drop in the ingredients,
stir the way each step asks, let it settle when told, and bottle the result.

## Features

- **A recipe book** beside the cauldron. Pick a potion and it tells you each next step.
- **Heat:** gentle potions need 1 blaze powder, combat potions 2 and the dangerous ones 3, each with its own heat zone.
- **Stirring and settling** with a countdown, and the chance to ruin it by going the wrong way. A ruined brew bottles as
  **Foul Brew**.
- **Water level matters:** one ingredient per bottle of water in the cauldron.
- **Splash and lingering:** empty splash bottles (glass bottle + gunpowder), and one dragon's breath makes a whole cauldron
  lingering.
- **Tipped arrows:** right-click with arrows to dip 4 per bottle's worth.
- **The moon:** a full moon makes potions last longer; a new moon makes them shorter and the brewing harder.
- **Wear:** brewing cauldrons crack with use and break like anvils. Repair them with iron blocks.
- **The Brewer's Guide**, dropped by witches and found in village and pillager outpost chests.
- **Easy mode** in the config, where nothing can ruin a brew.

## Download

Get the jar from the [Releases](../../releases) page.

Requires [NeoForge](https://neoforged.net) 21.1 and [Diegesis](https://modrinth.com/mod/diegesis-api) 1.0.0-beta.27 or
newer. JEI is optional.

## Config

Each world has its own settings in `saves/<world>/serverconfig/cauldronbrew-server.toml`. Potion heat levels can be
changed with a data pack (`data/<namespace>/cauldronbrew/heat/*.json`).

## Building

```
./gradlew build
```

The jar ends up in `build/libs`. GitHub builds every push too, and a push to `main` with a new `mod_version` in
`gradle.properties` publishes it as a release.

## License

MIT, see [LICENSE](LICENSE). Made by SaveTheBeez.
