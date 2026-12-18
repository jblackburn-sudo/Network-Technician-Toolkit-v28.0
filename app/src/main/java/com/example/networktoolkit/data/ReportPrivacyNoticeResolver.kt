package com.example.networktoolkit.data

import com.example.networktoolkit.WifiPrivacyPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Content-based privacy notice classification derived from the actual, final exported
 * diagnostic report contents (after redaction/filtering), never from user settings alone.
 */
enum class WifiReportPrivacyNoticeState {
    INCLUDED,
    INCLUDED_SSID_ONLY,
    INCLUDED_BSSID_ONLY,
    REDACTED,
    NOT_APPLICABLE;

    fun isIncluded(): Boolean =
        this == INCLUDED || this == INCLUDED_SSID_ONLY || this == INCLUDED_BSSID_ONLY

    fun toShortStatusLabel(): String = when (this) {
        INCLUDED -> "SSID and BSSID included"
        INCLUDED_SSID_ONLY -> "SSID included"
        INCLUDED_BSSID_ONLY -> "BSSID included"
        REDACTED -> "SSID/BSSID redacted"
        NOT_APPLICABLE -> "no SSID/BSSID in report"
    }
}

/**
 * Structured result describing what Wi-Fi network identification actually exists in
 * (or was redacted from) a finalized exported diagnostic report.
 */
data class PrivacyNoticeAssessment(
    val state: WifiReportPrivacyNoticeState,
    val hasActualSsid: Boolean,
    val hasActualBssid: Boolean,
    val ssidRedacted: Boolean,
    val bssidRedacted: Boolean,
    val isSimulatedOnly: Boolean,
    val noticeText: String
) {
    val hasUnredactedIdentifiers: Boolean
        get() = hasActualSsid || hasActualBssid
}

internal data class RedactionStats(
    var ssidRedacted: Boolean = false,
    var bssidRedacted: Boolean = false,
    val redactedSsids: MutableSet<String> = linkedSetOf(),
    val redactedBssids: MutableSet<String> = linkedSetOf()
) {
    fun mergeFrom(other: RedactionStats) {
        if (other.ssidRedacted) ssidRedacted = true
        if (other.bssidRedacted) bssidRedacted = true
        redactedSsids.addAll(other.redactedSsids)
        redactedBssids.addAll(other.redactedBssids)
    }
}

internal data class ContentInspectionResult(
    val hasActualSsid: Boolean = false,
    val hasActualBssid: Boolean = false,
    val hasPrivacyMaskedSsid: Boolean = false,
    val hasPrivacyMaskedBssid: Boolean = false,
    val detectedSsids: Set<String> = emptySet(),
    val detectedBssids: Set<String> = emptySet(),
    val hasDemoProvenance: Boolean = false,
    val hasLiveConnectionProvenance: Boolean = false,
    val hasMixedProvenance: Boolean = false
)

internal data class PreparedReportText(
    val content: String,
    val assessment: PrivacyNoticeAssessment
)

/**
 * Central content-based analyzer and selector for Wi-Fi privacy notices across plain-text,
 * RTF, JSON, CSV, share, and clipboard diagnostic report exports.
 */
internal object ReportPrivacyNoticeResolver {

    const val NOTICE_INCLUDED =
        "Privacy Notice: Wi-Fi network identification (SSID and/or BSSID) is included in this report."
    const val NOTICE_INCLUDED_SSID_ONLY =
        "Privacy Notice: Wi-Fi network identification (SSID only) is included in this report."
    const val NOTICE_INCLUDED_SSID_ONLY_BSSID_REDACTED =
        "Privacy Notice: Wi-Fi network identification (SSID only) is included in this report; BSSID has been removed or redacted for privacy purposes."
    const val NOTICE_INCLUDED_BSSID_ONLY =
        "Privacy Notice: Wi-Fi network identification (BSSID only) is included in this report."
    const val NOTICE_INCLUDED_BSSID_ONLY_SSID_REDACTED =
        "Privacy Notice: Wi-Fi network identification (BSSID only) is included in this report; SSID has been removed or redacted for privacy purposes."

