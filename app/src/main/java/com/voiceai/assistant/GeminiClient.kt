package com.voiceai.assistant

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

data class AssistantCommand(
    val action: String,
    val target: String,
    val message: String,
    val reply: String
)

object GeminiClient {

    private val MODELS = listOf(
        "gemini-3.5-flash-lite",
        "gemini-3.8-flash",
        "gemini-4-hydrogen",
        "gemini-3.6-flash"
    )

    suspend fun askGemini(apiKey: String, userSpeech: String): AssistantCommand =
        withContext(Dispatchers.IO) {
            if (apiKey.isBlank()) {
                return@withContext AssistantCommand(
                    action = "chat",
                    target = "",
                    message = "",
                    reply = "Online AI ke liye settings me Gemini API key save karein. Offline commands jaise Torch, Time, Battery, Alarm aur App open bina key ke bhi chalenge."
                )
            }

            val systemPrompt = """
You are an Android Voice AI Assistant. Understand Hindi, Hinglish, and English voice commands.
Return ONLY a valid JSON object (no markdown fences) with these exact keys:
- "action": one of ["call", "flashlight_on", "flashlight_off", "set_alarm", "open_app", "send_sms", "open_url", "chat"]
- "target": phone number (for call/send_sms), app name (for open_app), "HH:MM" 24-hour time (for set_alarm), URL or search query (for open_url), or ""
- "message": SMS body text (for send_sms) or alarm label (for set_alarm), else ""
- "reply": short, natural spoken reply in the user's language (Hindi/Hinglish/English)
""".trimIndent()

            var lastErrorCode = 0
            for (model in MODELS) {
                try {
                    val endpoint =
                        "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"
                    val url = URL(endpoint)
                    val conn = (url.openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        connectTimeout = 15000
                        readTimeout = 20000
                        doOutput = true
                        setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    }

                    val payload = JSONObject().apply {
                        put("contents", JSONArray().put(
                            JSONObject().put("parts", JSONArray().put(
                                JSONObject().put("text", "$systemPrompt\n\nUser command: $userSpeech")
                            ))
                        ))
                        put("generationConfig", JSONObject().apply {
                            put("responseMimeType", "application/json")
                            put("temperature", 0.2)
                        })
                    }

                    OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                        writer.write(payload.toString())
                    }

                    val code = conn.responseCode
                    val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                    val responseText = if (stream != null) {
                        BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
                    } else ""
                    conn.disconnect()

                    if (code == 404) {
                        lastErrorCode = 404
                        continue
                    }

                    if (code !in 200..299) {
                        return@withContext AssistantCommand(
                            action = "chat",
                            target = "",
                            message = "",
                            reply = "Gemini API error ($code). Apni API key check karein."
                        )
                    }

                    val root = JSONObject(responseText)
                    val rawText = root
                        .getJSONArray("candidates")
                        .getJSONObject(0)
                        .getJSONObject("content")
                        .getJSONArray("parts")
                        .getJSONObject(0)
                        .getString("text")
                        .trim()
                        .removePrefix("```json")
                        .removePrefix("```")
                        .removeSuffix("```")
                        .trim()

                    val parsed = JSONObject(rawText)
                    return@withContext AssistantCommand(
                        action = parsed.optString("action", "chat"),
                        target = parsed.optString("target", ""),
                        message = parsed.optString("message", ""),
                        reply = parsed.optString("reply", "Ho gaya.")
                    )
                } catch (_: Exception) {
                    lastErrorCode = -1
                }
            }

            AssistantCommand(
                action = "chat",
                target = "",
                message = "",
                reply = if (lastErrorCode == 404) {
                    "Model available nahi mila (404). AI Studio me API key permissions check karein."
                } else {
                    "Network error aaya. Offline commands abhi bhi kaam karenge."
                }
            )
        }
}
