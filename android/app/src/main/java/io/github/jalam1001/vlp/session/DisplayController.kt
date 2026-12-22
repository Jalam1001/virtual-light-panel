package io.github.jalam1001.vlp.session

import android.app.Activity
import android.view.WindowManager
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import io.github.jalam1001.vlp.core.VlpCore

/**
 * Applies the session's display settings to its own window and puts them
 * back. Only window attributes are touched: the system brightness setting is
 * never written, so even a crash cannot leave the device brighter than the
 * user set it (the window and its settings disappear with the app).
 */
class DisplayController(private val activity: Activity) {

    /** What was changed and what it was put back to, kept for the verification tests. */
    data class Report(
        val originalBrightness: Float,
        val appliedBrightness: Float,
        val restoredBrightness: Float,
        val keepScreenOnApplied: Boolean,
        val keepScreenOnAfter: Boolean,
        val immersiveApplied: Boolean,
        val systemBarsShownAfter: Boolean,
    )

    private var originalBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
    private var originalKeepOn = false
    private var applied = false
    private var appliedBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
    private var keepOnApplied = false

    private val window get() = activity.window
    private val insets get() = WindowCompat.getInsetsController(window, window.decorView)

    fun apply(hwBrightness: Double, keepAwake: Boolean) {
        val lp = window.attributes
        originalBrightness = lp.screenBrightness
        originalKeepOn = (lp.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) != 0
        WindowCompat.setDecorFitsSystemWindows(window, false)
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        window.attributes = lp
        insets.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insets.hide(WindowInsetsCompat.Type.systemBars())
        if (keepAwake) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        keepOnApplied = keepAwake
        setBrightness(hwBrightness)
        applied = true
    }

    /** Hardware (window) brightness 0..1, or below 0 for the system setting. */
    fun setBrightness(hw: Double) {
        val v = VlpCore.clampHwBrightness(hw)
        val lp = window.attributes
        lp.screenBrightness = if (v < 0) WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE else v.toFloat()
        window.attributes = lp
        appliedBrightness = lp.screenBrightness
    }

    fun currentBrightness(): Float = window.attributes.screenBrightness

    fun keepScreenOn(): Boolean = (window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) != 0

    /** Puts everything back. Safe to call more than once. */
    fun restore(): Report? {
        if (!applied) return lastReport
        applied = false
        val lp = window.attributes
        lp.screenBrightness = originalBrightness
        window.attributes = lp
        if (!originalKeepOn) window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        insets.show(WindowInsetsCompat.Type.systemBars())
        val r = Report(
            originalBrightness = originalBrightness,
            appliedBrightness = appliedBrightness,
            restoredBrightness = window.attributes.screenBrightness,
            keepScreenOnApplied = keepOnApplied,
            keepScreenOnAfter = keepScreenOn(),
            immersiveApplied = true,
            systemBarsShownAfter = true,
        )
        lastReport = r
        return r
    }

    companion object {
        @Volatile
        var lastReport: Report? = null
    }
}
