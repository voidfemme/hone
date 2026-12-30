# Gestures: findings and choices

How each source was read is marked: **[text]** the paper or page itself (relevant parts), **[abstract]** abstract or search summary only.

## The tablet (measured over adb, read only)
SM-P610, Android 15, 1200 x 2000 px at 240 dpi = 800 x 1333 dp. The panel is about 224 ppi, so 1 dp is 0.17 mm. Gesture navigation is on. Back takes 18 dp at each side, Home 32 dp at the bottom, the status bar 28 dp. Read these zones from the window insets at run time: they change with the person's settings.

## Findings, and the decision each led to
| Finding | Source | Decision |
|---|---|---|
| Thumb targets of 9.2 mm (single) and 9.6 mm (serial) are large enough. Measured one-handed on a small handheld, not a tablet | Parhi, Karlson, Bederson 2006 [text] | 48 dp is only 8.2 mm here. Everyday keys are 56 dp (9.5 mm); 48 dp stays the floor |
| Hand and pen hid up to 47% of a 12 inch display; typical highest values were near 38% | Vogel et al. 2009 [text] | Fixed controls sit on the side away from the writing hand; side can be swapped |
| With a pen, press-and-hold fired by accident in 2.7% of drags | Vogel, Balakrishnan 2010 [text] | No pen holds. A finger hold ends as soon as the finger moves |
| A button under the other hand was the fastest way to switch pen mode; holding the pen still was slow and error-prone | Li et al. 2005 [abstract] | Write, draw, select and erase are keys for the other hand |
| Pen writes, touch manipulates | Hinckley et al. 2010 [abstract] | Same rule as the apparatus: fingers move things, the pen marks |
| Writers plant the hand (39%) or float it (51%) | Annett et al., GI 2014 [text] | Any touch may be a palm: keep the palm guard, and make every finger gesture undoable |
| Pen information greatly reduces unintended touch | Annett et al. 2014, TOCHI [abstract] | Leave the existing palm rules as they are |
| Two-finger tap undoes, three-finger tap redoes | Procreate handbook, Concepts help [text] | Same here, with keys as well |
| Holding the S Pen button erases in Samsung Notes | Samsung support [abstract] | Same here |
| Apps can't opt out of Home; Back can be excluded for at most 200 dp of height | Android gesture navigation docs [abstract] | See "the walls" below |
| Uncommon compound gestures are hard to find and remember | arXiv 1806.06084 [abstract] | Every gesture also has a visible key |
| Performance at dragging falls as delay grows; in lab tests people noticed differences of a few milliseconds while dragging | Jota et al. 2013 [abstract] | Parts follow the finger in the same frame, with no easing |
| Marks made the way the menu is laid out were 3.5 times faster than using the menu, in a field study | Kurtenbach, Buxton 1994 [abstract] | The pull: beginner and expert make the same stroke |
| Players describe Hollow Knight as turning at once with no slide, striking instantly, and cutting a jump short when the button is released | player and critic essays, not the developers [abstract] | Act at once, no drift, and letting go or going back always has an immediate, known result |

## The walls
Pulling a caliper leg off a side wall starts at that wall and moves inward, which is exactly Android's Back swipe. So the page's edges must lie inside the system zones: at least 24 dp from the sides and 32 dp from the bottom, drawn as real lines.

## Gestures chosen (on the page, never starting on a part of the instrument)
| Touch | Does |
|---|---|
| Pen | writes, draws, selects or erases, as the lit key says |
| Pen, tap in a shape with fill lit | fills it; sliding away first calls it off |
| Pen with its button held | erases, only the ink under it |
| One finger, drag | moves the page, unless the page is held still |
| One finger, tap | check box: tick. link: open. elsewhere: cursor there |
| One finger, hold on a word, then drag | selects, then extends |
| One finger, hold on a drawing, then drag | selects it, then every drawing the frame reaches |
| Two fingers, spread | zoom |
| One finger, drag from selected words | moves them |
| Two / three fingers, tap | undo / redo |
| Finger on a name, pull out, slide to a key, let go | does that key; back to the start cancels |
| Finger on undo or redo, pull sideways | runs through changes (if it proves smooth enough) |
| Finger tap on write, draw, select, erase, fill | stays in that mode |
| Finger holding one of those keys | that mode only while held |

Everything on or beside the instrument keeps the meaning in `APPARATUS.md`.

## Not known yet
- Whether this tablet accepts a finger on a key **while** the pen is down. Some reports say Samsung turns touch off near the pen. Tapping a key works either way.
- How any of this feels in the hand.

## Sources
- https://www.microsoft.com/en-us/research/?p=155150 (Parhi)
- https://www.dgp.toronto.edu/~ravin/papers/chi2009_occlusion.pdf
- https://www.dgp.toronto.edu/public_user/ravin/papers/hcijournal2010_peninteraction.pdf
- https://www.microsoft.com/en-us/research/publication/experimental-analysis-mode-switching-techniques-pen-based-user-interfaces/
- https://www.microsoft.com/en-us/research/publication/pen-touch-new-tools/
- https://webdocs.cs.ualberta.ca/%7Ewfb/publications/C-2014-GI-Pen.pdf
- https://sites.ualberta.ca/~wfb/publications/abstract154.html
- https://help.procreate.com/procreate/handbook/interface-gestures/gestures
- https://tophatch.helpshift.com/hc/en/3-concepts/faq/23-gesture-quick-reference
- https://www.samsung.com/us/support/answer/ANS10003634
- https://developer.android.com/guide/navigation/gesturenav
- https://arxiv.org/pdf/1806.06084
- https://researchr.org/publication/JotaNDW13
- https://research.autodesk.com/publications/user-learning-and-performance-with-marking-menus
- https://episodes.ghost.io/hollow-knight-movement-game-lore-embodiment/
- https://itch.io/post/14772591
