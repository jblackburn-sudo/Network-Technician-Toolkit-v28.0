package com.example.networktoolkit

import android.app.Application
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.example.networktoolkit.learning.LearningGuidePreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MainActivityPingRepairTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        LearningGuidePreferences.markOnboardingSkipped(app)
    }

    private fun openPingScreen(activity: MainActivity) {
        val buttons = collectViews(activity.findViewById(android.R.id.content), Button::class.java)
        val pingTile = buttons.first { it.text.toString().startsWith("Ping Test") }
        pingTile.performClick()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun <T : View> collectViews(root: View, type: Class<T>, out: MutableList<T> = mutableListOf()): List<T> {
        if (type.isInstance(root)) {
            out.add(type.cast(root)!!)
        }
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                collectViews(root.getChildAt(i), type, out)
            }
        }
        return out
    }

    private fun invokePrivate(target: Any, name: String, vararg args: Any?): Any? {
        val paramTypes = args.map { arg ->
            when (arg) {
                is String -> String::class.java
                else -> arg?.javaClass ?: String::class.java
            }
        }.toTypedArray()
        val method = target.javaClass.getDeclaredMethod(name, *paramTypes)
        method.isAccessible = true
        return method.invoke(target, *args)
    }

    private fun invokeParsePingLine(activity: MainActivity, line: String?) {
        val method = MainActivity::class.java.getDeclaredMethod("parsePingLine", String::class.java)
        method.isAccessible = true
        method.invoke(activity, line)
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> getField(target: Any, name: String): T {
        val field = target.javaClass.getDeclaredField(name)
        field.isAccessible = true
        return field.get(target) as T
    }

    private fun setField(target: Any, name: String, value: Any?) {
        val field = target.javaClass.getDeclaredField(name)
        field.isAccessible = true
        field.set(target, value)
    }

    @Test
    fun `all five ping methods exist once at class level on MainActivity`() {
        val declared = MainActivity::class.java.declaredMethods
        assertEquals(1, declared.count { it.name == "showPingScreen" && it.parameterCount == 0 })
        assertEquals(1, declared.count { it.name == "startPingTest" && it.parameterCount == 0 })
        assertEquals(1, declared.count { it.name == "parsePingLine" && it.parameterTypes.contentEquals(arrayOf(String::class.java)) })
        assertEquals(1, declared.count { it.name == "updatePingSummary" && it.parameterCount == 0 })
        assertEquals(1, declared.count { it.name == "stopPingProcess" && it.parameterCount == 0 })

        // Ensure no duplicate (name, parameterTypes) signatures anywhere in MainActivity
        val signatures = declared.map { m ->
            m.name + "(" + m.parameterTypes.joinToString(",") { it.name } + ")"
        }
        assertEquals("Duplicate method signatures found in MainActivity", signatures.size, signatures.toSet().size)
    }

    @Test
    fun `showPingScreen renders expected controls and handles safe re-entry`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val activity = controller.get()
            openPingScreen(activity)

            assertEquals("ping", getField<String>(activity, "currentScreen"))
            val firstChart = getField<PingD3LatencyChartView?>(activity, "pingD3ChartView")
            assertNotNull(firstChart)

            val startBtn = getField<Button>(activity, "pingStartButton")
            val stopBtn = getField<Button>(activity, "pingStopButton")
            assertTrue(startBtn.isEnabled)
            assertFalse(stopBtn.isEnabled)

            // Re-entering showPingScreen destroys the previous chart cleanly and creates a new one
            invokePrivate(activity, "showPingScreen")
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val secondChart = getField<PingD3LatencyChartView?>(activity, "pingD3ChartView")
            assertNotNull(secondChart)
            assertTrue(firstChart !== secondChart)
        } finally {
            controller.pause().stop().destroy()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun `startPingTest rejects invalid hosts and packet counts without starting`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val activity = controller.get()

            // Calling startPingTest before opening Ping screen must be a safe no-op
            invokePrivate(activity, "startPingTest")
            assertFalse(getField<Boolean>(activity, "pingRunning"))

            openPingScreen(activity)
            val hostInput = getField<EditText>(activity, "pingHostInput")
            val countInput = getField<EditText>(activity, "pingCountInput")

            val invalidHosts = listOf(
                "",
                "   ",
                "-f",
                "-c 1 8.8.8.8",
                "8.8.8.8; rm -rf /",
                "8.8.8.8 && id",
                "google.com | whoami",
                "999.999.999.999",
                "bad host name",
                "https://example.com",
                "192.168.1.1/24"
            )
            countInput.setText("4")
            for (badHost in invalidHosts) {
                hostInput.setText(badHost)
                hostInput.error = null
                invokePrivate(activity, "startPingTest")
                assertFalse("Should not start ping for invalid host '$badHost'", getField<Boolean>(activity, "pingRunning"))
                assertNotNull("Expected validation error for host '$badHost'", hostInput.error)
            }

            // Selecting a preset chip clears the stale host error
            val presetBtn = collectViews(activity.findViewById(android.R.id.content), Button::class.java)
                .first { it.text.toString() == "1.1.1.1" }
            presetBtn.performClick()
            assertEquals("1.1.1.1", hostInput.text.toString())
            assertNull(hostInput.error)

            val invalidCounts = listOf("", "   ", "0", "-5", "101", "abc", "999999999999")
            for (badCount in invalidCounts) {
                countInput.setText(badCount)
                countInput.error = null
                invokePrivate(activity, "startPingTest")
                assertFalse("Should not start ping for invalid count '$badCount'", getField<Boolean>(activity, "pingRunning"))
                assertNotNull("Expected validation error for count '$badCount'", countInput.error)
            }

            // Selecting a count preset clears the stale count error
            val countPresetBtn = collectViews(activity.findViewById(android.R.id.content), Button::class.java)
                .first { it.text.toString() == "10" }
            countPresetBtn.performClick()
            assertEquals("10", countInput.text.toString())
            assertNull(countInput.error)
        } finally {
            controller.pause().stop().destroy()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun `parsePingLine and updatePingSummary compute stats accurately including from worker threads`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val activity = controller.get()
            openPingScreen(activity)
            val summaryView = getField<TextView>(activity, "pingSummary")

            // Idle summary
            invokePrivate(activity, "updatePingSummary")
            assertEquals("Ready to start ping test.", summaryView.text.toString())

            // Ignore null, blank, header, and summary lines
            invokeParsePingLine(activity, null)
            invokeParsePingLine(activity, "   ")
            invokeParsePingLine(activity, "PING 8.8.8.8 (8.8.8.8) 56(84) bytes of data.")
            invokeParsePingLine(activity, "4 packets transmitted, 4 received, 0% packet loss")
            invokeParsePingLine(activity, "rtt min/avg/max/mdev = 10.0/12.0/14.0/1.5 ms")
            assertEquals(0, getField<Int>(activity, "pingSent"))
            assertEquals(0, getField<Int>(activity, "pingReceived"))

            // Parse replies and an error line from a worker thread
            val errorRef = AtomicReference<Throwable?>()
            val latch = CountDownLatch(1)
            Thread {
                try {
                    invokeParsePingLine(activity, "64 bytes from 8.8.8.8: icmp_seq=1 ttl=117 time=10.0 ms")
                    invokeParsePingLine(activity, "64 bytes from 8.8.8.8: icmp_seq=2 ttl=117 time<20.0 ms")
                    invokeParsePingLine(activity, "From 192.168.1.1 icmp_seq=3 Destination Host Unreachable")
                    invokeParsePingLine(activity, "64 bytes from 8.8.8.8: icmp_seq=4 ttl=117 time=30.0 ms")
                } catch (t: Throwable) {
                    errorRef.set(t)
                } finally {
                    latch.countDown()
                }
            }.start()

            assertTrue(latch.await(5, TimeUnit.SECONDS))
            assertNull("Worker-thread parsePingLine must not throw: ${errorRef.get()}", errorRef.get())
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            assertEquals(4, getField<Int>(activity, "pingSent"))
            assertEquals(3, getField<Int>(activity, "pingReceived"))
            val summaryText = summaryView.text.toString()
            assertTrue("Expected packet counts & 25.0% loss, got: $summaryText", summaryText.contains("4 sent, 3 received (25.0% loss)"))
            assertTrue("Expected min/avg/max 10.00 / 20.00 / 30.00, got: $summaryText", summaryText.contains("10.00 / 20.00 / 30.00"))

            // Clear Log resets counters when idle
            val clearBtn = collectViews(activity.findViewById(android.R.id.content), Button::class.java)
                .first { it.text.toString() == "Clear Log" }
            clearBtn.performClick()
            assertEquals(0, getField<Int>(activity, "pingSent"))
            assertEquals(0, getField<Int>(activity, "pingReceived"))
            assertEquals("Log cleared. Ready for next test.", summaryView.text.toString())
        } finally {
            controller.pause().stop().destroy()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun `stopPingProcess cleans up process on worker thread, preserves idle summary, and runs on navigation or onStop`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val activity = controller.get()
            openPingScreen(activity)
            val summaryView = getField<TextView>(activity, "pingSummary")
            val startBtn = getField<Button>(activity, "pingStartButton")
            val stopBtn = getField<Button>(activity, "pingStopButton")

            // Calling stopPingProcess while idle must NOT overwrite pingSummary
            summaryView.text = "Ready to start ping test."
            invokePrivate(activity, "stopPingProcess")
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertEquals("Ready to start ping test.", summaryView.text.toString())

            // Simulate active ping + process and stop from a background thread
            val destroyed1 = AtomicBoolean(false)
            setField(activity, "pingRunning", true)
            setField(activity, "currentPingProcess", fakeProcess(destroyed1))
            startBtn.isEnabled = false
            stopBtn.isEnabled = true

            val workerErr = AtomicReference<Throwable?>()
            val latch = CountDownLatch(1)
            Thread {
                try {
                    invokePrivate(activity, "stopPingProcess")
                } catch (t: Throwable) {
                    workerErr.set(t)
                } finally {
                    latch.countDown()
                }
            }.start()
            assertTrue(latch.await(5, TimeUnit.SECONDS))
            assertNull("stopPingProcess on worker thread must not throw: ${workerErr.get()}", workerErr.get())
            assertTrue("Active Process must be destroyed immediately", destroyed1.get())
            assertNull(getField<Process?>(activity, "currentPingProcess"))
            assertFalse(getField<Boolean>(activity, "pingRunning"))

            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertTrue(startBtn.isEnabled)
            assertFalse(stopBtn.isEnabled)
            assertEquals("Ping test stopped by user before any probe completed.", summaryView.text.toString())

            // Stopping when onStop() runs (not changing configurations) cleans up active process
            val destroyed2 = AtomicBoolean(false)
            setField(activity, "pingRunning", true)
            setField(activity, "currentPingProcess", fakeProcess(destroyed2))
            controller.pause().stop()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertTrue("onStop must stop active ping process", destroyed2.get())
            assertFalse(getField<Boolean>(activity, "pingRunning"))

            // Back to Home clears Ping view refs and chart reference
            controller.start().resume()
            val destroyed3 = AtomicBoolean(false)
            setField(activity, "pingRunning", true)
            setField(activity, "currentPingProcess", fakeProcess(destroyed3))
            val backHomeBtn = collectViews(activity.findViewById(android.R.id.content), Button::class.java)
                .first { it.text.toString() == "Back to Home" }
            backHomeBtn.performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            assertTrue(destroyed3.get())
            assertFalse(getField<Boolean>(activity, "pingRunning"))
            assertEquals("home", getField<String>(activity, "currentScreen"))
            assertNull(getField<PingD3LatencyChartView?>(activity, "pingD3ChartView"))
            assertNull(getField<TextView?>(activity, "pingSummary"))
        } finally {
            controller.pause().stop().destroy()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun fakeProcess(destroyedFlag: AtomicBoolean): Process = object : Process() {
        override fun getOutputStream(): OutputStream = ByteArrayOutputStream()
        override fun getInputStream(): InputStream = ByteArrayInputStream(ByteArray(0))
        override fun getErrorStream(): InputStream = ByteArrayInputStream(ByteArray(0))
        override fun waitFor(): Int = 0
        override fun exitValue(): Int = 0
        override fun destroy() {
            destroyedFlag.set(true)
        }
    }
}
