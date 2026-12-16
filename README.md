# Nook: offline AI chat for Android

Nook is a Jetpack Compose chat app that runs a small language model entirely on the phone. After a one-time model download, chats work in airplane mode, and nothing you type or photograph leaves the device.

| Requirement | How Nook does it |
|---|---|
| Small language model | Gemma 3n E2B (int4, ~2B effective parameters) running on Google AI Edge **LiteRT-LM** |
| Chat theme | "Pine & lantern" Material 3 palette, light and dark; full-width answers, pine user bubbles, an amber streaming indicator |
| Lower response time | Warm engine at app start, GPU with CPU fallback, KV-cache session reuse, pre-created sessions, trimmed history, streaming, downscaled images |
| Cache | Two-level response cache (memory LRU + Room), 30-day TTL, 500-entry LRU cap |
| Chat history drawer | `ModalNavigationDrawer` grouped by Today / Yesterday / Previous 7 days / Older, with delete |
| A2UI | Lenient A2UI v0.8 + v0.9 parser and a native Compose renderer (cards, rows, columns, lists, text, dividers, buttons) |
| Image input | Photo picker and camera; images go to Gemma 3n's vision encoder |
| Testing | 56 JVM unit tests + Room and Compose instrumented tests |

## Getting started

1. Open the project in **Android Studio Otter 3 Feature Drop (2025.2.3)** or newer and let Gradle sync. The JDK must be 17 or newer; Studio's bundled JBR works.
2. Run it on a **real, recent phone** (arm64, 8 GB RAM recommended). The LiteRT-LM model does not run reliably on emulators.
3. On first launch, follow the setup screen:
   - Accept the Gemma license at https://huggingface.co/google/gemma-3n-E2B-it-litert-lm with your Hugging Face account. The repository is gated.
   - Create a **read** token at https://huggingface.co/settings/tokens and paste it.
   - Tap **Download model** (about 3.7 GB; use Wi-Fi). The download runs as a foreground job, survives leaving the app, and resumes after network drops.

For development you can pre-fill the token by adding `hf.token=hf_...` to `local.properties`. It is compiled into `BuildConfig`, so never ship a release build that way.

To skip the download while testing, you can push a model you already have:

```bash
adb push gemma-3n-E2B-it-int4.litertlm /data/local/tmp/
adb shell run-as com.nook.chat mkdir -p files/models
adb shell run-as com.nook.chat cp /data/local/tmp/gemma-3n-E2B-it-int4.litertlm files/models/
```

## Toolchain

The build is pinned to versions Android Studio Otter 3 Feature Drop supports. That release accepts AGP 4.2 to 9.0, and AGP 8.13 builds against API level 36.1 at most.

| Component | Version | Why |
|---|---|---|
| Android Gradle plugin | 8.13.2 | Newest 8.x; supported by Otter 3. The classic Kotlin plugin setup, no AGP 9 migration needed |
| Gradle | 8.14.3 | AGP 8.13 needs Gradle 8.13 or newer |
| Kotlin | 2.2.21 | The version Google pairs with AGP 8.13.2 |
| KSP | 2.3.6 | Room code generation |
| compileSdk / targetSdk | 36 / 36 | Highest level AGP 8.13 supports |
| LiteRT-LM | 0.10.0 | Release from the same period, used by Google's AI Edge Gallery with this toolchain |
| Compose BOM | 2026.02.00 | Works with compileSdk 36 and Kotlin 2.2 |
| Room / Lifecycle / core-ktx | 2.8.4 / 2.9.4 / 1.17.0 | Compatible with compileSdk 36 |

If Studio offers to upgrade AGP, decline: AGP 9.1 and later need a newer Android Studio. When you later move to a newer Studio, you can raise AGP, compileSdk and LiteRT-LM together.

## Architecture

```
ui/            Compose screens: setup, chat, drawer, A2UI renderer, theme
  chat/        ChatViewModel (state + send/stop/cache logic), ChatScreen, MessageItem, ChatInputBar
llm/           LlmEngine interface, LiteRtLlmEngine (LiteRT-LM), system prompt, history trimming
a2ui/          A2UI parser and the splitter that separates Markdown from A2UI blocks in a reply
markdown/      Small Markdown parser used by the message renderer
data/          Room database, ChatRepository, ResponseCache, ImageStore
model/         Model catalog, WorkManager download worker, ModelManager (download state)
di/            AppContainer: a small manual dependency container
```

Dependency injection is manual (`AppContainer`) instead of Hilt. That keeps the build free of annotation-processor version coupling and keeps the engine app-scoped.

## How response time is reduced

