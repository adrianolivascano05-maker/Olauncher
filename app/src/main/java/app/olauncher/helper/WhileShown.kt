package app.olauncher.helper

import java.util.Collections
import java.util.WeakHashMap

/**
 * Something the whole process shares that runs while any screen that needs it is on show.
 *
 * Two of our home screens can overlap: made the default launcher while open, Android starts a
 * new one and stops the first a second later. The one leaving must not stop it for the one
 * that has just arrived.
 */
class WhileShown(private val start: () -> Unit, private val stop: () -> Unit) {

    private val screens: MutableSet<Any> = Collections.newSetFromMap(WeakHashMap())

    fun shown(screen: Any) {
        screens.add(screen)
        start()
    }

    fun gone(screen: Any) {
        screens.remove(screen)
        if (screens.isEmpty()) stop()
    }
}