    const val NOTICE_SIMULATED_INCLUDED =
        "Privacy Notice: Simulated/demo Wi-Fi network identification (SSID and BSSID) is included in this report (not live network information)."
    const val NOTICE_SIMULATED_INCLUDED_SSID_ONLY =
        "Privacy Notice: Simulated/demo Wi-Fi network identification (SSID only) is included in this report (not live network information)."
    const val NOTICE_SIMULATED_INCLUDED_SSID_ONLY_BSSID_REDACTED =
        "Privacy Notice: Simulated/demo Wi-Fi network identification (SSID only) is included in this report (not live network information); simulated/demo BSSID has been removed or redacted for privacy purposes."
    const val NOTICE_SIMULATED_INCLUDED_BSSID_ONLY =
        "Privacy Notice: Simulated/demo Wi-Fi network identification (BSSID only) is included in this report (not live network information)."
    const val NOTICE_SIMULATED_INCLUDED_BSSID_ONLY_SSID_REDACTED =
        "Privacy Notice: Simulated/demo Wi-Fi network identification (BSSID only) is included in this report (not live network information); simulated/demo SSID has been removed or redacted for privacy purposes."

    const val NOTICE_REDACTED =
        "Privacy Notice: Wi-Fi network identification (SSID and/or BSSID) has been removed or redacted from this report for privacy purposes."
    const val NOTICE_SIMULATED_REDACTED =
        "Privacy Notice: Wi-Fi network identification (SSID and/or BSSID) has been removed or redacted from this report for privacy purposes (redacted entries were simulated/demo values, not live network information)."

    const val NOTICE_NOT_APPLICABLE =
        "Privacy Notice: This report does not contain Wi-Fi network identification (SSID or BSSID)."

    private const val LEGACY_REDACTED_NOTICE =
        "Privacy Notice: The Wi-Fi network name (SSID) and MAC address (BSSID) have been removed for privacy purposes."
    private const val LEGACY_UNREDACTED_NOTICE =
        "Privacy Notice: Wi-Fi network identification (SSID and BSSID) was explicitly included (unredacted) for this single export only by user confirmation."

    private val KNOWN_NOTICE_PREFIXES = listOf(
        "Privacy Notice: Wi-Fi network identification ",
        "Privacy Notice: Simulated/demo Wi-Fi network identification ",
        "Privacy Notice: This report does not contain Wi-Fi network identification ",
        "Privacy Notice: The Wi-Fi network name (SSID) "
    )

    private val ALL_KNOWN_NOTICES = setOf(
        NOTICE_INCLUDED,
        NOTICE_INCLUDED_SSID_ONLY,
        NOTICE_INCLUDED_SSID_ONLY_BSSID_REDACTED,
        NOTICE_INCLUDED_BSSID_ONLY,
        NOTICE_INCLUDED_BSSID_ONLY_SSID_REDACTED,
        NOTICE_SIMULATED_INCLUDED,
        NOTICE_SIMULATED_INCLUDED_SSID_ONLY,
        NOTICE_SIMULATED_INCLUDED_SSID_ONLY_BSSID_REDACTED,
        NOTICE_SIMULATED_INCLUDED_BSSID_ONLY,
        NOTICE_SIMULATED_INCLUDED_BSSID_ONLY_SSID_REDACTED,
        NOTICE_REDACTED,
        NOTICE_SIMULATED_REDACTED,
        NOTICE_NOT_APPLICABLE,
        LEGACY_REDACTED_NOTICE,
        LEGACY_UNREDACTED_NOTICE
    )

    private val INLINE_NOTICE_STRIP_REGEX = Regex(
        """Privacy Notice:\s*(?:Wi-Fi network identification|Simulated(?:\\)?/demo Wi-Fi network identification|This report does not contain Wi-Fi network identification|The Wi-Fi network name \(SSID\))(?:[^"\\\r\n]|\\/)*"""
    )

    internal val SSID_JSON_KEYS = setOf("ssid", "connectedssid", "displayssid", "networkname")
    internal val BSSID_JSON_KEYS = setOf("bssid", "connectedbssid", "mac", "macaddress", "apmac")

