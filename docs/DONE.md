# Done

Each line of `features.txt` that can be reached now, how, and the test that reaches it by touching the real screen. What isn't listed isn't built yet.

| Feature | How | Test |
|---|---|---|
| Write by hand | the pen, with **write** lit | `RailTest.thePenWritesThenDraws` |
| Draw freely | the pen, with **draw** lit | `RailTest.thePenWritesThenDraws` |
| Draw for a moment without leaving writing | hold **draw**; or press it twice for one drawing | `RailTest.drawHeldDrawsOnlyWhileHeld`, `drawTwiceDrawsOnce` |
| Undo (and redo) | **undo**, **redo**; pull either toward the page to run through changes; two-finger tap | `RailTest.undoAndRedo`, `undoPulledRunsBackAndForthAndEndsWhereItBegan`, `PageTouchTest.twoFingersTapToUndoAndSpreadForLetterSize` |
| Select words and drawings, one or many | hold a word, then drag; or **select** and the pen round them, across them, or on one | `PageTouchTest.aFingerPutsTheCursorSelectsAndMoves`, `thePenSelects` |
| Move the selection | drag it with a finger | `PageTouchTest.aFingerPutsTheCursorSelectsAndMoves` |
| Change the ink of a word: take strokes out, add strokes | **erase** (or the pen's button) over it; write on it to add | `EraserTest.aWordKeepsTheRestAndIsReadAgain`, `LateMarksTest` |
| Letter size | two fingers apart or together | `PageTouchTest.twoFingersTapToUndoAndSpreadForLetterSize` |
| Hold the page still, or let touch move it | settings, **hold page** | `SettingsDrawerTest.palmAndHoldingThePage`, `PageTouchTest.aFingerScrollsUnlessThePageIsHeld` |
| Day or night colours | settings, **day / night** | `DrawerTest.aPullLandsOnAKey` |
| Theme: every colour, paper texture, grain, line weight, typeface and lowercase words | settings, theme | `SettingsDrawerTest.everyPartOfTheThemeCanBeSet` |
| Words glide into place when the page changes (on or off) | settings, fit to you | `SettingsDrawerTest.switchesRangesAndFigures` |
| Sound volume and vibration of the apparatus and pivots | settings, fit to you | `SettingsDrawerTest.switchesRangesAndFigures` |
| Palm rejection, and how large a touch counts as a palm | settings, palm | `SettingsDrawerTest.palmAndHoldingThePage` |
| Choose how ink is rendered | settings, machine | `SettingsDrawerTest.theMachine` |
| Cache size in memory and on storage, and whether to keep a cache | settings, machine | `SettingsDrawerTest.theMachine` |
| Compress stored files (on or off) | settings, machine | `SettingsDrawerTest.theMachine` |
| Thin out old checkpoints (on or off) | settings, machine | `SettingsDrawerTest.theMachine` |
| Mark a moment as slow, and keep or delete timing logs | settings, machine | `SettingsDrawerTest.theMachine` |
| Go to the previous or next document | map, here, **previous**, **next**; Ctrl+Page Up, Ctrl+Page Down | `MapTest.pinAndTheOpeningPage`, `keysOnAKeyboard` |
| Go back to where you were before following a link | map, **back** | `MapTest.youWalkIt` |
| Go to the opening document | map, **index** | `MapTest.findNewAndIndex` |
| Create a document | map, **new** | `MapTest.findNewAndIndex` |
| Search all documents by title, tag or word | map, **find**; Ctrl+O | `MapTest.findNewAndIndex` |
| Pin a document | map, here, **pin** | `MapTest.pinAndTheOpeningPage` |
| Choose the document the app opens on | map, here, **opening page**, and start on it or where you left off | `MapTest.pinAndTheOpeningPage` |
| Delete a document | map, here, **delete**; kept 30 days under **loose** | `MapTest.deletedAndPutBack` |
| List every document that links to this one | map, **here** | `MapTest.youWalkIt`, `aDrawingsLinkCounts` |
| Notes about what changed in Hone | map, here, **what changed in hone** | `MapTest.whatChanged` |

Left- or right-handed: settings, **right hand / left hand** (`SettingsDrawerTest.theHandMovesTheRail`).

The eraser: **erase**, held or lit, or the pen's own button with any key lit. Only the ink under it goes; one rub is one undo; locked layers and pictures are left (`EraserTest`).

The apparatus and the pivots come off the rail and go back to it (`RailTest.theInstrumentComesOffTheRailAndGoesBack`).

## Not checked
- Anything on the real tablet: how it feels, how smooth it is, and whether a finger can hold a key while the pen is down.

## Fixed: late dots and crosses
- A dot put over a word already on the page joins it from as high as an i's dot goes (1.4 letters; it was 0.4, so most became items of their own). Tested by pen in `LateMarksTest`: heights, writing sizes, a whole line marked afterwards, and between two lines.
- While the text cursor stands by a word, the pen over that word writes on it; a finger still moves and taps the cursor. Done through the layer's own `penIsPivots` question, so `ApparatusLayer.kt` is as it was. Drag the cursor with a finger there: a pen that starts over a word writes.
