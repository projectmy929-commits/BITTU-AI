
BITTU-AI

A free hybrid Hindi voice AI assistant for Android.

BITTU-AI is an Android AI assistant project designed to make AI interaction easier through Hindi voice commands and text conversations.

Features

- Hindi, Hinglish and English interaction
- Voice input and text-to-speech
- Hybrid AI mode (online + offline)
- AI provider integration
- Smart conversation system
- Floating assistant interface
- Android app launching
- Basic phone command integration

Some features are under development.

Project Goals

- Build a free Android voice assistant.
- Support natural Hindi conversations.
- Integrate multiple AI providers.
- Add useful phone-control features.
- Provide a simple and user-friendly interface.

Technology

- Kotlin
- Android SDK
- Gradle
- Python (AI backend)
- GitHub Actions

Android APK

APK builds are managed through GitHub Actions.

Repository

"BITTU-AI on GitHub" (https://github.com/projectmy929-commits/BITTU-AI)

Project Status

Development in progress.

License

License details will be added later.

## BITTU AI V2 foundation

- Two selectable local profiles (Owner and Second User), with separate on-device memory.
- Offline Hindi/Hinglish helper for greetings, help, time, and explicit memory commands.
- Online AI requests receive the active profile session and that profile's saved memory context.
- Expanded natural Hindi flashlight phrases, subject to Android camera permission and device support.
- Memory stays in app-private local storage in this starter implementation; cloud sync is not enabled yet.

### Privacy and platform limits

- Profile selection separates app data but is not a login or secure voice identity check. Anyone with access to the unlocked app may switch profiles.
- Wake-word listening depends on Android foreground-service, microphone, battery, and notification rules.
- Speech-to-text may use the Android speech service and may require network access depending on the device settings.
- Offline responses are a small local intent engine, not a fully offline large language model.
- Online AI availability depends on the existing backend service and its provider configuration.

## Live internet search

- The Android app already has the Android INTERNET permission and sends chat requests to the HTTPS backend.
- Current-information questions (for example, today's movie releases, recent news, and latest updates) now use the backend Web Search integration before the AI provider writes its answer.
- Configure `TAVILY_API_KEY` as a server-side environment variable in the backend hosting service (Render). Do not put this key in the Android app, GitHub source, or a chat message.
- The API status response reports whether web search is configured. If the key is missing or the search service is unavailable, BITTU reports that it could not verify live information instead of guessing.
- Ordinary chat continues to use the configured online AI provider; offline mode remains local.