    internal val MAC_COLON_OR_DASH_REGEX =
        Regex("""(?i)\b([0-9a-f]{2}[:\-]){5}[0-9a-f]{2}\b""")
    internal val MAC_DOT_REGEX =
        Regex("""(?i)\b[0-9a-f]{4}\.[0-9a-f]{4}\.[0-9a-f]{4}\b""")

    internal val SSID_KEY_VALUE_LINE_REGEX =
        Regex("""(?im)^(\s*(?:\*\s*)?(?:Connected\s+)?SSID\s*:\s*)(.+)$""")
    internal val BSSID_KEY_VALUE_LINE_REGEX =
        Regex("""(?im)^(\s*(?:\*\s*)?(?:Connected\s+)?BSSID(?:\s*\(MAC\))?\s*:\s*)(.+)$""")

    internal val INLINE_SSID_EQ_PREFIX_REGEX = Regex("""(?i)\bSSID\s*=\s*""")
    internal val INLINE_BSSID_EQ_PREFIX_REGEX = Regex("""(?i)\bBSSID\s*=\s*""")

    internal val WIFI_SCANNER_ROW_REGEX = Regex(
        """^([\s*]?\d{2,}\s+)(.{1,32}?)(\s+)((?:[0-9a-fA-F]{2}[:\-]){5}[0-9a-fA-F]{2}|Hidden MAC \(Privacy Setting\)|Hidden MAC|Unavailable|None|N/A)(\s+-?\d+\s+dBm\b.*)$"""
    )

    private val MULTI_WORD_SSID_PLACEHOLDERS = listOf(
        WifiPrivacyPreferences.MASKED_SSID.lowercase(Locale.US),
        TextReportExportManager.REDACTED_SSID.lowercase(Locale.US),
        "<location permission needed for ssid>",
        "<hidden or unnamed ssid>",
        "<unknown ssid>",
        "<hidden ssid>",
        "[hidden ssid]",
        "[hidden network]",
        "not connected",
        "unknown ssid",
        "wi-fi disabled"
    )

    private val MULTI_WORD_BSSID_PLACEHOLDERS = listOf(
        WifiPrivacyPreferences.MASKED_BSSID.lowercase(Locale.US),
        TextReportExportManager.REDACTED_BSSID.lowercase(Locale.US),
        "not connected"
    )

    private val GENERIC_REPORT_WORDS = setOf(
        "wifi", "wi-fi", "net", "network", "signal", "router", "channel", "home", "house",
        "apartment", "living", "room", "kitchen", "office", "test", "ping", "trace",
        "report", "survey", "device", "android", "good", "fair", "weak", "excellent",
        "poor", "dead", "zone", "speed", "link", "noise", "floor", "ceiling", "mbps", "dbm"
    )

    fun isGenericDictionaryWord(ssid: String): Boolean {
        val trimmed = ssid.trim().lowercase(Locale.US)
        return trimmed.length <= 3 || trimmed in GENERIC_REPORT_WORDS
    }

    fun isPrivacyMaskedSsid(raw: String?): Boolean {
        val cleaned = raw?.trim()?.removeSurrounding("\"")?.trim()?.lowercase(Locale.US).orEmpty()
        return cleaned == TextReportExportManager.REDACTED_SSID.lowercase(Locale.US) ||
            cleaned == WifiPrivacyPreferences.MASKED_SSID.lowercase(Locale.US)
    }

    fun isPrivacyMaskedBssid(raw: String?): Boolean {
        val cleaned = raw?.trim()?.removeSurrounding("\"")?.trim()?.lowercase(Locale.US).orEmpty()
        return cleaned == TextReportExportManager.REDACTED_BSSID.lowercase(Locale.US) ||
            cleaned == WifiPrivacyPreferences.MASKED_BSSID.lowercase(Locale.US)
    }

