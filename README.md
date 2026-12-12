# Madhu Assistant

Thin `VoiceInteractionService` hub (`io.github.fossrevive.assistant`, ~2–4 MB target, `AGPL-3.0-or-later` + `COMMERCIAL_LICENSE.md`) with zero bundled models and zero `INTERNET` permission.

## Capabilities
- **Zero-PR Plugin Auto-Discovery**: Discovers `madhu-qr`, `madhu-stt`, `madhumangal`, and 3rd-party plugins via `dev.madhu.action.DISCOVER_PLUGIN`.
- **Voice Routing & Silent Fallback**: Uses `VoiceEngineContract.resolveEngineOrder` (`madhu-stt` -> `madhumangal` -> silent system `SpeechRecognizer`).
- **In-RAM PNG Pipe**: Streams `VoiceInteractionSession` screenshots via `ContentProvider.openPipeHelper` (`${applicationId}.madhu.qr.pipe`).
- **In-App Suggestions Box**: Zero-permission `mailto:` trigger (single-variable `FEEDBACK_EMAIL`) plus Telegram/GitHub/Copy handoff.
