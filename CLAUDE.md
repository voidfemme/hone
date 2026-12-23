# Hone Next

Read `docs/BRIEF.md` first. In short:

- The apparatus and the pivots are finished. Since 22 December 2026 `hone-core/.../core/apparatus/`, `ApparatusLayer.kt`, `PivotLayer.kt`, `WetInk.kt` and `Feel.kt` may be edited, but only where an experiment needs a place to connect. Experiments live in new files, behind a switch that is off by default; with it off, everything is as it was.
- Never edit the tests that guard them: `hone-core/src/test/.../core/apparatus/`, `InstrumentUnchangedTest.kt`, its `Places.kt` or `hone/src/test/resources/instrument/`. If they fail, undo what you did.
- Work only in this folder. Don't look at any other version of Hone.
- Finish each part, with tests that go through the interface, before starting the next.
- The app id is `dev.voidfemme.hone.next`. Never touch `dev.voidfemme.hone` on the tablet.
- Give exact commands. Never suggest `git clean -fd`.