    fun isDemoSsid(raw: String): Boolean {
        val lower = raw.trim().removeSurrounding("\"").trim().lowercase(Locale.US)
        if (lower.isEmpty()) return false
        return lower == "technician_field_ap" ||
            lower == "technician_field_ap (demo)" ||
            lower.endsWith(" (demo)") ||
            lower.endsWith(" [demo]") ||
            lower.endsWith(" (simulated)") ||
            lower.endsWith(" [simulated]") ||
            lower.contains("(demo)") ||
            lower.contains("(simulated)")
    }

    fun isDemoBssid(raw: String): Boolean {
        val canonical = raw.trim().lowercase(Locale.US).replace('-', ':')
        return canonical == "00:1a:2b:3c:4d:5e"
    }

    fun isPrivacyNoticeLine(line: String): Boolean {
        val normalized = line.trim().removePrefix("\uFEFF").removePrefix("#").trim()
        if (normalized in ALL_KNOWN_NOTICES) return true
        return KNOWN_NOTICE_PREFIXES.any { normalized.startsWith(it) }
    }

    fun isRedactedNoticeText(noticeOrContent: String): Boolean {
        return noticeOrContent.contains(NOTICE_REDACTED) ||
            noticeOrContent.contains(NOTICE_SIMULATED_REDACTED) ||
            noticeOrContent.contains(NOTICE_INCLUDED_SSID_ONLY_BSSID_REDACTED) ||
            noticeOrContent.contains(NOTICE_INCLUDED_BSSID_ONLY_SSID_REDACTED) ||
            noticeOrContent.contains(NOTICE_SIMULATED_INCLUDED_SSID_ONLY_BSSID_REDACTED) ||
            noticeOrContent.contains(NOTICE_SIMULATED_INCLUDED_BSSID_ONLY_SSID_REDACTED)
    }

    /**
     * Strips any previously prepended privacy notice lines (and their immediately following
     * separator blank lines) so re-exporting or consecutive formatting never produces
     * duplicate or contradictory privacy notices.
     */
    fun stripPrivacyNoticeLines(rawText: String): String {
        val lines = rawText.lines()
        val out = ArrayList<String>(lines.size)
        var skipFollowingBlanks = false
        for (line in lines) {
            if (isPrivacyNoticeLine(line)) {
                skipFollowingBlanks = true
                continue
            }
            if (skipFollowingBlanks && line.isBlank()) {
                continue
            }
            skipFollowingBlanks = false
            out.add(line)
        }
        return out.joinToString("\n")
    }

    /**
     * Removes generated privacy-notice strings from plain text, RTF, JSON, or CSV content
     * prior to leak-verification checks so notice wording itself never triggers false positives.
     */
    fun stripNoticesForVerification(content: String): String {
        var cleaned = content
        for (notice in ALL_KNOWN_NOTICES) {
            if (cleaned.contains(notice)) {
                cleaned = cleaned.replace(notice, "")
            }
        }
        cleaned = INLINE_NOTICE_STRIP_REGEX.replace(cleaned, "")
        return cleaned
    }

    fun extractInlineEqTokenRange(
        line: String,
        valueStart: Int,
        isSsid: Boolean
    ): Pair<Int, Int>? {
        if (valueStart >= line.length) return null
        val first = line[valueStart]
        if (first == '"' || first == '\'') {
            val close = line.indexOf(first, startIndex = valueStart + 1)
            return if (close > valueStart) {
                valueStart to (close + 1)
            } else {
                valueStart to line.length
            }
        }

        val remainder = line.substring(valueStart)
        val lowerRem = remainder.lowercase(Locale.US)
        if (lowerRem.startsWith("unavailable (")) {
            val closeParen = remainder.indexOf(')')
            if (closeParen > 0) return valueStart to (valueStart + closeParen + 1)
        }
        val multiWords = if (isSsid) MULTI_WORD_SSID_PLACEHOLDERS else MULTI_WORD_BSSID_PLACEHOLDERS
        for (phrase in multiWords) {
            if (lowerRem.startsWith(phrase)) {
                val endIdx = valueStart + phrase.length
                if (endIdx == line.length || line[endIdx].isWhitespace() || line[endIdx] in charArrayOf(',', ';', '|')) {
                    return valueStart to endIdx
                }
            }
        }

        var end = valueStart
        while (end < line.length && !line[end].isWhitespace() && line[end] !in charArrayOf(',', ';', '|')) {
            end++
        }
        return if (end > valueStart) valueStart to end else null
    }

