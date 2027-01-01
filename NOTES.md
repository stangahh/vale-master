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

## Bug reports

The **Debug logging** setting writes `VALE` lines to `.runelite/plugin-data/vale-master/debug.log`, and running the client with `--debug` puts them in the client log: your position, clicks, item changes, totem varbits and each step the plugin chose.
