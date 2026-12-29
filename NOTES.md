# Developer notes

## Not yet checked in game

- Which two ent trail flowers count as a pair; it takes any two within 10 tiles.
- The meaning of the totem varbits, taken from other plugins' source.
- The product names in the fletching dialog.
- Which objects count as the two banks.
- The basket count after Fill and Empty, and whether the guide has you empty it early enough to build.

## Bug reports

The **Debug logging** setting writes `VALE` lines to `.runelite/plugin-data/vale-master/debug.log`, and running the client with `--debug` puts them in the client log: your position, clicks, item changes, totem varbits and each step the plugin chose.
