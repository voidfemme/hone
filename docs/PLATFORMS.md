# Tablet, phone and desktop

One design, three layouts. The rail, the seven names, the strokes and the marks mean the same everywhere. Pictures: `design/4-drafting-map-screens.png`.

| | Tablet | Phone | Desktop |
|---|---|---|---|
| Rail | beside the page, away from the writing hand | along the bottom, for the thumb | left, always |
| Pull | out, then up or down | up, then sideways | mouse the same, or two keys: name number, then key number |
| Drawer | over the page's edge | upper part of the screen from the rail | stays open beside the page |
| Pen | S Pen | finger draws only while **draw** or **write** is lit; otherwise it moves the page | pen tablet; mouse acts as a finger |
| Best at | drafting and writing | reading, finding, jotting, following links | large drafting, the map beside the page, typing |

On a 360 dp wide phone the seven names are 51 dp each, just above the 48 dp floor.

## How hard is a desktop port?
**Moderate. The hard thinking is already portable; the drawing and pen input are not.**

Tested on 22 December 2026: `hone-core`, all 17,392 lines, compiled unchanged as an ordinary desktop program and passed **all 658 of its tests**. It needed one public library (`org.json`) in place of the copy built into Android. That covers documents, layout, tidying, the word matcher, tables, find, and every rule of the apparatus and pivots.

| Part | Size today | Work |
|---|---|---|
| Core | 17,392 lines | none to the code; change how the module is built |
| Ink capture and painting | 810 lines; 7 of 9 files use Android | new for desktop |
| Page, instrument views, files | 13,556 lines; 25 of 33 files use Android | separate the logic from the drawing, then a desktop version of the drawing |
| New interface | not written yet | write it once with desktop in mind |

What gets lost or needs care:
- **Pen pressure on Linux.** Plain Java windows don't report it as far as I could find. There is a third-party Kotlin library that reads pens through X11. Under Wayland, reports from other apps suggest it works through XWayland. This is the main risk, so it should be tried first, with your pen tablet.
- **Google's handwriting reader is Android only.** Desktop would read with your own samples alone, so words with fewer than 3 samples mostly stay unread. Words already read on the tablet keep their text.
- **Your notes on both.** There is no sync. The documents are files, so a synced folder is possible, but the same page changed in two places needs a rule.

## Is Kotlin fine for Linux desktop apps?
**Yes.** Kotlin on the desktop JVM is rated Stable by JetBrains, and Compose Multiplatform packages apps for Linux as `.deb` or `.rpm`. The costs are a bigger download, since it carries its own Java, a slower start than a C++ or Rust program, and the pen input above. With this much tested Kotlin, rewriting in another language would throw away your best asset.

## Order
1. Tablet, as in the brief, with the logic kept out of the Android views so it can be shared.
2. Phone, which is the same app with another layout.
3. A small desktop trial: one page, the apparatus, a pen with pressure. If that feels right, the rest.

The brief says "Phones and computers come later" and design-philosophy.md says not to scale one layout. Both still hold.

Sources: https://kotlinlang.org/docs/multiplatform/supported-platforms.html, https://kotlinlang.org/docs/multiplatform/compose-native-distribution.html, https://klibs.io/project/MohamedRejeb/compose-stylus (summary only), https://github.com/storytold/photocraft/pull/1070 (summary only)
