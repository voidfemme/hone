# Brief: design and build the interface for Hone

**Kept as it was given.** Since 29 December 2026 this project is Hone's `main`, and the other copy it speaks of is the `legacy` branch. Where this and `CLAUDE.md` differ, `CLAUDE.md` is right.

You are in the folder of a working Android app with its interface taken out. Hone is a word processor for handwriting: you write with a pen, and the words flow, wrap, get styled, searched, linked and tidied while staying your own ink. Everything it does is here, built and tested. Nothing here lets a person reach most of it. Your job is to design that and build it, completely.

Read these first, all in `docs/`:

1. `features.txt`: every option the interface must offer. The order means nothing.
2. `APPARATUS.md`: how the apparatus and the pivots work, and every state they can be in.
3. `BAUHAUS.md`: the principles the design must follow. `design-philosophy.md` is the longer background.
4. `CODE.md`: where things are and how to call them.

## What I want

- **A fully functioning interface, not a mock-up.** This project already works. I have often been given something half done with lots of bugs, and I don't want that. When you are finished, every line of `features.txt` can be reached and does its job on my tablet. No stubs, no "coming soon", no keys that do nothing.
- **Design the app around the apparatus.** It is the heart of Hone. Everything else should feel like it belongs to the same instrument.
- **As kinematic as possible.** Parts of the interface should move like parts of one linkage: attached to something, turning or sliding for a reason, following the hand. The more of the app that works this way, the better.
- **Gestures designed professionally, from research.** Before designing, look up published research and platform guidance on how people really use touch and pens on tablets: reach and grip, target sizes, accuracy, palm contact, two-handed use, discoverability, conflicts with Android's own edge gestures. Cite what you use, and say which decision came from it. When in doubt, follow what well-made drawing and writing apps do.
- **Bauhaus.** Form follows function. See `BAUHAUS.md`.
- **Good organization** of formatting, drawing options and tools, and settings. This matters most to me. Everyday things close, rare things findable, nothing in two places without a reason.

## The apparatus and the pivots stay exactly as they are

Behaviour, look and code. You organize the interface around them. You do not rewrite, restyle, wrap or "improve" them. That means these files are not to be edited:

- `hone-core/src/main/java/dev/voidfemme/hone/core/apparatus/` (all of it)
- `hone/.../ApparatusLayer.kt`, `PivotLayer.kt`, `WetInk.kt`, `Feel.kt`

You decide where the folded apparatus is kept, where new pivots come from, and what happens when the apparatus tells you something (see `HonePage.Host`). The places in the harness are arbitrary.

Their tests are the check. `InstrumentUnchangedTest` plays the same touches as were recorded on the original and compares every position and picture. The tests in `hone-core/.../apparatus/` cover the rules. They must pass, unedited, at every commit. Never record the reference files again, and never loosen a tolerance. If one fails, undo what you did.

**Changed on 22 December 2026:** the files listed above may be edited, but only where an experiment needs a place to connect. Experiments go in new files behind a switch, and with it off everything is as it was. (Since 23 December 2026 the switches start on, except the tap sign, and the apparatus is never folded on the page. Both are turned on by `HonePage`, so the layers by themselves are unchanged.) The tests, `Places.kt` and the recorded pictures are still never edited. `.claude/settings.json` blocks edits to those, and reading my other copy of Hone. Leave it as it is.

## Design it fresh

There is an earlier interface. You have not been shown it, on purpose, because I don't want it to influence you. So:

- Work only in this folder. Don't open my other folders (above all `~/programs/android/hone`), other projects' notes or memories, or anything about Hone online.
- If something in the code looks like a leftover hint of how an interface was arranged, ignore it.
- `MainActivity.kt` is a bare harness so the app runs. Replace it completely.

## How to work

1. Build it and run the tests before changing anything (commands below).
2. Do the gesture research. Write `docs/GESTURES.md`: findings with sources, and the gestures you chose.
3. Write `docs/DESIGN.md`: how everything is organized and why, with every line of `features.txt` given a place. Check that no gesture means two things in the same spot, and that none fights the apparatus, the pivots or the pen. Then show me two or three clearly different directions with simple pictures, and recommend one. This is the one time I want to be asked. After I choose, build.
   Three things have no operation yet, so decide them with me: there is undo but no redo, deleting a document can't be undone, and there is no eraser that works directly on the page.
4. Build in whole slices. Finish one part, with its tests, before starting the next. Commit each. The app must run after every commit.
5. Keep `docs/DONE.md`: each line of `features.txt`, how a person reaches it, and the test that proves it.

## What "done" means

- Every line of `features.txt` is reachable and works, and has a test that reaches it **through the interface**, with touches on real views, not by calling `HonePage` directly. `PageTest` and `InstrumentUnchangedTest` show how to do this on the desktop.
- All tests pass. Nothing was skipped, deleted or loosened to get there.
- It works upright and sideways, with the keyboard up and down, in day and night colours, with large system text, and after Android has closed and reopened the app.
- Nothing on screen covers the writing without being asked to.
- Writing stays as smooth as it is now. Smoothness comes before everything else. No heavy work on the screen thread.
- Every key is at least 48 dp and has a content description. No state is shown by colour alone.
- You have looked at pictures of every screen and state, and fixed what was wrong.
- You tell me plainly what you could not check, such as how it feels in the hand.

After writing code that uses an API you don't know well, look the API up and correct the code.

My tablet is a Samsung Galaxy Tab S6 Lite (SM-P610) with an S Pen. Design for the tablet. Phones and computers come later.

## Commands

```
./gradlew :hone-core:testDebugUnitTest
./gradlew :hone:testDebugUnitTest
./gradlew :hone:installDebug
```

It installs as "Hone Next" (`dev.voidfemme.hone.next`) beside my normal Hone, with its own separate data. Never change that id, and never uninstall or touch `dev.voidfemme.hone`.

Whenever you want me to install something, give me the exact commands. Never suggest `git clean -fd`.
