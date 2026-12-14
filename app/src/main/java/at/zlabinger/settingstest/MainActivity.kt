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

    /** Last-refresh timestamp, re-stamped on every cyclic update (once per second). */
    private fun appendUpdatedFooter(sb: StringBuilder) {
        sb.append('\n')
        sb.append("Updated: ").append(timestampFormat.format(Date())).append('\n')
    }

    /** Copies the on-screen text plus the app version and project link to the clipboard. */
    private fun copyToClipboard() {
        val text = buildString {
            append(output.text)
            append('\n')
            append(getString(R.string.app_name)).append("  v").append(BuildConfig.VERSION_NAME).append('\n')
            append(getString(R.string.github_url))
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
        // The OS reports the SAME number once per source (SIM, Net, DB, Modem, Def). Group by number
        // and union every source/category/URN bit across those entries so nothing is dropped.
        // toSortedMap() orders the numbers ascending by dial string (112, 122, 129899, 133, ...).
        numbers.groupBy { it.number }.toSortedMap().forEach { (number, group) ->
            sb.append("  $number")
            val categories = describeCategories(group)
            if (categories.isNotEmpty()) sb.append("  [$categories]")
            val sources = describeSources(group)
            sb.append("  ($sources)")
            // Service URNs / SIP-style identifiers, e.g. "urn:service:sos.ambulance".
            val urns = group.flatMap { it.emergencyUrns }.distinct()
            if (urns.isNotEmpty()) sb.append("  {${urns.joinToString(", ")}}")
            sb.append('\n')
        }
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
