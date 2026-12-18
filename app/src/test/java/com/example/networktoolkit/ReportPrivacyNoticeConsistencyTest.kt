package com.example.networktoolkit

import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.example.networktoolkit.data.DiagnosticReportExporter
import com.example.networktoolkit.data.NetworkNoteEntity
import com.example.networktoolkit.data.PingCsvExporter
import com.example.networktoolkit.data.PingResultEntity
import com.example.networktoolkit.data.SensitiveWifiIdentifiers
import com.example.networktoolkit.data.StageExportResult
import com.example.networktoolkit.data.TextExportOutcome
import com.example.networktoolkit.data.TextReportExportManager
import com.example.networktoolkit.data.WifiReportExportPrivacyChoice
import com.example.networktoolkit.data.WifiReportPrivacyNoticeState
import com.example.networktoolkit.iperf3.IPerfInterval
import com.example.networktoolkit.iperf3.IPerfSummary
import com.example.networktoolkit.iperf3.IPerfTerminationReason
import com.example.networktoolkit.signalmap.LiveConnectedTelemetry
import com.example.networktoolkit.signalmap.PropertyType
import com.example.networktoolkit.signalmap.RoomZone
import com.example.networktoolkit.signalmap.SignalMapEngine
import com.example.networktoolkit.signalmap.SignalSample
import com.example.networktoolkit.speedtest.SpeedTestEngine
import com.example.networktoolkit.speedtest.buildSpeedTestReport
import com.example.networktoolkit.wifiscan.WifiBand
import com.example.networktoolkit.wifiscan.WifiNetworkInfo
import com.example.networktoolkit.wifiscan.WifiScannerEngine
import com.example.networktoolkit.wifiscan.WifiScannerState
import com.example.networktoolkit.wifiscan.WifiScannerViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReportPrivacyNoticeConsistencyTest {

    private lateinit var app: Application

    private val liveSsid = "Corp_FieldOps_5G"
    private val liveBssid = "AA:BB:CC:11:22:33"
    private val liveIdentifiers = SensitiveWifiIdentifiers(
        ssids = setOf(liveSsid),
        bssids = setOf(liveBssid)
    )

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        WifiPrivacyPreferences.updateSettings(app, showSsid = false, showBssid = false)
        clearFileProviderCache()
    }

    @After
    fun tearDown() {
        WifiPrivacyPreferences.updateSettings(app, showSsid = false, showBssid = false)
        clearFileProviderCache()
        File(app.cacheDir, "reports").deleteRecursively()
        app.cacheDir.listFiles { f -> f.name.startsWith("privacy_notice_test_") }?.forEach { it.delete() }
    }

    // =========================================================================
    // TEST 1: Unredacted SSID + BSSID
    // =========================================================================

    @Test
    fun `test 1 report with unredacted SSID and BSSID displays included notice across text RTF and JSON`() {
        val rawText = """
            Connected SSID     : $liveSsid
            Connected BSSID    : $liveBssid
            Signal Strength    : -52 dBm
        """.trimIndent()

        val preparedText = TextReportExportManager.prepareTextReportForExport(
            rawContent = rawText,
            identifiers = liveIdentifiers,
            privacyChoice = WifiReportExportPrivacyChoice.UNREDACTED_CONFIRMED
        ).getOrThrow()

        assertEquals(TextReportExportManager.PRIVACY_NOTICE_INCLUDED, firstLine(preparedText))
        assertEquals(1, countPrivacyNoticeLines(preparedText))
        assertTrue(preparedText.contains(liveSsid))
        assertTrue(preparedText.contains(liveBssid))

        val rtfFile = File(app.cacheDir, "privacy_notice_test_t1.rtf")
        val outcome = exportViaSaf(rawText, liveIdentifiers, WifiReportExportPrivacyChoice.UNREDACTED_CONFIRMED, rtfFile)
        assertTrue(outcome.isWifiUnredacted)
        assertEquals(WifiReportPrivacyNoticeState.INCLUDED, outcome.privacyNoticeState)
        val rtf = rtfFile.readText(Charsets.UTF_8)
        assertTrue(rtf.contains("\\f1\\fs20\\b\\cf2 ${TextReportExportManager.PRIVACY_NOTICE_INCLUDED}"))

        val rawJson = """{"ssid":"$liveSsid","bssid":"$liveBssid","rssi":-52}"""
        val preparedJson = TextReportExportManager.prepareJsonReportForExport(
            rawJson = rawJson,
            identifiers = liveIdentifiers,
            privacyChoice = WifiReportExportPrivacyChoice.UNREDACTED_CONFIRMED
        ).getOrThrow()
        assertEquals(
            TextReportExportManager.PRIVACY_NOTICE_INCLUDED,
            JSONObject(preparedJson).getString("privacyNotice")
        )
    }

    // =========================================================================
    // TEST 2: Unredacted SSID only (BSSID absent or unavailable)
    // =========================================================================

    @Test
    fun `test 2 report with unredacted SSID only identifies SSID without claiming BSSID was included`() {
        val rawAbsentBssid = """
            SSID: $liveSsid
            RSSI: -60 dBm
        """.trimIndent()

        val rawUnavailableBssid = """
            Connected SSID  : $liveSsid
            Connected BSSID : Unavailable
        """.trimIndent()

        val rawSentinelBssid = """
            SSID:  $liveSsid
            BSSID: 02:00:00:00:00:00
        """.trimIndent()

        for (raw in listOf(rawAbsentBssid, rawUnavailableBssid, rawSentinelBssid)) {
            val prepared = TextReportExportManager.prepareTextReportForExport(
                rawContent = raw,
                identifiers = liveIdentifiers,
                privacyChoice = WifiReportExportPrivacyChoice.UNREDACTED_CONFIRMED
            ).getOrThrow()
            val notice = firstLine(prepared)
            assertEquals(TextReportExportManager.PRIVACY_NOTICE_INCLUDED_SSID_ONLY, notice)
            assertTrue(notice.contains("SSID"))
            assertFalse("SSID-only notice must not claim BSSID was included: $notice", notice.contains("BSSID"))
            assertEquals(1, countPrivacyNoticeLines(prepared))
        }

        val rtfFile = File(app.cacheDir, "privacy_notice_test_t2.rtf")
        val outcome = exportViaSaf(rawUnavailableBssid, liveIdentifiers, WifiReportExportPrivacyChoice.UNREDACTED_CONFIRMED, rtfFile)
        assertTrue(outcome.isWifiUnredacted)
        assertEquals(WifiReportPrivacyNoticeState.INCLUDED_SSID_ONLY, outcome.privacyNoticeState)

        val json = TextReportExportManager.prepareJsonReportForExport(
            rawJson = """{"ssid":"$liveSsid","bssid":"Unavailable"}""",
            identifiers = liveIdentifiers,
            privacyChoice = WifiReportExportPrivacyChoice.UNREDACTED_CONFIRMED
        ).getOrThrow()
        assertEquals(
            TextReportExportManager.PRIVACY_NOTICE_INCLUDED_SSID_ONLY,
            JSONObject(json).getString("privacyNotice")
        )
    }

    // =========================================================================
    // TEST 3: Unredacted BSSID only (SSID absent, unavailable, or hidden AP)
    // =========================================================================

    @Test
    fun `test 3 report with unredacted BSSID only identifies BSSID without claiming SSID was included`() {
        val rawAbsentSsid = """
            BSSID: $liveBssid
            Channel: 36
        """.trimIndent()

        val rawUnavailableSsid = """
            Connected SSID  : Unavailable (Location Permission Required)
            Connected BSSID : $liveBssid
        """.trimIndent()

        val rawUnknownSsid = """
            SSID:  <unknown ssid>
            BSSID: $liveBssid
        """.trimIndent()

        for (raw in listOf(rawAbsentSsid, rawUnavailableSsid, rawUnknownSsid)) {
            val prepared = TextReportExportManager.prepareTextReportForExport(
                rawContent = raw,
                identifiers = liveIdentifiers,
                privacyChoice = WifiReportExportPrivacyChoice.UNREDACTED_CONFIRMED
            ).getOrThrow()
            val notice = firstLine(prepared)
            assertEquals(TextReportExportManager.PRIVACY_NOTICE_INCLUDED_BSSID_ONLY, notice)
            assertTrue(notice.contains("BSSID only"))
            assertFalse(notice.contains("SSID and"))
            assertFalse(notice.contains("(SSID only)"))
            assertFalse(Regex("""(?<!B)SSID""").containsMatchIn(notice))
            assertEquals(1, countPrivacyNoticeLines(prepared))
        }

        val rtfFile = File(app.cacheDir, "privacy_notice_test_t3.rtf")
        val outcome = exportViaSaf(rawUnavailableSsid, liveIdentifiers, WifiReportExportPrivacyChoice.UNREDACTED_CONFIRMED, rtfFile)
        assertTrue(outcome.isWifiUnredacted)
        assertEquals(WifiReportPrivacyNoticeState.INCLUDED_BSSID_ONLY, outcome.privacyNoticeState)

        val json = TextReportExportManager.prepareJsonReportForExport(
            rawJson = """{"ssid":"","displaySsid":"[Hidden Network]","bssid":"$liveBssid"}""",
            identifiers = liveIdentifiers,
            privacyChoice = WifiReportExportPrivacyChoice.UNREDACTED_CONFIRMED
        ).getOrThrow()
        assertEquals(
            TextReportExportManager.PRIVACY_NOTICE_INCLUDED_BSSID_ONLY,
            JSONObject(json).getString("privacyNotice")
        )
    }

    // =========================================================================
    // TEST 4: Identifiers redacted by privacy settings
    // =========================================================================

    @Test
    fun `test 4 report with redacted SSID and BSSID displays redacted notice across all formats`() {
        val rawText = """
            Connected SSID  : $liveSsid
            Connected BSSID : $liveBssid
            RSSI            : -55 dBm
        """.trimIndent()

        val prepared = TextReportExportManager.prepareTextReportForExport(
            rawContent = rawText,
            identifiers = liveIdentifiers,
            privacyChoice = WifiReportExportPrivacyChoice.REDACTED
        ).getOrThrow()
        assertEquals(TextReportExportManager.PRIVACY_NOTICE_REDACTED, firstLine(prepared))
        assertFalse(prepared.contains(liveSsid))
        assertFalse(prepared.contains(liveBssid))
        assertEquals(1, countPrivacyNoticeLines(prepared))

        // Clipboard export
        TextReportExportManager.copyRedactedToClipboard(
            context = app,
            label = "Wi-Fi Report",
            rawContent = rawText,
            identifiers = liveIdentifiers
        ).getOrThrow()
        val cm = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val copied = cm.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
        assertEquals(TextReportExportManager.PRIVACY_NOTICE_REDACTED, firstLine(copied))
        assertFalse(copied.contains(liveSsid))
        assertFalse(copied.contains(liveBssid))

        // SAF RTF export
        val rtfFile = File(app.cacheDir, "privacy_notice_test_t4.rtf")
        val outcome = exportViaSaf(rawText, liveIdentifiers, WifiReportExportPrivacyChoice.REDACTED, rtfFile)
        assertFalse(outcome.isWifiUnredacted)
        assertEquals(WifiReportPrivacyNoticeState.REDACTED, outcome.privacyNoticeState)
        assertTrue(rtfFile.readText(Charsets.UTF_8).contains(TextReportExportManager.PRIVACY_NOTICE_REDACTED))

        // JSON export
        val json = TextReportExportManager.prepareJsonReportForExport(
            rawJson = """{"ssid":"$liveSsid","bssid":"$liveBssid"}""",
            identifiers = liveIdentifiers,
            privacyChoice = WifiReportExportPrivacyChoice.REDACTED
        ).getOrThrow()
        assertEquals(TextReportExportManager.PRIVACY_NOTICE_REDACTED, JSONObject(json).getString("privacyNotice"))

        // CSV export with SSID/BSSID in logOutput
        val pingWithWifiLog = samplePingEntity(logOutput = "SSID=$liveSsid BSSID=$liveBssid")
        val csv = PingCsvExporter.generateCsv(listOf(pingWithWifiLog), liveIdentifiers, WifiReportExportPrivacyChoice.REDACTED)
        assertTrue(csv.startsWith("\uFEFF# ${TextReportExportManager.PRIVACY_NOTICE_REDACTED}\r\n"))
        assertFalse(csv.contains(liveSsid))
        assertFalse(csv.contains(liveBssid))

        // Pre-masked via WifiPrivacyPreferences constants
        val preMasked = TextReportExportManager.prepareTextReportForExport(
            rawContent = "SSID: ${WifiPrivacyPreferences.MASKED_SSID}\nBSSID: ${WifiPrivacyPreferences.MASKED_BSSID}",
            identifiers = SensitiveWifiIdentifiers(),
            privacyChoice = WifiReportExportPrivacyChoice.UNREDACTED_CONFIRMED
        ).getOrThrow()
        assertEquals(TextReportExportManager.PRIVACY_NOTICE_REDACTED, firstLine(preMasked))
    }

    // =========================================================================
    // TEST 5: Ping report without SSID/BSSID
    // =========================================================================

    @Test
    fun `test 5 ping report without SSID or BSSID displays not applicable notice`() {
        val pingEntity = samplePingEntity(logOutput = "64 bytes from 8.8.8.8: icmp_seq=1 ttl=118 time=12.4 ms")
        val pingText = DiagnosticReportExporter.generateSinglePingText(pingEntity)
        val pingJson = DiagnosticReportExporter.generateSinglePingJson(pingEntity)

        for (choice in WifiReportExportPrivacyChoice.entries) {
            val outText = TextReportExportManager.prepareTextReportForExport(pingText, liveIdentifiers, choice).getOrThrow()
            assertEquals(TextReportExportManager.PRIVACY_NOTICE_NOT_APPLICABLE, firstLine(outText))
            assertEquals(1, countPrivacyNoticeLines(outText))

            val outJson = TextReportExportManager.prepareJsonReportForExport(pingJson, liveIdentifiers, choice).getOrThrow()
            assertEquals(TextReportExportManager.PRIVACY_NOTICE_NOT_APPLICABLE, JSONObject(outJson).getString("privacyNotice"))

            val outCsv = PingCsvExporter.generateCsv(listOf(pingEntity), liveIdentifiers, choice)
            assertTrue(outCsv.startsWith("\uFEFF# ${TextReportExportManager.PRIVACY_NOTICE_NOT_APPLICABLE}\r\n"))

            val shareIntent = PingCsvExporter.createShareIntent(
                context = app,
                records = listOf(pingEntity),
                filename = "ping_${choice.name}.csv",
                identifiers = liveIdentifiers,
                privacyChoice = choice
            ).getOrThrow()
            assertTrue(shareIntent.getStringExtra(Intent.EXTRA_TEXT)!!.contains(TextReportExportManager.PRIVACY_NOTICE_NOT_APPLICABLE))
        }
    }

    // =========================================================================
    // TEST 6: Traceroute report without SSID/BSSID
    // =========================================================================

    @Test
    fun `test 6 traceroute report without SSID or BSSID displays not applicable notice`() {
        val traceReport = buildTracerouteReport(
            target = "1.1.1.1",
            hops = listOf(
                TracerouteHop(hopNumber = 1, ip = "192.168.1.1", hostname = "gateway.lan", rttMs = 1.4, isTimedOut = false, statusText = "OK"),
                TracerouteHop(hopNumber = 2, ip = "1.1.1.1", hostname = "one.one.one.one", rttMs = 9.8, isTimedOut = false, isDestinationReached = true, statusText = "Reached")
            )
        )

        for (choice in WifiReportExportPrivacyChoice.entries) {
            val out = TextReportExportManager.prepareTextReportForExport(traceReport, liveIdentifiers, choice).getOrThrow()
            assertEquals(TextReportExportManager.PRIVACY_NOTICE_NOT_APPLICABLE, firstLine(out))
            assertEquals(1, countPrivacyNoticeLines(out))
        }
    }

    // =========================================================================
    // TEST 7: iPerf3 report without SSID/BSSID
    // =========================================================================

    @Test
    fun `test 7 iPerf3 report without SSID or BSSID displays not applicable notice`() {
        val summary = IPerfSummary(
            mode = "Client",
            protocol = "TCP",
            direction = "Download",
            targetOrClient = "iperf.example.net",
            resolvedIp = "198.51.100.10",
            port = 5201,
            parallelStreams = 4,
            durationSeconds = 10,
            connectTimeoutMs = 5000,
            totalBytes = 125_000_000L,
            avgBandwidthMbps = 100.0,
            peakBandwidthMbps = 112.5,
            intervals = listOf(IPerfInterval(1, "0.0-1.0 sec", 12_500_000L, 100.0)),
            terminationReason = IPerfTerminationReason.COMPLETED
        )
        val method = Class.forName("com.example.networktoolkit.iperf3.IPerf3ScreenKt")
            .getDeclaredMethod("buildIPerfReport", IPerfSummary::class.java)
        method.isAccessible = true
        val iperfReport = method.invoke(null, summary) as String

        for (choice in WifiReportExportPrivacyChoice.entries) {
            val out = TextReportExportManager.prepareTextReportForExport(iperfReport, liveIdentifiers, choice).getOrThrow()
            assertEquals(TextReportExportManager.PRIVACY_NOTICE_NOT_APPLICABLE, firstLine(out))
            assertEquals(1, countPrivacyNoticeLines(out))
        }
    }

    // =========================================================================
    // TEST 8: Wi-Fi Signal Mapper report with simulated SSID/BSSID
    // =========================================================================

    @Test
    fun `test 8 signal mapper simulated report preserves demo labels and never claims live network info`() {
        val engine = SignalMapEngine(app)
        val rooms = listOf(RoomZone(id = "r1", name = "Living Room", relX = 0f, relY = 0f, relWidth = 1f, relHeight = 1f))
        val samples = listOf(
            SignalSample(
                id = "s1",
                roomId = "r1",
                roomName = "Living Room",
                relX = 0.5f,
                relY = 0.5f,
                rssiDbm = -58,
                linkSpeedMbps = 433,
                frequencyMhz = 5180,
                channel = 36,
                isSimulated = true,
                timestampMs = 1_700_000_000_000L
            )
        )
        val demoTelemetry = LiveConnectedTelemetry(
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
        val demoIds = TextReportExportManager.collectIdentifiers(
            context = null,
            extraSsids = listOf(demoTelemetry.ssid),
            extraBssids = listOf(demoTelemetry.bssid)
        )
        val analysis = engine.calculateCoverageAnalysis(PropertyType.HOUSE, rooms, samples)
        val rawText = engine.generateTextReport(PropertyType.HOUSE, rooms, samples, analysis, demoTelemetry)
        val rawJson = engine.generateJsonReport(PropertyType.HOUSE, rooms, samples, analysis, demoTelemetry)

        // Unredacted simulated text
        val unredactedText = TextReportExportManager.prepareTextReportForExport(
            rawText, demoIds, WifiReportExportPrivacyChoice.UNREDACTED_CONFIRMED
        ).getOrThrow()
        assertEquals(TextReportExportManager.PRIVACY_NOTICE_SIMULATED_INCLUDED, firstLine(unredactedText))
        assertTrue(firstLine(unredactedText).contains("not live network information", ignoreCase = true))
        assertTrue(unredactedText.contains("SIMULATED / DEMO PREVIEW ONLY (Not Live RF)"))
        assertTrue(unredactedText.contains("Survey Demo Mode (Offline / Emulated)"))
        assertTrue(unredactedText.contains("SIMULATED"))

        // Redacted simulated text
        val redactedText = TextReportExportManager.prepareTextReportForExport(
            rawText, demoIds, WifiReportExportPrivacyChoice.REDACTED
        ).getOrThrow()
        assertEquals(TextReportExportManager.PRIVACY_NOTICE_SIMULATED_REDACTED, firstLine(redactedText))
        assertTrue(redactedText.contains("SIMULATED / DEMO PREVIEW ONLY (Not Live RF)"))
        assertTrue(redactedText.contains("SIMULATED"))
        assertFalse(redactedText.contains("Technician_Field_AP"))
        assertFalse(redactedText.contains("00:1A:2B:3C:4D:5E"))

        // Unredacted & redacted simulated JSON
        val unredactedJson = JSONObject(
            TextReportExportManager.prepareJsonReportForExport(
                rawJson, demoIds, WifiReportExportPrivacyChoice.UNREDACTED_CONFIRMED
            ).getOrThrow()
        )
        assertEquals(TextReportExportManager.PRIVACY_NOTICE_SIMULATED_INCLUDED, unredactedJson.getString("privacyNotice"))
        assertTrue(unredactedJson.getBoolean("isSimulatedOnly"))
        assertEquals("SIMULATED", unredactedJson.getJSONArray("samples").getJSONObject(0).getString("sampleSource"))

        val redactedJson = JSONObject(
            TextReportExportManager.prepareJsonReportForExport(
                rawJson, demoIds, WifiReportExportPrivacyChoice.REDACTED
            ).getOrThrow()
        )
        assertEquals(TextReportExportManager.PRIVACY_NOTICE_SIMULATED_REDACTED, redactedJson.getString("privacyNotice"))
        assertTrue(redactedJson.getBoolean("isSimulatedOnly"))
    }

    // =========================================================================
    // TEST 9: Privacy settings allow unredacted, but report contains NO SSID/BSSID
    // =========================================================================

    @Test
    fun `test 9 permissive privacy settings with no or placeholder identifiers display not applicable notice`() {
        WifiPrivacyPreferences.updateSettings(app, showSsid = true, showBssid = true)

        val cellularOrNoWifi = """
            Network Transport: Cellular
            IPv4 Address:      10.12.34.56
            DNS Servers:       8.8.8.8
        """.trimIndent()

        val placeholdersOnly = """
            SSID:  Unavailable (Location Permission Required)
            BSSID: 02:00:00:00:00:00
        """.trimIndent()

        val nonePlaceholders = """
            Connected SSID  : <unknown ssid>
            Connected BSSID : 00:00:00:00:00:00
        """.trimIndent()

        for ((idx, raw) in listOf(cellularOrNoWifi, placeholdersOnly, nonePlaceholders).withIndex()) {
            val out = TextReportExportManager.prepareTextReportForExport(
                rawContent = raw,
                identifiers = liveIdentifiers,
                privacyChoice = WifiReportExportPrivacyChoice.UNREDACTED_CONFIRMED
            ).getOrThrow()
            assertEquals(TextReportExportManager.PRIVACY_NOTICE_NOT_APPLICABLE, firstLine(out))

            // Even in REDACTED mode, placeholders must NOT trigger REDACTED
            val outRedacted = TextReportExportManager.prepareTextReportForExport(
                rawContent = raw,
                identifiers = liveIdentifiers,
                privacyChoice = WifiReportExportPrivacyChoice.REDACTED
            ).getOrThrow()
            assertEquals(TextReportExportManager.PRIVACY_NOTICE_NOT_APPLICABLE, firstLine(outRedacted))

            val rtfFile = File(app.cacheDir, "privacy_notice_test_t9_$idx.rtf")
            val outcome = exportViaSaf(raw, liveIdentifiers, WifiReportExportPrivacyChoice.UNREDACTED_CONFIRMED, rtfFile)
            assertFalse(outcome.isWifiUnredacted)
            assertEquals(WifiReportPrivacyNoticeState.NOT_APPLICABLE, outcome.privacyNoticeState)
        }
    }

    // =========================================================================
    // TEST 10: Consecutive exports with differing settings & no duplicate notices
    // =========================================================================

    @Test
    fun `test 10 consecutive report generations stay independent and never duplicate or contradict notices`() {
        val fullWifi = "Connected SSID: $liveSsid\nConnected BSSID: $liveBssid"
        val ssidOnly = "Connected SSID: $liveSsid\nConnected BSSID: Unavailable"
        val bssidOnly = "Connected SSID: Unavailable\nConnected BSSID: $liveBssid"
        val pingOnly = "PING 8.8.8.8: 0% packet loss, avg 11.2 ms"

        val r1 = TextReportExportManager.prepareTextReportForExport(fullWifi, liveIdentifiers, WifiReportExportPrivacyChoice.UNREDACTED_CONFIRMED).getOrThrow()
        val r2 = TextReportExportManager.prepareTextReportForExport(fullWifi, liveIdentifiers, WifiReportExportPrivacyChoice.REDACTED).getOrThrow()
        val r3 = TextReportExportManager.prepareTextReportForExport(pingOnly, liveIdentifiers, WifiReportExportPrivacyChoice.UNREDACTED_CONFIRMED).getOrThrow()
        val r4 = TextReportExportManager.prepareTextReportForExport(ssidOnly, liveIdentifiers, WifiReportExportPrivacyChoice.UNREDACTED_CONFIRMED).getOrThrow()
        val r5 = TextReportExportManager.prepareTextReportForExport(bssidOnly, liveIdentifiers, WifiReportExportPrivacyChoice.UNREDACTED_CONFIRMED).getOrThrow()
        val r6 = TextReportExportManager.prepareTextReportForExport(fullWifi, liveIdentifiers, WifiReportExportPrivacyChoice.UNREDACTED_CONFIRMED).getOrThrow()

        assertEquals(TextReportExportManager.PRIVACY_NOTICE_INCLUDED, firstLine(r1))
        assertEquals(TextReportExportManager.PRIVACY_NOTICE_REDACTED, firstLine(r2))
        assertEquals(TextReportExportManager.PRIVACY_NOTICE_NOT_APPLICABLE, firstLine(r3))
        assertEquals(TextReportExportManager.PRIVACY_NOTICE_INCLUDED_SSID_ONLY, firstLine(r4))
        assertEquals(TextReportExportManager.PRIVACY_NOTICE_INCLUDED_BSSID_ONLY, firstLine(r5))
        assertEquals(TextReportExportManager.PRIVACY_NOTICE_INCLUDED, firstLine(r6))

        // Re-processing an already-noticed report must replace the stale notice with exactly one accurate notice
        val reprocessed = TextReportExportManager.prepareTextReportForExport(
            r1, liveIdentifiers, WifiReportExportPrivacyChoice.REDACTED
        ).getOrThrow()
        assertEquals(TextReportExportManager.PRIVACY_NOTICE_REDACTED, firstLine(reprocessed))
        assertEquals(1, countPrivacyNoticeLines(reprocessed))
        assertFalse(reprocessed.contains(TextReportExportManager.PRIVACY_NOTICE_INCLUDED))

        val reprocessedJson = TextReportExportManager.prepareJsonReportForExport(
            rawJson = """{"privacyNotice":"Privacy Notice: Wi-Fi network identification (SSID and BSSID) was explicitly included (unredacted) for this single export only by user confirmation.","target":"8.8.8.8"}""",
            identifiers = liveIdentifiers,
            privacyChoice = WifiReportExportPrivacyChoice.UNREDACTED_CONFIRMED
        ).getOrThrow()
        assertEquals(TextReportExportManager.PRIVACY_NOTICE_NOT_APPLICABLE, JSONObject(reprocessedJson).getString("privacyNotice"))
    }

    // =========================================================================
    // Additional edge cases: Wi-Fi scanner table, generic SSID word, partial redaction, notes, speed test
    // =========================================================================

    @Test
    fun `wifi scanner truncated long SSID and hidden AP rows produce accurate notices`() {
        val longSsid = "VeryLongCorporateEnterpriseWiFi5G"
        val vmStore = ViewModelStore()
        try {
            val vm = ViewModelProvider(
                vmStore,
                object : ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                        return WifiScannerViewModel(app) as T
                    }
                }
            )[WifiScannerViewModel::class.java]

            injectScannerState(
                vm,
                WifiScannerState(
                    networks = listOf(
                        WifiNetworkInfo(
                            bssid = liveBssid,
                            ssid = longSsid,
                            isHidden = false,
                            displaySsid = longSsid,
                            signalDbm = -50,
                            signalLevelBars = 4,
                            signalQualityPercent = 90,
                            signalQualityLabel = "Excellent",
                            frequencyMhz = 5180,
                            band = WifiBand.BAND_5_GHZ,
                            channelNumber = 36,
                            channelWidth = "80 MHz",
                            securitySummary = "WPA3",
                            isSecure = true,
                            hasWps = false,
                            wifiStandard = "Wi-Fi 6",
                            rawCapabilities = "[WPA3-SAE]",
                            isConnected = false
                        )
                    )
                )
            )

            val raw = vm.generateTextReport()
            val ids = vm.collectSensitiveIdentifiers(app)
            val unredacted = TextReportExportManager.prepareTextReportForExport(
                raw, ids, WifiReportExportPrivacyChoice.UNREDACTED_CONFIRMED
            ).getOrThrow()
            assertEquals(TextReportExportManager.PRIVACY_NOTICE_INCLUDED, firstLine(unredacted))

            val redacted = TextReportExportManager.prepareTextReportForExport(
                raw, ids, WifiReportExportPrivacyChoice.REDACTED
            ).getOrThrow()
            assertEquals(TextReportExportManager.PRIVACY_NOTICE_REDACTED, firstLine(redacted))
            assertFalse(redacted.contains(longSsid.take(22)))
            assertFalse(redacted.contains(liveBssid))

            // Hidden-SSID AP with valid BSSID -> BSSID-only included when unredacted, redacted otherwise
            injectScannerState(
                vm,
                WifiScannerState(
                    networks = listOf(
                        WifiNetworkInfo(
                            bssid = liveBssid,
                            ssid = "",
                            isHidden = true,
                            displaySsid = "[Hidden Network]",
                            signalDbm = -62,
                            signalLevelBars = 3,
                            signalQualityPercent = 70,
                            signalQualityLabel = "Good",
                            frequencyMhz = 2437,
                            band = WifiBand.BAND_2_4_GHZ,
                            channelNumber = 6,
                            channelWidth = "20 MHz",
                            securitySummary = "WPA2",
                            isSecure = true,
                            hasWps = false,
                            wifiStandard = "Wi-Fi 5",
                            rawCapabilities = "[WPA2]",
                            isConnected = false
                        )
                    )
                )
            )
            val hiddenRaw = vm.generateTextReport()
            val hiddenIds = vm.collectSensitiveIdentifiers(app)
            val hiddenUnredacted = TextReportExportManager.prepareTextReportForExport(
                hiddenRaw, hiddenIds, WifiReportExportPrivacyChoice.UNREDACTED_CONFIRMED
            ).getOrThrow()
            assertEquals(TextReportExportManager.PRIVACY_NOTICE_INCLUDED_BSSID_ONLY, firstLine(hiddenUnredacted))

            val hiddenJsonUnredacted = JSONObject(
                TextReportExportManager.prepareJsonReportForExport(
                    vm.generateJsonReport(), hiddenIds, WifiReportExportPrivacyChoice.UNREDACTED_CONFIRMED
                ).getOrThrow()
            )
            assertEquals(TextReportExportManager.PRIVACY_NOTICE_INCLUDED_BSSID_ONLY, hiddenJsonUnredacted.getString("privacyNotice"))
        } finally {
            vmStore.clear()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun `generic dictionary word SSID does not cause false positive and speed test export is not applicable`() {
        val genericIds = SensitiveWifiIdentifiers(ssids = setOf("Home"), bssids = emptySet())
        val plainReport = "Location: Home Living Room\nTarget: 8.8.8.8\nLatency: 14 ms"
        val prepared = TextReportExportManager.prepareTextReportForExport(
            plainReport, genericIds, WifiReportExportPrivacyChoice.UNREDACTED_CONFIRMED
        ).getOrThrow()
        assertEquals(TextReportExportManager.PRIVACY_NOTICE_NOT_APPLICABLE, firstLine(prepared))

        // Partial masking: SSID unredacted, BSSID masked by privacy setting
        val partial = TextReportExportManager.prepareTextReportForExport(
            "SSID: $liveSsid\nBSSID: ${WifiPrivacyPreferences.MASKED_BSSID}",
            liveIdentifiers,
            WifiReportExportPrivacyChoice.UNREDACTED_CONFIRMED
        ).getOrThrow()
        assertEquals(TextReportExportManager.PRIVACY_NOTICE_INCLUDED_SSID_ONLY_BSSID_REDACTED, firstLine(partial))

        // Speed test report (without touching SpeedTestEngine/SpeedTestScreen)
        val speedResult = SpeedTestEngine.SpeedTestResult(
            downloadMbps = 250.0,
            uploadMbps = 45.0,
            peakDownloadMbps = 280.0,
            peakUploadMbps = 50.0,
            latencyMs = 12.0,
            jitterMs = 1.5,
            bytesDownloaded = 25_000_000L,
            bytesUploaded = 10_000_000L,
            serverName = "Edge Test",
            latencyEndpointUsed = "https://example.invalid",
            methodologyNote = "Single-stream"
        )
        val speedReport = buildSpeedTestReport(speedResult)
        val speedOut = TextReportExportManager.prepareTextReportForExport(
            speedReport, liveIdentifiers, WifiReportExportPrivacyChoice.UNREDACTED_CONFIRMED
        ).getOrThrow()
        assertEquals(TextReportExportManager.PRIVACY_NOTICE_NOT_APPLICABLE, firstLine(speedOut))

        // Network notes without Wi-Fi identifiers vs with embedded SSID/BSSID
        val noteClean = buildNetworkNotesTextReport(
            listOf(NetworkNoteEntity(id = 1, title = "Switch", category = "General", ipOrHost = "10.0.0.2", content = "Port 24 uplink"))
        )
        assertEquals(
            TextReportExportManager.PRIVACY_NOTICE_NOT_APPLICABLE,
            firstLine(TextReportExportManager.prepareTextReportForExport(noteClean, liveIdentifiers, WifiReportExportPrivacyChoice.REDACTED).getOrThrow())
        )
        val noteWithWifi = buildNetworkNotesTextReport(
            listOf(NetworkNoteEntity(id = 2, title = "AP", category = "General", ipOrHost = "10.0.0.3", content = "SSID: $liveSsid\nBSSID: $liveBssid"))
        )
        assertEquals(
            TextReportExportManager.PRIVACY_NOTICE_REDACTED,
            firstLine(TextReportExportManager.prepareTextReportForExport(noteWithWifi, liveIdentifiers, WifiReportExportPrivacyChoice.REDACTED).getOrThrow())
        )
    }

    // =========================================================================
    // HELPERS
    // =========================================================================

    private fun firstLine(text: String): String = text.lineSequence().first().trim()

    private fun countPrivacyNoticeLines(text: String): Int =
        text.lineSequence().count { TextReportExportManager.isPrivacyNoticeLine(it) }

    private fun exportViaSaf(
        rawText: String,
        identifiers: SensitiveWifiIdentifiers,
        choice: WifiReportExportPrivacyChoice,
        outFile: File
    ): TextExportOutcome.Success {
        val staged = TextReportExportManager.stageTextReportForExport(
            context = app,
            rawContent = rawText,
            identifiers = identifiers,
            suggestedFilename = outFile.name,
            screenKey = "privacy_notice_test_${outFile.name}",
            privacyChoice = choice
        ) as StageExportResult.Ready
        return TextReportExportManager.exportStagedReportToUri(
            context = app,
            explicitExportId = staged.staged.exportId,
            uri = outFile.toUri(),
            fallbackFilename = outFile.name,
            screenKey = "privacy_notice_test_${outFile.name}"
        ) as TextExportOutcome.Success
    }

    private fun samplePingEntity(logOutput: String): PingResultEntity = PingResultEntity(
        id = 1L,
        targetHost = "8.8.8.8",
        resolvedIp = "8.8.8.8",
        packetsTransmitted = 4,
        packetsReceived = 4,
        packetLossPercentage = 0.0,
        minRttMs = 11.0,
        avgRttMs = 12.4,
        maxRttMs = 14.0,
        mdevRttMs = 0.9,
        protocolMode = "ICMP",
        durationMs = 400L,
        logOutput = logOutput,
        timestamp = 1_700_000_000_000L
    )

    @Suppress("UNCHECKED_CAST")
    private fun injectScannerState(viewModel: WifiScannerViewModel, state: WifiScannerState) {
        val engineField = WifiScannerViewModel::class.java.getDeclaredField("engine")
        engineField.isAccessible = true
        val engine = engineField.get(viewModel) as WifiScannerEngine
        val stateField = WifiScannerEngine::class.java.getDeclaredField("_state")
        stateField.isAccessible = true
        (stateField.get(engine) as MutableStateFlow<WifiScannerState>).value = state
    }

    private fun clearFileProviderCache() {
        runCatching {
            val field = FileProvider::class.java.getDeclaredField("sCache")
            field.isAccessible = true
            (field.get(null) as? MutableMap<*, *>)?.clear()
        }
    }
}
