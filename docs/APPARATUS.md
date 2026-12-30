# The apparatus and the pivots

What they are, what they do, and every state they can be in. This is a description of the code as it is. **None of it is yours to change.** Your interface gives them a place, listens to them, and stays out of their way.

Distances are in dp. "Finger" means finger or mouse unless said otherwise.

> **In Hone Next the apparatus is never the text cursor.** `HonePage` sets `instrumentOnly`, and the cursor is `LooseCursor`. Everything below about cursor mode (CURSOR) describes what the layer can still do by itself, which the recordings check. With `staysOpen` on, a tap on the red dot only slides the legs and the arrow in.

> **With the experiments on** (voidfemme, 12/29; each has a switch, see `DONE.md`), some of what follows is different. The pivots, and the apparatus while no foot is on a wall, are pins in the page: they move with it, also out of sight, where a red triangle at the edge points to them. The apparatus can take any pivot's place in a chain, its red dot included. There are two apparatuses. A joint is carried by itself while every other stays pinned, and an arm carries the whole chain. An ellipse can meet a pivot's tip, and the second of two linked arrows can meet another curve. An arrow's tip pulled off any joint comes off it. A tap on a lone pivot's red dot sets it back as it came out, and the pen never carries a dot. A foot on a wall takes no joint apart: the arrows give. Open calipers are a ruler on no wall, a leg takes the other along while the dot is in the middle, and each half of the line says how long it is. A triangle let go close to its dot turns inside out, for circles as small as wanted. The arrow rests on the line between the red tips, on a wall too, clicks as it comes back there, and rules that line under the pen. A pen on a red tip marks the page. Every gesture can be given something else to do on the gesture map, in settings. Holding a pivot's arrow and sliding away tips its triangle, and its circle becomes a spiral. With the switches off, everything is as written here.

## The apparatus

One drawing instrument that is also the text cursor. Parts:

- **Two bars**, upright, side by side. Pulled out sideways they are the legs of a pair of calipers.
- **The red dot** between them: the pivot, and the main handle.
- **The triangle** below the dot, pointing down. Its tip is a drawing point.

Folded, it reads as an H. Flat colour, sharp edges, no shadows, no bounce. It is a linkage: every part moves with the others, the triangle always keeps a small gap from the bars, and nothing leaves the page.

**The rule of the hand: a finger on a part moves it. A pen on a part draws with it.** A pen never moves the bars. A pen on a bar writes on the page below.

### Its states

The engine's names (`Mode`) are in brackets.

**Folded (A).** In storage; or parked on the page, which Hone Next never does (it turns on `engine.staysOpen`). Only the red dot picks it up. Dragging the dot out of storage unfolds it as it goes. A finger tap on the folded body (not the dot) is reported to you (`foldedTapped`).

**Open and free, legs closed (B).**
- Drag the red dot: carry the whole thing.
- Drag a bar sideways: that leg slides out.
- Finger on the triangle, pulling away from the dot: the triangle slides out, and stops where its circle would go through a place on the page (see Settling). Pulling round the dot: everything turns, in steps (4 to a turn, 6 once the triangle is out 60, 12 once it is out 130). The first 10 dp of the drag decide which, and it stays that until the finger lifts.
- Pen on the triangle: turns smoothly at a fixed reach, and the tip draws an arc round the dot.
- Carried with the triangle in, the dot settles on a crossing or a line's end within 9, and opens into a ring to show it.

**Compass (B or B.1, with the triangle pulled out).** The dot becomes a hollow red ring, so you can see what is under it.
- Pen on the triangle (legs closed): draws a circle round the ring.
- Pen on the ring: carries everything and draws under itself, while the triangle's tip draws the same line again beside it. Two lines, one drawing.
- The ring settles on drawn lines under it: a crossing first, then a line's end, then a circle's middle, then the line.
- A finger holding the dot still while a pen or another finger turns the triangle: a compass turn round a held needle.

