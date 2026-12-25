package com.voiceai.assistant

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object OfflineCommandParser {

    fun isInternetAvailable(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    /**
     * Parses common phone commands completely offline (zero internet needed).
     * Returns null if the command needs online Gemini AI.
     */
    fun parse(context: Context, rawSpeech: String): AssistantCommand? {
        val text = rawSpeech.trim().lowercase(Locale.ROOT)
        if (text.isBlank()) return null

        // 1. Flashlight ON / OFF
        val hasLightWord = text.contains("torch") || text.contains("flashlight") || text.contains("flash") || text.contains("light")
        if (hasLightWord) {
            if (text.contains("off") || text.contains("band") || text.contains("bujha") || text.contains("close")) {
                return AssistantCommand("flashlight_off", "", "", "Flashlight band kar diya hai.")
            }
            if (text.contains("on") || text.contains("jala") || text.contains("chalu") || text.contains("start") || text.contains("open")) {
                return AssistantCommand("flashlight_on", "", "", "Flashlight on kar diya hai.")
            }
        }

        // 2. Time & Date (100% offline)
        if (text.contains("time") || text.contains("kitne baje") || text.contains("samay")) {
            val now = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
            return AssistantCommand("chat", "", "", "Abhi $now baj rahe hain.")
        }
        if (text.contains("date") || text.contains("tarikh") || text.contains("tareekh") || text.contains("din kya")) {
            val today = SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(Date())
            return AssistantCommand("chat", "", "", "Aaj $today hai.")
        }

        // 3. Battery level (100% offline)
        if (text.contains("battery") || text.contains("charge")) {
            val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            return AssistantCommand("chat", "", "", "Aapke phone ki battery $pct percent hai.")
        }

        // 4. Call a phone number
        if (text.contains("call") || text.contains("dial") || text.contains("phone lagao")) {
            val digits = Regex("[0-9+]{3,}").find(text.replace(" ", ""))?.value.orEmpty()
            if (digits.isNotBlank()) {
                return AssistantCommand("call", digits, "", "$digits par call laga raha hoon.")
            }
        }

        // 5. Set Alarm (e.g. "alarm 7:30", "subah 6 baje ka alarm", "alarm 8 15 pm")
        if (text.contains("alarm")) {
            val timeMatch = Regex("(\\d{1,2})(?::|\\s+)(\\d{2})").find(text)
            val simpleHourMatch = Regex("\\b(\\d{1,2})\\b").find(text)
            var hour: Int? = null
            var minute = 0

            if (timeMatch != null) {
                hour = timeMatch.groupValues[1].toIntOrNull()
                minute = timeMatch.groupValues[2].toIntOrNull() ?: 0
            } else if (simpleHourMatch != null) {
                hour = simpleHourMatch.groupValues[1].toIntOrNull()
            }

            if (hour != null && hour in 0..23 && minute in 0..59) {
                val isPm = text.contains("pm") || text.contains("shaam") || text.contains("raat") || text.contains("evening")
                val isAm = text.contains("am") || text.contains("subah") || text.contains("morning")
                if (isPm && hour in 1..11) hour += 12
                if (isAm && hour == 12) hour = 0
                val formatted = String.format(Locale.US, "%02d:%02d", hour, minute)
                return AssistantCommand("set_alarm", formatted, "Voice AI Alarm", "$formatted ka alarm set kar diya hai.")
            }
        }

        // 6. Open installed apps ("open youtube", "whatsapp kholo", "camera chalao")
        val openRegex1 = Regex("(?:open|launch|start|kholo|khol)\\s+([a-z0-9 ]+)")
        val openRegex2 = Regex("([a-z0-9 ]+)\\s+(?:kholo|khol do|chalao|open karo|open)")
        val appName = openRegex1.find(text)?.groupValues?.getOrNull(1)?.trim()
            ?: openRegex2.find(text)?.groupValues?.getOrNull(1)?.trim()

        if (!appName.isNullOrBlank()) {
            val cleaned = appName
                .replace("app", "")
                .replace("karo", "")
                .replace("do", "")
                .trim()
            if (cleaned.length >= 2) {
                return AssistantCommand("open_app", cleaned, "", "$cleaned khol raha hoon.")
            }
        }

        return null
    }
}
