# Hone Next

Read `docs/BRIEF.md` first. In short:

- The apparatus and the pivots are finished. Never edit `hone-core/.../core/apparatus/`, `ApparatusLayer.kt`, `PivotLayer.kt`, `WetInk.kt` or `Feel.kt`, nor `InstrumentUnchangedTest.kt`, its `Places.kt` or `hone/src/test/resources/instrument/`. If their tests fail, undo what you did.
- Work only in this folder. Don't look at any other version of Hone.
- Finish each part, with tests that go through the interface, before starting the next.
- The app id is `dev.voidfemme.hone.next`. Never touch `dev.voidfemme.hone` on the tablet.
- Give exact commands. Never suggest `git clean -fd`.
