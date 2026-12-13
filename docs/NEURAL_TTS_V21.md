# Iris Neural TTS (v21)

Integrated into the existing Iris voice pipeline — not a separate app.
Gemini Live keeps its own voice for live conversation (Sulafat, the warmest
Live female voice, is the female-profile default). Everything else Iris says
passes through `AuraTTSManager`, now backed by the modular neural TTS core in
`voice/neural/`.

## Architecture

```
AI response → SpeechTextProcessor → NeuralTtsRouting → engine adapter → playback
              (markdown/code/JSON/   (mode + language +    ElevenLabs (online)
               URL cleanup, numbers,  availability)        Piper/sherpa-onnx (offline)
               dates, dictionary,                          System TTS (last resort,
               language detection)                         only if allowed)
```

- `NeuralTtsCore.kt` — engine modes, speaking styles (real engine
  parameters), voice catalog with honest quality notes.
- `SpeechTextProcessor.kt` — Hindi (Devanagari), Roman Hinglish, English and
  mixed text; number/date/time/currency/abbreviation pronunciation in Hindi
  or English words; user pronunciation dictionary; pause hints.
- `NeuralTtsRouting.kt` — pure routing policy + speech metrics.
- `NeuralTtsSettings.kt` — persisted mode/style/volume/pause/auto-speak/
  identity/dictionary/history choices.
- `TtsAudioSession.kt` — audio focus, headphone-unplug and phone-call
  interruption handling per utterance.
- `TtsHistory.kt` — opt-in metadata-only spoken history (never text/audio).

## Modes

- **Auto** — online neural voice first (ElevenLabs, user's own key in
  Settings, encrypted on-device), then a downloaded language-matching Piper
  voice, then the system voice only if the user allowed it.
- **Online** — ElevenLabs only. If it cannot speak, Iris stays silent and
  says why; it never silently switches to a lower-quality voice.
- **Offline** — downloaded Piper voice only; text never leaves the phone.
  Devanagari needs a Hindi voice (Priyamvada female / Rohan male, ~64 MB
  each, downloaded separately, integrity-checked, deletable). Roman
  Hinglish/English uses an English Piper voice.

## Default voice: Pyari Female

The sweetest, warmest female voice available here: ElevenLabs Bella online,
Piper `hi_IN-priyamvada-medium` offline, Gemini Live Sulafat in Live
sessions. No other assistant's voice is copied or embedded; online and
offline voices do not sound identical, and neither is a human recording.

## Controls (Settings → Voice → Neural TTS)

Engine mode, voice identity with preview, speaking style (Neutral, Friendly,
Calm, Professional, Enthusiastic, Gentle, Conversational, Storytelling —
mapped to real ElevenLabs `voice_settings` and Piper rate/pause), volume,
sentence pause, auto-speak on/off, system-fallback on/off, pronunciation
dictionary, spoken-history opt-in/clear, reset. Speed and pitch sliders
remain above (pitch affects the system voice only, labelled as such).

## Pipeline behaviour

Sentence-by-sentence streaming (first complete sentence speaks while the
rest generates), next-sentence prefetch with matching style parameters,
cancellation/interruption stops current audio and drops queued chunks,
duplicate prevention via generation counters, watchdog so callers never hang.
Metrics (time to first audio, duration, engine) are recorded per utterance;
the Settings screen shows the last engine that actually spoke, and an engine
change is announced in the status strip.

## Privacy and licensing

Online mode sends only the text to be spoken, over HTTPS, to ElevenLabs with
the user's own key (never hardcoded, never logged). Offline mode sends
nothing. Piper voices are open-licensed VITS models run via sherpa-onnx;
ElevenLabs voices are used under the user's own plan. No voice cloning.