1. **Warm engine.** `NookApp` starts loading weights at process start, before the UI appears. `cacheDir` is set, which LiteRT-LM uses to speed up later loads.
2. **GPU first.** Decoding and vision encoding run on the GPU (OpenCL). If GPU decoding fails at load time or on the first reply, the engine falls back in steps:
   - CPU text with GPU vision (Gemma 3n's vision encoder only runs on the GPU),
   - then CPU text only, with photo messages turned off and a clear error if one is sent.
3. **Session reuse (KV cache).** The live LiteRT-LM `Conversation` stays open. A follow-up in the same chat only prefills the new message, not the transcript.
4. **Pre-created session.** After loading, an empty session with the system prompt is created. A new chat's first message adopts it instead of building one.
5. **Bounded rebuilds.** Switching chats or reopening the app rebuilds the session from at most ~6,000 characters of recent history.
6. **Compact system prompt.** The A2UI instructions use one short example rather than a schema.
7. **Layout instructions only when needed.** The A2UI format note is attached only to messages that benefit from a card, so plain questions prefill fewer tokens.
8. **Streaming.** Tokens appear as they are generated; the UI shows time-to-first-token and total time under each reply.
9. **Smaller images.** Photos are rotated and downscaled to 768 px JPEGs before reaching the model.
10. **Response cache.** Repeated questions skip the model entirely (below).

Tune sampling, the 4,096-token context window and the history budget in `llm/EngineTuning.kt`.

## Cache

`RoomResponseCache` keys answers on a SHA-256 of:

- the model id and system-prompt version (so answers from an older prompt are never reused),
- the normalized prompt (case, extra spaces and trailing `?!.` are ignored),
- the image hash, if a photo was attached,
- the previous exchange in the chat.

A first question therefore hits across chats, while a follow-up only hits when it follows the same exchange. Lookups check an in-memory LRU (64 entries) and then Room. Entries expire after 30 days and the table is trimmed to the 500 most recently used. Stopped or empty replies are never cached. Cached answers are labelled "Answered from cache".

The engine notices when cached turns were added without it and rebuilds its session before the next real generation, so its context stays consistent.

## A2UI

Cards are opt-in per message, so ordinary answers stay plain text. There are four safeguards:

1. **No example in the system prompt.** A 2B model treats any example there as a template and repeats it in every reply.
2. **Per-message gate.** `llm/A2uiPolicy.kt` adds a short `[layout]` note describing the A2UI v0.9 format only when the message asks for something a card helps with: comparisons, steps, plans, options, summaries, recipes, workouts and similar. The saved message keeps the user's original text. Add or remove trigger words there to tune it.
3. **History without cards.** When a chat is replayed into the model, earlier answers are sent without their A2UI blocks, so the model can't imitate them.
4. **Render guards.** `a2ui/A2uiGuards.kt` hides cards that are mostly template filler, and hides a card that repeats one shown earlier in the same chat. Older chats saved before this fix are cleaned up on display too.

`A2uiParser` accepts v0.9 flat components and v0.8 wrapped components. It handles single messages, arrays, JSONL, `literalString`/`path` bindings and data-model updates. It breaks cycles, caps depth and size, and drops unknown components. Small models are imperfect, so `ResponseParser` also:

- accepts ```` ```json ```` fences and unfenced JSON,
- shows a "Building layout" placeholder while a block is still streaming,
- hides broken A2UI blocks instead of showing raw JSON.

Tapping an A2UI button sends its `context.prompt`, or a humanized action name, as the next message.

Google publishes an official renderer, `androidx.a2ui.compose`. It is at 1.0.0-alpha02 (October 2026), targets A2UI v0.9.1, and requires compileSdk 37.1. That is beyond what Otter 3 and AGP 8.13 support. After upgrading the toolchain, `ui/a2ui/A2uiSurfaceView.kt` is the single place to swap it in.

## Tests

```bash
./gradlew testDebugUnitTest          # JVM unit tests
./gradlew connectedDebugAndroidTest  # on a device: Room + Compose UI tests
```

Unit tests (`app/src/test`):

- A2UI parser and reply splitter
- Markdown parser
- Response cache: keys, TTL, LRU eviction, persistence
- History trimming, chat titles and drawer grouping
- A2UI gating (`A2uiPolicyTest`), template-copy and duplicate-card guards
- `ChatViewModel`: send, streaming, cache hits, stop with partial save, errors, images, deletion, A2UI actions, chat switching

Instrumented tests (`app/src/androidTest`):

- Room DAOs: ordering, cascade delete, cache trimming
- `FileImageStoreTest`: importing large JPEGs and small PNGs, downscaling, rejecting non-images
- Compose: input bar send/stop, cache badge and timing, A2UI card and button, streaming placeholder, drawer select and delete

## Photo input

Photos from the picker or camera are copied once to a temp file, then decoded and saved as ≤768 px JPEGs in app storage:

- **Android 9 and later:** `ImageDecoder` handles JPEG, PNG, WebP and HEIC/HEIF and applies EXIF rotation.
- **Android 8:** `BitmapFactory` with EXIF rotation.

Failures are logged under the `FileImageStore` tag in Logcat. The UI shows "Couldn't open that photo."

Photos need the GPU, because Gemma 3n's vision encoder only runs there. On a phone whose GPU can't load the model, chat still works on the CPU, and sending a photo shows an explanation.

## Limits and notes

- This project was written without access to Google's Maven repository, so the full Android build has **not been run**.
  - All 65 unit tests were compiled at the Kotlin 2.2 language level and run on the JVM. The ViewModel tests ran against stand-ins for the Android lifecycle and coroutines-test libraries.
  - `LiteRtLlmEngine` was type-checked against the LiteRT-LM v0.10.1 Kotlin sources.
  - The Compose UI code and the instrumented tests have not been compiled. Expect to fix a few small issues on first sync.
- Only `arm64-v8a` is packaged (`abiFilters`); remove the filter if you need other ABIs.
- R8 is off for release builds until the LiteRT-LM keep rules are validated.
- Gemma is subject to the Gemma Terms of Use. The model file is downloaded by each user and is not bundled in the APK.
