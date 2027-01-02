# Design

**Status: the rail was chosen on 22 December 2026 and is built.** `DONE.md` says how each feature is reached and which test proves it. Where the two differ, `DONE.md` is right. What differs from the plan below: Page Up and Page Down scroll, and with Ctrl they go between documents; finding, practice, the graphs and writing large sit in a card at the page's foot, so the page stays in view; lines drawn for a table stay where they were drawn. Built without the draggable carriage: a grip on the page's edge would take touches from the names beside it and from the pen, so an open drawer is shown by its red name instead.

Pictures, to the tablet's scale: `design/1-rail.png`, `design/1-rail-moves.png`, `design/2-calipers.png`, `design/3-compass.png`, `design/4-drafting-map-screens.png` (drawn by `design/draw.py`).

## What you have decided
- It should be as fun to operate as a video game, and as smooth and predictable as Hollow Knight's controls: simple at heart, with a high ceiling. The feel only, none of the mechanics.
- Redo: yes. A new change clears it.
- Deleted documents are kept 30 days in a "deleted" list, to put back or remove for good.
- The eraser takes away only the ink under it, by key or by the pen's button.
- **fill** colours the shape the pen taps in. The outline needn't quite meet.
- Drafting with the instruments comes first, with the feel of a simple notebook. It is a wiki: no home page, no cards, and a map of the links.
- Construction can be inspected without becoming ink.
- Phone and desktop interfaces are wanted too.
- Experiments with the instruments go behind switches; the originals stay.
- A right-handed and a left-handed version, chosen in a setting that is easy to reach. Right-handed first.

