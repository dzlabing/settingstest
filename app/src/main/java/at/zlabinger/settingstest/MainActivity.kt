/*
 * Copyright 2026 Dietmar Zlabinger
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package at.zlabinger.settingstest

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.telephony.emergency.EmergencyNumber
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Minimal, single-screen app: shows per-SIM info (MCC/MNC, stored carrier name) and the emergency
 * numbers stored on the phone. The only user interaction is the Exit button (plus the one-time system
 * permission prompt). Everything is read once on start and rendered as text.
 *
 * IMSI/IMEI are intentionally NOT read: since Android 10 (API 29) getSubscriberId()/getImei() require
 * the system-only READ_PRIVILEGED_PHONE_STATE permission, which an ordinary (non-platform) app cannot
 * hold, so there is no legal way to obtain them here.
 */
private const val REFRESH_INTERVAL_MS = 1000L

class MainActivity : AppCompatActivity() {

    private lateinit var output: TextView

    // Timestamp appended after every cyclic refresh, e.g. "Updated: 2026-12-14 09:41:07".
    private val timestampFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

    // Re-reads and re-renders all data once per second while the screen is in the foreground.
    private val handler = Handler(Looper.getMainLooper())
    private val refreshRunnable = object : Runnable {
        override fun run() {
            render()
            handler.postDelayed(this, REFRESH_INTERVAL_MS)
        }
    }

