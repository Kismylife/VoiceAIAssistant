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

    private const val MODEL = "gemini-2.5-flash"

    suspend fun askGemini(apiKey: String, userSpeech: String): AssistantCommand =
        withContext(Dispatchers.IO) {
            if (apiKey.isBlank()) {
                return@withContext AssistantCommand(
                    action = "chat",
                    target = "",
                    message = "",
                    reply = "Pehle settings me apni Gemini API key save karein."
                )
            }

            val endpoint =
                "https://generativelanguage.googleapis.com/v1beta/models/$MODEL:generateContent?key=$apiKey"

            val systemPrompt = """
You are an Android Voice AI Assistant. Understand Hindi, Hinglish, and English voice commands.
Return ONLY a valid JSON object (no markdown fences) with these exact keys:
- "action": one of ["call", "flashlight_on", "flashlight_off", "set_alarm", "open_app", "send_sms", "open_url", "chat"]
- "target": phone number (for call/send_sms), app name (for open_app), "HH:MM" 24-hour time (for set_alarm), URL or search query (for open_url), or ""
- "message": SMS body text (for send_sms) or alarm label (for set_alarm), else ""
- "reply": short, natural spoken reply in the user's language (Hindi/Hinglish/English)

Examples:
User: "Torch jala do" -> {"action":"flashlight_on","target":"","message":"","reply":"Flashlight on kar diya hai."}
User: "Subah 6:30 ka alarm laga do" -> {"action":"set_alarm","target":"06:30","message":"Wake up","reply":"Subah 6:30 ka alarm set kar raha hoon."}
User: "YouTube kholo" -> {"action":"open_app","target":"YouTube","message":"","reply":"YouTube khol raha hoon."}
User: "9876543210 par call lagao" -> {"action":"call","target":"9876543210","message":"","reply":"Call laga raha hoon."}
User: "India ki rajdhani kya hai" -> {"action":"chat","target":"","message":"","reply":"India ki rajdhani New Delhi hai."}
""".trimIndent()

            try {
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

                val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
                val responseText = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use {
                    it.readText()
                }
                conn.disconnect()

                if (conn.responseCode !in 200..299) {
                    return@withContext AssistantCommand(
                        action = "chat",
                        target = "",
                        message = "",
                        reply = "Gemini API error (${conn.responseCode}). Apni API key check karein."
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
                AssistantCommand(
                    action = parsed.optString("action", "chat"),
                    target = parsed.optString("target", ""),
                    message = parsed.optString("message", ""),
                    reply = parsed.optString("reply", "Ho gaya.")
                )
            } catch (e: Exception) {
                AssistantCommand(
                    action = "chat",
                    target = "",
                    message = "",
                    reply = "Network ya AI error aaya: ${e.localizedMessage ?: "unknown"}"
                )
            }
        }
}