    fun containsSsidInLine(line: String, ssid: String): Boolean {
        if (ssid.isEmpty()) return false
        val ignoreCase = ssid.length >= 3
        if (!line.contains(ssid, ignoreCase = ignoreCase)) return false
        if (!isGenericDictionaryWord(ssid)) return true

        val regex = Regex(
            Regex.escape(ssid),
            if (ignoreCase) setOf(RegexOption.IGNORE_CASE) else emptySet()
        )
        val lowerLine = line.lowercase(Locale.US)
        val hasMac = MAC_COLON_OR_DASH_REGEX.findAll(line)
            .any { !TextReportExportManager.isPlaceholderOrStatusBssid(it.value) }
        val lineHasWifiContext = lowerLine.contains("ssid") ||
            lowerLine.contains("hidden mac") ||
            hasMac

        return regex.findAll(line).any { m ->
            val start = m.range.first
            val end = m.range.last + 1
            val charBefore = if (start > 0) line[start - 1] else ' '
            val charAfter = if (end < line.length) line[end] else ' '
            if (charBefore.isLetterOrDigit() || charAfter.isLetterOrDigit()) {
                false
            } else {
                lineHasWifiContext || (start > 0 && (line[start - 1] == '"' || line[start - 1] == '\''))
            }
        }
    }