**Calipers (B.1): at least one leg out 12 or more, neither on an edge.** Red tips slide out under the legs, with a thin measuring line and a reading along it, like `412 px · 10.9 cm · 4.29 in`.
- Drag either leg, or slide along the measuring line, to set the width.
- The tips settle on lines, crossings, ends and picture edges within 8 (the setting `caliper-snap`), and on the centre and widest points of a selected curve.
- A finger on the triangle turns the whole assembly. The thin line settles through a place on the page within 9 and 5 degrees.
- A pen on the dot slides it along the bars without drawing.
- A finger tap on the reading is reported to you (`readingTapped`). `HonePage.setCaliperWidth("5 cm")` opens the legs to an exact width, from any state.
- A picture can be put just under the legs, as wide as they read (`pasteUnderLegs`, `pickUnderLegs`, `canPutUnderLegs`).

**One leg on the page's edge (C).** Pull a leg out until it meets the edge and it lies flat against it and holds.
- The dot can only swing round that leg's foot. A pen on the dot draws the arc.
- The triangle is locked, pointing up the bars.
- Pull the leg, or the thin line between it and the dot, toward the middle by the distance in `wall-pull` to let go.

**Both legs on opposite edges (D).** The dot becomes a carriage on a straight track between the two feet.
- A pen on the dot rules a straight line. A finger slides it without drawing. Either way it stops on places along the track.
- The triangle is free to turn and slide out. A pen on it draws an arc.

**Text cursor (CURSOR).** The triangle drops below, the bars close into one thin bar, the dot rides to the top, and it all shrinks to the height of the text.
- Drag it to move the caret. A loupe shows the place.
- Drag its foot up or down to change the letter size on the page, or the text size in a field.
- Held still, it tells you (`cursorHeld`).
- With text selected it comes apart into two halves, one at each end. Each has a red dot to drag.
- It is the cursor of **every** `EditText` in the same window, by itself. When a field takes focus it goes there, and when the field lets go it returns to exactly where it was, in the same pose. A field in a separate window (a system dialog) can't be reached and keeps Android's cursor.
- It blinks at rest (`cursor-blink`).

### Settling, and the switch for it

*Places* are where drawn lines cross, where they end, and the middles of circles. A line counts as soon as it is drawn. Small red points mark every place the thin line, or the compass's circle, goes exactly through.

`HonePage.snapping` (the setting `snapping`) turns everything that settles or steps by itself off or on at once: the ring, the dot, the thin line, the opening, the calipers' tips, the steps as a finger turns the triangle, and the clicks of a pivot's speed ring. Off, each part goes exactly where the hand puts it. Tips still link to tips and dots, and legs still hold the page's edges. It is on at first. Someone in the middle of a drawing will want to change it, and to know which way it is.

### Taps, holds and flicks

| Touch | What happens |
|---|---|
| Tap the red dot, something pulled out or on an edge | everything goes in, and it parks folded in the middle of the page |
| Tap the red dot, nothing pulled out (or folded) | becomes the text cursor |
| Tap the cursor | back to the apparatus, folded, in the middle of the page |
| Hold the red dot still | reported to you (`apparatusHeld`). Nothing else happens |
| Flick the red dot toward storage (1200 dp a second or more, within 35 degrees) | flies home and folds |
| Drag the dot into storage | folds |
| Two fingers on the open apparatus, no leg on an edge | resizes it, from half to four times its stored size |

The red dot's tap is never given another job. When the page has nothing to put a cursor in, `HonePage` says so.

### What it needs from you

