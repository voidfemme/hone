# The code

Android Views and Kotlin. No Compose. `minSdk` 30, `compileSdk` 36, Java 17 or newer to build.

| Module | What it is |
|---|---|
| `inkcore` | the pen: capturing and painting strokes, three ways |
| `hone-core` | everything that isn't Android: documents, layout, cleanup, recognition, tables, find, the apparatus's and the pivots' rules. Tested on the desktop |
| `hone` | the app: the page, the instrument's views, files, the engine, and the bare harness |

## Start here: `HonePage`

`hone/src/main/java/dev/voidfemme/hone/HonePage.kt` is one open document and **every operation on it**. It has no interface. It gives you three views to place:

- `surface`: the page (paper, ink, words, placed controls). The pen writes on it. Fingers do nothing on it by themselves, except on placed controls, so moving the page is yours: `scrollBy`, `scrollTo`, `height`, `viewHeight`, `scrolled`, and `zoomBy` / `zoomDone` / `zoomCancel` for the letter size.
- `pivots` and `apparatus`: as large as the window, on top, in that order.

It talks back through `HonePage.Host`. Every method has a default, so implement what you use. `changed()` says something you may be showing is different: mode, caret, selection, table, document. Read it from the page's properties.

Create it in `onCreate`, call `open()` once the views are laid out, and pass on `resumed`, `paused`, `lowMemory`, `closed`, `hover` and `key` from the activity. `MainActivity.kt` (the harness) shows the smallest version. `PageTest.kt` shows operations being called.

What to call, by subject. The file is in the same order:

