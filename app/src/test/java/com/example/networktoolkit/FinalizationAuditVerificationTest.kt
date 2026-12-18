package com.example.networktoolkit

import android.app.Application
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.example.networktoolkit.data.DiagnosticReportExporter
import com.example.networktoolkit.data.PingCsvExporter
import com.example.networktoolkit.data.PingResultEntity
import com.example.networktoolkit.data.TextReportExportManager
import com.example.networktoolkit.data.WifiReportExportPrivacyChoice
import com.example.networktoolkit.learning.LearningGuidePreferences
import com.example.networktoolkit.signalmap.LiveConnectedTelemetry
import com.example.networktoolkit.signalmap.PropertyType
import com.example.networktoolkit.signalmap.RoomZone
import com.example.networktoolkit.signalmap.SignalMapEngine
import com.example.networktoolkit.signalmap.SignalSample
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * Automated verification tests for v28.0 Finalization Tasks 1 and 2:
 * - Task 1: Signal Mapper report wording distinguishes live device Wi-Fi link telemetry
 *   from simulated/demo room measurements while preserving live reporting and provenance labels.
 * - Task 2: Ping diagnostics and report exporters preserve distinct per-response reverse-DNS
 *   hostnames verbatim alongside the original target hostname and resolved IP address.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FinalizationAuditVerificationTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        LearningGuidePreferences.markOnboardingSkipped(app)
        WifiPrivacyPreferences.updateSettings(app, showSsid = false, showBssid = false)
    }

    private fun firstLine(text: String): String =
        text.removePrefix("\uFEFF").lineSequence().first().trim()

    private fun sampleRooms(): List<RoomZone> = listOf(
        RoomZone(id = "r1", name = "Living Room", relX = 0f, relY = 0f, relWidth = 0.5f, relHeight = 1f),
        RoomZone(id = "r2", name = "Office", relX = 0.5f, relY = 0f, relWidth = 0.5f, relHeight = 1f)
    )

    private fun liveTelemetry(): LiveConnectedTelemetry = LiveConnectedTelemetry(
        isConnected = true,
        ssid = "CorpOffice_5G",
        bssid = "AA:BB:CC:DD:EE:11",
        currentRssiDbm = -52,
        linkSpeedMbps = 866,
        frequencyMhz = 5180,
        channel = 36,
        isWifiEnabled = true,
        isSimulatedDemo = false
    )

    private fun demoTelemetry(): LiveConnectedTelemetry = LiveConnectedTelemetry(
        isConnected = false,
        ssid = "Technician_Field_AP (Demo)",
        bssid = "00:1A:2B:3C:4D:5E",
        currentRssiDbm = -58,
        linkSpeedMbps = 433,
        frequencyMhz = 5180,
        channel = 36,
        isWifiEnabled = true,
        isSimulatedDemo = true
    )

    private fun makeSample(
        id: String,
        roomId: String,
        roomName: String,
        rssiDbm: Int,
        isSimulated: Boolean
    ): SignalSample = SignalSample(
        id = id,
        roomId = roomId,
        roomName = roomName,
        relX = 0.25f,
        relY = 0.5f,
        rssiDbm = rssiDbm,
        linkSpeedMbps = 433,
        frequencyMhz = 5180,
        channel = 36,
        isSimulated = isSimulated,
        timestampMs = 1_700_000_000_000L
    )

    // =========================================================================
    // TASK 1: Signal Mapper wording & provenance tests
    // =========================================================================

    @Test
    fun `live connection combined with simulated room measurements distinguishes link telemetry from simulated rooms`() {
        val engine = SignalMapEngine(app)
        val rooms = sampleRooms()
        val samples = listOf(
            makeSample("s1", "r1", "Living Room", -58, isSimulated = true),
            makeSample("s2", "r2", "Office", -74, isSimulated = true)
        )
        val telemetry = liveTelemetry()
        val analysis = engine.calculateCoverageAnalysis(PropertyType.HOUSE, rooms, samples)

        assertTrue(analysis.isSimulatedOnly)
        assertTrue(analysis.hasSimulatedData)
        assertEquals(0, analysis.realSamplesCount)
        assertEquals(2, analysis.simulatedSamplesCount)

        val textReport = engine.generateTextReport(PropertyType.HOUSE, rooms, samples, analysis, telemetry)

        // Retain simulated/demo preview provenance label
        assertTrue(textReport.contains("Data Provenance    : SIMULATED / DEMO PREVIEW ONLY (Not Live RF)"))
        // Must NOT imply simulated room measurements are live Wi-Fi RF telemetry
        assertFalse(textReport.contains("Connected (Live Wi-Fi RF Telemetry)"))
        assertFalse(textReport.contains("Verified Live Wi-Fi RF Measurements Only"))
        // Must retain the fact that the device's Wi-Fi connection is live while labeling rooms as simulated
        assertTrue(
            textReport.contains(
                "Connection State   : Connected (Live Device Wi-Fi Link Only; Room Measurements Are SIMULATED / DEMO, Not Live RF)"
            )
        )
        assertTrue(textReport.contains("Telemetry Scope    :"))
        assertTrue(textReport.contains("current device Wi-Fi link only"))
        assertTrue(textReport.contains("SIMULATED / DEMO, not live RF"))
        assertTrue(textReport.contains("--- ROOM-BY-ROOM MEASUREMENTS (SIMULATED / DEMO ONLY - NOT LIVE RF) ---"))
        assertTrue(textReport.contains("SIMULATED"))
        assertFalse(textReport.contains("REAL_WIFI"))
        assertTrue(textReport.contains("SIMULATED PREVIEW ONLY"))

        // Structured JSON provenance fields
        val json = JSONObject(engine.generateJsonReport(PropertyType.HOUSE, rooms, samples, analysis, telemetry))
        assertTrue(json.getBoolean("isLiveConnection"))
        assertFalse(json.getBoolean("isDemoTelemetry"))
        assertTrue(json.getBoolean("isSimulatedOnly"))
        assertTrue(json.getBoolean("containsSimulatedData"))
        assertEquals("SIMULATED_ONLY", json.getString("roomMeasurementsProvenance"))
        assertEquals("SIMULATED / DEMO PREVIEW ONLY (Not Live RF)", json.getString("dataProvenance"))
        assertFalse(json.getString("connectionState").contains("Live Wi-Fi RF Telemetry"))
        assertTrue(json.getString("connectionState").contains("Live Device Wi-Fi Link Only"))
        assertTrue(json.getString("connectionState").contains("SIMULATED / DEMO"))
        assertTrue(json.has("telemetryScope"))

        // Privacy notice must still treat the real connected SSID/BSSID as real identifiers (not simulated demo IDs)
        val ids = TextReportExportManager.collectIdentifiers(
            context = null,
            extraSsids = listOf(telemetry.ssid),
            extraBssids = listOf(telemetry.bssid)
        )
        val redactedText = TextReportExportManager.prepareTextReportForExport(
            textReport, ids, WifiReportExportPrivacyChoice.REDACTED
        ).getOrThrow()
        assertEquals(TextReportExportManager.PRIVACY_NOTICE_REDACTED, firstLine(redactedText))
        assertFalse(redactedText.contains("CorpOffice_5G"))
        assertFalse(redactedText.contains("AA:BB:CC:DD:EE:11"))

        val unredactedText = TextReportExportManager.prepareTextReportForExport(
            textReport, ids, WifiReportExportPrivacyChoice.UNREDACTED_CONFIRMED
        ).getOrThrow()
        assertEquals(TextReportExportManager.PRIVACY_NOTICE_INCLUDED, firstLine(unredactedText))

        val unredactedJson = JSONObject(
            TextReportExportManager.prepareJsonReportForExport(
                json.toString(), ids, WifiReportExportPrivacyChoice.UNREDACTED_CONFIRMED
            ).getOrThrow()
        )
        assertEquals(TextReportExportManager.PRIVACY_NOTICE_INCLUDED, unredactedJson.getString("privacyNotice"))

        val redactedJson = JSONObject(
            TextReportExportManager.prepareJsonReportForExport(
                json.toString(), ids, WifiReportExportPrivacyChoice.REDACTED
            ).getOrThrow()
        )
        assertEquals(TextReportExportManager.PRIVACY_NOTICE_REDACTED, redactedJson.getString("privacyNotice"))
    }

    @Test
    fun `fully live signal map report retains live telemetry labels without simulated wording`() {
        val engine = SignalMapEngine(app)
        val rooms = sampleRooms()
        val samples = listOf(
            makeSample("s1", "r1", "Living Room", -50, isSimulated = false),
            makeSample("s2", "r2", "Office", -64, isSimulated = false)
        )
        val telemetry = liveTelemetry()
        val analysis = engine.calculateCoverageAnalysis(PropertyType.HOUSE, rooms, samples)

        assertFalse(analysis.isSimulatedOnly)
        assertFalse(analysis.hasSimulatedData)
        assertEquals(2, analysis.realSamplesCount)
        assertEquals(0, analysis.simulatedSamplesCount)

        val textReport = engine.generateTextReport(PropertyType.HOUSE, rooms, samples, analysis, telemetry)
        assertTrue(textReport.contains("Data Provenance    : Verified Live Wi-Fi RF Measurements Only"))
        assertTrue(textReport.contains("Connection State   : Connected (Live Wi-Fi RF Telemetry)"))
        assertFalse(textReport.contains("Telemetry Scope    :"))
        assertTrue(textReport.contains("--- ROOM-BY-ROOM MEASUREMENTS ---\n"))
        assertTrue(textReport.contains("REAL_WIFI"))
        assertFalse(textReport.contains("SIMULATED / DEMO PREVIEW ONLY"))
        assertFalse(textReport.contains("Not Live RF"))

        val json = JSONObject(engine.generateJsonReport(PropertyType.HOUSE, rooms, samples, analysis, telemetry))
        assertTrue(json.getBoolean("isLiveConnection"))
        assertFalse(json.getBoolean("isDemoTelemetry"))
        assertFalse(json.getBoolean("isSimulatedOnly"))
        assertFalse(json.getBoolean("containsSimulatedData"))
        assertEquals("LIVE_ONLY", json.getString("roomMeasurementsProvenance"))
        assertEquals("Connected (Live Wi-Fi RF Telemetry)", json.getString("connectionState"))
        assertFalse(json.has("telemetryScope"))
    }

    @Test
    fun `offline demo signal map report keeps offline demo state and simulated room banner`() {
        val engine = SignalMapEngine(app)
        val rooms = sampleRooms()
        val samples = listOf(makeSample("s1", "r1", "Living Room", -60, isSimulated = true))
        val telemetry = demoTelemetry()
        val analysis = engine.calculateCoverageAnalysis(PropertyType.HOUSE, rooms, samples)

        val textReport = engine.generateTextReport(PropertyType.HOUSE, rooms, samples, analysis, telemetry)
        assertTrue(textReport.contains("Data Provenance    : SIMULATED / DEMO PREVIEW ONLY (Not Live RF)"))
        assertTrue(textReport.contains("Connection State   : Survey Demo Mode (Offline / Emulated)"))
        assertFalse(textReport.contains("Telemetry Scope    :"))
        assertFalse(textReport.contains("Connected (Live Wi-Fi RF Telemetry)"))
        assertTrue(textReport.contains("--- ROOM-BY-ROOM MEASUREMENTS (SIMULATED / DEMO ONLY - NOT LIVE RF) ---"))

        val json = JSONObject(engine.generateJsonReport(PropertyType.HOUSE, rooms, samples, analysis, telemetry))
        assertFalse(json.getBoolean("isLiveConnection"))
        assertTrue(json.getBoolean("isDemoTelemetry"))
        assertTrue(json.getBoolean("isSimulatedOnly"))
        assertEquals("SIMULATED_ONLY", json.getString("roomMeasurementsProvenance"))

        val demoIds = TextReportExportManager.collectIdentifiers(
            context = null,
            extraSsids = listOf(telemetry.ssid),
            extraBssids = listOf(telemetry.bssid)
        )
        val unredactedJson = JSONObject(
            TextReportExportManager.prepareJsonReportForExport(
                json.toString(), demoIds, WifiReportExportPrivacyChoice.UNREDACTED_CONFIRMED
            ).getOrThrow()
        )
        assertEquals(TextReportExportManager.PRIVACY_NOTICE_SIMULATED_INCLUDED, unredactedJson.getString("privacyNotice"))
    }

    @Test
    fun `live connection with mixed real and simulated samples reports mixed provenance and preserves real-only average`() {
        val engine = SignalMapEngine(app)
        val rooms = sampleRooms()
        val samples = listOf(
            makeSample("s1", "r1", "Living Room", -54, isSimulated = false),
            makeSample("s2", "r2", "Office", -88, isSimulated = true)
        )
        val telemetry = liveTelemetry()
        val analysis = engine.calculateCoverageAnalysis(PropertyType.HOUSE, rooms, samples)

        assertFalse(analysis.isSimulatedOnly)
        assertTrue(analysis.hasSimulatedData)
        assertEquals(-54, analysis.averageDbm)

        val textReport = engine.generateTextReport(PropertyType.HOUSE, rooms, samples, analysis, telemetry)
        assertTrue(textReport.contains("Mixed (1 Real RF / 1 Simulated; stats from Real RF only)"))
        assertFalse(textReport.contains("Connected (Live Wi-Fi RF Telemetry)"))
        assertTrue(
            textReport.contains(
                "Connection State   : Connected (Live Device Wi-Fi Link; Mixed Room Measurements: 1 Live RF, 1 Simulated)"
            )
        )
        assertTrue(textReport.contains("Telemetry Scope    :"))
        assertTrue(textReport.contains("--- ROOM-BY-ROOM MEASUREMENTS (MIXED: REAL RF & SIMULATED - SEE SOURCE) ---"))

        val json = JSONObject(engine.generateJsonReport(PropertyType.HOUSE, rooms, samples, analysis, telemetry))
        assertTrue(json.getBoolean("isLiveConnection"))
        assertFalse(json.getBoolean("isSimulatedOnly"))
        assertTrue(json.getBoolean("containsSimulatedData"))
        assertEquals("MIXED", json.getString("roomMeasurementsProvenance"))
        assertEquals(-54, json.getInt("averageDbm"))
    }

    // =========================================================================
    // TASK 2: Ping hostname display & response-to-destination association tests
    // =========================================================================

    private val mixedPtrLines = listOf(
        "64 bytes from pnorda-aq-in-f14.1e100.net (142.251.41.142): icmp_seq=1 ttl=118 time=12.4 ms",
        "64 bytes from pnorda-aq-in-f100.net (142.251.41.142): icmp_seq=2 ttl=118 time=13.1 ms",
        "64 bytes from pnorda-aq-in-f14.1e100.net (142.251.41.142): icmp_seq=3 ttl=118 time=11.9 ms",
        "64 bytes from ord38s28-in-f14.1e100.net (142.251.41.142): icmp_seq=4 ttl=118 time=12.8 ms"
    )

    private fun <T : View> collectViews(root: View, type: Class<T>, out: MutableList<T> = mutableListOf()): List<T> {
        if (type.isInstance(root)) out.add(type.cast(root)!!)
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) collectViews(root.getChildAt(i), type, out)
        }
        return out
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> getField(target: Any, name: String): T {
        val field = target.javaClass.getDeclaredField(name)
        field.isAccessible = true
        return field.get(target) as T
    }

    @Test
    fun `ping engine packets and summary preserve distinct per-reply displayLines and target destination`() {
        val engine = CoroutinePingEngine()
        val rtts = listOf(12.4, 13.1, 11.9, 12.8)
        val packets = mixedPtrLines.mapIndexed { idx, line ->
            CoroutinePingEngine.PingPacket(
                sequence = idx + 1,
                bytes = 64,
                host = "google.com",
                ip = "142.251.41.142",
                rttMs = rtts[idx],
                ttl = 118,
                isSuccess = true,
                displayLine = line
            )
        }

        assertEquals(mixedPtrLines, packets.map { it.displayLine })
        assertTrue(packets.all { it.host == "google.com" && it.ip == "142.251.41.142" })
        assertEquals(listOf(1, 2, 3, 4), packets.map { it.sequence })

        val summary = engine.calculateSummary(
            target = "google.com",
            ip = "142.251.41.142",
            transmitted = 4,
            received = 4,
            rttList = rtts,
            totalTimeMs = 3050L
        )
        assertEquals("google.com", summary.target)
        assertEquals("142.251.41.142", summary.ip)
        assertEquals(4, summary.transmitted)
        assertEquals(4, summary.received)
        assertEquals(0.0, summary.lossPercentage, 0.001)
        assertEquals(11.9, summary.minRtt, 0.001)
        assertEquals(13.1, summary.maxRtt, 0.001)
    }

    @Test
    fun `ping report builders and exporters preserve distinct reply hostnames without rewriting or truncation`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        try {
            val buttons = collectViews(activity.findViewById(android.R.id.content), Button::class.java)
            buttons.first { it.text.toString().startsWith("Ping Test") }.performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            val parsePingLine = MainActivity::class.java.getDeclaredMethod("parsePingLine", String::class.java)
            parsePingLine.isAccessible = true
            for (line in mixedPtrLines) {
                parsePingLine.invoke(activity, line)
            }
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            assertEquals(4, getField<Int>(activity, "pingSent"))
            assertEquals(4, getField<Int>(activity, "pingReceived"))

            getField<EditText>(activity, "pingHostInput").setText("google.com")
            getField<EditText>(activity, "pingCountInput").setText("4")
            getField<TextView>(activity, "pingSummary").text =
                "Target: google.com (142.251.41.142) | 4 transmitted, 4 received, 0% loss"
            val stream = "DNS Resolved: google.com -> 142.251.41.142 (14 ms)\n" + mixedPtrLines.joinToString("\n")
            getField<TextView>(activity, "pingResults").text = stream

            val buildPingTxtReport = MainActivity::class.java.getDeclaredMethod("buildPingTxtReport")
            buildPingTxtReport.isAccessible = true
            val rawReport = buildPingTxtReport.invoke(activity) as String

            assertTrue(rawReport.contains("Target Host     : google.com"))
            assertTrue(rawReport.contains("DNS Resolved: google.com -> 142.251.41.142 (14 ms)"))
            var prevIndex = -1
            for (line in mixedPtrLines) {
                val idx = rawReport.indexOf(line)
                assertTrue("Missing verbatim ping line: $line", idx > prevIndex)
                prevIndex = idx
            }

            // Export through plain-text (redacted & unredacted) and RTF with live Wi-Fi IDs present
            val liveIds = TextReportExportManager.collectIdentifiers(
                context = null,
                extraSsids = listOf("CorpOffice_5G"),
                extraBssids = listOf("AA:BB:CC:DD:EE:11")
            )
            for (choice in WifiReportExportPrivacyChoice.entries) {
                val prepared = TextReportExportManager.prepareTextReportForExport(rawReport, liveIds, choice).getOrThrow()
                assertEquals(TextReportExportManager.PRIVACY_NOTICE_NOT_APPLICABLE, firstLine(prepared))
                assertTrue(prepared.contains("pnorda-aq-in-f14.1e100.net"))
                assertTrue(prepared.contains("pnorda-aq-in-f100.net"))
                assertTrue(prepared.contains("ord38s28-in-f14.1e100.net"))
                for (line in mixedPtrLines) {
                    assertTrue("Export ($choice) altered ping line: $line", prepared.contains(line))
                }
            }

            val rtf = TextReportExportManager.sanitizeAndConvertToRtf(rawReport, liveIds).getOrThrow()
            for (line in mixedPtrLines) {
                assertTrue("RTF export altered ping line: $line", rtf.contains(line))
            }

            // Export through DiagnosticReportExporter (JSON & text) and PingCsvExporter
            val entity = PingResultEntity(
                id = 7L,
                targetHost = "google.com",
                resolvedIp = "142.251.41.142",
                packetsTransmitted = 4,
                packetsReceived = 4,
                packetLossPercentage = 0.0,
                minRttMs = 11.9,
                avgRttMs = 12.55,
                maxRttMs = 13.1,
                mdevRttMs = 0.45,
                protocolMode = "ICMP",
                durationMs = 3050L,
                logOutput = stream,
                timestamp = 1_700_000_000_000L
            )
            val json = JSONObject(DiagnosticReportExporter.generateSinglePingJson(entity))
            val pingObj = json.getJSONArray("pingSessions").getJSONObject(0)
            assertEquals("google.com", pingObj.getString("targetHost"))
            assertEquals("142.251.41.142", pingObj.getString("resolvedIp"))
            assertEquals(stream, pingObj.getString("logOutput"))

            val historyText = DiagnosticReportExporter.generateSinglePingText(entity)
            assertTrue(historyText.contains("[01] Target: google.com (142.251.41.142)"))
            for (line in mixedPtrLines) {
                assertTrue("History text export altered ping line: $line", historyText.contains(line))
            }

            for (choice in WifiReportExportPrivacyChoice.entries) {
                val csv = PingCsvExporter.generateCsv(listOf(entity), liveIds, choice)
                assertEquals("# ${TextReportExportManager.PRIVACY_NOTICE_NOT_APPLICABLE}", firstLine(csv))
                assertTrue(csv.contains(",google.com,142.251.41.142,"))
                for (line in mixedPtrLines) {
                    assertTrue("CSV export ($choice) altered ping line: $line", csv.contains(line))
                }
            }
        } finally {
            controller.pause().stop().destroy()
        }
    }
}
