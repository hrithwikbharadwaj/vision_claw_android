# VisionClaw Android

A real-time AI assistant for Meta Ray-Ban smart glasses on Android. See what you see, hear what you say, and take actions on your behalf -- all through voice.



Built on [Meta Wearables DAT SDK (Android)](https://github.com/facebook/meta-wearables-dat-android) + [Gemini Live API](https://ai.google.dev/gemini-api/docs/live) + [OpenClaw](https://github.com/nichochar/openclaw) (optional).

Found this [tweet](https://x.com/_seanliu/status/2019881437378592862?s=20) randomly, which was implemented in [Swift](https://github.com/sseanliu/VisionClaw), and decided to build that for Android devices.

## What It Does

Put on your glasses, tap the AI button, and talk:

- **"What am I looking at?"** -- Gemini sees through your glasses camera and describes the scene
- **"Add milk to my shopping list"** -- delegates to OpenClaw, which adds it via your connected apps
- **"Send a message to John saying I'll be late"** -- routes through OpenClaw to WhatsApp/Telegram/etc.
- **"Search for the best coffee shops nearby"** -- web search via OpenClaw, results spoken back

The glasses camera streams at ~1fps to Gemini for visual context, while audio flows bidirectionally in real-time.

## How It Works

```
Meta Ray-Ban Glasses (or Phone camera)
       |
       | video frames + mic audio
       v
Android App (this project)
       |
       | JPEG frames (~1fps) + PCM audio (16kHz)
       v
Gemini Live API (WebSocket)
       |
       |-- Audio response (PCM 24kHz) --> Android App --> Speaker
       |-- Tool calls (execute) -------> Android App --> OpenClaw Gateway
       |                                                      |
       |                                                      v
       |                                              56+ skills: web search,
       |                                              messaging, smart home,
       |                                              notes, reminders, etc.
       |                                                      |
       |<---- Tool response (text) <----- Android App <-------+
       |
       v
  Gemini speaks the result
```

**Key pieces:**
- **Gemini Live** -- real-time voice + vision AI over WebSocket (native audio, not STT-first)
- **OpenClaw** (optional) -- local gateway that gives Gemini access to 56+ tools and all your connected apps
- **Phone mode** -- test the full pipeline using your phone camera instead of glasses

## Quick Start

### 1. Clone and open

```bash
git clone <repo-url>
cd VisionClaw_Android/samples/CameraAccess
```

Open in Android Studio.

### 2. Create `local.properties`

Copy the example and fill in your values:

```bash
cp local.properties.example local.properties
```

This file is **gitignored** and will never be committed. Add the following:

```properties
# Required: GitHub token for Meta DAT SDK (read:packages scope)
# Get one at https://github.com/settings/tokens
github_token=ghp_YOUR_TOKEN_HERE

# Required: Gemini API key
# Get one at https://aistudio.google.com/apikey
gemini_api_key=YOUR_GEMINI_API_KEY
```

Alternatively, set environment variables: `GITHUB_TOKEN` and `GEMINI_API_KEY`.

### 3. Build and run

Select your Android device and click Run.

### 5. Try it out

**Without glasses (Phone mode):**
1. Tap **"Start on Phone"** -- uses your phone's back camera
2. Tap the **AI button** to start a Gemini Live session
3. Talk to the AI -- it can see through your phone camera

**With Meta Ray-Ban glasses:**
1. Pair your glasses via the Meta AI app (enable Developer Mode)
2. Tap **"Start Streaming"** in the app
3. Tap the **AI button** for voice + vision conversation

## Setup: OpenClaw (Optional)

OpenClaw gives Gemini the ability to take real-world actions. Without it, Gemini is voice + vision only.

### 1. Install and configure OpenClaw

Follow the [OpenClaw setup guide](https://github.com/nichochar/openclaw). Enable the gateway in `~/.openclaw/openclaw.json`:

```json
{
  "gateway": {
    "port": 18789,
    "bind": "lan",
    "auth": {
      "mode": "token",
      "token": "your-gateway-token-here"
    },
    "http": {
      "endpoints": {
        "chatCompletions": { "enabled": true }
      }
    }
  }
}
```

### 2. Configure the Android app

Add the following to your `local.properties`:

```properties
openclaw_host=http://Your-Mac.local
openclaw_port=18789
openclaw_gateway_token=your-gateway-token-here
```

Or set the corresponding environment variables: `OPENCLAW_HOST`, `OPENCLAW_PORT`, `OPENCLAW_GATEWAY_TOKEN`.

### 3. Start the gateway

```bash
openclaw gateway restart
```

## Architecture

### Key Files

All source code is in `app/src/main/java/com/meta/wearable/dat/visionclaw/`:

| File | Purpose |
|------|---------|
| `gemini/GeminiConfig.kt` | API keys, model config, system prompt |
| `gemini/GeminiLiveService.kt` | OkHttp WebSocket client for Gemini Live API |
| `gemini/AudioManager.kt` | AudioRecord capture (16kHz) + AudioTrack playback (24kHz) |
| `gemini/GeminiSessionViewModel.kt` | Session lifecycle, tool call wiring, transcript state |
| `openclaw/ToolCallModels.kt` | Tool declarations, data types |
| `openclaw/OpenClawBridge.kt` | OkHttp client for OpenClaw gateway |
| `openclaw/ToolCallRouter.kt` | Routes Gemini tool calls to OpenClaw |
| `phone/PhoneCameraManager.kt` | CameraX wrapper for phone camera mode |
| `stream/StreamViewModel.kt` | DAT camera streaming, video frame processing |
| `wearables/WearablesViewModel.kt` | Device registration, permissions, discovery |
| `ui/` | Jetpack Compose screens and components |

### Audio Pipeline

- **Input**: Phone mic -> AudioRecord (PCM Int16, 16kHz mono, 100ms chunks) -> Gemini WebSocket
- **Output**: Gemini WebSocket -> AudioTrack playback -> Phone speaker
- **Phone mode**: VOICE_COMMUNICATION mode with AEC + mic gating during AI speech
- **Glasses mode**: VOICE_COMMUNICATION mode (mic is on glasses, speaker is on phone)

### Video Pipeline

- **Glasses**: DAT SDK `videoStream` (24fps) -> I420->NV21->JPEG (50%) -> throttle to ~1fps -> Gemini
- **Phone**: CameraX back camera -> JPEG -> throttle to ~1fps -> Gemini

### Tool Calling

Same flow as the iOS version:
1. User says "Add eggs to my shopping list"
2. Gemini speaks "Sure, adding that now"
3. Gemini sends `toolCall` with `execute(task: "Add eggs to the shopping list")`
4. `ToolCallRouter` sends HTTP POST to OpenClaw gateway
5. OpenClaw executes via 56+ connected skills
6. Result returns to Gemini via `toolResponse`
7. Gemini speaks the confirmation

## Requirements

- Android 12+ (API 31+)
- Android Studio Hedgehog+
- Kotlin 2.1+
- Gemini API key ([get one free](https://aistudio.google.com/apikey))
- GitHub token for DAT SDK access
- Meta Ray-Ban glasses (optional -- use Phone mode for testing)
- OpenClaw on your Mac (optional -- for agentic actions)

## Troubleshooting

**"Gemini API key not configured"** -- Add `gemini_api_key=YOUR_KEY` to `local.properties` and rebuild.

**DAT SDK dependency resolution fails** -- Make sure your `github_token` in `local.properties` has `read:packages` scope.

**OpenClaw connection timeout** -- Ensure your phone and Mac are on the same Wi-Fi network, the gateway is running, and `openclaw_host` in `local.properties` matches your Mac's Bonjour name.

**Echo/feedback in Phone mode** -- The app mutes the mic while the AI is speaking and uses AEC. Try turning down the volume.

**No audio capture** -- Check that RECORD_AUDIO permission is granted in Android settings.

For DAT SDK issues, see the [developer documentation](https://wearables.developer.meta.com/docs/develop/) or the [discussions forum](https://github.com/facebook/meta-wearables-dat-android/discussions).

## License

This source code is licensed under the license found in the [LICENSE](LICENSE) file in the root directory of this source tree.
