# Vale Master

Guides you through the Vale Totems minigame, from packing at the bank to each totem on the loop.

## Install

Open **Plugin Hub** in RuneLite, search for **Vale Master** and click **Install**. Two other plugins add to it:

- **Bank Tags** (built into RuneLite): the bank loadout view. Without it, the items are just outlined in your bank. If you turn it on, close and reopen the bank.
- **Shortest Path** or **Reimagined World Map** (Plugin Hub): directions on the ground and map.

## Getting started

Go to the Auburn Valley and open your bank. Take what's outlined, then follow the guide panel.

## Banking

Your bank shows only what you need: gear on the left, inventory on the right. It picks your best usable logs, any ready-made decorations, a knife, log basket, Pendant of Ates, Quetzal whistle and outfit. The button in the bank's title bar turns this view off. Under the gear, it says which logs it picked and why.

A filled item means a left click is enough. An outline alone means right-click it; the option to pick is coloured, as are Build, Decorate, Claim and Bank on the thing you are heading to. When your bag is too full, what to bank is marked in orange.

![The bank laid out as a loadout, with everything to withdraw outlined](docs/bank.png)

## At the totems

- The guide panel says what to do next: build, carve, fletch, decorate or collect offerings.
- When carving, the animals you need are highlighted.
- Between totems it tells you to click ahead and then fletch, because moving cancels fletching. It also counts how many spare decorations you can make without building one totem fewer.
- It tracks what's in your log or forestry basket and tells you when to fill or empty it.
- With a loaded bow string spool, it has you string bows on the way.
- While every totem is standing, it sends you to the next one due to fall.

![The carving menu with the three animals to pick outlined, and the guide panel naming them](docs/carve.png)

![A totem being decorated, with the offerings count on its pile and the knife and logs outlined](docs/totem.png)

## Routes

With **Shortest Path** installed, a single line shows the way to your next stop. It goes through a pair of ent trail flowers when the detour is small, and only uses a teleport item if that gets you there sooner.

**Reimagined World Map** works too. It is best to have only one of the two turned on. With both, pick one under **Directions** in the settings. Reimagined World Map then still shows Shortest Path's route on its map, as a dashed white line, and says so in chat. It gets your next stop and draws the way in its own style. Keep its "Follow other plugins' directions" setting (under "Own route planner") on, and set its "Route planner" to Reimagined World Map. It starts on Shortest Path if you already had that plugin. The route goes from totem to totem. Nearby ent trail flowers are outlined, chosen by straight-line distance, and shortcuts and teleport items are not highlighted by this plugin.

![The route to the next totem going through two numbered ent trail flowers, with a prompt to fletch on the way](docs/route.png)

## Settings

| Setting | What it does |
| --- | --- |
| **Logs** | Which logs to use. Auto picks your best. |
| **Decorations** | Ready-made first and then fletch, only ready-made, or only fletch. |
| **Fletch for** | **Fastest XP** makes shields (2 logs each) once you can. **Fewest logs** makes bows or staves (1 log each). |
| **Outfit** | Graceful or Carpenter's. Auto picks by your Agility level. |
| **Directions** | Which plugin draws the way to your next stop: Shortest Path, Reimagined World Map, or Off. If you only have one of them turned on, that one is used. |
| **Collect offerings at** | How big a pile gets before it suggests collecting. |
| **Ent trail detour** | Most extra tiles the flowers can add to your route. 0 turns them off. |
| **Offerings panel** | Lists what's waiting at each site. |
| **Offerings on piles** | Shows the number on each pile. |
| **Highlight colour** | Colour of the next step. |
| **Debug logging** | Records what you and the plugin did in a file you can attach to a bug report. Off by default. |

## Limitations

- Logs chopped straight into an open basket aren't counted until you empty it, or Check a log basket.
- Decorations aren't checked against the wood of a totem that's already built.

## Bug reports

If something goes wrong, [an issue](https://github.com/stangahh/vale-master/issues) describing what you expected and what happened is a great help.

## Support

Vale Master is free. If it saves you some time, you can [sponsor me](https://github.com/sponsors/stangahh).

## Credits

The way it guides you was inspired by [Harbourmaster](https://github.com/wouterrutgers/harbourmaster).

Object and varbit layout learned from [totem-fletching](https://github.com/TheRealGuru/totem-fletching) and [ValeTotems](https://github.com/StolenAxe/ValeTotems). Routes and rates are from the [Old School RuneScape Wiki](https://oldschool.runescape.wiki/w/Vale_Totems/Strategies).