    fun inspectTextBody(
        bodyWithoutNotice: String,
        identifiers: SensitiveWifiIdentifiers
    ): ContentInspectionResult {
        var hasActualSsid = false
        var hasActualBssid = false
        var hasPrivacyMaskedSsid = false
        var hasPrivacyMaskedBssid = false
        var hasDemoProvenance = false
        var hasLiveConnectionProvenance = false
        var hasMixedProvenance = false
        val detectedSsids = linkedSetOf<String>()
        val detectedBssids = linkedSetOf<String>()

        val cleanSsids = identifiers.ssids.filter { !TextReportExportManager.isPlaceholderOrStatusSsid(it) }
        val cleanBssids = identifiers.bssids.filter { !TextReportExportManager.isPlaceholderOrStatusBssid(it) }

        val maskedSsidMarker = WifiPrivacyPreferences.MASKED_SSID
        val maskedBssidMarker = WifiPrivacyPreferences.MASKED_BSSID

        for (line in bodyWithoutNotice.lineSequence()) {
            if (line.isBlank() || isPrivacyNoticeLine(line)) continue
            val lower = line.lowercase(Locale.US)

            if (lower.contains("connected (live wi-fi rf telemetry)") ||
                lower.contains("connected (live device wi-fi link")
            ) {
                hasLiveConnectionProvenance = true
            }
            if (lower.contains("mixed (") && lower.contains("real rf")) {
                hasMixedProvenance = true
            }
            if (lower.contains("simulated / demo preview only") ||
                lower.contains("survey demo mode (offline / emulated)")
            ) {
                hasDemoProvenance = true
            }

            if (line.contains(maskedSsidMarker, ignoreCase = true)) {
                hasPrivacyMaskedSsid = true
            }
            if (line.contains(maskedBssidMarker, ignoreCase = true)) {
                hasPrivacyMaskedBssid = true
            }

            // Key-value SSID lines
            SSID_KEY_VALUE_LINE_REGEX.matchEntire(line)?.let { match ->
                val rawVal = match.groupValues[2].trim().removeSurrounding("\"").trim()
                when {
                    isPrivacyMaskedSsid(rawVal) -> hasPrivacyMaskedSsid = true
                    !TextReportExportManager.isPlaceholderOrStatusSsid(rawVal) -> {
                        hasActualSsid = true
                        detectedSsids.add(rawVal)
                    }
                }
            }

            // Key-value BSSID lines
            BSSID_KEY_VALUE_LINE_REGEX.matchEntire(line)?.let { match ->
                val rawVal = match.groupValues[2].trim().removeSurrounding("\"").trim()
                when {
                    isPrivacyMaskedBssid(rawVal) -> hasPrivacyMaskedBssid = true
                    !TextReportExportManager.isPlaceholderOrStatusBssid(rawVal) -> {
                        hasActualBssid = true
                        detectedBssids.add(rawVal)
                    }
                }
            }

            // Inline SSID=<value>
            for (prefix in INLINE_SSID_EQ_PREFIX_REGEX.findAll(line)) {
                val range = extractInlineEqTokenRange(line, prefix.range.last + 1, isSsid = true) ?: continue
                val rawVal = line.substring(range.first, range.second).trim()
                    .removeSurrounding("\"").removeSurrounding("'").trim()
                when {
                    isPrivacyMaskedSsid(rawVal) -> hasPrivacyMaskedSsid = true
                    !TextReportExportManager.isPlaceholderOrStatusSsid(rawVal) -> {
                        hasActualSsid = true
                        detectedSsids.add(rawVal)
                    }
                }
            }

            // Inline BSSID=<value>
            for (prefix in INLINE_BSSID_EQ_PREFIX_REGEX.findAll(line)) {
                val range = extractInlineEqTokenRange(line, prefix.range.last + 1, isSsid = false) ?: continue
                val rawVal = line.substring(range.first, range.second).trim()
                    .removeSurrounding("\"").removeSurrounding("'").trim()
                when {
                    isPrivacyMaskedBssid(rawVal) -> hasPrivacyMaskedBssid = true
                    !TextReportExportManager.isPlaceholderOrStatusBssid(rawVal) -> {
                        hasActualBssid = true
                        detectedBssids.add(rawVal)
                    }
                }
            }

            // Wi-Fi scanner fixed-width AP table row
            WIFI_SCANNER_ROW_REGEX.matchEntire(line)?.let { match ->
                val ssidCol = match.groupValues[2].trim()
                val bssidCol = match.groupValues[4].trim()
                when {
                    isPrivacyMaskedSsid(ssidCol) -> hasPrivacyMaskedSsid = true
                    !TextReportExportManager.isPlaceholderOrStatusSsid(ssidCol) -> {
                        hasActualSsid = true
                        detectedSsids.add(ssidCol)
                    }
                }
                when {
                    isPrivacyMaskedBssid(bssidCol) -> hasPrivacyMaskedBssid = true
                    !TextReportExportManager.isPlaceholderOrStatusBssid(bssidCol) -> {
                        hasActualBssid = true
                        detectedBssids.add(bssidCol)
                    }
                }
            }

            // Generic MAC address patterns
            for (m in MAC_COLON_OR_DASH_REGEX.findAll(line)) {
                if (!TextReportExportManager.isPlaceholderOrStatusBssid(m.value)) {
                    hasActualBssid = true
                    detectedBssids.add(m.value)
                }
            }
            for (m in MAC_DOT_REGEX.findAll(line)) {
                if (!TextReportExportManager.isPlaceholderOrStatusBssid(m.value)) {
                    hasActualBssid = true
                    detectedBssids.add(m.value)
                }
            }

            // Explicit known identifiers (checked against actual final line content)
            for (bssid in cleanBssids) {
                if (line.contains(bssid, ignoreCase = true)) {
                    hasActualBssid = true
                    detectedBssids.add(bssid)
                }
            }
            for (ssid in cleanSsids) {
                if (containsSsidInLine(line, ssid)) {
                    hasActualSsid = true
                    detectedSsids.add(ssid)
                }
            }
        }

        return ContentInspectionResult(
            hasActualSsid = hasActualSsid,
            hasActualBssid = hasActualBssid,
            hasPrivacyMaskedSsid = hasPrivacyMaskedSsid,
            hasPrivacyMaskedBssid = hasPrivacyMaskedBssid,
            detectedSsids = detectedSsids,
            detectedBssids = detectedBssids,
            hasDemoProvenance = hasDemoProvenance,
            hasLiveConnectionProvenance = hasLiveConnectionProvenance,
            hasMixedProvenance = hasMixedProvenance
        )
    }

