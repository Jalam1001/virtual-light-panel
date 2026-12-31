package io.github.jalam1001.vlp

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import android.view.WindowManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import io.github.jalam1001.vlp.TestUtil.app
import io.github.jalam1001.vlp.TestUtil.inst
import io.github.jalam1001.vlp.TestUtil.onMain
import io.github.jalam1001.vlp.TestUtil.shot
import io.github.jalam1001.vlp.TestUtil.waitFor
import io.github.jalam1001.vlp.core.Modes
import io.github.jalam1001.vlp.core.VlpCore
import io.github.jalam1001.vlp.core.hex
import io.github.jalam1001.vlp.session.DisplayController
import io.github.jalam1001.vlp.session.SessionActivity
import io.github.jalam1001.vlp.ui.MainActivity
import io.github.jalam1001.vlp.ui.Section
import io.github.jalam1001.vlp.data.Estimate
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class AppFlowTest {
    @get:Rule val compose = createEmptyComposeRule()

    private lateinit var scenario: ActivityScenario<MainActivity>
    private val device: UiDevice get() = UiDevice.getInstance(inst)

    @Before fun setUp() {
        device.wakeUp()
        device.executeShellCommand("wm dismiss-keyguard")
        dismissSystemDialogs()
        onMain { app.store.clearAll(); app.measureStore.clearAll(); java.io.File(app.filesDir, "knowledge.json").delete() }
        DisplayController.lastReport = null
        scenario = ActivityScenario.launch(MainActivity::class.java)
        compose.waitForIdle()
    }

    @After fun tearDown() {
        onMain { SessionActivity.current?.end("test teardown") }
        scenario.close()
    }

    private fun main(): MainActivity {
        var a: MainActivity? = null
        scenario.onActivity { a = it }
        return a!!
    }

    /** Presses a session control with a real touch (UiAutomator), without waiting for Compose to be idle. */
    /** Dismisses an emulator "isn't responding" dialog about another app, if one is up. */
    private fun dismissSystemDialogs() {
        device.findObject(By.text("Wait"))?.click()
        device.executeShellCommand("am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS")
    }

    private fun press(sa: SessionActivity, tag: String) {
        dismissSystemDialogs()
        onMain { sa.showHud() }
        val o = device.wait(Until.findObject(By.res(tag)), 5_000) ?: throw AssertionError("control $tag not found")
        o.click()
    }

    /** Two quick real taps in the middle of the screen. */
    private fun doubleTap() {
        dismissSystemDialogs()
        val x = device.displayWidth / 2f
        val y = device.displayHeight / 3f
        val ua = inst.uiAutomation
        fun ev(action: Int, t: Long, down: Long) = android.view.MotionEvent.obtain(down, t, action, x, y, 0).also { it.source = android.view.InputDevice.SOURCE_TOUCHSCREEN }
        repeat(2) {
            val d = SystemClock.uptimeMillis()
            ua.injectInputEvent(ev(android.view.MotionEvent.ACTION_DOWN, d, d), true)
            ua.injectInputEvent(ev(android.view.MotionEvent.ACTION_UP, d + 40, d), true)
            Thread.sleep(90)
        }
    }

    private fun waitGone(sa: SessionActivity) = waitFor(8_000, "session closed") { sa.isDestroyed }

    private fun session(): SessionActivity {
        waitFor(10_000, "session to start") { SessionActivity.current?.let { !it.ended && it.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) } == true }
        return SessionActivity.current!!
    }

    private fun waitEnded(sa: SessionActivity, ms: Long = 8_000) = waitFor(ms, "session to end") { sa.ended && sa.isFinishing || sa.isDestroyed }

    private fun lastRecord() = app.store.records().first()

    private fun startPanel() {
        compose.onNodeWithTag("start").performScrollTo().performClick()
    }

    @Test fun t01_launchSixModesOffline() {
        val pm = inst.targetContext.packageManager
        val info = pm.getPackageInfo(inst.targetContext.packageName, PackageManager.GET_PERMISSIONS)
        assertFalse("app must not request internet", info.requestedPermissions.orEmpty().contains(Manifest.permission.INTERNET))
        shot("01-panel-default")
        compose.onNodeWithTag("tab-panel").assertIsDisplayed()
        for (m in Modes.ALL) {
            compose.onNodeWithTag("mode-${m.id}").performScrollTo().performClick()
            compose.waitForIdle()
            val st = main().state
            assertEquals(m.id, st.panel.mode)
            if (m.id != 3) {
                val p = st.params()
                val expect = hex(VlpCore.modeColor(m.id, p[0], p[1], p[2], st.panel.intensity))
                assertEquals(expect, onMain { hex(st.previewColor()) })
            }
            if (m.experimental) compose.onNodeWithTag("experimental").assertExists() else compose.onNodeWithTag("experimental").assertDoesNotExist()
            if (m.id == 3 || m.id == 6) shot("02-panel-mode-${m.id}")
        }
    }

    @Test fun t02_sessionAppliesAndRestoresDisplaySettings() {
        val ma = main()
        val mainBrightness = onMain { ma.window.attributes.screenBrightness }
        onMain { ma.state.updatePanel { it.copy(mode = 1, setHwBrightness = true, hwBrightness = 0.4, durationMin = 1, intensity = 0.3) } }
        compose.waitForIdle()
        val tStart = SystemClock.elapsedRealtime()
        startPanel()
        val sa = session()
        assertEquals(0.4f, onMain { sa.window.attributes.screenBrightness }, 1e-6f)
        assertTrue(onMain { (sa.window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) != 0 })
        waitFor(3_000, "system bars hidden") { ViewCompat.getRootWindowInsets(sa.window.decorView)?.isVisible(WindowInsetsCompat.Type.systemBars()) == false }
        shot("03-session-hud")
        Thread.sleep(3_800)
        val p = onMain { ma.state.params(1) }
        assertEquals(hex(VlpCore.modeColor(1, p[0], p[1], p[2], 0.3)), hex(onMain { sa.color }))
        onMain { sa.hudVisible = false }
        shot("04-session-light")
        // Hardware brightness and software intensity move independently.
        onMain { sa.nudgeBrightness(0.1) }
        assertEquals(0.5f, onMain { sa.window.attributes.screenBrightness }, 1e-6f)
        assertEquals(0.3, onMain { sa.rampTarget }, 1e-9)
        onMain { sa.nudgeIntensity(0.05) }
        assertEquals(0.35, onMain { sa.rampTarget }, 1e-9)
        assertEquals(0.5f, onMain { sa.window.attributes.screenBrightness }, 1e-6f)
        press(sa, "hud-stop")
        waitEnded(sa)
        waitGone(sa)
        val r = DisplayController.lastReport
        assertNotNull(r)
        assertEquals(0.5f, r!!.appliedBrightness, 1e-6f)
        assertEquals(r.originalBrightness, r.restoredBrightness, 0f)
        assertEquals(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE, r.restoredBrightness, 0f)
        assertTrue(r.keepScreenOnApplied)
        assertFalse(r.keepScreenOnAfter)
        assertEquals(mainBrightness, onMain { ma.window.attributes.screenBrightness }, 0f)
        val rec = lastRecord()
        assertEquals("stopped", rec.endReason)
        assertEquals("session", rec.type)
        assertEquals(0.5, rec.hardwareBrightness!!, 1e-9)
        assertEquals(0.35, rec.softwareIntensity, 1e-9)
        // The recorded exposure is the core's elapsed time: more than the 3.8 s
        // the test waited, and no more than the wall time from Start to here.
        val wall = (SystemClock.elapsedRealtime() - tStart) / 1000.0
        assertTrue("exposure ${rec.exposureS}, wall $wall", rec.exposureS > 3.8 && rec.exposureS <= wall + 0.1)
        assertEquals(60.0, rec.plannedS, 0.01)
        waitFor(5_000, "main screen back") { ma.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) }
        shot("05-panel-after-session")
    }

    @Test fun t03_pauseResumeAndBack() {
        onMain { main().state.updatePanel { it.copy(mode = 4, durationMin = 1) } }
        startPanel()
        val sa = session()
        Thread.sleep(1_500)
        press(sa, "hud-pause")
        waitFor(3_000, "paused") { sa.state == VlpCore.STATE_PAUSED }
        val frozen = onMain { sa.remainingMs }
        Thread.sleep(2_000)
        assertEquals(frozen, onMain { sa.remainingMs }, 50.0)
        assertEquals(0, onMain { sa.color })
        shot("06-session-paused")
        press(sa, "hud-pause")
        waitFor(3_000, "running") { sa.state == VlpCore.STATE_RUNNING }
        Thread.sleep(1_000)
        assertTrue(onMain { sa.remainingMs } < frozen - 500)
        try {
            waitFor(3_000, "session window focused") { sa.hasWindowFocus() }
        } catch (e: AssertionError) {
            throw AssertionError("session window not focused: " + device.executeShellCommand("dumpsys window").lines().filter { "mCurrentFocus" in it || "mFocusedApp" in it }.joinToString(" | "))
        }
        dismissSystemDialogs()
        // The system Back key, as the navigation button or gesture sends it.
        device.executeShellCommand("input keyevent KEYCODE_BACK")
        waitEnded(sa)
        assertEquals("stopped (Back)", lastRecord().endReason)
        assertEquals(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE, DisplayController.lastReport!!.restoredBrightness, 0f)
    }

    @Test fun t04_doubleTapStops() {
        onMain { main().state.updatePanel { it.copy(mode = 2, durationMin = 1) } }
        startPanel()
        val sa = session()
        onMain { sa.hudVisible = false }
        Thread.sleep(500)
        doubleTap()
        waitEnded(sa)
        assertEquals("stopped (double tap)", lastRecord().endReason)
    }

    @Test fun t05_homeEndsSessionAndRestores() {
        onMain { main().state.updatePanel { it.copy(mode = 5, durationMin = 1, setHwBrightness = true, hwBrightness = 0.8) } }
        startPanel()
        val sa = session()
        Thread.sleep(1_500)
        device.pressHome()
        waitEnded(sa)
        val r = lastRecord()
        assertTrue(r.endReason, r.endReason.startsWith("interrupted"))
        val rep = DisplayController.lastReport!!
        assertEquals(0.8f, rep.appliedBrightness, 1e-6f)
        assertEquals(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE, rep.restoredBrightness, 0f)
        assertFalse(rep.keepScreenOnAfter)
    }

    @Test fun t06_screenLockEndsSession() {
        onMain { main().state.updatePanel { it.copy(mode = 6, durationMin = 1) } }
        startPanel()
        val sa = session()
        Thread.sleep(1_000)
        device.sleep()
        waitEnded(sa, 10_000)
        device.wakeUp()
        device.executeShellCommand("wm dismiss-keyguard")
        assertTrue(lastRecord().endReason.startsWith("interrupted"))
    }

    @Test fun t07_thermalWarningThenStop() {
        onMain { main().state.updatePanel { it.copy(mode = 1, durationMin = 1) } }
        startPanel()
        val sa = session()
        Thread.sleep(1_000) // let the platform's first thermal callback arrive
        onMain { sa.onThermal(2, Float.NaN) }
        assertNotNull(onMain { sa.thermalWarning })
        assertFalse(onMain { sa.ended })
        shot("07-session-thermal-warning")
        onMain { sa.onThermal(3, Float.NaN) }
        waitEnded(sa)
        assertTrue(lastRecord().endReason.contains("too warm"))
        assertEquals(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE, DisplayController.lastReport!!.restoredBrightness, 0f)
    }

    @Test fun t08_measurementTimingRecordAndExport() {
        val ma = main()
        onMain { ma.section = Section.CALIBRATION; ma.state.updateMeasure { it.copy(target = 1, durationSec = 10, setHwBrightness = true, hwBrightness = 0.6, intensity = 0.5) } }
        compose.waitForIdle()
        compose.onNodeWithTag("target-cyan").performScrollTo().performClick()
        compose.onNodeWithTag("target-red").performScrollTo().performClick()
        shot("08-calibration-measure")
        compose.onNodeWithTag("measure-review").performScrollTo().performClick()
        compose.onNodeWithTag("measure-start").assertIsDisplayed()
        shot("09-measure-confirm")
        val t0 = SystemClock.elapsedRealtime()
        compose.onNodeWithTag("measure-start").performClick()
        val sa = session()
        assertEquals(0.6f, onMain { sa.window.attributes.screenBrightness }, 1e-6f)
        Thread.sleep(4_000)
        assertEquals(hex(VlpCore.measureColor(1, 0.0, 0.0, 0.0, 0.5)), hex(onMain { sa.color }))
        onMain { sa.hudVisible = false }
        shot("10-measure-red")
        waitEnded(sa, 15_000)
        waitGone(sa)
        val wall = (SystemClock.elapsedRealtime() - t0) / 1000.0
        assertTrue("wall time $wall", wall in 9.5..13.0)
        val rec = lastRecord()
        assertEquals("completed", rec.endReason)
        assertEquals("measurement", rec.type)
        assertEquals(10.0, rec.exposureS, 0.05)
        assertEquals(listOf(255, 0, 0), rec.rgb)
        assertEquals(0.6, rec.hardwareBrightness!!, 1e-9)
        assertEquals(0.5, rec.softwareIntensity, 1e-9)
        assertTrue(rec.device["model"]!!.isNotBlank())

        // v0.3.0: the reading form opens for the instrument readings.
        compose.waitUntil(5_000) { runCatching { compose.onNodeWithTag("m-form").assertExists(); true }.getOrDefault(false) }
        compose.onNodeWithTag("mf-v0").performScrollTo().performTextReplacement("123.4, 124.0, 122.8")
        compose.onNodeWithTag("mf-notes").performScrollTo().performTextReplacement("Automated test; the readings are typed by the test, not measured.")
        shot("11a-reading-form")
        compose.onNodeWithTag("mf-save").performScrollTo().performClick()
        compose.waitForIdle()
        val m = onMain { ma.mstate.measurements.first() }
        assertEquals("red", m.stimulus.target)
        assertEquals(listOf(255, 0, 0), m.stimulus.rgb)
        assertEquals(0.6, m.stimulus.hardwareBrightness!!, 1e-9)
        assertEquals("android-window", m.stimulus.hardwareBrightnessSource)
        assertEquals(0.5, m.stimulus.softwareIntensity, 1e-9)
        assertEquals(10.0, m.stimulus.durationS!!, 0.1)
        assertEquals(20.0, m.geometry.distanceCm!!, 1e-9)
        assertEquals(listOf(123.4, 124.0, 122.8), m.readings[0].values)
        assertEquals("illuminance", m.readings[0].quantity)
        assertEquals("measured", m.readings[0].provenance)
        assertFalse(m.synthetic)
        assertTrue(m.notes.contains("Session record ${rec.id}"))

        // The v0.2.0 session record is kept and still editable.
        onMain { ma.section = Section.EXPERIMENTS; ma.expSub = "records"; ma.editRecordId = rec.id }
        compose.waitUntil(5_000) { runCatching { compose.onNodeWithTag("record-editor").assertExists(); true }.getOrDefault(false) }
        compose.onNodeWithTag("ed-instrument").performTextReplacement("Lux meter (test entry)")
        compose.onNodeWithTag("ed-q0").performTextReplacement("Illuminance")
        compose.onNodeWithTag("ed-v0").performTextReplacement("123.4")
        compose.onNodeWithTag("ed-u0").performTextReplacement("lux")
        compose.onNodeWithTag("ed-distance").performScrollTo().performTextReplacement("30")
        compose.onNodeWithTag("ed-notes").performScrollTo().performTextReplacement("Automated test record; the reading is typed by the test, not measured.")
        shot("11-record-editor")
        compose.onNodeWithTag("ed-save").performScrollTo().performClick()
        compose.waitForIdle()
        val saved = lastRecord()
        assertEquals("123.4", saved.readings[0].value)
        assertEquals("30", saved.distanceCm)
        shot("12-experiments")

        // JSON and CSV export, and the share sheet.
        val json = JSONObject(onMain { ma.writeExport("json") }.readText())
        assertEquals("vlp-records/1", json.getString("schema"))
        val r0 = json.getJSONArray("records").getJSONObject(0)
        assertEquals("123.4", r0.getJSONArray("instrument_readings").getJSONObject(0).getString("value"))
        assertEquals(255, r0.getJSONObject("rgb").getInt("r"))
        val csvFile = onMain { ma.writeExport("csv") }
        val csv = csvFile.readText().trim().split("\r\n")
        assertEquals(2, csv.size)
        assertTrue(csv[1].contains("123.4"))
        val chooser = onMain { ma.shareIntent(csvFile) }
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        @Suppress("DEPRECATION") val send = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals(Intent.ACTION_SEND, send.action)
        assertEquals("text/csv", send.type)
        @Suppress("DEPRECATION") val uri = send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
        assertEquals("content", uri.scheme)
        val viaProvider = inst.targetContext.contentResolver.openInputStream(uri)!!.bufferedReader().readText()
        assertEquals(csvFile.readText(), viaProvider)
        compose.onNodeWithTag("export-json").performScrollTo().performClick()
        val pkg = inst.targetContext.packageName
        val end = System.currentTimeMillis() + 8_000
        while (System.currentTimeMillis() < end && device.currentPackageName == pkg) Thread.sleep(200)
        assertTrue("share sheet opened (now ${device.currentPackageName})", device.currentPackageName != pkg)
        shot("13-share-sheet")
        device.pressBack()
    }

    @Test fun t12_v03FixturesCalculationsRunExport() {
        val ma = main()
        val added = onMain { ma.mstate.loadFixtures(ma).added }
        assertEquals(18, added)
        assertTrue(onMain { ma.mstate.measurements.all { it.synthetic } })
        assertTrue(onMain { ma.mstate.profile("synthetic-test-device")!!.isSynthetic })

        // Measurement detail: energy density is available from the calibrated radiometer; melanopic EDI needs a spectrum.
        onMain { ma.section = Section.EXPERIMENTS; ma.expSub = "measurements" }
        compose.waitForIdle()
        compose.onNodeWithTag("x-item-fx-radiometer").performScrollTo().performClick()
        compose.onNodeWithTag("x-detail").assertExists()
        compose.onNodeWithTag("x-calc-1-result").performScrollTo().assertTextContains("0.0303 J/cm²", substring = true)
        compose.onNodeWithTag("x-calc-1-result").assertTextContains("SYNTHETIC", substring = true)
        compose.onNodeWithTag("x-calc-5-result").performScrollTo().assertTextEquals("Unavailable")
        shot("30-measurement-detail")
        compose.onNodeWithTag("x-close").performScrollTo().performClick()

        // Dashboard for the synthetic device, with the SYNTHETIC warning and the distance chart.
        onMain { ma.mstate.updateExtras { it.copy(profileId = "synthetic-test-device") }; ma.expSub = "compare"; }
        compose.waitForIdle()
        onMain { ma.expSub = "dashboard" }
        compose.waitForIdle()
        compose.onNodeWithTag("d-synthetic").assertExists()
        compose.onNodeWithTag("d-dist-canvas").performScrollTo().assertExists()
        compose.onNodeWithTag("d-fit").performScrollTo().assertTextContains("distance^", substring = true)
        shot("31-dashboard")
        assertEquals("pending", onMain { io.github.jalam1001.vlp.data.Profiles.status(ma.mstate.profile("samsung-galaxy-tab-a9-plus")!!, ma.mstate.measurements).status })

        // A distance run: 1 light x 3 levels x 5 distances, first step entered without the light.
        onMain { ma.mstate.removeFixtures(); ma.mstate.updateExtras { it.copy(profileId = "samsung-galaxy-tab-a9-plus") }; ma.section = Section.CALIBRATION; ma.calSub = "run" }
        compose.waitForIdle()
        compose.onNodeWithTag("r-create").performScrollTo().performClick()
        compose.onNodeWithTag("r-progress").assertTextEquals("0 of 15 steps recorded")
        compose.onNodeWithTag("r-entry").performScrollTo().performClick()
        compose.onNodeWithTag("mf-plan").assertExists()
        compose.onNodeWithTag("mf-v0").performScrollTo().performTextReplacement("10, 11, 12")
        compose.onNodeWithTag("mf-save").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("r-progress").assertTextEquals("1 of 15 steps recorded")
        val m = onMain { ma.mstate.measurements.first() }
        assertEquals(5.0, m.geometry.distanceCm!!, 1e-9)
        assertEquals(0.25, m.stimulus.hardwareBrightness!!, 1e-9)
        assertEquals("white", m.stimulus.target)
        shot("32-run")

        // Export and import round trip.
        val json = onMain { io.github.jalam1001.vlp.data.MeasureFiles.exportJson(ma.mstate.measurements, ma.mstate.profiles, "test") }
        val back = io.github.jalam1001.vlp.data.MeasureFiles.import(json, "x.json")
        assertEquals("measurements", back.kind)
        assertEquals(1, back.measurements.size)
        assertEquals(listOf(10.0, 11.0, 12.0), back.measurements[0].readings[0].values)
        val csv = onMain { io.github.jalam1001.vlp.data.MeasureFiles.exportCsv(ma.mstate.measurements) }
        assertEquals(1, io.github.jalam1001.vlp.data.MeasureFiles.import(csv, "x.csv").measurements.size)

        // Profiles: a value other than Unavailable needs a source.
        onMain { ma.calSub = "profiles" }
        compose.waitForIdle()
        compose.onNodeWithTag("p-status-samsung-galaxy-tab-a9-plus").performScrollTo().assertTextEquals("Measured, not validated")
        shot("33-profiles")
    }

    @Test fun t09_intensityLimitCapsEverything() {
        val ma = main()
        onMain { ma.state.updateSettings { it.copy(intensityLimit = 0.5) } }
        onMain { ma.state.updatePanel { it.copy(mode = 1, intensity = 0.9, durationMin = 1) } }
        assertEquals(0.5, onMain { ma.state.panel.intensity }, 1e-9)
        onMain { ma.state.updateMeasure { it.copy(intensity = 1.0) } }
        assertEquals(0.5, onMain { ma.state.measure.intensity }, 1e-9)
        startPanel()
        val sa = session()
        onMain { sa.nudgeIntensity(0.05); sa.nudgeIntensity(0.05) }
        assertEquals(0.5, onMain { sa.rampTarget }, 1e-9)
        onMain { sa.end("stopped") }
        waitEnded(sa)
    }

    @Test fun t10_everyModeLightsTheScreen() {
        for (m in Modes.ALL) {
            val ma = main()
            onMain { ma.state.updatePanel { it.copy(mode = m.id, durationMin = 1, intensity = 0.3, sunrise = it.sunrise.copy(riseMin = 1, startI = 0.2, endI = 0.5)) } }
            compose.waitForIdle()
            startPanel()
            val sa = session()
            Thread.sleep(3_500)
                val c = onMain { sa.color }
            assertTrue("mode ${m.code} is lit", c != 0)
            if (m.id != 3) {
                val p = onMain { ma.state.params(m.id) }
                assertEquals(m.code, hex(VlpCore.modeColor(m.id, p[0], p[1], p[2], 0.3)), hex(c))
            } else {
                val s = onMain { ma.state.panel.sunrise }
                val pr = onMain { VlpCore.sessionElapsed(sa.now()) } / 60_000.0
                val want = VlpCore.sunriseColor(pr, s.startI, s.endI, s.endCct, s.profile)
                val d = io.github.jalam1001.vlp.core.unpack(want).zip(io.github.jalam1001.vlp.core.unpack(c).toList()).maxOf { abs(it.first - it.second) }
                assertTrue("sunrise colour close to core value", d <= 3)
            }
            onMain { sa.end("stopped") }
            waitEnded(sa)
            waitGone(sa)
            waitFor(5_000, "main resumed") { ma.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) }
        }
        assertEquals(6, app.store.records().size)
    }

    @Test fun t11_otherSectionsAndDeviceInfo() {
        val ma = main()
        for (s in Section.entries) {
            onMain { ma.section = s }
            compose.waitForIdle()
            compose.onNodeWithTag("tab-${s.key}").assertExists()
            shot("20-section-${s.key}")
        }
        onMain { ma.section = Section.CALIBRATION }
        compose.waitForIdle()
        compose.onNodeWithTag("live-lux").performScrollTo().assertExists()
        compose.onNodeWithTag("live-battery").performScrollTo().assertExists()
        compose.onNodeWithTag("live-thermal").performScrollTo()
        shot("21-calibration-device")
        onMain { ma.section = Section.KNOWLEDGE }
        compose.onNodeWithTag("kb-count").assertExists()
    }

    private fun kbAsset(name: String) = inst.context.assets.open("kb/$name").bufferedReader().readText()

    private fun countText(n: Int) = "$n record${if (n == 1) "" else "s"}${if (n > 200) " (first 200 shown; narrow the search)" else ""}."

    /** v0.4.0: Knowledge Base and protocol explorer with the SYNTHETIC fixtures; v0.5.0: with the bundled scientific dataset. */
    @Test fun t13_knowledgeBaseAndProtocols() {
        val ma = main()
        // v0.5.0: the bundled scientific dataset is loaded from the APK's assets; nothing in it is synthetic.
        onMain { ma.section = Section.KNOWLEDGE; ma.kbSub = "browse" }
        compose.waitForIdle()
        assertEquals(1, onMain { ma.kb.bundledDatasets.size })
        val bundledN = onMain { ma.kb.index.order.size }
        assertTrue(bundledN > 300)
        assertFalse(onMain { ma.kb.index.order.any { ma.kb.index.records.getValue(it).synthetic } })
        compose.onNodeWithTag("kb-banner").assertTextContains("scientific records from 1 dataset", substring = true)
        compose.onNodeWithTag("kb-banner").assertTextContains("have not had a scientific review yet", substring = true)
        compose.onNodeWithTag("kb-count").assertTextEquals(countText(bundledN))
        compose.onNodeWithTag("kb-refs").performScrollTo().assertExists()
        shot("40-kb-bundled")
        onMain { ma.kb.selected = "PUB-BROWN2022" }
        compose.waitForIdle()
        compose.onNodeWithTag("kb-detail-title").performScrollTo().assertTextContains("Recommendations for daytime", substring = true)
        shot("40b-kb-bundled-publication")
        // v0.5.1: field states, completeness by kind of study, channels and the study-specific hardware assessment on bundled records.
        onMain { ma.kb.selected = "PRO-PAPAGEORGIOU2000-1" }
        compose.waitForIdle()
        compose.onNodeWithTag("kb-completeness-insufficient").performScrollTo().assertExists()
        compose.onNodeWithTag("kb-field-wavelength-not_applicable").performScrollTo().assertExists()
        compose.onNodeWithTag("kb-field-irradiance-source_inaccessible").performScrollTo().assertExists()
        compose.onNodeWithTag("kb-struct-channels").performScrollTo().assertExists()
        assertTrue(compose.onAllNodesWithText("415 nm", substring = true).fetchSemanticsNodes().isNotEmpty())
        assertTrue(compose.onAllNodesWithText("660 nm", substring = true).fetchSemanticsNodes().isNotEmpty())
        shot("50-kb-v051-channels")
        onMain { ma.kb.selected = "PRO-LAM2016-1" }
        compose.waitForIdle()
        compose.onNodeWithTag("kb-completeness-complete").performScrollTo().assertExists()
        compose.onNodeWithTag("kb-struct-arms").performScrollTo().assertExists()
        assertTrue(compose.onAllNodesWithText("fluoxetine", substring = true).fetchSemanticsNodes().isNotEmpty())
        onMain { ma.kb.selected = "PRO-ZADIK2019-1" }
        compose.waitForIdle()
        compose.onNodeWithTag("kb-field-energy_density-conflicting").performScrollTo().assertExists()
        onMain { ma.kb.selected = "REC-APP-RED-BODY" }
        compose.waitForIdle()
        compose.onNodeWithTag("kb-hw-assessment").performScrollTo().assertExists()
        assertTrue(compose.onAllNodesWithText("Study-specific hardware assessment", substring = true).fetchSemanticsNodes().isNotEmpty())
        compose.onNodeWithTag("kb-hw-partial_or_incompatible-HW-NIR-LED").performScrollTo().assertExists()
        assertTrue(compose.onAllNodesWithTag("kb-hw-used_in_study-HW-RED-LED").fetchSemanticsNodes().isNotEmpty())
        assertTrue(compose.onAllNodesWithTag("kb-hw-physically_compatible").fetchSemanticsNodes().isEmpty())
        shot("51-kb-v051-hardware")
        // v0.5.2: wavelength-specific effects, spectral interactions and exposure-source applicability on bundled records.
        onMain { ma.kb.selected = "EFF-SANDERSON2018-1" }
        compose.waitForIdle()
        compose.onNodeWithTag("kb-struct-antagonistic_to").performScrollTo().assertExists()
        compose.onNodeWithTag("kb-struct-additive_with").performScrollTo().assertExists()
        compose.onNodeWithTag("kb-struct-exposure_sources").performScrollTo().assertExists()
        assertTrue(compose.onAllNodesWithText("Cannot emit this spectral region", substring = true).fetchSemanticsNodes().isNotEmpty())
        assertTrue(onMain { io.github.jalam1001.vlp.data.Kb.displayCannotReproduce(ma.kb.index.records.getValue("EFF-SANDERSON2018-1").rec) })
        shot("52-kb-v052-interactions")
        onMain { ma.kb.selected = "EFF-ALBARRACIN2011-1" }
        compose.waitForIdle()
        compose.onNodeWithTag("kb-struct-complementary_with").performScrollTo().assertExists()
        onMain { ma.kb.selected = "MEC-CCO-PHOTOACCEPTOR" }
        compose.waitForIdle()
        assertEquals("contested", onMain { ma.kb.index.records.getValue("MEC-CCO-PHOTOACCEPTOR").rec.optString("status") })
        assertTrue(compose.onAllNodesWithText("Quirk", substring = true).fetchSemanticsNodes().isNotEmpty())
        shot("53-kb-v052-mechanism")
        onMain { ma.kb.selected = null }
        val bundledProtocols = onMain { io.github.jalam1001.vlp.data.Kb.search(ma.kb.index, "", io.github.jalam1001.vlp.data.Kb.Filters(types = listOf("protocols"))).size }
        val bundledRecs = onMain { io.github.jalam1001.vlp.data.Kb.search(ma.kb.index, "", io.github.jalam1001.vlp.data.Kb.Filters(types = listOf("recommendations"))).size }
        assertTrue(onMain { io.github.jalam1001.vlp.data.Kb.highRisk(ma.kb.index.records.getValue("PRO-SHINHMAR2021-1").rec) })

        // Load the SYNTHETIC test data from the Data screen.
        onMain { ma.kbSub = "data" }
        compose.waitForIdle()
        compose.onNodeWithTag("kb-load-demo").performScrollTo().performClick()
        compose.waitForIdle()
        assertTrue(onMain { ma.kb.syntheticLoaded })
        compose.onNodeWithTag("kb-msg").performScrollTo().assertTextContains("SYNTHETIC test records", substring = true)
        compose.onNodeWithTag("kb-ds-synthetic-demo").performScrollTo().assertExists()
        shot("41-kb-data")

        // Search, open a record, follow a related record.
        onMain { ma.kbSub = "browse" }
        compose.waitForIdle()
        compose.onNodeWithTag("kb-synthetic").assertExists()
        compose.onNodeWithTag("kb-q").performScrollTo().performTextReplacement("synthetic protocol red")
        compose.waitForIdle()
        compose.onNodeWithTag("kb-item-PRO-SYN-RED").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("kb-detail-title").performScrollTo().assertTextContains("SYNTHETIC", substring = true)
        val rel = onMain { io.github.jalam1001.vlp.data.Kb.related(ma.kb.index, "PRO-SYN-RED").first { ma.kb.index.records.containsKey(it.id) }.id }
        compose.onNodeWithTag("kb-rel-$rel").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(rel, onMain { ma.kb.selected })
        shot("42-kb-detail")
        onMain { ma.kb.selected = null; ma.kb.query = "" }

        // Spectrum navigator and graph.
        onMain { ma.kbSub = "spectrum" }
        compose.waitForIdle()
        compose.onNodeWithTag("kb-region-red").performScrollTo().performClick()
        compose.onNodeWithTag("kb-region-detail").performScrollTo().assertExists()
        shot("43-kb-spectrum")
        onMain { ma.kb.graphCenter = "PRO-SYN-RED"; ma.kbSub = "graph" }
        compose.waitForIdle()
        compose.onNodeWithTag("g-view").performScrollTo().assertExists()
        compose.onNodeWithTag("g-info").performScrollTo().assertTextContains("nodes", substring = true)
        shot("44-kb-graph")

        // Protocol explorer: 9 protocols; the categories stay apart.
        onMain { ma.section = Section.PROTOCOLS; ma.protSub = "protocols" }
        compose.waitForIdle()
        compose.onNodeWithTag("p-count").performScrollTo().assertTextEquals("${9 + bundledProtocols} protocol records.")
        assertEquals("clinical", onMain { io.github.jalam1001.vlp.data.Kb.protocolCategory(ma.kb.index.records.getValue("PRO-SYN-HIGH").rec) })
        shot("45-protocols")
        onMain { ma.protSub = "recommendations" }
        compose.waitForIdle()
        compose.onNodeWithTag("r-count").performScrollTo().assertTextEquals("${2 + bundledRecs} recommendation records; 1 reviewed as guidance.")
        compose.onNodeWithTag("ra-head").performScrollTo().assertTextEquals("Real applications")
        compose.onNodeWithTag("kb-item-REC-APP-GREEN-PAIN").performScrollTo().assertExists()

        // Comparison sorted by irradiance; the unreported one sorts last.
        onMain { ma.kb.compare = listOf("PRO-SYN-HIGH", "PRO-SYN-RED", "PRO-SYN-DERIVED"); ma.protSub = "compare" }
        compose.waitForIdle()
        compose.onNodeWithTag("c-sort-irradiance").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("c-row-0-PRO-SYN-RED").performScrollTo().assertExists()
        compose.onNodeWithTag("c-row-1-PRO-SYN-HIGH").performScrollTo().assertExists()
        compose.onNodeWithTag("c-row-2-PRO-SYN-DERIVED").performScrollTo().assertExists()
        shot("46-compare")

        // Feasibility against the SYNTHETIC validated panel.
        onMain { ma.protSub = "feasibility" }
        compose.waitForIdle()
        compose.onNodeWithTag("f-load-devices").performScrollTo().performClick()
        onMain { ma.kb.feasDevice = "synthetic-validated-panel"; ma.kb.feasProtocol = "PRO-SYN-RED" }
        compose.waitForIdle()
        compose.onNodeWithTag("f-overall-achievable").performScrollTo().assertExists()
        shot("47-feasibility")
        onMain { ma.kb.feasProtocol = "PRO-SYN-HIGH" }
        compose.waitForIdle()
        compose.onNodeWithTag("f-overall-not_achievable").performScrollTo().assertExists()
        compose.onNodeWithTag("f-row-energy_density-1").performScrollTo().assertExists()
        onMain { ma.kb.feasDevice = "synthetic-unvalidated-panel"; ma.kb.feasProtocol = "PRO-SYN-RED" }
        compose.waitForIdle()
        compose.onNodeWithTag("f-overall-insufficient").performScrollTo().assertExists()

        // Mode L.06 links to its records; opening them starts nothing.
        onMain { ma.section = Section.PANEL; ma.state.updatePanel { it.copy(mode = 6) } }
        compose.waitForIdle()
        val linked6 = onMain { io.github.jalam1001.vlp.data.Kb.modeLinks(ma.kb.index, "L.06").all.size }
        assertTrue(linked6 > 3)
        compose.onNodeWithTag("mode-kb-open").performScrollTo().assertTextEquals("$linked6 linked knowledge records")
        compose.onNodeWithTag("mode-kb-open").performClick()
        compose.waitForIdle()
        assertEquals(Section.KNOWLEDGE, onMain { ma.section })
        compose.onNodeWithTag("kb-count").assertTextEquals(countText(linked6))
        assertTrue(onMain { SessionActivity.current == null })

        // Patch update, backup, persistence and restore.
        onMain { ma.kb.check(kbAsset("patch.synthetic.json"), "patch.synthetic.json", emptyList()) }
        assertEquals("patched", onMain { ma.kb.pending!!.action })
        onMain { ma.kb.confirmImport() }
        assertEquals("1.1.0", onMain { io.github.jalam1001.vlp.data.Kb.dsVersion(ma.kb.imported.single()) })
        val backup = onMain { ma.kb.backupText("test") }
        assertEquals("vlp-knowledge-backup/1", JSONObject(backup).getString("schema"))
        val again = onMain { io.github.jalam1001.vlp.ui.KbState(ma) }
        assertEquals("1.1.0", io.github.jalam1001.vlp.data.Kb.dsVersion(again.imported.single()))
        onMain { ma.kb.removeDemo() }
        assertTrue(onMain { ma.kb.imported.isEmpty() })
        assertTrue(onMain { ma.kb.restore(backup) })
        assertEquals("1.1.0", onMain { io.github.jalam1001.vlp.data.Kb.dsVersion(ma.kb.imported.single()) })

        // An invalid file is reported and nothing is stored.
        onMain { ma.kb.check("{\"schema\": \"vlp-knowledge/1\"}", "bad.json", emptyList()) }
        assertFalse(onMain { ma.kb.report!!.second!!.ok })
        assertEquals(null, onMain { ma.kb.pending })
        onMain { ma.section = Section.KNOWLEDGE; ma.kbSub = "data" }
        compose.waitForIdle()
        compose.onNodeWithTag("kb-report-head").performScrollTo().assertTextContains("not imported", substring = true)
        shot("48-kb-report")
        onMain { ma.kb.removeDemo() }
    }

    /** v0.5.0: Calibration > Estimate without an instrument: typed lux gives an estimated range, clearly labelled; the light sensor button reads or reports. */
    @Test fun t14_estimateWithoutAnInstrument() {
        val ma = main()
        onMain { ma.section = Section.CALIBRATION; ma.calSub = "estimate" }
        compose.waitForIdle()
        compose.onNodeWithTag("e-label").assertTextContains("Estimate, not calibrated", substring = true)
        compose.onNodeWithTag("e-edi").assertTextContains("unavailable", substring = true)
        compose.onNodeWithTag("e-lux").performScrollTo().performTextReplacement("120")
        compose.waitForIdle()
        val der = Estimate.sourceDer("white", intArrayOf(255, 255, 255)) { r, g, b, w -> io.github.jalam1001.vlp.core.VlpCore.estDisplayDer(r, g, b, w) }
        val want = Estimate.estimate(der, 120.0).edi!!
        compose.onNodeWithTag("e-edi").performScrollTo().assertTextContains("${Estimate.fmt(want.n)} lx (range ${Estimate.fmt(want.lo)} to ${Estimate.fmt(want.hi)} lx)", substring = true)
        compose.onNodeWithTag("e-level-evening").performScrollTo().assertTextContains("Does not meet it (estimate)", substring = true)
        shot("49-estimate")
        val hasSensor = onMain { (ma.getSystemService(android.content.Context.SENSOR_SERVICE) as android.hardware.SensorManager).getDefaultSensor(android.hardware.Sensor.TYPE_LIGHT) != null }
        if (hasSensor) {
            compose.onNodeWithTag("e-sensor").performScrollTo().performClick()
            compose.waitUntil(8000) { compose.onAllNodesWithText("in 2 s", substring = true).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("e-sensor-msg").performScrollTo().assertTextContains("2 s", substring = true)
            shot("49b-estimate-sensor")
        }
        compose.onNodeWithTag("e-link-uprtek").performScrollTo().assertExists()
    }

    /** v0.6.0: Lux Meter: live lux, statistics from the core, a saved session, settings, and the links to Estimate and Measure. Readings are pushed by the test (no real light). */
    @Test fun t15_luxMeter() {
        val ma = main()
        onMain { app.lux.resetForTests(); app.lux.useHardware = false; ma.section = Section.LUXMETER; ma.luxSub = "measure" }
        compose.waitForIdle()
        compose.onNodeWithTag("tab-luxmeter").assertExists()
        compose.onNodeWithTag("lx-lux").assertTextEquals("–")
        compose.onNodeWithTag("lx-badge").assertTextEquals("Not calibrated")
        shot("60-lux-ready")
        compose.onNodeWithTag("lx-start").performClick()
        compose.waitForIdle()
        assertTrue(onMain { app.lux.measuring })
        onMain { app.lux.onReading(120.0) }
        compose.waitForIdle()
        compose.onNodeWithTag("lx-lux").assertTextEquals("120.0")
        Thread.sleep(1200)
        onMain { app.lux.onTick(); app.lux.onReading(400.0) }
        Thread.sleep(800)
        onMain { app.lux.onTick() }
        compose.waitForIdle()
        compose.onNodeWithTag("lx-lux").assertTextEquals("400.0")
        shot("61-lux-measuring")
        compose.onNodeWithTag("lx-stop").performClick()
        compose.waitForIdle()
        assertFalse(onMain { app.lux.measuring })
        compose.onNodeWithTag("lx-min").performScrollTo().assertTextEquals("120.0 lx")
        compose.onNodeWithTag("lx-max").performScrollTo().assertTextEquals("400.0 lx")
        // The average is time-weighted by the core: between the two readings, nearer 120 (held longer).
        val avg = onMain { app.lux.averageLux() }
        assertTrue("average $avg", avg > 150 && avg < 300)
        assertEquals(onMain { VlpCore.luxGet(7, app.lux.now()) }, avg, 1e-9)
        compose.onNodeWithTag("lx-avg").performScrollTo().assertTextEquals("${io.github.jalam1001.vlp.ui.LuxState.fmtLux(avg)} lx")
        compose.onNodeWithTag("lx-count").performScrollTo().assertTextContains("2 (shown every 1 s)", substring = true)
        shot("62-lux-stopped")

        // The stopped session is saved with its CSV in Pocket Lux Meter's format.
        val recs = onMain { app.lux.recordings.list() }
        assertEquals(1, recs.size)
        val csv = onMain { app.lux.recordings.file(recs[0].name)!!.readText() }
        assertTrue(csv.contains(io.github.jalam1001.vlp.data.LuxCsv.HEADER))
        assertTrue(csv.contains("# app: Virtual Light Panel"))
        assertTrue(csv.lines().any { it.endsWith(",light_sensor") })
        onMain { ma.luxSub = "recordings" }
        compose.waitForIdle()
        assertEquals(1, compose.onAllNodesWithTag("lx-rec").fetchSemanticsNodes().size)
        compose.onNodeWithTag("lx-savefile").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("lx-saved").performScrollTo().assertTextContains("Download/VirtualLightPanel/LuxMeter", substring = true)
        shot("63-lux-recordings")
        compose.onNodeWithTag("lx-delete").performScrollTo().performClick()
        compose.onNodeWithTag("lx-delete-yes").performClick()
        compose.waitForIdle()
        assertEquals(0, compose.onAllNodesWithTag("lx-rec").fetchSemanticsNodes().size)

        // Use the average in Estimate: filled in and labelled, melanopic EDI from the same core.
        onMain { ma.luxSub = "measure" }
        compose.waitForIdle()
        compose.onNodeWithTag("lx-use-estimate").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(Section.CALIBRATION, onMain { ma.section })
        assertEquals("estimate", onMain { ma.calSub })
        compose.onNodeWithTag("e-from-lux").performScrollTo().assertTextContains("From Lux Meter: average of", substring = true)
        compose.onNodeWithTag("e-edi").performScrollTo().assertTextContains("lx (range", substring = true)
        shot("64-lux-to-estimate")
        compose.onNodeWithTag("e-open-lux").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(Section.LUXMETER, onMain { ma.section })

        // Save as a measurement: the existing reading form, filled in, saved only on Save.
        val before = onMain { ma.mstate.measurements.size }
        compose.onNodeWithTag("lx-use-measure").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("mf-prefill").assertTextContains("Filled in from the Lux Meter", substring = true)
        assertEquals(before, onMain { ma.mstate.measurements.size })
        shot("65-lux-to-measure-form")
        compose.onNodeWithTag("mf-save").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(before + 1, onMain { ma.mstate.measurements.size })
        val m = onMain { ma.mstate.measurements.first() }
        assertEquals("android-light-sensor", m.instrument.type)
        assertEquals("uncalibrated", m.instrument.calibrationStatus)
        assertEquals(Math.round(avg * 10) / 10.0, m.readings.first().values.first(), 1e-9)
        assertTrue(m.notes.contains("Lux Meter, average of"))
        onMain { app.lux.useHardware = true }
    }

    /** v0.6.0: Lux Meter settings: interval choices, factor checked and applied, locked while measuring; Source shows the sensor. */
    @Test fun t16_luxMeterSettingsAndSource() {
        val ma = main()
        onMain { app.lux.resetForTests(); app.lux.useHardware = false; ma.section = Section.LUXMETER; ma.luxSub = "settings" }
        compose.waitForIdle()
        assertEquals(listOf(250L, 500L, 1000L, 2000L, 5000L, 10000L, 30000L, 60000L), onMain { app.lux.intervals })
        compose.onNodeWithTag("lx-factor").performTextReplacement("0")
        compose.onNodeWithTag("lx-applyf").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("lx-factor-msg").assertTextContains("from 0.01 to 100", substring = true)
        compose.onNodeWithTag("lx-factor").performTextReplacement("2")
        compose.onNodeWithTag("lx-applyf").performClick()
        compose.waitForIdle()
        assertEquals(2.0, onMain { app.lux.factor }, 0.0)
        shot("66-lux-settings")
        onMain { ma.luxSub = "measure" }
        compose.waitForIdle()
        compose.onNodeWithTag("lx-badge").assertTextEquals("Factor ×2")
        compose.onNodeWithTag("lx-start").performClick()
        onMain { app.lux.onReading(150.0) }
        compose.waitForIdle()
        compose.onNodeWithTag("lx-lux").assertTextEquals("300.0")
        assertFalse(onMain { app.lux.setFactor(3.0) })
        onMain { ma.luxSub = "settings" }
        compose.waitForIdle()
        compose.onNodeWithTag("lx-lockmsg").assertExists()
        onMain { app.lux.stop(); app.lux.setFactor(1.0) }
        onMain { ma.luxSub = "source" }
        compose.waitForIdle()
        val hasSensor = onMain { (ma.getSystemService(android.content.Context.SENSOR_SERVICE) as android.hardware.SensorManager).getDefaultSensor(android.hardware.Sensor.TYPE_LIGHT) != null }
        if (hasSensor) compose.onNodeWithTag("lx-sensor-name").performScrollTo().assertExists() else compose.onNodeWithTag("lx-nosensor").assertExists()
        shot("67-lux-source")
        onMain { app.lux.resetForTests(); app.lux.useHardware = true }
    }
}
