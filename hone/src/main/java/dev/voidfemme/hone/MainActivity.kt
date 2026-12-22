package dev.voidfemme.hone

import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import dev.voidfemme.hone.core.HexColor

/**
 * A bare harness, not a design: the page, the pivots and the apparatus, so they can be run and
 * tried on a device. There is nothing here to reach any of [HonePage]'s other operations.
 *
 * ARBITRARY: the two plain squares (where the apparatus is stored, where pivots come from) are in
 * the middle of the right-hand edge only because they have to be somewhere. Where they go, how
 * big they are, what they look like and everything else on screen is for the interface to decide.
 * Replace this whole file.
 */
class MainActivity : ComponentActivity() {
    private lateinit var page: HonePage
    private lateinit var storage: View
    private lateinit var supply: View

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = FrameLayout(this)
        fun square() = View(this).apply { setBackgroundColor(HexColor.withAlpha(Color.GRAY, 0x30)) }
        storage = square(); supply = square()

        page = HonePage(this, object : HonePage.Host {
            override fun say(text: String) = Toast.makeText(this@MainActivity, text, Toast.LENGTH_SHORT).show()
            override fun storage() = storage
            override fun supply() = supply
            override fun pivotReturn() = supply
        })

        val side = Ui.dpi(this, ApparatusLayer.storedSizeDp(this))
        val gap = Ui.dpi(this, 16f)
        root.addView(page.surface, FrameLayout.LayoutParams(-1, -1))
        root.addView(storage, FrameLayout.LayoutParams(side, side, Gravity.END or Gravity.CENTER_VERTICAL).apply { topMargin = -side; rightMargin = gap })
        root.addView(supply, FrameLayout.LayoutParams(side, side, Gravity.END or Gravity.CENTER_VERTICAL).apply { topMargin = side; rightMargin = gap })
        root.addView(page.pivots, FrameLayout.LayoutParams(-1, -1))
        root.addView(page.apparatus, FrameLayout.LayoutParams(-1, -1))
        root.setOnApplyWindowInsetsListener { v, insets ->
            val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
            v.setPadding(i.left, i.top, i.right, i.bottom)
            WindowInsets.CONSUMED
        }
        root.setBackgroundColor(Ui.theme.page)
        setContentView(root)
        root.post { page.open() }
    }

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean { page.hover(ev); return super.dispatchGenericMotionEvent(ev) }
    override fun onResume() { super.onResume(); page.resumed() }
    override fun onPause() { page.paused(); super.onPause() }
    override fun onLowMemory() { super.onLowMemory(); page.lowMemory() }
    override fun onDestroy() { page.closed(); super.onDestroy() }
}
