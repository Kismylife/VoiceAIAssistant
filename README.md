# Voice AI Assistant (Android APK via GitHub Actions)

Sirf mobile phone se apna khud ka Voice AI Assistant APK build karne ka complete starter project.

## Phone se GitHub par APK kaise banayein (Step-by-Step)

1. **Free Gemini API Key lein:**
   - Chrome me `https://aistudio.google.com/apikey` kholein aur **Create API Key** par tap karke key copy kar lein.

2. **GitHub par naya Repository banayein:**
   - Chrome me `https://github.com` kholein (Sign up / Login karein).
   - `+` button -> **New repository** -> Naam dein `VoiceAIAssistant` -> **Public** ya **Private** select karein -> **Add a README file** tick karein -> **Create repository**.

3. **ZIP file ko GitHub Codespaces (Phone Browser) se upload karein:**
   - Apne naye repo me green **Code** button par tap karein -> **Codespaces** tab -> **Create codespace on main**.
   - Jab editor khule, left side me Explorer me right-click (ya 3-dots menu) -> **Upload...** -> is `VoiceAI_Assistant_Android.zip` ko upload kar dein.
   - Niche Terminal me ye 3 commands chalayein:
     ```bash
     unzip -o VoiceAI_Assistant_Android.zip && rm VoiceAI_Assistant_Android.zip
     git add . && git commit -m "Add Voice AI Assistant project"
     git push
     ```

4. **APK Download karein:**
   - Apne GitHub repo ke **Actions** tab me jayein.
   - `Build Android APK` workflow chal raha hoga (2-3 minute lagenge).
   - Green tick aane par us par tap karein -> niche **Artifacts** me **VoiceAI-Assistant-APK** par tap karke download karein.
   - Download hui ZIP ko extract karein -> `app-debug.apk` ko tap karke phone me install karein.

5. **Phone Setup:**
   - App kholein -> apni **Gemini API Key** paste karein -> **Save Settings** dabayein.
   - Phone Settings -> **Apps -> Default apps -> Digital assistant app** me **Voice AI Assistant** select karein (lock screen trigger ke liye).
   - Battery optimization ko **Unrestricted** set karein taaki background listening band na ho.