- Settings, letter size, theme: `set`, `get`, `letterSize`, `setGrid`, `setTheme`, `setNight`, and `Settings.all` (every setting: key, what it does, the values it takes)
- Zoom: `HonePage.zoom` multiplies the letter size and the sheet's width together, so the layout is the same at any zoom. `scrolled` and `scrolledAcross` are the view's corner on the sheet; `onSheet` goes from the view's px to the sheet's. Drawings' places are in letter heights and their sizes against their own ink: `Doc.fitted` (`DrawingSize.kt`) keeps both right, before every layout and edit, whether the zoom or the text size changed (`DocMeta.drawnAt` says what they were right at)
- Placed controls: `placeControl`, `bindControl`, `moveControlBy`, `stretchControl`, `controlAt`, `setControlKind`, `nameControl`, `setControlRange`
- The instrument: `setCaliperWidth`, `caliperWidth`, `pasteUnderLegs`, `pickUnderLegs`, `foldAway`, `setSpeed`, `snapping`
- The other experiments: `Trials.kt` holds the switches and connects each to a hook that is null or false while it is off. `Machines.kt` and `Machine.kt` fold chains and turn ink into them, `Linkage.kt` is rods, `Track.kt` and `Curves.kt` are lines as rails, `Moves.kt` is undo, `Feels.kt` the clicks. The second apparatus is another `ApparatusLayer`, `HonePage.second`: `tools` is every apparatus there is, `active` the one last touched, `hostTool` the one the pivots join, and `TwoHands.kt` gives a second finger to the one it lands on. Branches and straight tracks are inside `PivotChain.kt` (`branches`, `racks`)
- Pins in the page: `PageLie` (core `Pins.kt`) is where the page lies in the window, `HonePage.pageLie()` says it now. The instruments keep their places in the window as ever, and `Pins.follow` carries them along whenever the page lies elsewhere. `ApparatusPin` does it for an apparatus without a foot on a wall. `EdgeMark` is the sign for one out of sight. Undo keeps places on the page (`Pins.place`, `Pins.pieces`). Each document's pivots are kept in memory only
- The page going along with a line: `Drift.kt` (core) says how far, from the pen, the rails it can come to and the view. `Alongside.kt` slides the page. While the pen is down the instruments are only drawn further on (`gone`), and get their new places when it lifts
- One joint at a time, and an arm that carries everything: `Joints.kt` (`moveJoint`, `Carry`). Ellipses as rails, and strings that rest on a circle: `OvalRails.kt` (`StringRails`, `ChainPivot.rim`). What a linked chain draws, joined by its last arrow: `Hinges.kt` (`lean`, `ChainPivot.touch`). Joints that come apart by pulling: `Pulls.kt` (`PullOff`, `PivotChain.pulls`). Spirals: `Spirals.kt` (`Coil` is the rail, `Tilt` the angle and how much a turn grows), and `Tipping.kt` for the finger
- The apparatus as a pivot: a free apparatus has a `ChainPivot` of its own in the chain (`Guest.FIRST`, and one more for the second), so the chain's rules hold for it by themselves. `Guest.sync` keeps engine and piece one: what a hand did to the engine is done to the piece, then the engine is told where the chain put it. `Guests` says when it is one. The piece is never drawn or hit; the apparatus is. With a foot on a wall it stays a piece whose dot is held (`Guest.walled`, `PivotChain.held`); only between two walls, with one joint and no finger on it, is it the chain's host
- The dot between the legs: `Halves.kt` (core) and `HalvesView`. `ApparatusEngine.rules`, `together` and `small` are the switches' places in the engine
- The arrow level with the red tips: `ApparatusEngine.level` (how long its stem is at rest is `ApparatusDims.level`), `rulesLevel` for the pen on it, `stuff` for what isn't on the page and the red tips settle on
- The gesture map: `GestureMap` (core) says what each `Gesture` on each `GesturePart` does in each `Stance`, and who has it from whom; it only holds what was changed. `Hands` takes the presses whose gestures were changed (`PivotLayer.changed`, `ApparatusLayer.changed`) and does them by the instruments' own means; every other press never meets it. `GestureBoard` is the map in settings. A new `GestureAct` needs its words and states in core, and a line in `Hands.begin` or `once`
- Marks: `PageMark` in `Doc.marks` (core `Marks.kt`), the app's `Marks.kt` makes, draws and finds them. `aims`, on the engine and the chain, is where a dot or an arrow asks for one; lines and red tips get each as two tiny lines that cross
- The apparatus as a pivot of the chain: `Guest.kt` (core) and `Guests.kt`
- The colour of thin lines: `GuideColour.kt` (core) works out a colour from its ground, `Guides.kt` takes a small picture of the page while it rests and paints the lines through it
- The cursor: `LooseCursor.kt`, drawn as `CursorFigure.kt` says; `Spots.kt` says where it stands, in the page's writing or in the text field being typed in. The apparatus has no part in it (`ApparatusLayer.instrumentOnly`)
- A backup: `chooseBackup`, `backUp`; `Backup.kt` writes what `BringIn.wanted` takes, so a new kind of file is added there
- Another Hone's files: `chooseBringIn`, `bringIn`; `BringIn.kt` only reads the copy it is given
- Reading construction (an experiment): `construction`, `constructionAt`, `readKey`, `keepRead`, `inkRead`, `resizeRead`, `keptShown`; the kept lines are `Doc.kept`
- Constructions: `startChapter`, `chapter`, `endChapter`
- Writing: `setMode`, `compose` / `putIn`, `putInWriting`, `requestRead`, `toggleClean`, `toggleLetters`, `peek`, `showText`
- Caret and typing: `placeCaret`, `nudgeCaret`, `caretAtEnd`, `paragraphBreak`, `deleteAtCaret`, `typeIn`, `key`, `typeFont`, `refont`
- Fonts of your own: `chooseFonts`, `addFonts`, `removeFont`. `Fonts.kt` keeps them in `files/fonts`, each called by an id (its name and the start of its contents' sum), which is what a typed word's `Tags.FONT`, `type-font` and the theme's `font` say. `FontFile.kt` (core) reads what a file says it is. A page fills and strokes typed words at once, and Android then goes by which way each outline runs, so `FontGlyphs` joins outlines that overlap and turns each the right way (`Winding.kt`, core)
- Selection: `selection`, `wordAt`, `selectBetween`, `selectAll`, `selectedItems`, `dragSelection`, `resize`, `copySelection`, `pasteInk`, `deleteSelection`
- Styles: `target()` gives what to act on, then `style`, `heading`, `quote`, `setList`, `indent`, `clearStyle`, `wrapSelection`
- Drawings and layers: `colourFigure`, `scaleFigure`, `rotateFigure`, `inLine`, `wrapText`, `toFront`, `addLayer`, `lockLayer`, `showLayer`, `moveLayer`, `joinDrawings`, `splitDrawing`
- Details: ink drawn on a drawing joins it (`detail`, `detailOf`; the rules are in `core/Detailing.kt`). `PageInk.Content.piled` says the page has coloured ink or a picture: drawings are then painted into the coloured layer, so their order shows
- Filled shapes: `fill` (a tap), `poured` (its outcome). A fill is one stroke of its drawing, tagged `fill`, whose points are its edges (`core/Fills.kt`); `core/FillRegion.kt` finds the region, `FillInk.kt` paints, cuts and places it. `Bloom.kt` shows it seeping in (`core/Seep.kt` says when the ink gets where): the page is painted with the fill in it, and `DocInkView` holds back what the ink hasn't reached; in live drawings `LiveLayer` does
- Tables: `tableCands` (drawings that look like tables), `openTable`, `makeTable`, `tableAt`, `addRow`, `alignColumn`, `floatTable`
- Links, tags, details: `setLink`, `linkToNew`, `openLink`, `followBack`, `backlinks`, `tags`, `addTags`, `writeTags`, `setDetails`
- Paper and export: `paperSizes`, `setPaper`, `export`, `exportPdf`
- Documents: `search`, `openDoc`, `openNew`, `deleteDoc`, `pin`, `openRoot`, `checkpoints`, `saveCheckpoint`, `restoreCheckpoint`
- Words: `correct`, `alternates`, `nextUnread`, `joinSelection`, `repairSelection`, `undoRepair`

Beside `HonePage`:

- `Practice`: collecting samples. Lines to copy, the letter-by-letter check (each `Practice.Word` has a `Recording` to change), keeping them, your return marks.
- `Recording` and `WordCut` (core): a word's strokes in the order written, cut into stretches, and the letters each belongs to: one, several (a bar across two t's) or none. Every change gives a new one (`moved`, `linked`, `divided`, `joined`, `rearranged`, `without`). A stretch can only be given to a letter whose own ink was written before it. `Forms` (core) keeps a word and its letters as one: `WordSample.id` and `cut`, `LetterSample.of` and `at`; `keep` changes the word and just those letters whose ink changed. In the files these are further columns, which older versions leave alone.
- What can be a whole word: `WordLibrary.isForm` (no digits, no punctuation round it; an emoji can). `Forms.bare` cuts the punctuation off by where it is in the ink (`Recording.only`), `Forms.toWords` takes letters named with several characters. `Engine.settle` sorts what older versions kept, when it is first read; what can't be a word goes to `words-aside.tsv`, which nothing reads (`PageStore.oddWords`, `notAside`). `Synth` puts a word and its punctuation together again.
- `Digits` (core): numbers on the page, after `Cleanup`. `Number.of` takes one apart, `tall` says how tall the digits of neighbours are to be, `set` moves them. In grid mode a number's `WordFrame` has `from` and `to`, the edges of its squares, and `Flow` sets it by those.
- `StrokeSlider` shows a `Recording` and lets it be changed; `CutDesk` stands round it with the keys and the letters, `WriteDesk` is where examples are written. `Taut` (core) works out how a stroke is pulled straight: a slack string whose ends are drawn apart.
- `Engine` (`page.library`): the letter and word collections. `libraryStats`, `templates`, `samplesOf`, `removeSample`, `mergeSamples`, `relabelSamples`, `wordStats`, `wordSamplesOf`, `rebuildLibrary`; `benchOf` lays a word, a letter's word or fresh ink out to be cut (`Engine.Bench`), and `keep` keeps it with its letters; `keepLetter` for one written alone; `findOrigin` finds the ink of a letter kept before it knew its word; `lookAlikes` and `setLookAlike` (`Practice.LOOK_ALIKES` has ones to offer); `dictionaryState` and `setDictionaryWord` for the word list. `keepEmoji` and `emojiKept` for drawings kept as emoji (core `Emoji.kt`: a whole word whose text is an emoji, compared by its own box, since it has no baseline). These block: call them inside `Engine.run`, which works off the screen thread and hands the result back on it.
- `Examples` (core): finding among the collected letters and words, and which of them a word in a line is. `Browser` in `HandDrawer.kt` shows them; `HandDrawer.look` opens it at one
- `Influence` in `core/Analysis.kt`: where samples of a letter disagree, for the heat map.
- `Reckoning` (core, `tutorial`): the calculator you draw yourself, as chapters whose goals read the marks on the page (`Drawing.marks`). `Construction` follows them too (`Construction.reckoning`), and says which experiments they need (`missing`). `ReckoningTest` does each step by touch
- `Construction`: one chapter out of Euclid, followed on the open document, with `passages`: Euclid's words, tied to the figure as it is drawn. `Construction.all` lists them. `ConstructionTest` plays each one by touch.
- `AnalysisView`: draws the analysis of ink. `Measuring` lets the calipers read it.
- `ShapeReader`: Google's gesture, shape and emoji models, only for testing the recogniser.

