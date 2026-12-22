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
| Letter size | two fingers apart or together | `PageTouchTest.twoFingersTapToUndoAndSpreadForLetterSize` |

The apparatus and the pivots come off the rail and go back to it (`RailTest.theInstrumentComesOffTheRailAndGoesBack`).

## Not checked
- Anything on the real tablet: how it feels, how smooth it is, and whether a finger can hold a key while the pen is down.
