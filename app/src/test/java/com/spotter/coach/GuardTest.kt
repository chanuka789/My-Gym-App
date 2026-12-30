package com.spotter.coach

import android.graphics.BitmapFactory
import android.graphics.Color
import com.spotter.coach.three.Guard
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The guard must see a wrong picture, and it must never be wrong about a good one. */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
class GuardTest {
    private val n = Guard.W * Guard.H
    private fun picture(f: (Int, Int) -> Int) = IntArray(n) { f(it % Guard.W, it / Guard.W) }
    private val gym = picture { x, y -> if (y > 11) Color.rgb(120, 122, 125) else if (x in 7..10) Color.rgb(196, 24, 34) else if (x < 5) Color.rgb(205, 160, 90) else Color.rgb(38, 38, 40) }

    @Test fun `a normal picture is fine`() { assertEquals(Guard.FINE, Guard.check(gym, gym, gym)); assertEquals(Guard.FINE, Guard.check(IntArray(0), IntArray(0), gym)) }
    @Test fun `pink is wrong in every shade`() { for (c in listOf(Color.rgb(255, 0, 255), Color.rgb(255, 90, 200), Color.rgb(240, 120, 200), Color.rgb(180, 60, 150))) assertEquals(Guard.PINK, Guard.check(gym, gym, picture { x, y -> if (x < 9 && y < 9) c else gym[y * Guard.W + x] })) }
    @Test fun `a block for one moment is a flash`() { for (c in listOf(Color.RED, Color.WHITE, Color.BLACK, Color.GREEN)) assertEquals(Guard.FLASH, Guard.check(gym, picture { x, y -> if (x in 3..13 && y in 6..16) c else gym[y * Guard.W + x] }, gym)) }
    @Test fun `a turning camera is not a flash`() { fun turned(k: Int) = picture { x, y -> gym[y * Guard.W + (x + k).coerceAtMost(Guard.W - 1)] }
    for (k in 0..5) assertEquals(Guard.FINE, Guard.check(turned(k), turned(k + 1), turned(k + 2))) }
    /** All pictures of the app, in both themes, have colours that the guard accepts. */
    @Test fun `no picture of the app looks pink`() {
        val all = File("src/main/assets/thumbs").walk().filter { it.extension == "webp" }.toList(); assert(all.size > 300)
        for (f in all) { val b = BitmapFactory.decodeFile(f.path); val c = picture { x, y -> b.getPixel((x * 2 + 1) * b.width / (2 * Guard.W), (y * 2 + 1) * b.height / (2 * Guard.H)) }; assertEquals(f.path, Guard.FINE, Guard.check(IntArray(0), IntArray(0), c)) }
    }
}
