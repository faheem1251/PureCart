# PureCart

A single-screen Android app for checking a food label against dietary restrictions. Take a photo, correct the recognized text, and tap **Check ingredients**. You can also paste a label directly.

## Try it locally

Use Node.js 24, MongoDB, Android Studio with Android SDK 36, and a device or emulator running Android 8 or later.

1. Start MongoDB locally. If you use Docker, run the following once.

   ```sh
   docker run -d --name purecart-db -p 127.0.0.1:27017:27017 -v purecart-data:/data/db mongo:8
   ```

2. From the repository root, install the API dependencies.

   ```sh
   cd server
   npm install
   npm test
   ```

3. Copy `.env.example` to `.env` inside `server`. Set `OPENAI_API_KEY` to enable AI review. Leave it blank to try direct matches alone. Run `npm start` and leave it running.

4. Open the **android** folder in Android Studio and let Gradle sync. Start an emulator or connect a USB debugging device. In a second terminal on the API host, run the following with Android SDK platform-tools on your PATH.

   ```sh
   adb reverse tcp:3000 tcp:3000
   ```

5. Press **Run** in Android Studio. Repeat the port forwarding command after reconnecting the device.

Try avoiding `milk, peanuts` and paste `Ingredients: oats, whey powder, peanuts`. The direct check flags peanuts. The AI review can associate whey with milk. If the review fails or is uncertain, the app displays an incomplete review warning.

## How it works

- Android uses Java and bundled ML Kit Latin text recognition. The photo stays on the device. Check OCR accuracy before submitting.
- Express accepts `POST /scan` with a per-install profile ID, up to 20 restrictions and up to 5,000 characters of label text.
- Stage one matches normalized whole words and phrases. Stage two sends the text and restrictions to OpenAI for interpretation. Both stages contribute to the final list. A model response cannot remove a direct match.
- MongoDB stores restrictions in `profiles` using the built-in unique `_id` index. Flagged labels are recorded in `blockedProducts` with a unique compound index on profile and label fingerprint. These are historical flags. Each scan runs both checks again.

```json
{
  "profile": "8ad9c45e-9197-443b-bce5-41727badf21e",
  "restrictions": ["milk", "peanuts"],
  "label": "Ingredients: oats, whey powder, peanuts"
}
```

Example response

```json
{"status":"flagged","matches":["peanuts","milk"],"complete":true}
```

## Limits

This demo uses local HTTP over ADB and has no authentication. Keep it on localhost. API calls may incur charges. Keep the key in the server environment only.

OCR and AI can miss ingredients or flag harmless mentions. Always read the original label and allergen warnings. A result with no matches cannot establish food safety.

## Checks

The server tests use simulated database and AI responses. GitHub Actions also builds a debug APK and uploads it as a workflow artifact. To build locally, run `./gradlew assembleDebug` from `android` or use `gradlew.bat assembleDebug` on Windows with JDK 17.