## The feel: rules every part obeys
1. **The finger is the clock.** A part under a finger is exactly where the finger puts it, in the same frame. No easing between hand and part.
2. **Speed never changes the result.** What a stroke does depends only on where it began and where it was let go. (The apparatus's flick home is the one exception, and stays.)
3. **Nothing locks you out.** Every movement can be caught, reversed or interrupted. A touch during a movement counts at once; no animation has to finish first.
4. **Cancel is always the same.** Until you let go, go back to where you started and nothing happens.
5. **Places never move.** A key keeps its place and order forever. No menus sorted by recent use, and unusable keys go quiet, not away. This is what lets the hand learn.
6. **Every catch is felt.** A part passing a key ticks; a part arriving clicks, with the instrument's own sounds, volume and vibration setting.
7. **Mistakes are cheap.** One stroke is one undo.

No points, streaks, unlocks or celebrations. No bounce, and nothing moves by itself, except a drawing you told to follow the time: it goes on in steps, a second or a minute at a time. The page stays calm; the play is in the parts around it.

## Low floor, high ceiling: one stroke
**Touch a name, pull it out, slide to a key, let go.** The seven names on the rail and the seven quick keys of every drawer sit in the same seven rows. So a command is always "from this row, out, to that row": 49 of them, each one stroke.

| | What they do |
|---|---|
| First day | press a name, read the drawer, press a key |
| First weeks | pull the name, watch the keys tick past, let go on one |
| Later | the same stroke without looking |

The beginner's movement and the expert's are the same, so using it is the practice. This is the principle of marking menus, where experts' marks were 3.5 times faster than using the menu in a field study (Kurtenbach and Buxton 1994, read as a summary).

The same few verbs work everywhere: **press** does it, **hold** does it only while held, **pull** brings out what is attached. They combine: hold erase with one hand while the other rubs; pull undo sideways to run back through changes, tick by tick, and slide the other way to come forward again.

## A notebook for drafting
At rest it is a page, the instruments and nothing else asking for attention. Drafting comes first in how it is arranged:
- **tools** is the first name on the rail, next to the instruments' own home.
- When an instrument is out, the blade shows what it measures, with **keep**, **ink it**, **match** and **fold up**. It can be slid away.
- Touching any construction with a finger reads it, without making ink. Construction lines are thin grey dashes; ink is solid. See `INSTRUMENT.md`.
- While an instrument is in hand, nothing opens, slides or scrolls by itself.

## A wiki, not a shelf
There is no home page and no cards. Hone opens on a page: the one you were on, or the opening page if you choose one. You get around by links.
- **Make a page by linking.** Select words, press **link**, and the page they name exists. Deleting a page shows which links would lead nowhere.
- **map** replaces a list of documents. It shows this page in the middle, what links here on one side and where it leads on the other, with one more step fainter. Press a page and it slides to the middle: you walk the notebook.
- **Pages stay where they are.** The same page always lies in the same direction from its neighbours, and nothing drifts, so places can be learned. Moves can be dragged and are kept.
- **Whole map** zooms out to everything. Users of a similar app report that such full graphs get too crowded to use, so the near map comes first and this is for overview.
- **Loose pages** lists what nothing links to, so nothing gets lost.
- **find** searches title, tag and words from the same drawer. Results are plain lines of text.

The seven quick keys of **map**: here, back, find, new, index, whole, loose.

Since 28 December 2026 a line over the page has the places most often gone to, each with the name of its page: **back to**, **opening page** and **nearest hub**. The open page's own name is there too: pressed, the line becomes a field to change it. A hub is among the tenth of all pages with the most links out, and has three or more; the nearest is the fewest links away, followed either way. The line is over the page and not on the rail because the rail is full when the tablet is sideways, and places never move.

One fault found on the way: links placed on **drawings** are saved and work, but `DocBriefs` collects links from words only, so "what links here" misses them. I will fix that, with a test, when the map is built.

## Phone and desktop
See `PLATFORMS.md`. Tablet first; the same rail and strokes on all three.

## The apparatus
See `INSTRUMENT.md` for the review and the experiments behind switches.

## The three directions
### 1. The rail (recommended)
A 112 dp column beside the page holds the apparatus, the pivot supply, three pairs of keys (write/draw, select/erase, undo/redo), **fill** under them, and seven names. The page's edge is a track, and a carriage rides it. Drawers pull out of it; when something is selected, a blade slides to its line.
- For: everything starts from a visible word; straight strokes of fixed length are the easiest to learn blind; most page sideways (about 83% of the screen).
- Against: a column is always there; upright the page is a little narrower (about 79%).

### 2. The calipers
The page is held between two bars. Pull the left for where to go, the right for what to do. The apparatus and main keys are in a strip above.
- For: closest to the apparatus; most page upright (about 82%, 77% sideways); pulling a whole bar feels good.
- Against: what is behind a bar can't be seen until it is pulled; styling is far from the words; the page has to be laid out again as it narrows, which threatens smoothness.

### 3. The compass
Rings swing out of the apparatus's corner; turn one to bring its keys round.
- For: the most movement; near the thumb.
- Against: a turned ring puts its keys somewhere new each time, which breaks rule 5; it covers the page; tilted labels are hard to read and don't survive large text.

## Either hand
The rail sits on the side away from the writing hand: left for a right-handed writer, right for a left-handed one. Everything mirrors: strokes, drawers, blade, the apparatus's home. Words and lists still read left to right. The page's edges, the apparatus's walls, stay clear of Android's edge zones on both sides.

The choice is asked once at first start, and is the first quick key in **settings**. That drawer opens on **fit to you**: hand, day or night, palm, hold page, line weight, typeface, sound, vibration, gliding words. Android's text size and its "remove animations" setting are followed.

## The eraser
You asked what stops it from rubbing out just what is under it. Nothing does: a stroke is a list of points, so it can be cut where the eraser passed, and what is left stays as separate strokes. What it takes to do well:
- **The page holds still while you rub.** Words close up only when the eraser is lifted, or the writing would slide out from under it.
- **A cut word is read again**, since it may say something else. Its remaining ink stays in that word.
- **It follows the ink you see.** When the page shows tidied ink, the same stretch is cut from what you wrote. The match between the two needs its own tests.
- **Cut words don't teach letters**, so half a letter never becomes a sample.
- **Locked layers and pictures are left alone.** One rub, from touch to lift, is one undo.

## Undo and redo
The existing undo keeps 100 steps until another document is opened. Redo keeps the steps taken back. Running through changes by pulling needs the page laid out at each tick, so its smoothness must be measured on the tablet; if it can't keep up, it steps by presses only.

## Every line of features.txt
"Quick" means it is one of the seven keys that a pull reaches in one stroke. "Blade" is the bar that slides to whatever is selected; its keys depend on what that is. The cursor's comes only when the cursor itself is tapped or held.

### On the page and in the fixed keys
| Feature | Where, and how |
|---|---|
| Write by hand | the pen, with **write** lit |
| Draw freely | the pen, with **draw** lit |
| Draw for a moment without leaving writing | hold **draw**; or tap it twice for one drawing, after which write lights again |
| Undo | **undo** key; two-finger tap |
| Select words and drawings, one or many | finger hold on a word, then drag; or **select** lit and the pen drawn round them |
| Move the selection | finger drag that starts on what is selected |
| Hold the page still, or let touch move it, as the person chooses | settings, quick: hold page |
| Text size | text, text size; settings, fit to you; stretch the cursor's foot |
| Zoom | two-finger spread; page, paper: closer, further, fit the width |
| Check box items you can tick and untick | finger tap on the box; made in insert |
| Return: a new line or paragraph | cursor blade: return; Enter on a keyboard |
| Delete behind or ahead of the cursor | cursor blade: two delete keys; Backspace and Delete |
| Cursor position: move by a word, or by a character in typed text | cursor blade: left, right; arrow keys; drag the cursor |
| Add an empty line above or below a line of writing, or take one away | cursor blade: line above, line below, take away |
| Type with a keyboard | cursor blade: type; a connected keyboard just types |

### The instrument
| Feature | Where, and how |
|---|---|
| Apparatus: a caliper reading in px, mm, cm or in, and a typed exact width | tap the reading, a field opens beside it; also tools, quick: width |
| A text cursor that places, moves and stretches with the text (its own object, not the apparatus) | tap between words, or in a text field |
| Apparatus: arcs, circles, ruled lines, resizing, parking and folding away (stays exactly as it is) | drag it from its home at the top of the rail; tools, quick: fold away |
| Pivots: chained curves, gears with typed speeds, string ellipse (stay exactly as they are) | drag from the supply under the apparatus; tap a number to type a speed |
| Practice lessons for the apparatus and pivots | tools, quick: lessons |
| Settle calipers on lines and edges: how near | tools, instrument settings |
| Cursor blinking and smallest height | tools, instrument settings |
| Sound volume and vibration of the apparatus and pivots | settings, fit to you |

### text (and the blade, when words are selected)
| Feature | Where, and how |
|---|---|
| Bold | text, quick; blade |
| Italic | text, quick; blade |
| Underline | text, quick; blade; a line drawn under words |
| Strike through | text; blade |
| Colour of words: theme colour, red, orange, green, blue, purple | text, quick: ink; blade |
| Highlight words in yellow, green, pink or blue | text, quick: mark; blade |
| Heading, three sizes, or plain text | text, quick: heading; blade |
| Bulleted list | text, quick: list; blade |
| Numbered list | text, quick: list; blade |
| Automatic numbering of list items | text, list |
| Quote | text; blade |
| Indent more or less | text; blade |
| Clear all formatting | text; blade |
| Wrap words in brackets or quotation marks, or unwrap them | blade, more |
| Join two paragraphs, or start a new paragraph at a word | blade, more |
| Join words that were cut apart, or split words that ran together | blade, word |
| Copy, cut and paste handwriting | blade: copy, cut; cursor blade: paste |
| Delete the selection | blade: delete |
| Select all | blade, more; Ctrl+A |
| Make the selection larger or smaller | blade, more |
| Rewrite selected words by hand | blade, word |
| Accept or correct what a word was read as | blade, word |
| Change the ink of a word: take strokes out, add strokes | blade, word; or **erase** straight on the page |
| Repair a word's letters from your samples, rebuild it, or undo that | blade, word |
| Add a word to the word list, or remove one | blade, word; the whole list in hand, words |
| Choose how typed words are set: your own hand, serif, sans, mono, cursive | text, typed words; blade when typed words are selected |
| Typed letters that vary each time, and the weight of typed words | text, typed words |

### insert (and the blade, when the thing itself is selected)
| Feature | Where, and how |
|---|---|
| Insert a picture, from a file or the clipboard, freely or under the calipers | insert, quick: picture |
| Create a table from lines you drew | tap the mark beside drawn lines that look like a table; insert, quick: table |
| Add a missing line to a table | table blade: add line |
| Rows and columns of a table: add or remove | table blade |
| Align a table column left, centre or right, or let it choose | table blade |
| Table beside text or in it, with text wrapping round it or not, and its width | table blade |
| Link words or a drawing to a document, a heading, a file or a web address; edit, open or remove the link | insert, quick: link; blade: link; finger tap opens one |
| Control on a page: slider, switch, check box, choice or readout, tied to a setting or a named value | insert, quick: control |
| Control on a page: rename, set its range, move, stretch, change layer or delete | finger hold on the control, then its blade |
| Write a few words larger than the page shows them, then place them | insert, quick: write large |

### tools (and the blade, when a drawing or an instrument is in hand)
| Feature | Where, and how |
|---|---|
| Colour of new drawings: theme colour, red, orange, green, blue, purple, or any picked or typed colour | tools, quick: colour |
| Pen line width | tools, quick: colour, under line |
| Keep colours in palettes, with names; name, change, add and take out | tools, quick: palettes; and wherever a colour is picked |
| Add and rename drawing layers | tools, quick: layers |
| Hide, lock, reorder, merge or delete a drawing layer | tools, quick: layers |
| Change a drawing's colour | drawing blade |
| Turn or resize a drawing | drawing blade: two round handles, and typed values |
| Move a drawing to the front, to the back, or to another layer | drawing blade |
| Join drawings into one, or split them again | drawing blade; what is drawn on a drawing joins it by itself |
| Keep a picture or drawing where it was put, or in the line of text, with text around it or not | drawing blade |

### page
| Feature | Where, and how |
|---|---|
| Find a word in this document, with or without matching capitals, and step through matches | page, quick: find |
| Replace a found word with typed text or copied handwriting, once or everywhere | page, find |
| Go to a heading in this document | page, quick: headings |
| Change the title of a document | page, quick: title, tags |
| Tags on a document: write them or type them, change or remove them | page, quick: title, tags |
| Notes about a document | page, quick: title, tags |
| See handwriting as written or tidied, or as written for a moment | page, quick: as written; hold the key for a moment only |
| Document history: save a checkpoint, open a copy of one, restore one | page, quick: history |
| Paper mode with a size, orientation, margin and letter size, or a page that flows without end | page, quick: paper |
| Add your own paper sizes | page, paper |
| Box of text on paper: select it whole, set its width, or fit it to the margins | blade, more, when the document is on paper |
| Text width: a fixed measure, or as wide as there is room | page, paper and measures |
| Margins | page, paper and measures |
| Line spacing | page, paper and measures |
| Paragraph gap | page, paper and measures |
| First line indent | page, paper and measures |
| Ruled lines on the page (on or off) | page, paper and measures |
| Grid that words and sums line up on, and whether its squares show | page, paper and measures |
| Export a document as Markdown, plain text, SVG or PDF | page, quick: export |
| Share or save an exported document | page, export |
| List every document that links to this one | map, quick: here; also page, headings |
| Replay the writing of a page | page, history |
| Tidy stray dots and marks | page, history and care |

### map
| Feature | Where, and how |
|---|---|
| Go to the previous or next document | map, here: previous, next; Ctrl with Page Up and Page Down on a keyboard |
| Go back to where you were before following a link | map, quick: back |
| Go to the opening document | map, quick: index |
| Create a document | map, quick: new |
| Search all documents by title, tag or word | map, quick: find |
| Pin a document | map, a page's own keys |
| Choose the document the app opens on | map, a page's own keys |
| Delete a document | map, a page's own keys; kept 30 days under "deleted" |
| Create a document from a link to it | insert, link, new document |
| Notes about what changed in Hone | map, a page of its own, linked from the index |

### hand
| Feature | Where, and how |
|---|---|
| Read the handwriting now | hand, quick: read now |
| Show how each word was read | hand, quick: readings |
| Show where one letter ends and the next begins | hand, quick: letter edges |
| Automatic reading of handwriting after a pause (on or off) | hand, reading |
| Whether spelling helps guess misread words | hand, reading |
| Choose whether to use Google's handwriting reader | hand, reading |
| Choose how the recogniser matches words (three methods) | hand, reading |
| Update or download the recognition models | hand, reading |
| Hold recent words back so late dots and crosses find them: how many, and for how long | hand, reading |
| Automatic tidying of handwriting after a pause (on or off) | hand, quick: tidying |
| How strongly tidying evens baseline, slant, size, smoothness, spacing and pressure | hand, tidying |
| Set how far tidying pulls slant and word gaps toward values you choose | hand, tidying |
| Tidy toward this page, your history, or a blend, and how fast old writing fades from it | hand, tidying |
| Learn letters as you write (on or off) | hand, letters |
| Browse every letter form collected from your writing, with the samples behind it | hand, quick: letters |
| Browse every word form collected from your writing, with the samples behind it | hand, quick: words. In both, the names scroll by themselves and the chosen one's examples stand beside them; one search goes through all; the settings about them are under **more** |
| Look up examples of selected words and their letters | blade, forms |
| Compare letter samples by where they disagree (heat map) | hand, letters |
| List which letters are written alike | hand, letters |
| Delete, move, merge or restore letter and word samples | hand, letters and words, a sample's own keys |
| Correct where one letter ends and the next begins in a sample | hand, letters and words, a sample's own keys |
| Write new examples of a letter or a word by hand, for one that is there or a new one | hand, letters and words |
| Numbers are learned digit by digit, never as words | hand, letters and words |
| Words are kept without the punctuation round them | hand, words |
| Name a letter with two or more characters and share it out among them on the slider | hand, letters |
| Digits beside each other match in height, line and spacing, and each has its own square on the grid | hand, tidying; page, paper and measures |
| Give a stroke to several earlier letters, put strokes in another order, or take one out of a sample | hand, letters and words, a sample's own keys |
| Take a letter sample back to the word it came from, or open that word in its document | hand, letters, a sample's own keys |
| Rebuild averages of letters and words | hand, letters |
| Only keep whole-word forms that are in the word list (on or off) | hand, words |
| Collect handwriting samples by copying words, sentences, numbers and punctuation | hand, quick: practice |
| Export your letters | hand, letters |
| Forget all collected letters, or all style history | hand, letters, last; asks first |
| Analyse the rhythm, speed, position and Fourier makeup of ink, with the number of harmonics and seconds shown | hand, analysis |

### settings
| Feature | Where, and how |
|---|---|
| Day or night colours | settings, quick: day, night |
| Theme: every colour, paper texture, grain, line weight, typeface and lowercase words | settings, quick: theme |
| Fonts of your own: add them, take them out | settings, theme: your fonts; adding also in text, typed words |
| Words glide into place when the page changes (on or off) | settings, fit to you |
| Palm rejection, and how large a touch counts as a palm | settings, quick: palm |
| Choose how ink is rendered | settings, machine |
| Cache size in memory and on storage, and whether to keep a cache | settings, machine |
| Compress stored files (on or off) | settings, machine |
| Thin out old checkpoints (on or off) | settings, machine |
| Mark a moment as slow, and keep or delete timing logs | settings, machine |
| Recognise drawn gestures, shapes and emoji, to test the recogniser | settings, machine |
## Conflict check
| Where the touch begins | Drag | Tap | Hold | Two fingers |
|---|---|---|---|---|
| A part of the instrument | the instrument's | the instrument's | the instrument's | the instrument's |
| Selected words or drawing | moves them | puts the cursor there | nothing | zoom |
| A control on the page | uses it | uses it | selects it | zoom |
| Any other word | moves the page | cursor, or follows its link | selects, then drag extends | zoom; tap undoes |
| Empty page | moves the page | cursor | nothing | zoom; tap undoes |
| A name on the rail | pulls its drawer | opens its drawer | nothing | nothing |
| write, draw, select, erase, fill | nothing | stays on | on while held | nothing |
| undo, redo | runs through changes | one step | nothing | nothing |
| The carriage | moves along the rail | opens or closes | nothing | nothing |
| Screen edges and bottom strip | Android's | nothing | nothing | nothing |

- **The pen** writes, draws, selects, erases or fills on the page. It never scrolls and is never asked to hold still. On keys it presses, like a finger.
- **Zoom is how near the sheet is, and nothing else.** Lines break in the same places, drawings stay whole, and lengths measure the same. There is nothing to undo. A drag moves the page any way; one that sets off nearly straight up or down doesn't drift. Near the size that fits the width, or its own size, it clicks to it. Fitting the width takes in the drawings: one past the sheet's edge makes the page go further away until it shows, and the heading bands reach as far as it does. A page opens fitting the width. The instruments keep their size, like a ruler lying on the paper.
- **Text size changes only the writing.** Drawings and kept construction stay where they are, as large as they are.
- **Instrument first.** While any finger is on the instrument, the page ignores other fingers, so a spread there can't zoom.
- **Pull or press** is told apart by distance (8 dp, the instrument's own slop), not by time.
- **Android's Back** closes the drawer, then drops the selection, then goes to the page before, and leaves when there is none. The names' strokes begin at least 24 dp from the screen's edge; the column is 112 dp wide, so labels sit clear of the 18 dp zone.
- **Reaching out of the rail** crosses the page only after starting on a name, so it can't be taken for scrolling.

## Still to be learned on the tablet
- Whether a finger can hold a key while the pen is down. If not, tapping the key does the same.
- Whether a pulled drawer keeps up at every frame, and how it all feels. I can measure the first; only you can judge the second.