"Notes about what changed in Hone" has no text here, because the old notes describe the old app. Write new ones once yours is finished, as ordinary documents.

`InkMark` is a hook, off by default: a few pen marks the page can recognise and hand to you instead of keeping as ink. `MainActivity` takes the ↵ while **lines stay as written** is on.

`core/WrittenLines.kt` decides which written lines stay apart. A line that merely stops short is not enough: in prose the pen goes back to the left early about one time in ten.

`core/MarginMarks.kt` is the margin for marks. A mark is the first word of its paragraph, its ink tagged `Tags.MARK`; the margin is only `FlowSettings.strip`, so showing or hiding it lays the page out again and changes nothing in the document. Drawings and boxes placed freely are measured from the sheet, not from the margin.

`core/Gather.kt` and `Gathering.kt` are the lists that gather to-dos. Only the list's sentence is in the document, with what it asks for in a tag on its strokes; what it found is laid out under it and never saved. `Gathering.fill` is where the two are put together, so anything that lays out the page (`layOut`, exports) goes through it. A box on another page is ticked by `Gathering.tick`, on the documents' thread; undo keeps it in `elsewhere`, beside the document it was done from.

`core/GatherFinds.kt` finds what else a list can gather: headings, the lines around links, the words a page is named by. `GatherOffers.kt` says what a selection is an example of. `GatherSpec.write` keeps four parts; a heading's size or a link's page goes inside the first (`HEADINGS:1`, `LINKS:doc-000012`), so an older Hone reads null. `HonePage.listHeld` and `openedTo` keep the page still while a list fills.

