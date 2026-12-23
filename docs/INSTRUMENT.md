# The apparatus and pivots: a review, and experiments

From reading the code and running its tests, not from holding it. Nothing in the instrument's own files has been changed for an experiment. Built so far: reading and keeping construction (below), off until it is turned on.

## What is strong
- **One rule of the hand.** Finger moves, pen draws. It needs no tool switching and should stay untouched.
- **Two real joints.** Tip to tip makes smooth curves; tip on dot makes gears. A third thing, the string, comes from folding the last arrow. Few parts, many results: that is where a high ceiling comes from.
- **The machine answers.** Detents, clicks, and a pitch that follows a pivot's speed tell the hand what happened.
- **The gear chain is a deep idea.** Turning arms added end to end is exactly how a Fourier series draws a curve. With enough arms a chain can approach any closed curve.

## Where the hand can be surprised
| Now | Why it matters | Experiment |
|---|---|---|
| Tapping the dot with parts out folds it **and sends it to the middle of the page** | you lose the spot you were working on | fold where it stands |
| The same tap means "put away" or "become the cursor", depending on what is out | one action, two results | leave the tap; show which comes next with a small sign beside the dot |
| The first 10 dp of a triangle drag decide pull or turn, until you let go | a wrong start means letting go and starting over | let a clear change of direction change it mid-drag |
| Turning clicks at 4, 6 or 12 places, depending on how far the arrow is out | the same turn gives different angles | same clicks at every reach: every 15 degrees, stronger at 30, 45, 60 and 90 |
| Moving or unlinking parts can't be undone; undo covers ink only | trying things is not cheap | undo and redo for the instrument's last moves |

## Where composition stops today
Checked in `PivotChain.kt`:
1. **A chain is a line.** Only one tip can sit on a dot ("Another tip is already on that dot"), so chains can't branch or close.
2. **Results aren't parts.** The curve a chain draws can't be ridden, met or used by another piece.
3. **Meeting or linking, never both**, on one pivot.
4. **The apparatus leads gears only from a circle.** Between two walls its path is a line, and a line can meet a pivot but not drive gears.
5. **Nothing can be kept.** A good chain can't be named, copied or reused.

## The idea that unlocks it: closure
A set of parts composes without limit when **what you build is the same kind of thing as what you built it from**. A pivot is a dot, a tip and a path. So let a whole assembly also be a dot, a tip and a path, and every existing rule applies to it unchanged. Machines of machines follow, with nothing new to learn.

## Experiments, in the order I would build them
Same shapes, same look. Each has its own switch in **tools, experiments**, all off by default.

1. **Fold an assembly into one pivot.** Drag the last triangle back to the first dot and hold it there: the chain folds into a single pivot that draws the whole chain's curve. It goes in the supply beside the plain one, with a name. Pull out as many copies as you like; open it again from its blade (its number is already for typing a speed). *This is the one that turns tools into parts.*
2. **Every curve is a rail.** A tip can meet, and the pen can ride, a drawn line, a construction line, or the curve a chain is about to draw.
3. **Branches.** Several tips may sit on one dot, so one lead drives several arms and several tips draw at once.
4. **Two tips on one point.** Two arms of fixed reach meet at a point that has to be where both reach. This gives true linkages: four-bar, pantograph (copies a drawing larger or smaller), Peaucellier's (turns a circle into an exact straight line). The hardest one: some positions are impossible, and the parts must stop there cleanly.
5. **Straight drives round.** The carriage between two walls turns a gear by the distance it moves, like a rack and pinion. That gives cycloids, sine waves and spirals.
6. **Ink into a machine.** Select a closed curve you drew by hand, and Hone builds the gear chain that draws it. More arms, closer match. The app already works out the Fourier makeup of ink, so this joins two things you have.
7. **Matching reaches.** While you pull a triangle it clicks when its reach equals another circle's, or half or double it. Small, and probably the most useful for daily drafting.

## Looking at construction without making ink
**Built. Turn it on in tools, width, experiments: "read construction".** `Loci.kt` reads the lines out of the instruments and only looks, so no file of theirs changed. `Locus.kt` holds the geometry, `Reading.kt` the layer and the keys.
- A tap on a line within 14 dp reads it: a pivot's circle, the apparatus's circle or track, the line between the calipers' legs, the curve a chain or a string draws, or a kept line. A word right under the finger, and the instruments' own parts, come first.
- What is read is red, with a cross where it meets other construction. Its measures follow the part as it moves. A tap elsewhere, or a pen stroke, ends the reading.
- **measures**: everything about it, in px, mm, cm or in. **keep**, **ink it**; on a kept line also **change** (a circle's radius, a line's length), **hide all** and **take away**.
- It counts where construction meets construction, not where it crosses ink. The gears' speed rings can't be read.
- Kept lines hold still on the page and undo like anything else. The chapters out of Euclid count only ink, so a kept line never does a step.

As first planned:
- Every circle, track, gear curve, string and caliper line can be **touched with a finger to read it**: radius, length round, angle, centre, and where it crosses others. Nothing is drawn.
- From that reading: **keep** leaves it as a construction line; **ink it** turns it into real ink, exactly.
- Construction lines are thin, grey and dashed, so they don't rely on colour. They sit on their own layer, are saved with the page, and instruments settle on them. They are hidden in one press, and are left out of exports, search and handwriting reading.
- They are stored as what they are (a circle with a centre and radius), not as a trail of points, so they stay exact and can be adjusted later.

## How the switch keeps the original safe
The classes involved are closed to extension, and the originals must not be edited. So the experiments are a **separate copy** in new files. The page uses the original unless an experiment is on. With every experiment off, the copy must pass the same recorded touches and pictures as the original. If you like an experiment, you decide whether it ever moves into the original.
