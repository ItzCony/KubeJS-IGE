<p align="center">
  <img src="docs/images/banner.png" alt="KubeJS IGE, the in-game recipe editor for every mod in your pack">
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Minecraft-1.21.1-62D58B?style=flat-square" alt="Minecraft 1.21.1">
  <img src="https://img.shields.io/badge/NeoForge-21.1-FFC857?style=flat-square" alt="NeoForge 21.1">
  <img src="https://img.shields.io/badge/KubeJS-required-9466F5?style=flat-square" alt="KubeJS is required">
  <img src="https://img.shields.io/badge/JEI-optional-6b6480?style=flat-square" alt="JEI is optional">
</p>

<p align="center">
  <b>Change, add and disable recipes of any mod without leaving the game.</b><br>
  KubeJS IGE writes a readable <a href="https://kubejs.com">KubeJS</a> script for you and loads it with one click.
</p>

<p align="center">
  <a href="../../releases/latest"><b>Download</b></a> ·
  <a href="docs/GUIDE.md"><b>Guide</b></a> ·
  <a href="#installation"><b>Installation</b></a> ·
  <a href="#the-script"><b>The script</b></a>
</p>

## From the search to the game in seconds

Find a recipe, drag an ingredient over the slots, pick another one, save, apply.

Or hold an item and press the mouse wheel with `Ctrl`: its recipe opens at once.

![Searching for the piston, changing its recipe and loading it into the game](docs/images/edit.gif)

## Every mod, not only crafting tables

Crafting, furnaces, stonecutter, smithing, Thaumcraft and the tables of Avaritia have layouts of their own. Recipes of all other mods are laid out
by what is in them: items, tags and fluids get slots, the rest gets fields. What does not fit can be edited as JSON.

The data models of Hostile Neural Networks are no recipes, but they are here as well: change what the loot fabricator
makes of each mob, disable a model, or start a new one: choose a mob that has none, add its loot and mix the color. A mob that is too big for a slot is made to fit with one click.

![A new data model of a mob with its loot and the color of its name](docs/images/model.png)

What mobs drop has a section of its own: items, how many of them, the chance, what Looting adds, and whether a player has to kill the mob.

![What a blaze drops, with a second drop that is one of two items](docs/images/drops.png)

| Ender IO: alloy smelting | Thaumcraft: arcane workbench |
|:---:|:---:|
| ![Alloy smelting with inputs, counts, energy and experience](docs/images/alloy.png) | ![An arcane recipe with crystals and research](docs/images/arcane.png) |

The tables of Avaritia show their whole grid, from 3×3 up to the 9×9 of the Extreme Crafting Table:

![The recipe of the infinity chestplate on the Extreme Crafting Table](docs/images/extreme.png)

One click in the corner turns a shaped recipe into a shapeless one and back. It works for the crafting table, the arcane
workbench and the tables of Avaritia, and the items stay in their slots.

## See what has to be built

Recipes made by a structure show it in 3D. It follows the changes of the recipe; drag turns it, a click enlarges it.

![Previews of the infusion altar, fusion crafting, the altar of Neo Vitae and the void miner](docs/images/builds.png)

Another tech level, other injectors:

![Changing the tech level of fusion crafting and turning the preview](docs/images/fusion.gif)

## Keep track of the changes

| All changes in one list | Items and tags with a search |
|:---:|:---:|
| ![The list of edited, added and disabled recipes](docs/images/changed.png) | ![Choosing an ingredient](docs/images/pick.png) |

- Disable a recipe, restore it, copy it or export it as a JSON file for a datapack.
- Hide items in JEI, on their own or together with the disabled recipe.
- Export all that is disabled and hidden, sorted by mods.

## Tags, with a warning when a script disagrees

Add, change and remove tags of items and blocks, or found new ones. If another script of the pack takes a change back,
the editor says so and shows the file and the line.

| The warning | The script behind it |
|:---:|:---:|
| ![Tags of the iron ingot with a warning](docs/images/tags.png) | ![The script opened at the line](docs/images/script.png) |

## In your colors

Pick a preset, mix a color by red, green and blue, or use a picture of your own. Text and buttons adapt to it.

![The editor in six colors](docs/images/colors.png)

<p align="center"><img src="docs/images/settings.png" width="75%" alt="The settings"></p>

## Installation

1. Install [NeoForge](https://neoforged.net) 21.1 for Minecraft 1.21.1.
2. Put [KubeJS](https://modrinth.com/mod/kubejs) 2101.7 or newer and its library [Rhino](https://modrinth.com/mod/rhino) into `mods`.
3. Add `kubejs-ige-1.21.1-*.jar` from the [releases](../../releases/latest). A server needs it as well as its players.
4. Optional: [JEI](https://modrinth.com/mod/jei), to drag items from it and to hide them in it.

| | |
|---|---|
| **Open** | `F9` or `/ige`, only for operators |
| **Open the recipe of an item** | `Ctrl` + press the mouse wheel, with the item in hand or under the mouse |
| **Save** | `Ctrl` + `S` |
| **Back** | `Esc` or the side button of the mouse |
| **Clear a slot or the search** | right click |
| **Clear all slots** | `Shift` + right click |
| **Clear the slots with the same item** | `Shift` + `Ctrl` + right click |

Everything else is in the [guide](docs/GUIDE.md). The editor speaks English and Czech.

## The script

All changes are in `kubejs/server_scripts/kubejs_ige.js`, one readable statement for each. The script works without this
mod too, so a finished pack does not have to ship the editor.

```js
ServerEvents.recipes(event => {
  // Also recipes that other scripts added can be removed
  event.addedRecipes.forEach(r => event.originalRecipes.put(r.serializeChanges().getOrCreateId(), r))
  event.remove({ id: 'minecraft:tnt' })
  event.custom({
    "type": "minecraft:crafting_shapeless",
    "ingredients": [
      {
        "item": "minecraft:paper"
      },
      {
        "item": "minecraft:string"
      }
    ],
    "result": {
      "id": "minecraft:name_tag",
      "count": 1
    }
  }).id('kubejs:name_tag')
})
```

## Known limits

- Tested in single player and on a server, with a pack that has 200 types of recipes. All but one were saved the same as they were loaded; the
  exception is the athanor of Neo Vitae, whose recipes without a chance output KubeJS refuses.
- Recipes that a mod adds after KubeJS, as the singularities of Avaritia, stay as they are. The editor says so after Apply.
- Recipes that are only code, as the dyeing of armor, can be disabled but not edited.
- Of what is kept outside of recipes, only the drops of mobs and the data models of Hostile Neural Networks can be edited.
- What a mod drops by its code and not by the loot table of the mob, such as the star of the wither, is not shown and stays.

## Building

Needs Java 21. Put `thaumcraft-*.jar` (the 1.21.1 port of Thaumcraft 6.1, not part of this repository) into `libs/`, then
`./gradlew build`. The game test is `./gradlew runGameTestServer`
(Thaumcraft, KubeJS and Rhino have to be in `run/mods/`).

`tools/icons.py` draws `textures/gui/icons.png` (needs Pillow).

## License

All rights reserved.
