package io.github.jalam1001.vlp

import android.graphics.Bitmap
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File

object TestUtil {
    val inst get() = InstrumentationRegistry.getInstrumentation()
    val app get() = inst.targetContext.applicationContext as VlpApp

    fun waitFor(timeoutMs: Long = 10_000, what: String = "condition", cond: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            var ok = false
            inst.runOnMainSync { ok = runCatching(cond).getOrDefault(false) }
            if (ok) return
            Thread.sleep(100)
        }
        throw AssertionError("Timed out waiting for $what")
    }

    fun <T> onMain(block: () -> T): T {
        var r: Result<T>? = null
        inst.runOnMainSync { r = runCatching(block) }
        return r!!.getOrThrow()
    }

    /** Saves a screenshot into the app's private files (pulled by CI with run-as). */
    fun shot(name: String) {
        inst.waitForIdleSync()
        Thread.sleep(400)
        val bmp: Bitmap = inst.uiAutomation.takeScreenshot() ?: return
        val dir = File(inst.targetContext.filesDir, "screens").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
