# Hone

This was the hone-next project. Since 29 December 2026 it is Hone's `main`. The first version is the `legacy` branch: abandoned, kept to look back at.

Read `docs/BRIEF.md` first. In short:

- The apparatus and the pivots are finished. Since 22 December 2026 `hone-core/.../core/apparatus/`, `ApparatusLayer.kt`, `PivotLayer.kt`, `WetInk.kt` and `Feel.kt` may be edited, but only where an experiment needs a place to connect. Experiments live in new files, behind a switch; with every switch off, `ApparatusLayer` and `PivotLayer` by themselves do just what they did, which is what the recordings check. The switches start on (`Trial.starts`), except **show what a tap does**.
- Out of its tray the apparatus is never folded: `HonePage` turns on `engine.staysOpen`.
- The apparatus and the cursor are two separate things, everywhere, with no switch for it. `HonePage` turns on `instrumentOnly`, so the apparatus never becomes a cursor. `LooseCursor` is the cursor, on the page (`PageSpot`) and in every text field (`FieldSpot`), and looks as it was picked.
- What is on or off, or one of two, is a split key (`SplitKey`, `SwitchRow`): both choices in a block, the current one filled, on in red. A whole key is red only while what it opens is out or it is what the pen does.
- Never edit the tests that guard them: `hone-core/src/test/.../core/apparatus/`, `InstrumentUnchangedTest.kt`, its `Places.kt` or `hone/src/test/resources/instrument/`. If they fail, undo what you did.
- Work on `main`. Don't take anything from `legacy` unless asked to.
- This repo is public. Nothing personal goes in it: no real handwriting or notes, no names, no paths of someone's computer, no keys. The owner is voidfemme, in comments too.
- Finish each part, with tests that go through the interface, before starting the next.
- The app id is `dev.voidfemme.hone.next`, for development. `dev.voidfemme.hone` will be the public release. Never uninstall either on the tablet.
- Give exact commands. Never suggest `git clean -fd`.
