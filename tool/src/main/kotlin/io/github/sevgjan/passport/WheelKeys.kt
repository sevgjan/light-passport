package io.github.sevgjan.passport

import android.view.KeyEvent

/**
 * The LP3's side wheel. LightOS sends its turns and press as its own key codes, which only exist on
 * the phone, so they're looked up by label at runtime; anywhere else they resolve to nothing and the
 * tool simply ignores them. Every action bound here also has an on-screen equivalent.
 */
object WheelKeys {
    private val cw by lazy { code("WHEEL_CW") }
    private val ccw by lazy { code("WHEEL_CCW") }
    private val press by lazy {
        listOf("WHEEL_PRESS", "WHEEL_CLICK", "WHEEL_SELECT", "WHEEL_CENTER").map(::code).firstOrNull { it != NONE }
            // LightOS numbers the wheel 317/318 for turns and 319 for the press.
            ?: if (cw == 318 || ccw == 318) 319 else NONE
    }

    /** +1 for a detent clockwise (down), -1 counter-clockwise (up), 0 for any other key. */
    fun turn(keyCode: Int): Int = when (keyCode) {
        cw -> 1
        ccw -> -1
        else -> 0
    }

    fun isPress(keyCode: Int): Boolean = keyCode != NONE && keyCode == press

    fun isWheel(keyCode: Int): Boolean = turn(keyCode) != 0 || isPress(keyCode)

    private const val NONE = Int.MIN_VALUE

    private fun code(label: String): Int =
        runCatching { KeyEvent.keyCodeFromString(label) }.getOrDefault(KeyEvent.KEYCODE_UNKNOWN)
            .takeIf { it != KeyEvent.KEYCODE_UNKNOWN && it > 0 } ?: NONE
}