    fun inspectJsonObject(
        obj: JSONObject,
        identifiers: SensitiveWifiIdentifiers
    ): ContentInspectionResult {
        var hasActualSsid = false
        var hasActualBssid = false
        var hasPrivacyMaskedSsid = false
        var hasPrivacyMaskedBssid = false
        var hasDemoProvenance = false
        var hasLiveConnectionProvenance = false
        var hasMixedProvenance = false
        val detectedSsids = linkedSetOf<String>()
        val detectedBssids = linkedSetOf<String>()

        fun mergeText(r: ContentInspectionResult) {
            if (r.hasActualSsid) hasActualSsid = true
            if (r.hasActualBssid) hasActualBssid = true
            if (r.hasPrivacyMaskedSsid) hasPrivacyMaskedSsid = true
            if (r.hasPrivacyMaskedBssid) hasPrivacyMaskedBssid = true
            if (r.hasDemoProvenance) hasDemoProvenance = true
            if (r.hasLiveConnectionProvenance) hasLiveConnectionProvenance = true
            if (r.hasMixedProvenance) hasMixedProvenance = true
            detectedSsids.addAll(r.detectedSsids)
            detectedBssids.addAll(r.detectedBssids)
        }

        fun walkObject(node: JSONObject) {
            val keys = node.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val lowerKey = key.lowercase(Locale.US)
                if (lowerKey == "privacynotice") continue
                val value = node.opt(key)
                when {
                    lowerKey in SSID_JSON_KEYS && value is String -> {
                        val cleaned = value.trim().removeSurrounding("\"").trim()
                        when {
                            isPrivacyMaskedSsid(cleaned) -> hasPrivacyMaskedSsid = true
                            !TextReportExportManager.isPlaceholderOrStatusSsid(cleaned) -> {
                                hasActualSsid = true
                                detectedSsids.add(cleaned)
                            }
                        }
                    }
                    lowerKey in BSSID_JSON_KEYS && value is String -> {
                        val cleaned = value.trim().removeSurrounding("\"").trim()
                        when {
                            isPrivacyMaskedBssid(cleaned) -> hasPrivacyMaskedBssid = true
                            !TextReportExportManager.isPlaceholderOrStatusBssid(cleaned) -> {
                                hasActualBssid = true
                                detectedBssids.add(cleaned)
                            }
                        }
                    }
                    value is JSONObject -> walkObject(value)
                    value is JSONArray -> {
                        for (i in 0 until value.length()) {
                            when (val elem = value.opt(i)) {
                                is JSONObject -> walkObject(elem)
                                is JSONArray -> {
                                    // Nested arrays rarely appear; recurse via synthetic walk
                                    val stack = ArrayDeque<JSONArray>()
                                    stack.add(elem)
                                    while (stack.isNotEmpty()) {
                                        val cur = stack.removeFirst()
                                        for (j in 0 until cur.length()) {
                                            when (val sub = cur.opt(j)) {
                                                is JSONObject -> walkObject(sub)
                                                is JSONArray -> stack.add(sub)
                                                is String -> mergeText(inspectTextBody(sub, identifiers))
                                            }
                                        }
                                    }
                                }
                                is String -> mergeText(inspectTextBody(elem, identifiers))
                            }
                        }
                    }
                    value is String -> mergeText(inspectTextBody(value, identifiers))
                }
            }
        }

        walkObject(obj)

