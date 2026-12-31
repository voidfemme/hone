# Hone

A word processor for handwriting, for Android tablets with a pen. You write by hand, and the words flow, wrap, get styled, searched, linked and tidied while staying your own ink. It is also a drafting table: one instrument, the apparatus, draws and measures lines, arcs and circles, and its pivots chain into curves and gears.

**Hone is in early development and there is no release yet.** Keep copies of anything you care about: settings, machine, **back up** puts everything into one file.

## What it needs

- Android 11 or newer. It is designed for a tablet with a pen, and made on a Samsung Galaxy Tab S6 Lite.
- Internet, only to download Google's handwriting models, about 20 MB for each language.

## Building it

You need the Android SDK and Java 17 or newer. Put `sdk.dir=/path/to/Android/Sdk` in `local.properties`, or set `ANDROID_HOME`.

```
./gradlew :hone:installDebug
```

The tests run on the computer, without a tablet:

```
./gradlew :hone-core:testDebugUnitTest :hone:testDebugUnitTest
```

## Finding your way

| | |
|---|---|
| `hone/` | the app: the page, the drawers, the instrument's views |
| `hone-core/` | documents, layout, reading, and the instrument's rules. No screens |
| `inkcore/` | the pen: taking in and painting strokes |
| `vimwiki-hone/` | a Neovim plugin that keeps a [vimwiki](https://github.com/vimwiki/vimwiki) and Hone's pages the same |
| `docs/` | how it is designed, and why. Start with `CODE.md` and `DESIGN.md` |

The `legacy` branch is the first version of Hone. It is kept to look back at and isn't worked on.

## License

[WTFPL](LICENSE), by voidfemme. Three parts have their own terms: the Jost typeface (SIL Open Font License, in `hone/src/main/assets/fonts/`), the [names of colours](https://github.com/meodai/color-names) (MIT, in `hone/src/main/assets/colours/`) and Google's ML Kit, a library fetched when the app is built.