`core/Live.kt` is what makes a drawing, or one part of a joined one, live: what it follows and its other frames, in the coordinates of its own ink. How it looks at a moment is a `Pose`, worked out when it is shown and never saved. `LiveLayer.kt` draws live drawings, and what lies in front of them, over the page's ink, so a pose changes without a layout or an edit. `HonePage.poseOf` decides which pose: the open frame, then as drawn while selected, then what it follows, then a flick. Exports go through `Doc.posed`.

`core/Follow.kt` is what a live drawing follows. `Following.at` turns a `Dial` (how far along, or where a hand points) into a `Pose`. `HonePage.reading` finds the `Dial` for a `Binding`: a new source is a new `Binding` and a line there. `Ticker.kt` wakes the page on whole seconds or minutes, only while something shown needs it. `liveAt` finds a drawing where it is shown, not where it was drawn.

`core/FlipBook.kt` is a drawing's frames: what is done to them (`FlipBook`) and which one shows at a moment (`Play`, worked out from the time). Frame 0 is the drawing's own ink; the rest are in `Live.frames`. While `HonePage.frames` is set, the pen, the eraser and fill work on that frame only (`HonePage.pourInto`, which also fills a drawing where it is shown when that isn't where it was drawn).

## A wiki on a computer

`vimwiki-hone/` (Lua) is the computer's end. It asks, the tablet answers; the tablet never calls it.

- `core/wiki/`: a page as wiki text and back. `WikiText.parse` reads Markdown or vimwiki's own signs into blocks. `WikiPage.of` writes a page, given the file as it is (`was`) and how the page was written plainly then (`seen`): blocks that say the same keep the file's own letters, so nothing is tidied. `WikiRead.read` goes the other way: words that are still there are the page's own, ink and all; new ones come from a `Maker`. `Merge` joins two edits of one text word by word.
- `core/link/`: `Shelf` is the wiki's folder as the tablet has it: where each page goes, its last text, drawings as pictures, renames. `Link` answers the computer over TLS (`Server`, `Papers`, no libraries) and holds the pairing. Both only know Hone's pages as `Pages`.
- `Wiki.kt` is the app's side of `Pages` and starts and stops it all, `WikiService.kt` keeps it going in the background, `WikiKeys.kt` is its part of settings. A page that is open is changed there, as one step of undo (`HonePage.fromWiki`), never while the pen is down.
- A look at every page (`Shelf.list`) can take minutes, and it waits for the screen when a page is open. So the screen may only ask `Shelf` what needs no lock (`page`, `path`, `isLeft`, `leave`): one that did froze Hone while its settings were open.
- Patterns there go through `rx`: Android's engine (ICU) isn't the one the tests run with. It refuses a lone `}`, which stopped every sync on a tablet, and its `\s` takes in the space that doesn't break. `RxTest` looks for a lone `}` in all of Hone.
- What came from a wiki is tagged on its strokes (`WikiTags`). `Tags.TINT` is a colour by its name in the theme.

Pairing: the computer sends a promise (the SHA-256 of a number it made up), the tablet its own number and the fingerprint of its key, and only then the computer shows its number. Six digits made of all three stand on both screens; somebody in between would need another key, and other digits. From then on the computer talks only to that key, and shows a secret of which the tablet keeps a hash.

`PluginTest` runs the plugin in a real Neovim against `TabletForTests`. It is left out where there is no Neovim; `HONE_NVIM` says where one is.

## Rules of the code

- The apparatus and the pivots are edited only where an experiment needs to connect, and their tests never (`docs/BRIEF.md` lists the files).
- Everything slow goes through `Engine.run` or `DocIo.run`. Never read a document or touch the letter collections on the screen thread.
- Every file of its own that Hone replaces goes through `SafeFile.write` (`Packed.write` does): beside the old one, onto the disk, then renamed. Never write over a file in place, and never delete one to make room.
- A document leaves `DocIo`'s memory once its file holds it; a write that fails is tried again. A damaged file is put in `files/damaged`: a page opens as its newest good checkpoint, and what was learned comes from `files/spare`, a copy a day old or so.
- One word never stops a page: `Engine.clean` leaves a word something goes wrong with as it was written (`CleanResult.leftAlone`), `Engine.read` leaves it for next time (`ReadResult.failed`). Both are logged with the whole trace (`HONE_CLEANUP`, `HONE_READ`).
- An alignment's positions count through the strokes of the `WordInk` it was made with, not through `WordGroup.main`: punctuation is slotted in among them.
- The short cuts in `Aligner.align`, `Dtw`, `DirectionEdit` and `ElasticMsm` give what going through everything gives; `ShortcutsTest` holds them against the plain way.
- The pen comes first. While it draws, `page.penFirst` (`core/PenFirst.kt`) holds back what can wait: layout, words going in, what `Engine.run` found. Work of your own that a timer or another thread sets off, and that takes a while on the screen thread, goes through `penFirst.run`. What the pen itself drags isn't held back. The timing log has a `pen` line for each stroke, with the frames the screen `missed` (`core/StrokeWatch.kt`).
- Tests that say what must hold for every case use kotest-property (`checkAll`), beside the usual JUnit ones: `PenFirstTest`, `StrokeWatchTest`, `PenFirstPageTest`. When one fails it prints the smallest case it found, and the seed to run it again.
- Colours and type come from `Ui.theme` and `Ui`, never written into a view.
- Change a document through `HonePage`. Its operations handle undo, saving and locked layers. If you need one that is missing, add it there, in the same way as its neighbours.
- Documents are saved for you.

## Building and testing

`local.properties` needs `sdk.dir=/path/to/Android/Sdk`, or set `ANDROID_HOME`.

```
./gradlew :hone-core:testDebugUnitTest
./gradlew :hone:testDebugUnitTest
./gradlew :hone:installDebug
```

The app's tests use Robolectric with real drawing. The first run downloads Android's own code from Maven Central (about 200 MB). If that is blocked, set `ROBOLECTRIC_REPO` to a mirror.

To take a picture of a screen in a test, draw the view into a `Bitmap` as `InstrumentUnchangedTest` does.

Two things to know in tests: frames come only as you move the clock (`ShadowChoreographer.setPaused(true)`), and ML Kit doesn't run there, so set `ml-kit` to `off`.
