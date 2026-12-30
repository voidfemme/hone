# Hone: Bauhaus principles

Everything in Hone's interface follows one rule: every shape, colour and position does a job, and each job gets exactly one shape or colour. This is what the Dessau Bauhaus (1925 to 1932) meant by form following function. It is a discipline of construction, not a retro style.

This file says what things mean and how they are made. It says nothing about where anything goes or how it is reached. That is the designer's work.

## The principles

- **Form follows function.** Decide what a thing does first, and let its shape, place and motion come from that. Nothing is there to look like the Bauhaus.
- **Elementary form.** The workshops built everything from the circle, the square and the triangle, plus the bar and the point of Kandinsky's *Point and Line to Plane* (1926). Hone's own emblem, the apparatus, is made of exactly these: two bars, a circle and a triangle. The interface is built from the same five parts, and each part has one meaning.
- **Functional colour.** Bauhaus print used black and white plus primary colour, in flat fields with no gradients. Colour marked function, as in Bayer's and Moholy-Nagy's work, where red is the one thing to look at. In Hone, red means the active, current thing. Blue means a way to somewhere else. Yellow marks material you have selected.
- **Kleinschreibung.** From 1925 the Bauhaus printed in lowercase only. Herbert Bayer argued that one alphabet is enough, since we don't speak in capitals. Hone's interface labels are lowercase, set in a geometric sans in the line of Futura (Renner, 1927) and Bayer's universal alphabet.
- **Typophoto and the rule.** Moholy-Nagy and Joost Schmidt organised pages with heavy rules, bars and squares, not boxes or frames. Hone separates and groups with rules and bars, never with rounded cards.
- **Asymmetric balance on a grid.** Compositions are anchored to a strict module but balanced off-centre.
- **Material honesty, no ornament.** No shadows, gradients, translucent glass, paper grain, ripples or rounded softness. A surface is a flat field, and an edge is a line.

The Bauhaus lives in the **structure**: shapes, rules, type and grid. The colours are only the default theme. A person can recolour everything, and the interface must still read as the same constructed instrument.

## Five forms, five jobs

Once you know the emblem, you can read the whole interface.

| Form | Job | In the emblem |
|---|---|---|
| Square | A key: something you press | the square the emblem folds into |
| Circle | A handle: something you grab and move | the red pivot |
| Triangle | Direction: go, open, point | the nib |
| Bar | Structure: it separates and groups | the two bars |
| Point | Position: where you are | |

A filled circle means you can drag it. Don't use a circle for something that can only be pressed, or a square for something that is dragged.

## Colour by function

Each colour has one job, and the default theme fills those jobs with primaries. A colour is never the only sign: every coloured state also changes shape or fill.

| Role (field of `Theme`) | Job | Default |
|---|---|---|
| ground (`page`, `chrome`) | The sheet everything is printed on | #F3F0E7 off-white |
| black (`text`, `ink`) | Structure, type and your writing | #141414 |
| red (`accent`) | The active or current thing. Usually one red in each region of the screen | #D4281C |
| blue (`link`) | A way to somewhere else | #1E4FA3 |
| yellow (`selection`) | Material you have marked | #F5C518 at 45% |
| grey (`labels`) | Recognised words shown over ink, and secondary text | #6E6A60 |

On a red field, whatever is drawn on it takes whichever of ground or black contrasts more. This keeps everything legible under any theme.

## Type

- **Jost**, a free Futura revival (SIL Open Font License, bundled), for all interface text. It is a variable font, so one file gives every weight.
- **Lowercase** for the interface's own words. Help sentences, document titles and anything the person wrote keep their capitals. Both settings can be switched off.
- **Scale:** 13, 15, 20 and 28 sp.
- Numbers in readouts are monospace, like the scale on an instrument.

## Grid and rules

- The module is 8 dp. A key is at least 48 dp on a side. Spacing comes in 8, 16 and 24 dp.
- A **rule** weight sets every structural line: 2 dp by default, and the person can change it. Heavy lines are twice that.
- Corners are square. The person can turn rounding up if they want softness back.
- Surfaces are opaque and flat. There is no elevation.

## How parts are made

- **Key:** flat, square, lowercase. Pressed, it inverts to a black field. Active, it is a red field.
- **On and off:** a square that is empty when off and filled red when on.
- **Range:** a black line, a heavier black line for the part covered, and a red circle as the handle.
- **Text field:** a heavy underline, with no box.

## Icons

Icons are constructed from the five forms on a 24-unit grid, with a 2-unit stroke and square ends. They are not drawings of objects: no pens, magnifying glasses, folders or bins. Two things that do different jobs must not look alike.

## Motion

Motion is mechanical and says something: what moved, where it went, what it is attached to. Parts slide and turn like parts of one linkage. Moves are short (about 120 to 160 ms) with no bounce, no overshoot, and nothing moves on its own but a drawing that was told to follow the time, which ticks and never sweeps. The apparatus keeps its own timing. Respect Android's setting for turning animations off.

## When something can't be done

It is shown where it was asked for, with the same five forms, and then it is over (`Refusals`, voidfemme, 12/29).

- **The end of the way** (nothing left to undo, the last page): the key goes a little the way it was pushed and meets a black bar. It is no mistake, so nothing turns red.
- **Wrong**: what refused goes red, at once, and fades. What was typed is struck out, and beside it stands what fits.
- **Not yet**: red the same way, then a blue triangle goes from there to what is missing and a blue frame closes on it.
- **Failed**: the sentence itself goes red, and stays longer.

Red is what didn't work, blue is the way on. The glow is a flat wash that fades: nothing is blurred, and nothing shakes.

## A check for any screen

1. Can you say what job each shape does? If a shape has no job, remove it.
2. Does any job have two shapes, or any shape two jobs?
3. Is there one red thing to look at?
4. Take the colour away. Is every state still readable?
5. Is anything rounded, shaded, faded or floating? Why?
6. Is the document the largest and quietest thing on the screen?
