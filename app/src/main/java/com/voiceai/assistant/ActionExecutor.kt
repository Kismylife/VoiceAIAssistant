package com.voiceai.assistant

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.provider.AlarmClock
import androidx.core.content.ContextCompat

object ActionExecutor {

    fun execute(context: Context, cmd: AssistantCommand): String {
        return when (cmd.action.lowercase()) {
            "flashlight_on" -> setFlashlight(context, true)
            "flashlight_off" -> setFlashlight(context, false)
            "call" -> makeCall(context, cmd.target)
            "set_alarm" -> setAlarm(context, cmd.target, cmd.message)
            "open_app" -> openAppByName(context, cmd.target)
            "send_sms" -> openSms(context, cmd.target, cmd.message)
            "open_url" -> openUrl(context, cmd.target)
            else -> cmd.reply
        }
    }

    private fun setFlashlight(context: Context, enable: Boolean): String {
        return try {
            val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = cameraManager.cameraIdList.firstOrNull { id ->
                val chars = cameraManager.getCameraCharacteristics(id)
                chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
            if (cameraId != null) {
                cameraManager.setTorchMode(cameraId, enable)
                if (enable) "Flashlight on kar diya hai." else "Flashlight off kar diya hai."
            } else {
                "Is phone me flashlight nahi mila."
            }
        } catch (e: Exception) {
            "Flashlight control nahi ho paya: ${e.localizedMessage}"
        }
    }

    private fun makeCall(context: Context, number: String): String {
        val cleaned = number.replace(Regex("[^0-9+*#]"), "")
        if (cleaned.isBlank()) return "Call karne ke liye sahi number batayein."
        val hasCallPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED

        val intent = Intent(
            if (hasCallPerm) Intent.ACTION_CALL else Intent.ACTION_DIAL,
            Uri.parse("tel:$cleaned")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        context.startActivity(intent)
        return "Calling $cleaned"
    }

    private fun setAlarm(context: Context, timeStr: String, label: String): String {
        val parts = timeStr.split(":")
        val hour = parts.getOrNull(0)?.toIntOrNull()
        val minute = parts.getOrNull(1)?.toIntOrNull() ?: 0
        if (hour == null || hour !in 0..23 || minute !in 0..59) {
            return "Alarm ka sahi samay batayein, jaise 7:30."
        }
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "Voice AI Alarm" })
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return "Alarm $timeStr par set kar diya hai."
    }

    private fun openAppByName(context: Context, appName: String): String {
        if (appName.isBlank()) return "Kaunsa app kholna hai?"
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(mainIntent, 0)
        val query = appName.trim().lowercase()

        val match = apps.firstOrNull {
            it.loadLabel(pm).toString().lowercase().contains(query)
        }

        return if (match != null) {
            val launchIntent = pm.getLaunchIntentForPackage(match.activityInfo.packageName)
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launchIntent)
                "${match.loadLabel(pm)} khol raha hoon."
            } else {
                "$appName open nahi ho paya."
            }
        } else {
            "$appName phone me install nahi mila."
        }
    }

    private fun openSms(context: Context, number: String, body: String): String {
        val cleaned = number.replace(Regex("[^0-9+]"), "")
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$cleaned")).apply {
            putExtra("sms_body", body)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return "SMS screen khol diya hai."
    }

    private fun openUrl(context: Context, target: String): String {
        val url = if (target.startsWith("http://") || target.startsWith("https://")) {
            target
        } else {
            "https://www.google.com/search?q=${Uri.encode(target)}"
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return "Browser me khol raha hoon."
    }
}
