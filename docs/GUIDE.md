# KubeJS IGE: the guide

In-game editor of the recipes of all mods. It edits, adds and disables them and writes a [KubeJS](https://kubejs.com) script.
For Minecraft 1.21.1 on NeoForge; needs KubeJS with Rhino. JEI is optional, and so is Thaumcraft 6.1 (the 1.21.1 port).

- **Open:** `F9` or `/ige`. Only for operators, as `/reload` is.
- **From an item:** hold an item and press the mouse wheel with `Ctrl` to open its recipe at once. In an inventory and in
  JEI it takes the item under the mouse. When more recipes make the item, a window asks which one. With an empty hand
  the game keeps the keys for copying a block. They can be changed in the controls of the game, under *KubeJS IGE*.
- **List:** the mods are on the left, a click shows the types of one. The search takes the name or the result of a recipe,
  and `@mod` for a mod. *Changed* lists all that the script does.
- **Recipes:** a click opens one. The buttons on its card export it, copy it, or disable, restore or delete it.
- **Export** writes the recipe to `kubejsige/export/<mod>/recipe/<name>.json` in the folder of the game. A folder `<mod>`
  from there works in `kubejs/data` or in the `data` of a datapack.
- **Hiding:** the crossed eye on a card hides the item in JEI. *Hidden in JEI* lists the hidden items, shows them again and
  hides others, also those without a recipe. All variants of an item are hidden together. It needs Apply, as recipes do.
- **Tags:** the label on a card opens the tags of its item: add one, also a new one, change it for another or take it away.
  Where the item is a block, a switch goes to the tags of the block. *Changed tags* lists the items and blocks with
  changes and opens any other, also blocks without an item, as water or a torch on a wall.
- **Warnings:** a triangle marks a change of a tag that another script takes back, and names the file and the line. What
  another script adds again is known at once, everything else after Apply, when the change is compared with the game. A
  name that a script puts together from parts may not be found; then the triangle says only that the change has no effect.
  On a recipe it means that the game does not have the change: KubeJS refused it, or a mod adds the recipe after KubeJS,
  as Avaritia does with its singularities.
- **Scripts:** the sheet at the top shows all scripts of KubeJS, only to read. A click on a triangle opens the script at
  the line.
- **Export of all that is off:** the arrow at the top writes the disabled recipes and the hidden items, sorted by mods, to
  `kubejsige/export/disabled_and_hidden.json`. It holds what this editor did, not what other scripts did.
- **Settings** (the gear): what the window of the editor is painted with: the dark default, a color of your own by
  red, green and blue or as `#RRGGBB`, a gradient, or a picture (PNG, JPG, BMP, GIF) from `kubejsige/backgrounds`.
  Text and buttons follow the color, so that they can be read. The window can let the world through.
  *Hide in JEI when a recipe is disabled* is off by default, *Leave disabled items out of the overview* is on: disabled
  recipes are then only under *Changed*.
- **Slots:** a click chooses an item, a tag or a fluid, Shift + click there adds one more possible ingredient where the
  recipe allows it. Right click clears, with Shift all slots of the grid, with Shift + Ctrl those with the same item; the
  result stays. Items and fluids can be dragged from JEI, and in a shaped recipe an ingredient can
  be drawn over more slots.
  A recipe where the order does not matter has no places to save, so it opens with its items in a row.
- **Shaped or shapeless:** the corner of the table switches a recipe of the crafting table, the arcane workbench or a table
  of Avaritia from one to the other. The items stay in their slots.
- **What to build:** recipes made by a structure show it in space: the infusion altar of Thaumcraft, fusion crafting of
  Draconic Evolution, the altar of Neo Vitae by its tier, the pyre and the grove of Roots, the smeltery of Tinkers and the
  void miner of Envirotech. It follows the changes of the recipe. Drag turns it, a click enlarges it, the wheel comes closer.
- **Few choices**, as the tech level of fusion crafting, open right under their field. Longer lists have a window that searches.
- **Searching:** the right button empties the field.
- **Numbers:** type them, use the buttons or, once the field is chosen, the wheel. Shift steps by ten.
- **Side buttons of the mouse:** back closes a window or a recipe, as Esc does, and in the list shows the type before.
  Forward takes that back, up to opening the last recipe again.
- **Keys:** Ctrl + S saves, Esc goes back. In the list the arrows move, Enter opens and Delete disables or takes back.
- **Apply** loads the script as `/reload` does. Until then changes are only saved.

## Types of recipes

Crafting, furnaces, stonecutter, smithing and the types of Thaumcraft have a layout of their own, with aspects, crystals
and research. All other types are laid out by what is in their JSON: items, tags and fluids get slots, the rest gets
fields. The other recipes of the type tell which fields can be added, which may be removed and what can be written in
them. A new recipe of such a type starts as a copy of another one. Whatever does not fit can be edited as JSON.

The tables of Avaritia show their whole grid: 3×3 Sculk, 5×5 Nether, 7×7 End and 9×9 Extreme. The slots grow with
the window. The corner of the table chooses which of them makes the recipe; a smaller one can be chosen once the recipe fits in it. A small pattern lies in the middle, as in
JEI, and empty edges are left out of the script. A new recipe starts with an empty Extreme Crafting Table. Patterns
bigger than 3×3 of other mods get the 9×9 grid too.

The data models of Hostile Neural Networks are files of a datapack and no recipes, but the editor treats them as such.
They are under the mod, one for each mob: what the loot fabricator makes, what the simulation gives and takes, and the
data for each tier. `Ctrl` and the wheel open the model that is in the hand, or that makes the item. *New model* asks for a mob
that has no model yet and fills in the rest as most models of the mod have it; only the loot is missing. The game then
treats it as any other: use a model framework on the mob. A mob can have only one model, so a copy needs another mob.
Models of blocks are not in the editor.

*Display* shows the mob as it will be in a slot, with sliders for its size and its place. *Fit into the slot* sets them so
that nothing of the mob is over the edges, also in the hand. New models of big mobs start that way.

Loot of mods that are not there has no slot, and stays in the file. A placed
fabricator remembers the number of the chosen loot, so add new loot at the end, or choose again in the fabricator.

A color written as `#RRGGBB` has sliders for red, green and blue, in recipes of all mods.

Recipes that are only code, as the dyeing of armor, have nothing to edit, but they can be disabled.

## Drops of mobs

*Mob drops* lists all mobs with what they drop, also those that drop nothing. Search finds a mob by its name or by a drop. `Ctrl` and the wheel on a
spawn egg open the drops of that mob.

- Each card is one drop. *Count* is a range: one number in it is chosen, and 0 or less is nothing. *Looting +* adds up to that many for each level.
- *Chance %* is how often the card drops at all, and *Looting + %* is what each level adds to it.
- *Or something else* makes the card choose one of more items. *Weight* tells how often it is which, with the share beside it. *Rolls* is how many
  times the card chooses.
- What has no field, such as *Cooked when on fire*, is named under the drop. The mouse over it shows its JSON, and the cross takes it away.
- *Disable* makes a mob drop nothing, and *Restore* gives it its former drops back.

Some tables are for only some of a mob, as the wool of a white sheep. Equipment, experience, and what a mod drops by its code are not in these tables,
so they are not shown and stay as they are.

## The script

Everything is in `kubejs/server_scripts/kubejs_ige.js`, one readable statement for each recipe, which works without this
mod too. The mod reads the file again, so put scripts of your own into other files. If the file was changed by hand in
a way that would be lost, the mod says so and leaves it alone.