    private val requestPermission =
        registerForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
        ) { granted ->
            if (granted) startAutoRefresh() else showPermissionAlert()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        output = findViewById(R.id.output)
        findViewById<Button>(R.id.exitButton).setOnClickListener { finishAffinity() }
        findViewById<Button>(R.id.infoButton).setOnClickListener { showInfo() }
        findViewById<Button>(R.id.copyButton).setOnClickListener { copyToClipboard() }

        if (!hasPhonePermission()) {
            requestPermission.launch(Manifest.permission.READ_PHONE_STATE)
        }
        // When the permission is already granted, onResume starts the 1s refresh.
    }

    override fun onResume() {
        super.onResume()
        if (hasPhonePermission()) startAutoRefresh()
    }

    override fun onPause() {
        super.onPause()
        stopAutoRefresh()
    }

    /** Renders immediately, then re-renders every second. Idempotent (no duplicate loops). */
    private fun startAutoRefresh() {
        handler.removeCallbacks(refreshRunnable)
        handler.post(refreshRunnable)
    }

    private fun stopAutoRefresh() {
        handler.removeCallbacks(refreshRunnable)
    }

    private fun hasPhonePermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) ==
            PackageManager.PERMISSION_GRANTED

    /** Factual "About" dialog: version (from the git tag), author, how the app works, and the Apache notice. */
    private fun showInfo() {
        val message = buildString {
            append(getString(R.string.app_name)).append("  v").append(BuildConfig.VERSION_NAME).append('\n')
            append("Author: ").append(getString(R.string.author)).append("\n\n")
            append(getString(R.string.info_body)).append("\n\n")
            append(getString(R.string.legend_table)).append("\n\n")
            append(getString(R.string.license_notice))
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.info_title)
            .setMessage(message)
            .setPositiveButton(R.string.ok, null)
            .show()
    }

    private fun showPermissionAlert() {
        AlertDialog.Builder(this)
            .setTitle(R.string.permission_title)
            .setMessage(R.string.permission_message)
            .setCancelable(false)
            .setPositiveButton(R.string.ok) { _, _ -> finishAffinity() }
            .show()
        output.text = getString(R.string.permission_message)
    }

    private fun render() {
        val sb = StringBuilder()
        appendDeviceHeader(sb)

        val telephonyManager = getSystemService(TELEPHONY_SERVICE) as TelephonyManager
        val subscriptionManager = getSystemService(SubscriptionManager::class.java)

        val subs: List<SubscriptionInfo>? = try {
            subscriptionManager?.activeSubscriptionInfoList
        } catch (e: SecurityException) {
            null
        }

        if (subs.isNullOrEmpty()) {
            sb.append("No SIM present.\n")
        } else {
            val emergencyMap: Map<Int, List<EmergencyNumber>> = try {
                telephonyManager.emergencyNumberList
            } catch (e: SecurityException) {
                emptyMap()
            }

            // One block per SIM: its info, with that SIM's emergency numbers directly below.
            subs.forEachIndexed { index, info ->
                if (index > 0) sb.append('\n')
                appendSimBlock(sb, info, emergencyMap[info.subscriptionId])
            }
        }

        appendUpdatedFooter(sb)
        output.text = sb.toString()
    }

    /** Last-refresh timestamp (re-stamped every second) and the full app version (git-describe string). */
    private fun appendUpdatedFooter(sb: StringBuilder) {
        sb.append('\n')
        sb.append("Updated: ").append(timestampFormat.format(Date())).append('\n')
        sb.append("Version: ").append(BuildConfig.VERSION_NAME).append('\n')
    }

    /** Copies the on-screen text (which already carries the version) plus the project link and legend. */
    private fun copyToClipboard() {
        val text = buildString {
            append(output.text)   // ends with the "Updated:" / "Version:" footer
            append('\n')
            append(getString(R.string.app_name)).append('\n')
            append(getString(R.string.github_url)).append('\n')
            append('\n')
            append(getString(R.string.legend_short))
        }
        val clipboard = getSystemService(ClipboardManager::class.java)
        clipboard?.setPrimaryClip(ClipData.newPlainText(getString(R.string.app_name), text))
        Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show()
    }

    /**
     * Top line identifying the handset. Build.MODEL is the marketing name on most recent devices
     * (e.g. "motorola edge 70"); manufacturer/brand/device are added so the exact model can be
     * looked up on sites like GSMArena. No permission is needed for any of these.
     */
    private fun appendDeviceHeader(sb: StringBuilder) {
        val mfr = Build.MANUFACTURER ?: ""
        val model = Build.MODEL ?: ""
        val name = when {
            mfr.isBlank() -> model
            model.startsWith(mfr, ignoreCase = true) -> model   // avoid "motorola motorola edge 70"
            else -> "$mfr $model"
        }
        sb.append("Device: ").append(name.ifBlank { "unknown" }).append('\n')
        sb.append("  brand=${Build.BRAND}  device=${Build.DEVICE}\n")
        sb.append("  Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})\n")
        sb.append('\n')
    }

    /** One SIM: heading with the slot, a few details, then its emergency numbers. */
    private fun appendSimBlock(
        sb: StringBuilder,
        info: SubscriptionInfo,
        numbers: List<EmergencyNumber>?
    ) {
        // Heading carries the slot, stored name and MCC-MNC, e.g. "SIM Slot 0: 3 AT (232-05)".
        sb.append("SIM Slot ${info.simSlotIndex}: ${simName(info)} (${mccMnc(info)})\n")
        sb.append("Subscription ID : ${info.subscriptionId}\n")
        sb.append("Display name    : ${info.displayName ?: "-"}\n")
        sb.append("Country ISO     : ${info.countryIso ?: "-"}\n")
        sb.append("Emergency numbers:\n")
        if (numbers.isNullOrEmpty()) {
            sb.append("  (none)\n")
            return
        }
        // ONE line per number (ascending by dial string: 112, 122, 129899, 133, ...). A number can be
        // present for several reasons; each reason is a source tag, suffixed with "-<ISO>" when that
        // record is country-wide (wildcard MNC) rather than specific to this SIM's carrier. Categories
        // and URNs are unioned across all of the number's records. Example:
        //   999  DB, src?-AT   =  a carrier-specific DB entry PLUS a country-wide AT entry.
        numbers.groupBy { it.number }.toSortedMap().forEach { (number, byNumber) ->
            sb.append("  $number")

            val categories = describeCategories(byNumber)
            if (categories.isNotEmpty()) sb.append("  [$categories]")

            val reasons = byNumber.groupBy { scopeKey(it) }
                .toList()
                .sortedBy { (key, _) -> scopeRank(key) }   // carrier-specific before country-wide
                .map { (_, scopeGroup) -> describeReason(scopeGroup) }
            sb.append("  ").append(reasons.joinToString(", "))

            // Service URNs / SIP-style identifiers, e.g. "urn:service:sos.ambulance".
            val urns = byNumber.flatMap { it.emergencyUrns }.distinct()
            if (urns.isNotEmpty()) sb.append("  {${urns.joinToString(", ")}}")
            sb.append('\n')
        }
    }

    /** Scope identity of one entry: declared country ISO + mobile-network code (either may be blank). */
    private fun scopeKey(e: EmergencyNumber): Pair<String, String> =
        (e.countryIso ?: "").trim().lowercase() to (e.mnc ?: "").trim().uppercase()

    /** Sort rank so a specific carrier scope prints before a country-wide / global one. */
    private fun scopeRank(key: Pair<String, String>): Int {
        val mnc = key.second
        return when {
            mnc.isEmpty() -> 2          // no scope at all (e.g. a plain network/SIM 112)
            mnc == "FFF" -> 1           // wildcard MNC: applies to every network in the country
            else -> 0                   // a specific carrier
        }
    }

    /**
     * One reason a number is present: the source tag(s) for this scope, suffixed with the country ISO
     * when the record is country-wide (wildcard MNC "FFF", or an MNC-less country entry) rather than
     * specific to this SIM's carrier, then "/<routing>" (how the OS routes a call to it). A carrier-
     * specific or unscoped record shows the source tag alone before the routing.
     * Examples: "DB/emg" (carrier DB entry, emergency-routed), "src?-AT/unk" (country-wide, no source,
     * unknown routing), "Net/unk".
     */
    private fun describeReason(scopeGroup: List<EmergencyNumber>): String {
        val src = describeSources(scopeGroup)
        val e = scopeGroup.first()
        val iso = (e.countryIso ?: "").trim().uppercase()
        val mnc = (e.mnc ?: "").trim().uppercase()
        val countryWide = iso.isNotEmpty() && (mnc.isEmpty() || mnc == "FFF")
        val base = if (countryWide) "$src-$iso" else src
        // Only annotate routing when it carries information: UNKNOWN is the uninformative default and is
        // omitted, so "/emg" or "/norm" stand out instead of being drowned in "/unk" on every line.
        val routing = scopeGroup.mapNotNull { routingTag(it.emergencyCallRouting) }.distinct()
        return if (routing.isEmpty()) base else "$base/${routing.joinToString("|")}"
    }

    /** How the OS routes a call to this number; null for UNKNOWN (the uninformative default, not shown). */
    private fun routingTag(routing: Int): String? = when (routing) {
        EmergencyNumber.EMERGENCY_CALL_ROUTING_EMERGENCY -> "emg"
        EmergencyNumber.EMERGENCY_CALL_ROUTING_NORMAL -> "norm"
        else -> null   // EMERGENCY_CALL_ROUTING_UNKNOWN
    }

    /** Stored carrier name, falling back to the display name when blank (e.g. in airplane mode). */
    private fun simName(info: SubscriptionInfo): String =
        info.carrierName?.toString()?.ifBlank { null }
            ?: info.displayName?.toString()?.ifBlank { null }
            ?: "-"

    private fun mccMnc(info: SubscriptionInfo): String =
        "${info.mccString ?: "?"}-${info.mncString ?: "?"}"

    /**
     * Union of every source across all entries for one number, short form "SIM, Net, DB, Modem, Def".
     * The raw source bitmask getter is a hidden SystemApi, so when none of the five public source bits
     * match we show "src?" rather than a blank tag (e.g. a number carried only by an OEM/test source).
     */
    private fun describeSources(group: List<EmergencyNumber>): String {
        val names = mutableListOf<String>()
        fun add(source: Int, label: String) {
            if (group.any { it.isFromSources(source) }) names.add(label)
        }
        add(EmergencyNumber.EMERGENCY_NUMBER_SOURCE_SIM, "SIM")
        add(EmergencyNumber.EMERGENCY_NUMBER_SOURCE_NETWORK_SIGNALING, "Net")
        add(EmergencyNumber.EMERGENCY_NUMBER_SOURCE_DATABASE, "DB")
        add(EmergencyNumber.EMERGENCY_NUMBER_SOURCE_MODEM_CONFIG, "Modem")
        add(EmergencyNumber.EMERGENCY_NUMBER_SOURCE_DEFAULT, "Def")
        return if (names.isNotEmpty()) names.joinToString(", ") else "src?"
    }

    /** Union of every service category across all entries for one number; empty if none are categorised. */
    private fun describeCategories(group: List<EmergencyNumber>): String {
        // Only consider entries whose category bitmask is actually set. For an UNSPECIFIED (uncategorised)
        // entry the platform's isInEmergencyServiceCategories() returns true for EVERY category, which
        // would otherwise list all seven categories for an uncategorised number (e.g. a DB entry for 133).
        val categorised = group.filter {
            !it.isInEmergencyServiceCategories(EmergencyNumber.EMERGENCY_SERVICE_CATEGORY_UNSPECIFIED)
        }
        if (categorised.isEmpty()) return ""
        val names = mutableListOf<String>()
        fun add(category: Int, label: String) {
            if (categorised.any { it.isInEmergencyServiceCategories(category) }) names.add(label)
        }
        add(EmergencyNumber.EMERGENCY_SERVICE_CATEGORY_POLICE, "POLICE")
        add(EmergencyNumber.EMERGENCY_SERVICE_CATEGORY_AMBULANCE, "AMBULANCE")
        add(EmergencyNumber.EMERGENCY_SERVICE_CATEGORY_FIRE_BRIGADE, "FIRE")
        add(EmergencyNumber.EMERGENCY_SERVICE_CATEGORY_MARINE_GUARD, "MARINE_GUARD")
        add(EmergencyNumber.EMERGENCY_SERVICE_CATEGORY_MOUNTAIN_RESCUE, "MOUNTAIN_RESCUE")
        add(EmergencyNumber.EMERGENCY_SERVICE_CATEGORY_MIEC, "MIEC")
        add(EmergencyNumber.EMERGENCY_SERVICE_CATEGORY_AIEC, "AIEC")
        return names.joinToString(", ")
    }
}
