# Done

Each line of `features.txt` that can be reached now, how, and the test that reaches it by touching the real screen. Every line of `features.txt` is here.

| Feature | How | Test |
|---|---|---|
| Write by hand | the pen, with **write** lit | `RailTest.thePenWritesThenDraws` |
| Draw freely | the pen, with **draw** lit | `RailTest.thePenWritesThenDraws` |
| Draw for a moment without leaving writing | hold **draw**; or press it twice for one drawing | `RailTest.drawHeldDrawsOnlyWhileHeld`, `drawTwiceDrawsOnce` |
| Undo (and redo) | **undo**, **redo**; pull either toward the page to run through changes; two-finger tap | `RailTest.undoAndRedo`, `undoPulledRunsBackAndForthAndEndsWhereItBegan`, `PageTouchTest.twoFingersTapToUndoAndSpreadToZoom` |
| Select words and drawings, one or many | hold a word, then drag; or **select** and the pen round them, across them, or on one | `PageTouchTest.aFingerPutsTheCursorSelectsAndMoves`, `thePenSelects` |
| Move the selection | drag it with a finger | `PageTouchTest.aFingerPutsTheCursorSelectsAndMoves` |
| Change the ink of a word: take strokes out, add strokes | **erase** (or the pen's button) over it; write on it to add | `EraserTest.aWordKeepsTheRestAndIsReadAgain`, `LateMarksTest` |
| Zoom in and out, and move the page any way (not in the list: asked for on 22 December) | two fingers apart or together, or one finger; page, paper: **closer**, **further**, **fit the width**; Ctrl with +, - and 0 | `ZoomTest`, `PageTouchTest.twoFingersTapToUndoAndSpreadToZoom` |
| Letter size | text, **text size**; settings, fit to you; stretch the cursor's foot. Only the writing changes: drawings stay where and as large as they are | `ZoomTest.textSizeIsItsOwn` |
| Hold the page still, or let touch move it | settings, **hold page** | `SettingsDrawerTest.palmAndHoldingThePage`, `PageTouchTest.aFingerScrollsUnlessThePageIsHeld` |
| Day or night colours | settings, **day / night** | `DrawerTest.aPullLandsOnAKey` |
| Theme: every colour, paper texture, grain, line weight, typeface and lowercase words | settings, theme | `DrawerTest.everyPartOfTheThemeCanBeSet`, `ColourPickerTest.aColourOfTheTheme` |
| Words glide into place when the page changes (on or off) | settings, fit to you | `SettingsDrawerTest.switchesRangesAndFigures` |
| Sound volume and vibration of the apparatus and pivots | settings, fit to you | `SettingsDrawerTest.switchesRangesAndFigures` |
| Palm rejection, and how large a touch counts as a palm | settings, palm | `SettingsDrawerTest.palmAndHoldingThePage` |
| Choose how ink is rendered | settings, machine | `SettingsDrawerTest.theMachine` |
| Cache size in memory and on storage, and whether to keep a cache | settings, machine | `SettingsDrawerTest.theMachine` |
| Compress stored files (on or off) | settings, machine | `SettingsDrawerTest.theMachine` |
| Thin out old checkpoints (on or off) | settings, machine | `SettingsDrawerTest.theMachine` |
| Mark a moment as slow, and keep or delete timing logs | settings, machine | `SettingsDrawerTest.theMachine` |
| Go to the previous or next document | map, here, **previous**, **next**; Ctrl+Page Up, Ctrl+Page Down | `MapTest.pinAndTheOpeningPage`, `keysOnAKeyboard` |
| Go back to where you were before following a link | the line over the page, **back to**; Android's back, when nothing is open or chosen; map, **back** | `PlacesTest`, `MapTest.youWalkIt` |
| Go to the opening document | the line over the page, **opening page**; map, **index** | `PlacesTest`, `MapTest.findNewAndIndex` |
| Change the title of a document | the line over the page, **rename this page**; its title under the page; map, here, **rename**, for any page; page, **title, tags** | `PlacesTest`, `MapTest.anyPageIsRenamed`, `PageDrawerTest` |
| Go to the nearest hub, a page that leads to many others (not in the list: asked for on 28 December) | the line over the page, **nearest hub** | `PlacesTest`, `HubsTest` |
| Create a document | map, **new** | `MapTest.findNewAndIndex` |
| Search all documents by title, tag or word | map, **find**; Ctrl+O | `MapTest.findNewAndIndex` |
| Pin a document | map, here, **pin** | `MapTest.pinAndTheOpeningPage` |
| Choose the document the app opens on | map, here, **opening page**, and start on it or where you left off | `MapTest.pinAndTheOpeningPage` |
| Delete a document | map, here, **delete**; kept 30 days under **loose** | `MapTest.deletedAndPutBack` |
| List every document that links to this one | map, **here** | `MapTest.youWalkIt`, `aDrawingsLinkCounts` |
| Notes about what changed in Hone | map, here, **what changed in hone** | `MapTest.whatChanged` |
| Bold | text, **bold** (one pull); the blade; Ctrl+B | `TextTest.marksOnWhatIsSelected` |
| Italic | text, **italic**; the blade; Ctrl+I | `TextTest.marksOnWhatIsSelected` |
| Underline | text, **underline**; the blade; Ctrl+U | `TextTest.marksOnWhatIsSelected` |
| Strike through | text, more; the blade, more | `TextTest.marksOnWhatIsSelected` |
| Colour of words: theme colour, red, orange, green, blue, purple | text, **ink**; the blade, ink | `TextTest.marksOnWhatIsSelected` |
| Highlight words in yellow, green, pink or blue | text, **mark**; the blade, mark | `TextTest.marksOnWhatIsSelected` |
| Clear all formatting | text, more; the blade, more | `TextTest.marksOnWhatIsSelected` |
| Heading, three sizes, or plain text | text, **heading** | `TextTest.headingsListsQuotesAndIndent` |
| Bulleted list | text, **list** | `TextTest.headingsListsQuotesAndIndent` |
| Numbered list | text, **list** | `TextTest.headingsListsQuotesAndIndent` |
| Automatic numbering of list items | text, list | `TextTest.returnInAListWritesTheNextNumber` |
| Quote | text, paragraph; the blade, more | `TextTest.headingsListsQuotesAndIndent` |
| Indent more or less | text, paragraph; the blade, more | `TextTest.headingsListsQuotesAndIndent` |
| Wrap words in brackets or quotation marks, or unwrap them | the blade, more | `TextTest.moreForWords` |
| Join two paragraphs, or start a new paragraph at a word | the blade, more | `TextTest.moreForWords` |
| Join words that were cut apart, or split words that ran together | the blade, word: join into one, or type a space | `TextTest.whatAWordSays` |
| Copy, cut and paste handwriting | the blade: copy, cut; the cursor's: paste; Ctrl+C, X, V | `TextTest.theBladeForWords` |
| Delete the selection | the blade: delete; Delete key | `TextTest.theBladeForWords` |
| Select all | the blade, more; the cursor's blade; Ctrl+A | `TextTest.theBladeForWords` |
| Make the selection larger or smaller | the blade, more | `TextTest.moreForWords` |
| Rewrite selected words by hand | the blade, word: write again | `TextTest.writtenAgainByHand` |
| Accept or correct what a word was read as | the blade, word: right, another reading, or typed | `TextTest.whatAWordSays` |
| Add a word to the word list, or remove one | the blade, word | `TextTest.whatAWordSays` |
| Keep a drawing of yours as an emoji, so it is read and typed as one (asked for on 30 December) | the blade, word: type the emoji, then **keep as emoji** | `EmojiPageTest` |
| Choose how typed words are set: your own hand, serif, sans, mono, cursive | text, typed words; the blade, word | `TextTest.howTypedWordsAreSet` |
| Fonts of your own, from a .ttf, an .otf or the .zip one came in (asked for on 1 January): for typed words and for Hone's own, in backups too; taken out again, words set in them stay as they are | **add a font** in text, typed words, or in settings, theme, your fonts | `FontsTest`, core `FontFileTest` |
| Typed letters that vary each time, and the weight of typed words | text, typed words | `TextTest.howTypedWordsAreSet` |
| In your own hand, a capital with fewer than three examples is drawn in lowercase | happens by itself | `CapitalsTest.aCapitalYouHaveHardlyWrittenIsDrawnInLowercase` |
| Lines stay as written (not in the list: asked for on 29 December): a dot, dash, number or box starts a line, three short lines under one another stay lines, a drawn ↵ starts a paragraph; on or off | the pen; text, list, **lines stay as written** | `WrittenLinesTest` |
| A margin for marks (asked for on 29 December): any small sign left of a line is that line's mark, writing over it changes it, a box can be ticked; hidden, it takes no room and the marks stand in front of their lines. Not on paper | the pen; page, paper, **margin for marks** | `MarginTest`, `MarginMarksTest` |
| Tick a box with the pen (asked for on 29 December): a tick or a cross on any to-do's box ticks it, however far the tick runs out of it, with the margin shown or hidden | the pen | `MarginTest.aLargeTickTicksIt`, `MarginMarksTest.whatTicksABox` |
| To-dos under others, as in vimwiki (asked for on 30 December): the box above fills up, a bar at a time, as the ones set in under it are ticked; ticking it ticks them all | set items in with text, list, **further in**; tap or tick the boxes | `HalfDoneTest`, core `BoxesTest` |
| Pages kept the same as a vimwiki on a computer, both ways, from Neovim (this and the next four asked for on 30 December) | settings, machine, **sync with a wiki**; the computer's end is [vimwiki-hone](../vimwiki-hone/README.md) | `WikiSyncTest`, core `WikiTest`, `LinkTest`, `PluginTest` |
| A computer is let in once, when both show the same number | settings, machine, **pair a computer** | `WikiSyncTest.itIsOffUntilYouTurnItOn`, core `LinkTest` |
| Words from the wiki: typed, in a colour set there, or in your own letters | write `;;so;;` in Neovim | `WikiSyncTest.anEditOnTheComputerIsOnThePageInFront` |
| A page left out of the wiki | settings, machine, **this page in the wiki** | `WikiSyncTest.aPageCanBeLeftOut` |
| Themes and palettes from the wiki's folder | settings, theme; tools, palettes | `WikiSyncTest.drawingsPicturesThemesAndPalettes` |
| Drop a to-do that won't be done, and take it up again (asked for on 30 December); lists of open or ticked boxes leave it out | a level line of the pen through its box | `HalfDoneTest.aLineThroughABoxDropsIt`, core `BoxesTest` |
| A cross in the upper corner of everything that comes out over the page: drawers, the keys by a selection or the cursor, the cards at the foot, the lessons (asked for on 29 December). It puts the thing away and changes nothing | the cross | `CloseTest` |
| Words go round a drawing on the side where they fit from the left, whichever way the tablet is turned; only when too little room is left there do they go past it (asked for on 29 December) | draw beside words | `GoRoundPageTest`, core `GoRoundTest` |
| Backspace in an empty text field leaves the page and the field alone (asked for on 29 December) | any text field | `TextTest.backspaceInAnEmptyFieldLeavesThePageAlone` |
| Gathered lists (not in the list: asked for on 28 December): every open or ticked box in the pages you choose, kept up to date, ticked there and here | hold a to-do, **gather**; tap the list's sentence to change it | `GatherListTest`, core `GatherTest` |
| Gathered lists of headings (a contents list too), of what links to a page, and of a tag's pages | hold a heading or a linked word, **gather**; **gather them here** under links here in page and map; **gather** beside a tag | `GatherMoreTest`, core `GatherTest` |
| Drawings that follow the time, a value on the page or a list's ticks; readouts of the time, the date and the ticks | hold a drawing, **motion**; hold a readout, **sets** | `FollowPageTest`, core `FollowTest`, `LiveTest` |
| Flip books: the pen draws in the frame that shows, earlier ones faint beneath; a flick plays it and it rests on the first | select a drawing, **motion**, **frames** | `FlipBookPageTest`, core `FlipBookTest` |
| The cursor's blade comes only when asked for: tap or hold the cursor. A tap on the page only places it; tap it again, tap elsewhere, write, or go back, and the blade goes | the cursor | `CursorTest.itsKeysComeOnlyWhenItIsTapped` |
| Return: a new line or paragraph | the cursor's blade: return; Enter | `TextTest.theBladeForTheCursor` |
| Delete behind or ahead of the cursor | the cursor's blade (hold to go on); Backspace, Delete | `TextTest.deletesAndHoldingThem` |
| Cursor position: move by a word, or by a character in typed text | the cursor's blade: left, right; arrow keys; tap | `TextTest.theBladeForTheCursor` |
| Add an empty line above or below a line of writing, or take one away | the cursor's blade, lines | `TextTest.theBladeForTheCursor` |
| Type with a keyboard | the cursor's blade, or text: type; a real keyboard just types | `TextTest.typing` |
| A text cursor that places, moves and stretches with the text. It is its own object, never the apparatus | tap between words; drag it | `PageTouchTest.aFingerPutsTheCursorSelectsAndMoves`, `LateMarksTest.theCursorLeavesThePenItsWord` |
| Apparatus: a caliper reading in px, mm, cm or in, and a typed exact width | tap the reading; tools, **width** | `ToolsTest.aWidthIsTyped` |
| Apparatus: arcs, circles, ruled lines, resizing, parking and folding away | the instrument itself; tools, **fold away** | `ToolsTest.foldAwayAndSnapping` |
| Pivots: chained curves, gears with typed speeds, string ellipse | the instrument itself; tap a number to type its speed | `ToolsTest.aPivotsSpeedIsTyped` |
| Practice lessons for the apparatus and pivots | tools, **lessons** | `ToolsTest.practiceWithTheInstruments` |
| Euclid's constructions | tools, **lessons**; a card over the page's edge says each step | `ToolsTest.euclidsThreeEqualSides` |
| Draw your own calculator: widths that add, a line that multiplies, arrows that add | tools, **lessons**; done with the calipers' red tips, crosses on the page and the pivots | `ReckoningTest` |
| Euclid's words, fading in on the figure | beside the figure while a construction is on | `ToolsTest.euclidsThreeEqualSides` |
| Settling and turning in steps, all on or all off | tools, **snapping** (one pull) | `ToolsTest.foldAwayAndSnapping` |
| Settle calipers on lines and edges: how near | tools, width | `ToolsTest.aWidthIsTyped` |
| Cursor blinking and smallest height | tools, colour, at the bottom | `ToolsTest.colourAndLine` |
| Colour of new drawings: a key, the compass, or typed | tools, **colour** | `ToolsTest.colourAndLine`, `ColourPickerTest` |
| Pen line width | tools, **colour**, under line | `ToolsTest.colourAndLine` |
| Keep colours in palettes; a name for every colour, from a list or your own | tools, **palettes**; and under the compass, wherever a colour is picked | `PalettesPageTest`, `PalettesTest` |
| Add and rename drawing layers | tools, **layers** | `ToolsTest.layersAreMadeNamedMovedHiddenLockedMergedAndDeleted` |
| Hide, lock, reorder, merge or delete a drawing layer | tools, **layers** | `ToolsTest.layersAreMadeNamedMovedHiddenLockedMergedAndDeleted` |
| Change a drawing's colour: a key, the compass, or typed | the drawing's blade, colour | `ToolsTest.colourPlaceAndLayerOfADrawing`, `ColourPickerTest.aDrawingsColour` |
| Turn or resize a drawing | two round handles on it; its blade, turn | `ToolsTest.turningAndSizing` |
| Move a drawing to the front, to the back, or to another layer | its blade: place, layer | `ToolsTest.frontAndBack` |
| Join drawings into one, or split them again | its blade, more; with several chosen, **join** is the first key | `ToolsTest.joinedAndSplit`, `DetailTest.chosenByAreaMovedTogetherAndJoined` |
| What is drawn on a drawing becomes part of it, on top; or not | draw on it; tools, colour: details join their drawing | `DetailTest`, `DetailingTest` |
| Choose loose drawings by where they are | a finger held on one, then dragged as a frame; **select** and the pen round or across them | `DetailTest.chosenByAreaMovedTogetherAndJoined` |
| Keep a picture or drawing where it was put, or in the line of text | its blade, place | `ToolsTest.colourPlaceAndLayerOfADrawing` |
| Insert a picture, from a file or the clipboard, freely or under the calipers | insert, **picture** | `InsertTest.aCopiedPictureGoesInAndUnderTheCalipers`, `aPictureFromAFile` |
| Create a table from lines you drew | insert, **table**, or just draw the lines and tap them | `InsertTest.drawnLinesBecomeATable`, `linesDrawnSlowlyInAnyOrderStillMakeOneTable` |
| Add a missing line to a table | with the cursor in a cell: table, add a missing line | `InsertTest.drawnLinesBecomeATable` |
| Rows and columns of a table: add or remove | with the cursor in a cell: table | `InsertTest.drawnLinesBecomeATable` |
| Align a table column left, centre or right, or let it choose | with the cursor in a cell: table | `InsertTest.drawnLinesBecomeATable` |
| A table beside the text or in it, with text going round it or not, wider or narrower, or back to a drawing | with the cursor in a cell: table | `InsertTest.drawnLinesBecomeATable` |
| Link words or a drawing to a document, a heading, a file or a web address; edit, open or remove the link | insert, **link**; the blade, link | `InsertTest.wordsAreLinkedOpenedAndUnlinked`, `toAnAddressAHeadingAndAFile` |
| Create a document from a link to it | link, a new page | `InsertTest.wordsAreLinkedOpenedAndUnlinked` |
| Control on a page: slider, switch, check box, choice or readout, tied to a setting or a named value | insert, **control** | `InsertTest.aControlIsPlacedNamedSetMovedAndDeleted` |
| Control on a page: rename, set its range, move, stretch, change layer or delete | hold it with a finger, then its blade; drag it, or the round handle at its end | `InsertTest.aControlIsPlacedNamedSetMovedAndDeleted` |
| Check box items you can tick and untick | insert, **check box** (one pull), or text, list; tap the box | `InsertTest.checkBoxesAreMadeTickedAndTakenOff` |
| Write a few words larger than the page shows them, then place them | insert, **write large** | `InsertTest.aFewWordsWrittenLarge` |
| Find a word in this document, with or without matching capitals, and step through matches | page, **find** (one pull); Ctrl+F | `PageDrawerTest.findsStepsAndReplaces` |
| Replace a found word with typed text or copied handwriting, once or everywhere | page, **find** | `PageDrawerTest.findsStepsAndReplaces`, `replacesWithCopiedHandwriting` |
| Go to a heading in this document | page, **headings** | `PageDrawerTest.goesToAHeading` |
| Tags on a document: write them or type them, change or remove them | page, **title, tags** | `PageDrawerTest.titleTagsAndNotes` |
| Notes about a document | page, **title, tags** | `PageDrawerTest.titleTagsAndNotes` |
| See handwriting as written or tidied, or as written for a moment | page, **as written** (one pull); history, hold as written | `PageDrawerTest.asWrittenHistoryAndCare` |
| Document history: save a checkpoint, open a copy of one, restore one | page, **history** | `PageDrawerTest.asWrittenHistoryAndCare` |
| Replay the writing of a page | page, history | `PageDrawerTest.asWrittenHistoryAndCare` |
| Tidy stray dots and marks | page, history | `PageDrawerTest.asWrittenHistoryAndCare` |
| Paper mode with a size, orientation, margin and letter size, or a page that flows without end | page, **paper** | `PageDrawerTest.onPaperAndMeasured` |
| Add your own paper sizes | page, paper | `PageDrawerTest.onPaperAndMeasured` |
| Box of text on paper: select it whole, set its width, or fit it to the margins | on paper: the blade, more | `PageDrawerTest.onPaperAndMeasured` |
| Text width, margins, line spacing, paragraph gap, first line indent | page, paper | `PageDrawerTest.onPaperAndMeasured` |
| Ruled lines, and a grid that words and sums line up on, with or without its squares | page, paper | `PageDrawerTest.onPaperAndMeasured` |
| Export a document as Markdown, plain text, SVG or PDF | page, **export** | `PageDrawerTest.copiesToTakeElsewhere` |
| Share or save an exported document | page, export | `PageDrawerTest.copiesToTakeElsewhere` |
| Read the handwriting now | hand, **read now** (one pull) | `HandTest.readingsEdgesAndReadingNow` |
| Show how each word was read | hand, **readings** (one pull) | `HandTest.readingsEdgesAndReadingNow` |
| Show where one letter ends and the next begins | hand, **letter edges** (one pull) | `HandTest.readingsEdgesAndReadingNow` |
| Automatic reading of handwriting after a pause (on or off) | hand, tidying, reading | `HandTest.everySettingForReadingAndTidying` |
| Automatic tidying of handwriting after a pause (on or off) | hand, **tidying** | `HandTest.everySettingForReadingAndTidying` |
| How strongly tidying evens baseline, slant, size, smoothness, spacing and pressure | hand, tidying | `HandTest.everySettingForReadingAndTidying` |
| Tidy toward this page, your history, or a blend, and how fast old writing fades from it | hand, tidying | `HandTest.everySettingForReadingAndTidying` |
| Set how far tidying pulls slant and word gaps toward values you choose | hand, tidying | `HandTest.everySettingForReadingAndTidying` |
| Hold recent words back so late dots and crosses find them: how many, and for how long | hand, tidying, late dots and crosses | `HandTest.everySettingForReadingAndTidying` |
| Choose how the recogniser matches words (three methods) | hand, tidying, reading | `HandTest.everySettingForReadingAndTidying` |
| Choose whether to use Google's handwriting reader | hand, tidying, reading | `HandTest.everySettingForReadingAndTidying` |
| Whether spelling helps guess misread words | hand, tidying, reading | `HandTest.everySettingForReadingAndTidying` |
| Update or download the recognition models | hand, tidying, reading: update the models | `HandTest.everySettingForReadingAndTidying` |
| Browse every letter form collected from your writing, with the samples behind it | hand, **letters**: the list on one side, the chosen one's examples beside it | `HandTest.practiceTeachesLettersAndTheyAreLookedAfter` |
| Browse every word form collected from your writing, with the samples behind it | hand, **words**: the list on one side, the chosen one's examples beside it | `HandTest.practiceTeachesLettersAndTheyAreLookedAfter`, `theChosenWordStaysInSightHoweverLongTheList` |
| Search every example, by the letter or word, the word a letter was cut from, or the page it was written on | hand, letters or words: search | `HandTest.theChosenWordStaysInSightHoweverLongTheList`, core `ExamplesTest` |
| Look up your other writings of the selected words, and of their letters | the blade, **forms** | `HandTest.aHighlightedWordLeadsToItsExamples` |
| Compare letter samples by where they disagree (heat map) | hand, letters, more: where they disagree | `HandTest.practiceTeachesLettersAndTheyAreLookedAfter` |
| Delete, move, merge or restore letter and word samples | hand, letters or words: press samples, then the keys under them (merging is for letters) | `HandTest.practiceTeachesLettersAndTheyAreLookedAfter` |
| Correct where one letter ends and the next begins in a sample | practice; a letter, its word; or a word, its letters: slide the red circles under it, which click at pen lifts. The word and the letters beside it change too | `SliderTest.aWordWrittenByHandIsSharedOutAndKept` |
| Write new examples of a letter or a word by hand, for one that is there or a new one | hand, letters or words: new, or write another | `SliderTest.aNewLetterIsWritten`, `SliderTest.aWordWrittenByHandIsSharedOutAndKept` |
| Numbers are learned digit by digit, never as words | hand, letters; older numbers leave **words** by themselves | `NumbersTest.numbersKeptBeforeLeaveTheListAndTheirInkIsPutBy` |
| Words are kept without the punctuation round them | hand, **words**: by itself, when a word is learned | `NumbersTest.punctuationIsCutOffAWordAndTwoLettersAreParted` |
| Name a letter with two or more characters and share it out among them on the slider | hand, letters: move, or new | `NumbersTest.punctuationIsCutOffAWordAndTwoLettersAreParted` |
| Digits beside each other match in height, line and spacing, and each has its own square on the grid | by itself with tidying; page, paper: **grid** | `NumbersTest.aNumberOnThePageIsMatchedAndLearnedByItsDigits`, `DigitsTest` |
| Give a stroke to several earlier letters, put strokes in another order, or take one out of a sample | the same place: pull it up, sideways, or down; or tap it, then the keys | `SliderTest.strokesAreTiedRearrangedAndRemoved` |
| Take a letter sample back to the word it came from, or open that word in its document | hand, letters: pick one, its word; open its page | `HandTest.lettersFromAPageLeadBackToItAndMendIt` |
| Rebuild averages of letters and words | hand, letters, more: work out the averages again | `HandTest.practiceTeachesLettersAndTheyAreLookedAfter` |
| List which letters are written alike | hand, letters, more, written alike | `HandTest.practiceTeachesLettersAndTheyAreLookedAfter` |
| Learn letters as you write (on or off) | hand, letters, more, learning | `HandTest.practiceTeachesLettersAndTheyAreLookedAfter` |
| Only keep whole-word forms that are in the word list (on or off) | hand, words, more, the word list | `HandTest.practiceTeachesLettersAndTheyAreLookedAfter` |
| Export your letters | hand, letters, more, learning | `HandTest.practiceTeachesLettersAndTheyAreLookedAfter` |
| Forget all collected letters, or all style history | hand, letters, more, learning; asks first | `HandTest.practiceTeachesLettersAndTheyAreLookedAfter` |
| Collect handwriting samples by copying words, sentences, numbers and punctuation | hand, **practice**; also your own return mark | `HandTest.practiceTeachesLettersAndTheyAreLookedAfter`, `yourOwnReturnMark` |
| Repair a word's letters from your samples, rebuild it, or undo that | the blade, word | `HandTest.lettersFromAPageLeadBackToItAndMendIt` |
| Analyse the rhythm, speed, position and Fourier makeup of ink, with the number of harmonics and seconds shown | hand, practice: open the graphs | `HandTest.graphsOfTheWriting` |
| Recognise drawn gestures, shapes and emoji, to test the recogniser | settings, machine: try it | `HandTest.theRecogniserIsTried` |

Left- or right-handed: settings, **write with** (`SettingsDrawerTest.theHandMovesTheRail`).

The eraser: **erase**, held or lit, or the pen's own button with any key lit. Only the ink under it goes; one rub is one undo; locked layers and pictures are left (`EraserTest`).

The apparatus and the pivots come off the rail and go back to it (`RailTest.theInstrumentComesOffTheRailAndGoesBack`). A flick of either one's red dot toward its place sends it home; the setting flick-home is for both (`FlickTest`).

After Android has ended and reopened Hone: the page, ink still on its way in, the colours and the way back are all there. Turned sideways and back, and with the keyboard up and down: `AgainTest`.

## Added on 23 December 2026
| What | How | Test |
|---|---|---|
| Back up everything into one file, and put it back with bring in | settings, machine: back up | `BackupTest` |
| Bring in the documents, letters and words of another Hone, from a copy of its files; again later, for what is new | settings, machine: bring in | `BringInTest` |
| The page goes back when a hand moved it, stops coasting when the pen comes near, and takes a longer drag just after writing | nothing to do | `StillTest` |
| The apparatus is never folded out of its tray; a tap on the red dot slides its legs and arrow in | tap the red dot | `OpenTest` |
| The apparatus and the cursor are separate, everywhere: a text field has the cursor itself, and the apparatus stays as it stands | type in any field; drag the cursor, pull an end of what is selected, tap it for paste | `FieldCursorTest` |
| The cursor as picked, unfolding from its own circle and folding back into it, with no part in the apparatus: under the line in handwriting, a plumb line in typed text, longer but no thicker by a drawing; the pen carries it from right on it, and the plumb line's foot sizes the letters | drag it, tap it for its keys | `CursorTest`, `CursorHandTest`, `CursorFigureTest`, `OpenTest` |
| Switches show both choices, the current one filled | | `TrialsTest` (picture `trials-drawer`) |

## Experiments, each with a switch, on to begin with except the tap sign
| What | How | Test |
|---|---|---|
| Read any line of construction, keep it without ink, or ink it exactly | tools, width, experiments: read construction; then tap a line | `ReadTest`, `ReadLargeTest`, `LocusTest` |
| A pulled arrow clicks where its circle equals another, half of it or double | click at matching reaches | `TrialsTest.reachesMatch`, `FeelsTest` |
| A sign beside the red dot while a tap slides its parts in | show what a tap does | `TrialsTest.theSignSaysWhatATapDoes` |
| Pulling the arrow turns into turning it, or back, without letting go | pull and turn in one drag | `TrialsTest.pullThenTurnInOneDrag`, `FeelsTest` |
| Undo and redo go over the instruments' moves too, in the order it all happened | undo the instruments too | `UndoTest` |
| A chain folds into one pivot, is kept on the rail, named, pulled out again, linked like any pivot, and opened | fold a chain into one pivot; hold its last tip on its first dot | `FoldTest`, `FoldLargeTest`, `MachineTest` |
| A closed line you drew becomes the pivots that draw it, with fewer or more arms | make pivots that draw your ink; select the line, make pivots | `FoldTest.inkIntoPivots`, `MachineTest` |
| The apparatus's tip between two walls rolls a pivot (cycloids, waves); a pivot's tip on its red dot is drawn out into a spiral | straight tracks turn pivots | `BranchTest`, `MachineTest` |
| Several arms from one dot, all drawing at once; the upper one comes off when it is pulled | several arms from one dot; carry a dot onto a linked dot | `BranchTest`, `LinkageTest` |
| Two tips on one dot: rods that keep their lengths and stop where they can go no further | two tips on one dot; pull a moving dot or tip with the pen, tap a dot to fix or free its arrow | `BranchTest.rods`, `LinkageTest` (four-bar, Peaucellier's straight line) |
| A pivot's tip clicks onto ink, a construction line or a chain's curve, and the pen goes on along it | every line is a rail; pull the tip to where its circle touches the line | `CurvesTest`, `TrackTest` |
| A second apparatus with its own place on the rail, one in each hand if you like; what has a width, a picture under its legs or folds away is the one last touched | a second apparatus | `TwoTest` |
| A joint of a chain moves by itself and every other stays pinned, the last tip too; a finger on an arm, or dragging its red mark, carries the whole chain | move one joint at a time | `JointsTest`, `OneJointTest` |
| A pivot's tip clicks onto the ellipse of a string, a circle that is fitted already onto a second ellipse (its string gives way), and the pen draws through all of them in one line | ellipses join the chain | `OvalTest`, `OvalRailsTest` |
| An ellipse's second arrow clicks onto another ellipse, a pivot's circle or a line, anywhere the two can touch: the dots stay, and the arrow takes the length that makes them touch. The pen draws through all of them in one line, the arms turning along, and then they go back to where they join | ellipses join the chain | `HingeTest`, `HingesTest` |
| Every joint comes apart the same way: pull the arrow's tip off it, or tap its red mark. Off a dot, the dot stays; off another tip, the other circle stays. A small pull holds, and turning a tip round its own circle never parts it. The apparatus's arrow does the same. To move a dot, drag the dot | pull a joint apart | `PullTest` |
| A tap on the red dot of a pivot that is joined to nothing sets it back as it came out: arrow up, its first reach, not tipped, not folded. Undo takes it back. Among gears and rods the tap does what it did | tap a pivot to set it back | `SetBackTest` |
| A foot on a wall takes no joint apart: the red dot is held to the glass, the pivots stay on the page, and the arrows between them give. Off the wall it is all still there. Between two walls the pen on the dot rolls or winds what is joined, and a finger moves only the apparatus | the apparatus is a pivot | `WallJointsTest`, core `WallTest` |
| Open calipers are a ruler, on no wall: a finger slides the dot between the legs (across the line, or pushed on past a leg, it carries it all), a pen on it rules the line, from red tip to red tip. Between two walls the line goes to the very edge | open calipers are a ruler | `WallJointsTest` |
| While the dot is in the middle, one leg pulls the other out or in with it. Off the middle each moves alone. A finger sliding the dot feels the middle as a click. A leg pulled onto a wall goes there alone | legs open together | `LegsTogetherTest` |
| Where the dot is between the legs: the same tick on both halves while they are equal, or else each half's length | how far the dot is from each leg | `LegsTogetherTest` |
| Circles down to a radius of 1: an arrow let go close to its dot turns inside out, its triangle outside its tip, and can be pushed on in. A pen on that triangle turns it, further out than the line it draws | small circles | `SmallCircleTest` |
| At rest the arrow's tip is on the line between the legs' red tips, on a wall too, where it points to their side. Pulled out or pushed in it leaves that line, and it clicks as it comes back there; between open legs a finger can pull it straight out as well as turn everything with it. The pen on the resting arrow rules that line. The red tips settle on pivots' dots and free tips too, and also while the arrow is out | the arrow lines up with the red tips | `LevelTest` |
| A tap of the pen on a red tip marks the page there with a red cross, and another takes it away. It lies over everything, is no ink and joins no drawing. The red dot, the red tips, the pivots' dots and every arrow settle on it, while settling is on. The eraser and undo take it away too, and **take all marks away** (tools, width) takes all of them. Kept with the page | mark the page with a red tip | `MarksTest` |
| The gesture map (settings, **gestures**): what every gesture does on a pivot and on the apparatus, in every state, as blocks to be moved to another gesture, and the arrows between the states follow. What is changed on the pivot changes on the apparatus, unless it has its own; what is changed on the apparatus stays there. New things a gesture can do: lock a pivot, copy it, show its measurements, make a whole chain larger or smaller | your own gesture map | `HandsTest`, `GestureBoardTest`, core `GestureMapTest` |
| The rules of the instruments, held to by random gestures: a joint is true or gone, and only a hand on it ends it; a hand moves what it holds; the page moved and back changes nothing; undo has it all back. `LAWS=1500` runs more of them, `LAW=82,895` only those | | core `LawTest` |
| The pen on a pivot's red dot writes or draws, as anywhere on the page; a finger carries the dot. Out of the supply the pen still brings a pivot | the pen never moves a pivot's dot | `SetBackTest` |
| A finger that holds a pivot's arrow until it clicks, then slides away, tips its triangle toward the finger, finer the further off it is: the circle becomes a spiral that grows by the same proportion every turn. It stays when the finger lifts, and the strip says how much it grows. Lifted without a slide it goes on: right, left, outward. The pen draws the spiral, circles click onto it, undo takes the tipping back. Not for linked pivots or the apparatus | tip an arrow for a spiral | `SpiralTest`, `SpiralsTest` |
| A lesson on drawing a straight line from two pivots: two arrows of one length, turning against each other. Tips and second arrows click onto that line too | tools, **lessons**; no switch | `HingeTest.aStraightLineFromTwoCircles`, `StraightLineTest` |
| Pivots, and the apparatus with no foot on a wall, are pins in the page: they move and grow with it, also out of sight. A red triangle at the edge points to each, larger the nearer it is; a tap brings it back. Each page keeps its own while Hone runs | pivots are pins in the page | `PinsTest` (both of them) |
| Out on the page with no foot on a wall, the apparatus is one of the pivots: tip to tip, gears, strings, several arms from its dot, ellipses, anywhere in the chain, both apparatuses at once. Its legs still measure. On a wall it is the chain's host as before; put away, it leaves the chain. Not during a practice lesson | the apparatus is a pivot | `GuestTest` (both of them) |
| While a line is drawn along pivots that are partly out of sight, the page slides gently with it | the page goes along with the line | `AlongsideTest`, `DriftTest` |
| The apparatus goes wherever a pivot can in a chain: tips, dots, gears and strings | the apparatus is a pivot | `GuestTest` |
| The page slides gently along while a curve is drawn whose pivots are partly out of sight | the page goes along with the line | `AlongsideTest` |
| All of them on at once | every switch | `TrialsTest.everythingOnTogether` |
| Clicks every 15 degrees at every reach, stronger at 30, 45, 60 and 90 | the same clicks at every reach | `TrialsTest.theSameClicksAtEveryReach`, `FeelsTest` |
| The pivots' thin lines, and the apparatus's circle, stand out from what is behind them: same hue, a deeper or paler shade | guides stand out from the page | `GuidesTest`, `GuideColourTest` |

## Not checked
- Anything on the real tablet: how it feels, how smooth it is, and whether a finger can hold a key while the pen is down.
- Google's reader and its other models: the tests have no recogniser, so they check that the drawing and the chosen model reach it, not what it answers.

## Fixed: late dots and crosses
- A dot put over a word already on the page joins it from as high as an i's dot goes (1.4 letters; it was 0.4, so most became items of their own). Tested by pen in `LateMarksTest`: heights, writing sizes, a whole line marked afterwards, and between two lines.
- While the text cursor stands by a word, the pen over that word writes on it; a finger still moves and taps the cursor.

## Fixed: two samples that are the same
- Deleting, moving or merging one letter or word sample also took away any other exactly like it, and putting it back returned only one. Each is now taken by itself (`EqualSamplesTest`).

## Fixed: letters learned before their dots
- A word read before its late dot taught an i without a dot, and enough of those took the dot off your average. The same ink read again with its marks now takes the place of the sample without (`EqualSamplesTest.lateMarksCompleteWhatWasLearned`). A word that gets a late mark is read again, so a wrong reading doesn't stick, unless you had confirmed it.

## Fixed: closing and typing
- Closing Hone while the page was still being laid out could crash it (`AgainTest`).
- Pressing **type** with the cursor off the page brings it into view at once.

## Fixed: a turned drawing
- A drawing that was turned kept showing as it was until the page was next tidied. Drawings are now always shown from their own ink (`ToolsTest.turningAndSizing`).

## Fixed: details behind their drawing
- Uncoloured ink was painted under coloured ink and pictures whatever the order, and new ink went onto the Drawings layer even over a drawing on a layer further forward. Now the order holds, and new ink goes no lower than what it is drawn on, unless a layer was chosen (`DetailTest.plainInkOnColouredInkIsInFront`, `aLayerChosenToDrawOnIsKeptAndAnotherIsNotFallenBehind`).
- Lines crossing on a drawing are its shading, not a table (`DetailTest.crossedLinesOnADrawingAreShadingNotATable`).
- Several drawings moved together were laid out in one row. Each keeps its place now.

## Fixed: lines under what was drawn before them, and big drawings slowing the pen
- What is drawn last is on top (voidfemme, 12/29). A line joined the smallest drawing that surrounded it even when another drawing lay over that one there, so lashes drawn last came out under the skin. It now joins the front one of those it lies on, or stands on its own (`EyeTest.lashesAreOnTopOfTheSkinDrawnBeforeThem`, `DetailingTest.whatIsDrawnLastIsNotPutBehind`). A line drawn behind something on purpose needs **to the back**.
- Each finished line was held against every point of every drawing near it. Now only the parts that could be near are looked at (`InkStroke.runs`), and what is worked out about a line is kept (`DetailingTest.aDrawingOfManyLinesIsNotReadThroughForEachNewOne`).
- A drawing that grew left or down had all its lines made and painted anew. They are kept now, and of a long line only the part in the changed band is painted (`EyeTest`).

## Fixed: tables drawn row by row
- Rows drawn first and columns after went in as separate drawings, and the lines jumped to the end of the text. Lines drawn with **draw** now stay where they were drawn, and a line that makes a table with loose ones already there gathers them, however long the pause (`InsertTest.linesDrawnSlowlyInAnyOrderStillMakeOneTable`).

## The colour compass
Any colour can be picked by hand as well as typed. Its key (**another** in tools and on a drawing's blade, the colour's own name in the theme) turns red and the compass unfolds under it.

- The hand points at the colour, and the circle on it is how light it is: white in the middle, black at the rim. A finger anywhere on the disc puts it there. With **snapping** on it settles on the nearest of the 84 fields; off, it goes anywhere.
- Outside the disc, past the margin the hand's arrow stands in, one field shows the colour picked, over the column it is in. A finger that starts out there turns the hand and leaves the light as it is.
- The whole hand, with its circle and its pivot, is in the colour being picked, and so are the rulers' circles. Round them is a line of black (white at night), or the other of the two round a colour that would swallow it. The field in the ring gets an outline only when its colour is less than 3 to 1 against what the drawer is painted in.
- **strength** is how far the colour is from grey. **how solid** is there only for the theme, the one place where colours can be seen through.
- **was** goes back to the colour it was when the compass came out. **on this page** has up to six colours the page's ink has already.
- Only the compass changes under a moving finger. The colour is set when the finger lifts: one step to undo each time.
- A grey or a black has no colour to turn, so the disc then offers colours of middling strength, unless the strength was put at nothing by hand.
- While a drawing's colour is being picked, the yellow mark is left off it, since it would tint the colour. Its two handles still show that it is selected.
- Undo and redo now show at once in whatever is open for the drawing (its colour, its keys).
- With a screen reader or arrow keys: colour by colour round the disc, lighter, darker, and strength in fives.

Tested by touch in `ColourPickerTest`, upright, sideways, at night, left-handed and in large text; the arithmetic in `ColourCompassTest`. Not tried on a tablet. Words have no picked colours yet, only the six keys.

## Fill
Press **fill** on the rail, or hold it, and tap inside a shape with the pen. It is filled in the colour for new drawings.

- The ink blooms from where the pen touched and seeps to the shape's edges, under its lines, as into paper: quicker along some of it than the rest, and round what is in the way (voidfemme, 12/30). It takes 0.6 to 1.8 seconds, by size. Nothing waits for it: the shape is filled from the start, and an undo, the eraser or a move ends it. A new colour seeps over the old one. With Android's animations removed the colour is there at once (`FillPageTest.itSeepsInFromWhereThePenTouched`, `SeepTest`).
- The outline needn't meet: gaps up to 14 dp are closed. tools, colour: **closes gaps up to** changes that. When a shape is more open than that, nothing is filled and the bottom line says so.
- The fill is part of the drawing it is in. It lies just over what was seen there before and under the lines round it, and reaches in under them, so no paper shows between. With another layer chosen to draw on, it goes there as a drawing of its own.
- Another tap in another colour changes that fill; it doesn't lay a second one on top. One undo takes one tap back.
- It is a shape, not many lines: a few dozen points for what takes thousands to shade by hand.
- The eraser takes out of it only what it goes over. Moving, sizing, turning, splitting, SVG and PDF take it along. Changing a drawing's colour changes its lines; a fill keeps its own.
- What is drawn or written over a fill is on top of it.
- Pictures and table cells are not filled.

Tested by touch in `FillPageTest` and `FillKeySidewaysTest`; finding the region in `FillTest`. Not tried on a tablet.

## When something can't be done
It used to be only a line of text under the page. Now what refused reacts where it is, with a quiet sound, and the way on is shown (voidfemme, 12/29). `BAUHAUS.md` says what each looks like.

- Everything goes through one place: `HonePage.Host.refuse`, with `end`, `wrong`, `needs` and `failed` as the short ways to say it. Whoever refuses gives what it knows of where (`Spot`); `Refusals` draws and `Feel.refused` sounds it. A new refusal needs one line. `say` is only for what went well.
- A field that is given something that can't be shows what was typed struck out beside what fits, whichever field it is.
- Fill that finds a shape open marks the opening itself.
- A pivot's tip let go where it can't be joined is marked, and when a meeting is in the way, so is its red line (`PivotLayer.onRefuse`).
- The next touch ends it. A finger that keeps pushing is told once. With Android's animations off nothing travels.
- **settings, fit to you**: **show what went wrong** turns it off, and **sound** sets how loud it is. The sounds are `stop`, `wrong`, `not-yet`, `here` and `failed` in `tools/make_sounds.py`, and can be replaced like the others.

Tested by touch in `RefusalTest`, `RefusalSidewaysTest` and `RefusalPivotTest`. Not tried on a tablet, and the sounds have not been heard on one.

## Words that came out stretched
Tidying bent some words out of shape, most of all short ones with a tail ("left", "up", "of").

- The line a word stands on is found from the bottoms of its letters. With one or two feet and a tail, the tail's end was taken for a foot, so the line came out as steep as a cliff and the letters four times too tall. Tidying then straightened a word that was straight.
- No line steeper than `Metrics.STEEPEST` is believed: the one that most feet stand on is looked for instead. A word that still doesn't agree with the words beside it is tidied by theirs, and none is made more than 1.35 times larger or smaller.
- Pages written before are measured again when they are opened. The ink itself was never changed.
- In grid mode ("letters in even cells") each word measured its own cell. One of mostly tall letters ("all", "still") took their height for a small letter's, and its joins were pulled up to three times too long. Every word of a page now has the same cell.
- There, a bar across a word's letters goes along with the letters under it, and a letter with no ink of its own gets no empty cell. A word whose letters weren't found for sure, or not from left to right, keeps its shape.
- Your usual shape of a word is worked out from samples at one size, each counting the same. One kept at the wrong size used to widen it.

Tested in core `StretchTest` and by pen in `StretchPageTest`.

## Your own emoji
Nothing is an emoji until you say so. Select a drawing, open **word**, type the emoji as what it says, and press **keep as emoji** (voidfemme, 12/30).

- It is kept among your whole words, under hand, words, where it can be looked at and removed.
- From then on the same drawing is read as that emoji, at any size, and typing the emoji draws yours. One is enough; two or three are read more surely.
- Naming a drawing keeps nothing by itself. Once an emoji is yours, correcting a word to it adds that drawing as another example.
- A drawing has to be close to one of yours, made of as many strokes, and clearly closer to it than to any other emoji of yours. Otherwise it is read as letters, as before.

Tested by pen in `EmojiPageTest`, the shapes in core `EmojiTest`. Not tried on a tablet.
