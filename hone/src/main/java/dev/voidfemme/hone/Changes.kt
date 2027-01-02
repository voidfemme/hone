package dev.voidfemme.hone

/** What changed in Hone, oldest first: each version's notes are written once, at the end of a document of their own. */
object Changes {
    val all: List<List<String>> = listOf(listOf(
        "Hone has a new interface, built around the apparatus.",
        "The rail holds the instruments, the keys for the pen, and seven names. Press a name to open its drawer. Or pull it toward the page, slide to a key and let go: that is one stroke for anything you do often.",
        "Your documents are pages joined by links. The map shows where you are, what links here and where it leads.",
        "Redo is there beside undo. Pull either to run through your changes.",
        "The eraser takes away only the ink under it.",
        "Deleted pages are kept for 30 days, under loose pages in the map.",
    ), listOf(
        "All seven names on the rail open now: tools, text, insert, page, map, hand and settings.",
        "Hold a word to choose it, and its keys come to it. Tap between words for the cursor, and tap the cursor for its keys.",
        "Hand shows every letter and word Hone has learned from you. Practice teaches it more.",
        "Page finds and replaces, in typing or in your own handwriting.",
        "Draw the lines of a table in any order, then press table in insert.",
        "Dots and crosses written late find their word, and your letters keep them.",
    ), listOf(
        "An experiment, off until you turn it on in tools, width: read construction. Tap a circle, track or curve the instruments show, and its measures come out. Keep it as a thin dashed line that is never ink, or ink it exactly.",
    ), listOf(
        "More experiments, each off until you turn it on in tools, width.",
        "Chains: hold a chain's last tip on its first dot and it folds into one pivot, kept on the rail to pull out again. Carry a dot onto a linked dot for a second arm. Put two tips on one dot and the arms become rods.",
        "Lines: a pivot's tip can click onto ink or a chain's curve. The apparatus between two walls rolls a pivot, or winds a spiral. Select a closed line you drew and make the pivots that draw it.",
        "Hands: clicks at matching reaches and every 15 degrees, folding in place, a sign for what a tap does, pull and turn in one drag, and undo for the instruments too.",
        "Writing: a cursor of its own, so the apparatus can stay out while you write.",
    ), listOf(
        "Drawings now grow and shrink with the page, so lines that meet still meet. Drawings that had come apart go back together when you open their page.",
    ), listOf(
        "Two fingers now zoom the page, and nothing on it changes: the lines break where they did, and a length still measures the same. Drag any way to move about. Near its own size the page clicks to fit the width.",
        "Text size is its own setting, in text. It changes the writing and leaves your drawings alone.",
    ), listOf(
        "The apparatus and the cursor are two separate things. The apparatus never turns into the cursor, in text boxes either, and stays where you put it. The switch for it is gone.",
    ), listOf(
        "Fit the width now takes in your drawings: when one lies past the edge, the page goes further away until all of it shows. Heading bands reach as far as the drawings do.",
    ), listOf(
        "A page opens fitting the width, drawings and all, and going back returns you to where you were on it.",
    ), listOf(
        "A line over the page takes you back to the page you were on, to the opening page, and to the nearest hub: a page that leads to many others. Each says where it goes.",
        "To rename a page, press its name in that line. In the map, any page can be renamed.",
        "The way back is kept when Hone is closed. Android's back takes it too, once nothing is open or chosen.",
        "The cursor's keys for moving it are called left and right now, so back only ever means the page before.",
    ), listOf(
        "Hold a to-do and press gather: every open box in your pages comes together, here or on a new page. Tick one there and the page it came from is ticked too. Tap its words to go to it.",
        "Tap the list's own sentence to change what it gathers: open or ticked, from every page or only some, and in what order. Delete the sentence and the list is gone, and your to-dos are not.",
        "Boxes in tables and in blocks beside the text can be ticked too.",
    ), listOf(
        "The cursor is simply there or not. It no longer folds, splits or swings, and it blinks like an ordinary caret.",
        "Tapping the page only places the cursor. Its keys come when you tap the cursor itself, and go when you tap it again or anywhere else. In a table, the table's keys come with them.",
    ), listOf(
        "Flick a pivot's red dot toward its place on the rail and it flies home, as the apparatus does. From a chain, only the pivot you flick goes.",
    ), listOf(
        "What you draw on a drawing is now part of it, and lies on top: detail a flower and it stays one flower. Undo takes the last of it off, and split gives back the drawing and its details in two. Lines from the instruments still stand by themselves. The switch is in tools, line.",
        "Drawings are chosen by their ink, not in rows. Hold one with a finger and drag: every drawing the frame reaches is chosen. A ring drawn with select takes what is mostly inside it. The lines themselves are marked.",
        "Several drawings moved together keep their places, and join is the first key when more than one is chosen.",
        "Uncoloured lines drawn over coloured ones or a picture no longer show behind them.",
    ), listOf(
        "Back up everything into one file: settings, machine, back up. Bring in, just under it, puts it all back, here or in another Hone.",
    ), listOf(
        "The eraser keeps up on a drawing with hundreds of lines, where Hone used to stop answering. The rest of a drawing also stays where it is when you rub out its lower left corner.",
    ), listOf(
        "Fill, a new key on the rail: tap inside a shape with the pen and it fills with your drawing colour, under the lines round it. Outlines needn't quite meet; tools, colour says how wide a gap it closes. Tap what is filled to give it another colour.",
        "What is filled is one shape and part of its drawing, so it moves and grows with it, and the eraser takes away just what it goes over.",
    ), listOf(
        "Hold a heading and press gather for a contents list that stays right, or every page's headings. Hold a linked word for everything that links to the same page, or gather a tag's pages from page, title and tags.",
        "Draw a clock and let it tell the time: hold a hand, press motion, and say whether it is the hour, the minute or the second. A drawing can also follow a slider, or fill up as a list's boxes are ticked, and a readout can show the time or the date.",
        "A drawing can be a flip book. Select it, press motion, then frames, and draw each one right on the page; then flick the drawing to set it going. Copied drawings can be pasted now, too.",
    ), listOf(
        "Pivots are pins in the page. They move with it, out of sight too, and a red triangle at the edge points to each one out there: larger the nearer it is. Tap it to bring the pivot back.",
        "The apparatus lies on the page too. Put a foot on a wall and it stays where it is while the page moves.",
        "The apparatus can go anywhere a pivot can in a chain: a tip, a dot, a gear or a pin of a string.",
        "A second apparatus has its own place on the rail, just under the first.",
        "Move one joint of a chain and every other stays pinned, so an ellipse is easy to turn the way you want. Drag an arm to carry the whole chain.",
        "Ellipses join the chain: a pivot's tip clicks onto one, and the pen goes on from it to the circle and back.",
        "Draw along pivots that are partly out of sight and the page slides gently with the pen.",
        "The pivots' thin lines take their colour from what is behind them, so they show on any colour. Each of these has a switch in tools, width.",
    ), listOf(
        "Two ellipses can touch. Pull an ellipse's second arrow onto another ellipse, a circle or a line: it clicks where they touch, and the pen goes on from one to the other.",
        "A new lesson, a straight line from two circles: two arrows of the same length, turning against each other, draw a line. Circles and ellipses click onto it.",
        "Spirals. Hold a pivot's arrow until it clicks, then slide away: the triangle points at your finger, and the further off you are the finer it turns. Lift without sliding for right, left, outward.",
        "The lessons after the first minute notice again when a step is done.",
    ), listOf(
        "Every joint comes apart the same way: pull the arrow's tip off it, or tap its red mark. To move a dot, drag the dot.",
        "Tap the red dot of a pivot by itself and it is as it came out again.",
        "The pen no longer carries a pivot's dot. It draws there, and a finger carries.",
    ), listOf(
        "Fill blooms: the ink spreads from where the pen touched and seeps to the edges of the shape.",
        "A foot on a wall takes no joint apart any more: the pivots stay on the page and the arrows between them and the red dot give.",
        "Open calipers are a ruler. Slide the red dot between the legs with a finger, and rule a line with the pen on it, up to the red tips or the very edge of the paper.",
        "While the red dot is in the middle, one leg pulls the other along. Off the middle, each half of the line says how long it is.",
        "Circles as small as you like: let go of an arrow close to its dot, and its triangle turns to the outside.",
        "At rest the arrow is level with the red tips. Pull it out or push it in, and it clicks when it is back in line. The pen on it there rules that line.",
        "Tap a red tip with the pen to leave a cross on the page. Dots, arrows and red tips settle on it, and it never becomes part of a drawing. Tap it again to take it away.",
    ), listOf(
        "The gesture map, in settings under gestures: what every gesture does on a pivot and on the apparatus. Move a block to another gesture, and that is what it does from then on. The apparatus follows the pivot, unless you give it its own.",
        "New things a gesture can do: lock a pivot in place, copy it, show how long its arrow is, or make a whole chain larger or smaller.",
        "Draw your own calculator: three new lessons under tools. Crosses and one line on the page, and the calipers add and multiply on them; then the pivots add arrows.",
        "The calipers' red tips settle on the last arrow of a chain, too.",
    ), listOf(
        "Letters and words, under hand, have a list that scrolls by itself. The examples of the one you choose stay beside it. The settings that stood below are under more.",
        "One search looks through every example: by the letter or word, by the word a letter came from, or by the page it was written on.",
        "Select a word and press forms: how else you have written it, and each of its letters. Press one to see them all.",
    ), listOf(
        "Your pages can be the same as a vimwiki on your computer. Turn it on in settings, machine, and pair the computer once; from then on Neovim syncs over your own network. Edit a page on either, or on both: different words are joined, and where the same words changed you choose.",
        "What nobody changed stays as it was, on both: your ink on the page, and every letter and space in the wiki's files. Words that come from the wiki are typed; written between two pairs of semicolons there, they come in your own letters.",
        "To-dos can be begun, half done, nearly done or dropped, as in vimwiki. A box with others set in under it fills up as those are ticked.",
    ), listOf(
        "Write examples by hand: in hand, letters or words, press new, or write another under a name. Say what it says and write it.",
        "A word's strokes pull taut into one line, in the order you wrote them, with a red circle for each place where a letter ends. Slide a circle and it clicks where you lifted the pen. Slide a stroke to change when it was written, or pull it down and out to remove it.",
        "Pull a stroke up to an earlier letter and it belongs to that one too, so one dash can cross every t in a word.",
        "A word and its letters are one thing now: change where a letter ends, and the word and the letters beside it change with it. Pick an example and press its letters, or its word.",
        "Numbers are learned digit by digit and are never words. Words are kept without the punctuation round them, so hello, and hello- are both examples of hello. What was kept before is sorted the same way, and the numbers' ink is put by, not deleted. A letter you name with two or more characters goes to words.",
        "Digits beside each other come out equally tall, on the line and evenly spaced when your writing is tidied. On the grid each digit has a square of its own.",
    ), listOf(
        "The punctuation cut off a word is kept too, by itself among the letters: hello- is an example of hello and one of the dash. Old examples are sorted the same way. What stands inside a word stays, so dont and don't are two words.",
        "Name a letter with two or more characters, like th, and its strokes come up on the slider. Set where each letter ends, and it is kept as a t and an h, not as a word.",
        "The lists of letters and words open sooner, and say so while they are being read.",
    ))
}
