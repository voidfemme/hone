package dev.voidfemme.hone.core.apparatus

class CalipersTest {
    @org.junit.Test fun parsesWhatYouType() {
        assertEquals(Calipers.Length(5.0, LengthUnit.CM), Calipers.parse("5 cm", LengthUnit.PX))
        assertEquals(Calipers.Length(50.0, LengthUnit.MM), Calipers.parse("50mm", LengthUnit.CM))
        assertEquals(Calipers.Length(2.5, LengthUnit.IN), Calipers.parse("2,5\"", LengthUnit.CM))
        assertEquals(Calipers.Length(2.0, LengthUnit.IN), Calipers.parse(" 2 inches ", LengthUnit.CM))
        assertEquals(Calipers.Length(300.0, LengthUnit.PX), Calipers.parse("300px", LengthUnit.CM))
        assertEquals(Calipers.Length(4.0, LengthUnit.CM), Calipers.parse("4", LengthUnit.CM))
        assertEquals(Calipers.Length(0.5, LengthUnit.CM), Calipers.parse(".5", LengthUnit.CM))
        assertEquals(null, Calipers.parse("five", LengthUnit.CM))
        assertEquals(null, Calipers.parse("3 ft", LengthUnit.CM))
        assertEquals(null, Calipers.parse("0", LengthUnit.CM))
    }

    @org.junit.Test fun convertsBothWays() {
        val mmPerPx = 25.4 / 160.0     // a 160 dpi screen
        org.junit.Assert.assertEquals(160.0, Calipers.toPx(Calipers.Length(1.0, LengthUnit.IN), mmPerPx), 1e-9)
        org.junit.Assert.assertEquals(2.54, Calipers.fromPx(160.0, LengthUnit.CM, mmPerPx), 1e-9)
        org.junit.Assert.assertEquals(42.0, Calipers.toPx(Calipers.Length(42.0, LengthUnit.PX), mmPerPx), 1e-9)
        assertEquals("160 px · 2.5 cm · 1.00 in", Calipers.reading(160.0, mmPerPx))
    }
}
