# Developer notes

## Not yet checked in game

- Which two ent trail flowers count as a pair; it takes any two within 10 tiles.
- The meaning of the totem varbits, taken from other plugins' source.
- The product names in the fletching dialog.
- Which objects count as the two banks.
- The basket count after Fill and Empty, and whether the guide has you empty it early enough to build.

## Changing what the guide says

Every step shows in several places, and a change tends to reach only some of them. Stringing was named while running but not at the totem, and the wielded knife was asked for at the bank but not warned about afterwards. After any change, walk each `Planner.Action` with each `Planner.Cue`, at the site and away from it, and check:

- the panel headline, detail and warning (`PanelOverlay`)
- the highlighted items (`updateUseItems`, `ItemHighlightOverlay`)
- the outlined objects and labels (`SceneOverlay`) and dialog options (`DialogOverlay`)
- the bank loadout and what to withdraw (`updateLoadout`)

## Keeping the guide steady

Nothing on screen should blink. A cue swap and a sudden trip to the bank each wait one tick, flowers are named only once their walk is measured, the route line and its teleports stay until a whole new route arrives, the line only moves forward, and an open bank tab keeps its shape while things are taken out. `SteadyTest` covers these.

## Decorations

A totem takes every decoration of the kind that comes first in the bag, then the next kind, not slot by slot. Seen in game: staff, shield, staff, shield with more staffs below gave four staffs. `Planner.decorationOrder` is the one place that says so, for the stringing count and the icon.

## Marks

An item is filled when a left click does what the step needs and only outlined when it takes the right-click menu. The left click is read from the menu under the mouse (`PostMenuSort`), never changed, and is forgotten at restart.

## Game and RuneLite updates

`GamevalLockTest` compares every gameval constant the plugin uses, and its in-game name, with `src/test/resources/gameval.lock`. After a failure, check the listed items in game, then run `./gradlew test -PupdateGamevalLock`. Run it too when you start or stop using a constant.

The daily CI run also builds against the next RuneLite release (`-Puse.snapshot`) and fails if the Hub has disabled the plugin. A failed daily run opens an issue.

## Bug reports

The **Debug logging** setting writes `VALE` lines to `.runelite/plugin-data/vale-master/debug.log`, and running the client with `--debug` puts them in the client log: your position, clicks, item changes, totem varbits and each step the plugin chose.

## Reimagined World Map

Used when chosen under Directions, or when Shortest Path is off. Both plugins hear the same messages, so the message also tells Shortest Path to draw nothing. It follows Shortest Path's `path` message with a `target`, draws the route itself and answers no `query`, so there is no line, teleport or shortcut to read. `guideMap` sends each new stop (the totem, or every bank) and `clear` on leaving. Flowers are only outlined, and text must not assume the way is walked.