- **A storage place**: a square view, `ApparatusLayer.storedSizeDp()` on a side (14% of the screen's short side, 72 to 104). Return it from `Host.storage()`. It can be anywhere, on or off the page, and it can move: the apparatus follows. The apparatus is carried straight across from it to the page, over whatever is between, so a place beside the page works best.
- **Two views as large as the window**, over everything it may cross: `page.pivots`, then `page.apparatus` on top. They take only touches that land on a part. Everything else falls through to what is below.
- **An answer to `cursorAllowed()`**: false while something covers the page.
- **Edges**: the legs rest on the edges of `page.surface`. Where you put those edges is where the walls are, so make them real, visible lines.

## The pivots

Small pieces that draw curves together. Each is a **red dot** (a compass needle) and a **triangle** (its drawing point), with a faint circle showing its reach. There is always another one in the supply.

**On its own**
- Drag from the supply: a new pivot comes out under the finger. Let go before reaching the page and it goes back.
- Drag the dot to carry it. Drag the triangle to swing it and set the reach.
- Pen on the circle: draws along it.
- Carry it back to the supply, or to whatever you return from `Host.pivotReturn()`, to put it away.

**Tip to tip: smooth curves.** Bring one triangle's tip within 9 of another's and they click together, lined up so the circles touch. A short red line marks the meeting. One pen stroke passes from circle to circle at each meeting. A finger tap on the red line undoes it. Carrying a dot keeps every meeting smooth.

**Tip on another's dot: linked.** What a linked chain does depends on its last triangle.
- **Out: gears.** The pen goes round the first circle, every later one turns by itself at its own speed, and the last tip draws. The pen can also pull any later tip. A dashed line shows the curve first. Each later pivot has:
  - a gray ring: drag it to set the speed. It clicks at 1/2, 1, 3/2, 2 and 3
  - a number: a tap is reported to you (`speedTapped`), and `HonePage.setSpeed(p, "5/3")` sets it exactly, from 0.01 to 100, minus for the other way
  - a round arrow: which way it turns. A tap on the dot reverses it
- **Folded into its dot: pins and string.** The dots hold a loop of string. The first pen touch sets its length, and the pen pulled against it draws an ellipse, or an oval with three or more pins. A finger tap on the string loosens it.
- A finger tap on the short red line halfway along an arm unlinks it.
- A pivot is either linked or met tip to tip, never both. It says so if you try.

**With the apparatus.** The apparatus is a pivot too. Its triangle's tip can meet another tip or lead a chain of gears (as a compass, with one leg on an edge, or with both). Its red dot can be the last pin of a string.

A finished line goes into the document as one drawing, undone in one step.

## Sounds

Parts make short, dry sounds as they click, and vibrate where the tablet can. A pivot's pitch follows its speed. Settings: `sound-volume`, `vibration`.

## Settings that belong to them

`cursor-min-height`, `cursor-blink`, `wall-pull`, `caliper-snap`, `snapping`, `flick-home`, `sound-volume`, `vibration`, and `stroke-width` and `draw-ink` for the lines they draw. Offer them. Don't change the defaults.

## Lessons

`hone-core/.../apparatus/tutorial/` holds practice lessons as data: a title, one sentence, and a goal the engine itself checks. `Tutorial` follows a person through them (`frame` each frame, `note` for what only the page sees). How they are shown is yours to design. Don't edit the file. If a sentence doesn't suit where you have put things, show your own wording for that step's id. `StraightLine.kt` beside it is one more lesson of the same kind, which `LessonRun.all` adds.

## Constructions

`tutorial/Chapters.kt` holds constructions out of Euclid's Elements, done with the apparatus on the open document: three equal sides, a line cut in half, a square. `HonePage.startChapter(id)` gives a `Construction`, which says everything there is to show: the step's title and what to do, how far along it is, what went wrong with the last try, the figure as data with the step that draws each part, and what to say at the end. `Host.chapterChanged()` says when to read it again.

- The goals read the circles and lines really on the page. A step is met when its line is there, and undoing a wrong one is fine.
- Steps are done in order. It is picked up where it was left on the same document, and begins fresh on another. `startOver()` sets the old drawing aside: it stays on the page and no longer counts.
- A figure needs room, and the apparatus rests on places in it, so the page must not move or change size while a chapter goes on.
- The words expect settling to be on. If it is off, say so.
- When all the steps are done, offer the next one and doing it over.

**Euclid's words.** While a chapter is on, `Construction.passages` holds what Euclid says about the figure, in our own paraphrase. Each passage is tied to a part of the person's own drawing, where it is on the screen now: a point (its text is the point's letter), a circle, a line, or the whole figure with its points by letter. The words are to **fade in** as the step that brings them is drawn, anchored to those places on the drawing, so that it feels like a historical lesson the person illustrated by accident. They fade out when their line is undone, and stay with the figure when the page scrolls. The letters matter: the text speaks of A, B and AB, and `Passages.names` finds those words in it. How they are set and arranged is yours to design. They should be easy to read, clear of the figure's lines and the apparatus, never take a touch, and never become part of the document.

## Gestures already taken

On or beside a part: tap, drag, hold, flick, two-finger spread, and one finger holding while another turns. Your gestures must not begin on a part of the instrument, and should leave the pen alone: on the page it writes or draws unless the person has chosen otherwise. Finger touches anywhere else on the page are free for you to use. The harness does nothing with them.