        return ContentInspectionResult(
            hasActualSsid = hasActualSsid,
            hasActualBssid = hasActualBssid,
            hasPrivacyMaskedSsid = hasPrivacyMaskedSsid,
            hasPrivacyMaskedBssid = hasPrivacyMaskedBssid,
            detectedSsids = detectedSsids,
            detectedBssids = detectedBssids,
            hasDemoProvenance = hasDemoProvenance,
            hasLiveConnectionProvenance = hasLiveConnectionProvenance,
            hasMixedProvenance = hasMixedProvenance
        )
    }

    fun isJsonMarkedSimulatedOnly(obj: JSONObject): Boolean {
        if (obj.optBoolean("isSimulatedOnly", false)) return true
        val containsSim = obj.optBoolean("containsSimulatedData", false)
        val realCount = obj.optInt("realSamplesCount", 0)
        val simCount = obj.optInt("simulatedSamplesCount", 0)
        return containsSim && realCount == 0 && simCount > 0
    }

    fun resolve(
        finalInspection: ContentInspectionResult,
        redactionStats: RedactionStats = RedactionStats(),
        jsonIsSimulatedOnly: Boolean = false
    ): PrivacyNoticeAssessment {
        val hasActualSsid = finalInspection.hasActualSsid
        val hasActualBssid = finalInspection.hasActualBssid
        val effectiveSsidRedacted = redactionStats.ssidRedacted || finalInspection.hasPrivacyMaskedSsid
        val effectiveBssidRedacted = redactionStats.bssidRedacted || finalInspection.hasPrivacyMaskedBssid

        val hasAnyIdentifierEvidence =
            hasActualSsid || hasActualBssid || effectiveSsidRedacted || effectiveBssidRedacted

        val allObservedSsids = finalInspection.detectedSsids + redactionStats.redactedSsids
        val allObservedBssids = finalInspection.detectedBssids + redactionStats.redactedBssids
        val allObservedAreDemo = (allObservedSsids.isNotEmpty() || allObservedBssids.isNotEmpty()) &&
            allObservedSsids.all(::isDemoSsid) &&
            allObservedBssids.all(::isDemoBssid)

        val isSimulatedOnly = hasAnyIdentifierEvidence && !finalInspection.hasLiveConnectionProvenance && (
            (finalInspection.hasDemoProvenance && !finalInspection.hasMixedProvenance) ||
                allObservedAreDemo ||
                (jsonIsSimulatedOnly && allObservedSsids.isEmpty() && allObservedBssids.isEmpty())
            )

        val (state, noticeText) = when {
            hasActualSsid && hasActualBssid -> {
                WifiReportPrivacyNoticeState.INCLUDED to if (isSimulatedOnly) {
                    NOTICE_SIMULATED_INCLUDED
                } else {
                    NOTICE_INCLUDED
                }
            }
            hasActualSsid && !hasActualBssid -> {
                WifiReportPrivacyNoticeState.INCLUDED_SSID_ONLY to when {
                    isSimulatedOnly && effectiveBssidRedacted -> NOTICE_SIMULATED_INCLUDED_SSID_ONLY_BSSID_REDACTED
                    isSimulatedOnly -> NOTICE_SIMULATED_INCLUDED_SSID_ONLY
                    effectiveBssidRedacted -> NOTICE_INCLUDED_SSID_ONLY_BSSID_REDACTED
                    else -> NOTICE_INCLUDED_SSID_ONLY
                }
            }
            !hasActualSsid && hasActualBssid -> {
                WifiReportPrivacyNoticeState.INCLUDED_BSSID_ONLY to when {
                    isSimulatedOnly && effectiveSsidRedacted -> NOTICE_SIMULATED_INCLUDED_BSSID_ONLY_SSID_REDACTED
                    isSimulatedOnly -> NOTICE_SIMULATED_INCLUDED_BSSID_ONLY
                    effectiveSsidRedacted -> NOTICE_INCLUDED_BSSID_ONLY_SSID_REDACTED
                    else -> NOTICE_INCLUDED_BSSID_ONLY
                }
            }
            effectiveSsidRedacted || effectiveBssidRedacted -> {
                WifiReportPrivacyNoticeState.REDACTED to if (isSimulatedOnly) {
                    NOTICE_SIMULATED_REDACTED
                } else {
                    NOTICE_REDACTED
                }
            }
            else -> {
                WifiReportPrivacyNoticeState.NOT_APPLICABLE to NOTICE_NOT_APPLICABLE
            }
        }

        return PrivacyNoticeAssessment(
            state = state,
            hasActualSsid = hasActualSsid,
            hasActualBssid = hasActualBssid,
            ssidRedacted = effectiveSsidRedacted,
            bssidRedacted = effectiveBssidRedacted,
            isSimulatedOnly = isSimulatedOnly,
            noticeText = noticeText
        )
    }
}
