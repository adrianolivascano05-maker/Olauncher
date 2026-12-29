package app.olauncher.helper

import org.junit.Assert.assertEquals
import org.junit.Test

class WhileShownTest {
    private val calls = mutableListOf<String>()
    private val shared = WhileShown({ calls += "start" }, { calls += "stop" })

    @Test
    fun `one screen starts it and stops it`() {
        val home = Any()
        shared.shown(home)
        shared.gone(home)
        assertEquals(listOf("start", "stop"), calls)
    }

    @Test
    fun `the screen being replaced does not stop it for the new one`() {
        val first = Any()
        val second = Any()
        shared.shown(first)
        shared.shown(second)
        shared.gone(first)
        assertEquals(listOf("start", "start"), calls)
        shared.gone(second)
        assertEquals("stop", calls.last())
    }

    @Test
    fun `coming back starts it again`() {
        val home = Any()
        shared.shown(home)
        shared.gone(home)
        shared.shown(home)
        assertEquals("start", calls.last())
    }
}
