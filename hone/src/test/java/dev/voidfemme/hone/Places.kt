package dev.voidfemme.hone

import android.graphics.RectF

/** Where the folded apparatus is kept and where pivots come from, for [InstrumentUnchangedTest]. */
fun place(a: ApparatusLayer, p: PivotLayer, storage: () -> RectF?, supply: () -> RectF?) {
    a.storageRect = storage
    p.supplyRect = supply
    p.storageArea = supply
}
