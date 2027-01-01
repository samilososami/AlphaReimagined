package android.view

import platform.UIKit.UIImpactFeedbackGenerator
import platform.UIKit.UIImpactFeedbackStyle
import platform.UIKit.UISelectionFeedbackGenerator

object HapticFeedbackConstants { const val LONG_PRESS = 0; const val CLOCK_TICK = 4; const val CONFIRM = 16; const val REJECT = 17; const val VIRTUAL_KEY = 1 }
class View {
    private val tick by lazy { UISelectionFeedbackGenerator() }; private val thud by lazy { UIImpactFeedbackGenerator(UIImpactFeedbackStyle.UIImpactFeedbackStyleMedium) }
    fun performHapticFeedback(k: Int): Boolean { if (k == HapticFeedbackConstants.CLOCK_TICK) tick.selectionChanged() else thud.impactOccurred(); return true }
}
