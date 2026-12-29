# Vale Master

A step-by-step guide for the Vale Totems minigame. It packs your bank loadout, tells you what to do next and highlights where to do it. It only highlights and suggests: every action is yours.

## Install

Open **Plugin Hub** in RuneLite, search for **Vale Master**, and click **Install**. For directions on the ground and map, also install **Shortest Path**.

## Getting started

Go to the Auburn Valley and open your bank. Vale Master lays out what to wear and what to carry, then the guide panel takes you through each step. It needs the core **Bank Tags** plugin, and works only in the valley.

## What it does

- **Loadout**: the best logs you can use, ready-made decorations, knife, log basket, Pendant of Ates, Quetzal whistle and the best outfit you own. The button in the bank's title bar turns the filtered view off.
- **Next step**: bank, build, carve with the right spirits, fletch, decorate or collect offerings.
- **Fletch while you move**: it tells you to click ahead first and then fletch, since moving cancels fletching, and how many more you can make without building one totem fewer.
- **Log and forestry baskets**: it tracks what is inside, walks you through filling it and says when to empty it.
- **Bow string spool**: with strings loaded and bows in use, it has you string them on the way.
- **Ent trails**: it routes you through two flowers when the detour is small.
- **Shortest Path**: one line to your next stop. Teleport items are used only when they save at least 30 tiles.
- **Waiting**: with every totem standing, it sends you to the next one due to fall, and says when banking is worth it.
- **Offerings**: shows what is waiting at each site.

## Settings

| Setting | What it does |
| --- | --- |
| **Logs** | Which logs to use. Auto picks the best you have. |
| **Decorations** | Use ready-made ones first then fletch, only ready-made, or only fletch. |
| **Fletch for** | **Fastest XP** makes shields (2 logs each) once you can. **Fewest logs** makes bows or staves (1 log each). |
| **Outfit** | Graceful or Carpenter's. Auto picks by your Agility level. |
| **Shortest Path directions** | Draw the line to your next stop. |
| **Collect offerings at** | How big a pile should be before it suggests collecting. |
| **Ent trail detour** | Most extra tiles the flowers may add. 0 turns them off. |
| **Show offerings** | The offerings panel and pile counts. |
| **Highlight colour** | Colour of the next step. |

## Limitations

- Logs chopped straight into an open basket are not counted until you empty it, or Check a log basket.
- Decorations are not checked against the wood of a totem that is already built.

## Bug reports

Turn on developer mode to write `VALE` lines to the client log: your position, clicks, item changes, totem state and each step the plugin chose.

## Credits

Object and varbit layout learned from [totem-fletching](https://github.com/TheRealGuru/totem-fletching) and [ValeTotems](https://github.com/StolenAxe/ValeTotems). Routes and rates are from the [Old School RuneScape Wiki](https://oldschool.runescape.wiki/w/Vale_Totems/Strategies).
