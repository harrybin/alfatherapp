# Contributing

AI coding agents and reviewers follow `.github/copilot-instructions.md` and the skills in `.github/skills/`
(optional Dev Container builds, project guardrails, and the Android security review checklist).

## Build
- AGP 9.4 (built-in Kotlin), Kotlin 2.4, compileSdk 37 (OkHttp 5.5 requires it), minSdk 29, JDK 17+.
- Android Gradle builds, tests, lint, and SDK checks can run locally with a suitable JDK and Android SDK. The
  included `.devcontainer` (JDK 21, Android SDK 37) is an optional development environment.
- `./gradlew testDebugUnitTest :app:assembleRelease :wear:assembleRelease`. `build.ps1` does the same with the SDK
  and Gradle home kept in `.tools/` (gitignored) and copies the APK to `AllFather.apk`.
- Phone and watch apps share an application ID and must share the signing key. The default is `app.allfather`;
  use `-PapplicationId=harrybin.allfather` for this fork's builds. Different IDs install as separate apps and do not
  share app data; do not uninstall an existing app without first considering its data.
- R8 keeps line numbers; every release build gzips its mapping into `.tools/mappings/<app|wear>-<versionCode>-<map id>.txt.gz`.
- Install with `adb install -r …` and then `adb shell cmd package compile -m speed <application-id>`: a plain install
  leaves the app interpreted until the phone's idle dexopt job, and it feels laggy.
- Baseline Profile: the `:baselineprofile` module (`nonMinifiedRelease` build type) regenerates
  `app/src/main/baseline-prof.txt` on an unlocked, idle phone. Don't run `connectedAndroidTest`: it uninstalls the
  app (sign-in, push and sharing keys go with it).
- Tests: `app/src/test` (JVM, JUnit; one per non-trivial parser). `net/HermesClientTest` drives the WebSocket
  against a mockwebserver3 fake dashboard under Robolectric (`Store(ctx, encrypted = false)`, no AndroidKeyStore
  there; `@ConscryptMode(OFF)`, else javax.crypto breaks for the BouncyCastle tests sharing the JVM). Robolectric's
  Android jars go to `.tools/robolectric-m2`. Tests that read string resources run under Robolectric with
  `application = HermesApp::class`.
- Strings: English in `res/values/strings_*.xml`, Spanish in `res/values-es/`, and partial German in
  `res/values-de/` with English fallback. Outside Compose use `tr(...)` / `trPlural(...)` (`HermesApp.kt`).
  Text sent to the model stays English in code.
- Background work uses JobScheduler (no WorkManager): `adb shell cmd jobscheduler run -f <application-id> 7101`
  (hourly) / 7102 (calendar trigger).
- Libraries ship no sources jar: read overloads from the compiler error, or unzip the aar from the Gradle cache.

## CI and releases
- `.github/skills/upstream-parity/SKILL.md` describes repeatable comparisons with the upstream iOS client. The
  `upstream-parity` agentic workflow runs on Mondays at 05:23 UTC and can also be started manually. It reads
  upstream changes since 2026-12-01 and checks Android code, tests, and existing open and closed issues and PRs
  before requesting up to five issues per run. It reports incomplete coverage rather than treating an incomplete
  scan as a complete one; maintainers can review explicit older or missed commit ranges with the skill.
  The full history since that baseline is rescanned, so growing history or the five-issue limit can leave work
  unreviewed; inspect run reports and use explicit ranges to catch up. Semantic deduplication is best-effort, not
  an atomic guarantee against issues filed concurrently by other users.
- Agentic workflows in this personal repository require an Actions secret `COPILOT_GITHUB_TOKEN` containing a
  fine-grained personal access token with the **Copilot Requests** permission and an eligible Copilot account.
  The workflow's separate GitHub Actions token reads the repositories and creates issues via safe outputs. Add the
  secret in repository Settings > Secrets and variables > Actions; never commit or paste the token. After changing
  `.github/workflows/upstream-parity.md`, recompile its lock file using `gh aw compile upstream-parity` with
  `github/gh-aw` CLI version v1.2.2, and review both files. The schedule runs only from the default branch after merge;
  check the first manual run and its report before relying on scheduled results.
- `.github/workflows/ci.yml` runs on pushes to `main` and on pull requests: `scripts/check_strings.py`, then both
  release builds followed by unit tests inside the Dev Container (`devcontainers/ci`), unsigned by any secret.
- `.github/workflows/release.yml` (Actions → Release → Run workflow) ships one artifact through Google Play.
  Normal releases run from `main`; select `test_only` to publish a feature branch to internal testing without
  scheduling production. Version tags are shared across both modes.
  1. `scripts/next_version.py` bumps the latest `vX.Y.Z` tag (patch, minor or major) and reserves the new tag.
     Version codes are `major*1000000 + minor*10000 + patch*100` (phone) and that `+1` (watch), passed to Gradle as
     `-PversionName`, `-PversionCode` and `-PwearVersionCode`; the defaults in `build.gradle.kts` are for local builds.
  2. Both signed bundles are built once in the Dev Container and stored as the run artifact.
  3. In parallel: the `test` job runs `check_strings.py` and unit tests, while the `play-internal` environment job
     (`scripts/play_publish.py upload`) sends the bundles and R8 mappings to the
     `internal` and `wear:internal` tracks, then a GitHub pre-release for the tag gets the bundles, mappings, checksums
     and a deployment table linking the test deployment.
  4. For non-test-only `main` runs, `play-production` environment (required reviewers): once tests and the test deployment succeed and a reviewer
     approves, `play_publish.py promote` assigns the same
     version codes to `production` and `wear:production`; the GitHub release becomes the latest release and its table
     links the production deployment.
- One-time setup (repository settings); step-by-step guide in [`docs/release-setup.md`](docs/release-setup.md):
  - Secrets: `UPLOAD_KEYSTORE_BASE64` (`base64 -w0 upload.jks`), `UPLOAD_KEYSTORE_PASSWORD`, `UPLOAD_KEY_ALIAS`,
    `UPLOAD_KEY_PASSWORD`, `PLAY_SERVICE_ACCOUNT_JSON` (Play Console service account with release permissions for
    `harrybin.allfather`), optional `GOOGLE_SERVICES_JSON` (enables FCM). Prefer environment secrets for the Play key.
  - Environments: `play-internal`, and `play-production` with required reviewers and "Prevent self-review".
  - Repository variable `APPLICATION_ID=harrybin.allfather` selects the app ID for CI, release builds, Firebase client
    selection, and Play publishing. When unset, builds and publishing use `app.allfather`.
  - Variables (optional): `PLAY_INTERNAL_TEST_URL` (tester opt-in link), `PLAY_PUBLISH_WEAR=false` until the Wear OS
    form factor is enabled in Play Console.
  - Play requires the first bundle to be uploaded manually in Play Console; until the app passes its first review,
    run the workflow with `play_status: draft`.

## Code map
- `HermesApp.kt`: `AppGraph`, process-wide state. `net/`: `HermesClient` (cookie REST + JSON-RPC WebSocket,
  profile scoping, OAuth bearer, Cloudflare/custom headers) and `Store` (multi-dashboard, Keystore-encrypted).
- `auto/`: Android Auto messaging templates, paginated conversation history, active-session lists and car audio.
  `CarTheme.kt` caches theme-colored action icons. The exported car service validates host signatures and
  shares the existing app graph and client; do not replace the validator with an allow-all validator.
  The DHU controller lives in `.github/extensions/android-auto/`; see the README's development section
  for its screenshot and usage.
- `chat/`, `sessions/`, `tasks/`, `bots/`, `settings/`, `login/`: one `*State` + `*Screen` per feature.
- `share/` (per-channel X25519 crypto and REST for phone/location/health), `phone/`, `location/`, `health/`,
  `alerts/` (notices worked out on the phone), `push/` (FCM, E2E), `voice/` (dictation, read aloud, Gemini Live,
  wake phrase), `assist/` (system assistant), `control/` (phone control: accessibility service, actions, bubble),
  `watch/` + the `:wear` module, `sharesheet/`, `launcher/` (shortcuts, tile, widget), `ui/` (theme, shell,
  components, Lucide icons generated by `scripts/lucide.py`).
- `auto/`: Android for Cars projected messaging UI (Car API 7+, with action tiles on API 8+), strict assistant-answer filtering, a parked-only
  full-answer view with long-answer truncation, car microphone/assistant audio and active subagent/voice-job lists.
  The exported `HermesCarService` validates host signatures; never replace it with an allow-all validator. Reuse the
  process-wide graph/client. Conversation history is paginated and event-refreshed; `CarTheme.kt` caches
  theme-colored action icons. The DHU controller lives in `.github/extensions/android-auto/`; see the README's
  development section for its screenshot and usage.
- `launcher/AssistantIntents.kt`: strict public assistant deep-link parsing; `shortcuts.xml` declares phone
  App Actions and feature inventory. Phone and car fulfillment use the default profile, wait for sign-in/unlock
  and bind queued requests to their original dashboard. External tasks must remain an explicitly confirmed
  draft, never an automatic send or local slash command; external voice requests require confirmation before the
  microphone starts. Keep the existing widget/tile shortcut semantics.
  Car sessions consume initial/subsequent intents and connected phone requests. Do not advertise unsupported
  messaging BIIs as car POI actions; Google currently supports only parking/charging car App Actions.
- The host plugin's protocol keeps its upstream names (`/api/plugins/conduit_push/*`, `conduit_*` payload keys,
  `conduit-*` crypto labels): don't rename them, the plugin wouldn't answer.

## Compose and library gotchas
- mikepenz markdown 0.46: pass `rememberMarkdownState(text, retainState = true)` or each streamed delta blanks
  the reply and breaks auto-scroll. Tables go through `wrappingTable`. A lone `~` pairs into strikethrough
  (`escapeTildes`). `Markdown` defaults to `fillMaxSize`: pass `fillMaxWidth()`.
- Relative times (`DateUtils`) follow the phone's locale: all go through `ui/components/ago()`.
- KaTeX and Mermaid are bundled in `app/src/main/assets/web` (no CDN); `HtmlBlock` blocks the network. To update,
  take the files from the npm tarball and check its `sha512` against the registry.
- MediaPlayer: `prepareAsync()` + `setOnPreparedListener`, and stop with `release()` alone (`stop()` throws while
  preparing). Gemini Live's speech goes through a queue written on its own thread, or barge-in lags.
- App widgets inflate only allowed classes (LinearLayout, FrameLayout, TextView, ImageView…): a plain `<View>`
  spacer makes launchers show "can't load".
- Google's on-device SpeechRecognizer beeps every time it opens or closes the mic: continuous listening
  (`voice/Wake.kt`) feeds its own AudioRecord through `EXTRA_AUDIO_SOURCE` + `EXTRA_SEGMENTED_SESSION`.
- Gemini Live: each connection needs a fresh single-use token from Hermes; resumption uses the last
  `sessionResumptionUpdate` handle; GoAway hands off to a second socket.
- Health Connect refuses reads from a closed app without READ_HEALTH_DATA_IN_BACKGROUND; its permission screen
  only opens with the manifest's rationale aliases.
- Plugin WebSockets (Kanban `/events`) take a fresh `/api/auth/ws-ticket` per connect (`HermesClient.pluginSocket`).
- Overlays drawn over the chat take every touch through `PredictiveBackLayer`'s `pointerInput(Unit) {}` inside
  the sliding layer, or taps fall through to the chat below.
- Navigation: every screen slid over the chat uses `Motion.page()`. `HermesClient.rest` parses JSON on IO; keep
  heavy decoding off the callers, which run on `graph.scope` (main).
- Kotlin nests block comments: `/*` inside a KDoc opens another comment.
- `var x by …; private set` plus a `fun setX(…)` clash on the JVM: name the function `choose(…)`.
- Inside `Foo().apply { }` a bare `stop()` is Foo's member: write `this@Outer.stop()`.
- Calls: the relay sends `call.requested` as `push_type=voip` with the call in `body.conduit`. Android ignores
  `setTimeoutAfter` on call notifications, so `HermesCalls.ring` stops itself after 45 s.
- `withTimeout` throws TimeoutCancellationException, a CancellationException: a loop that rethrows
  cancellations dies silently on a timeout. `HermesClient.call`/connect use `withTimeoutOrNull … ?: throw IOException`.
- `HermesClient.onConnected` runs in its own coroutine, never inside the connect job, or a drop during it leaves
  the app on "Reconnecting…".
- Progress notifications: a turn cut off by a dashboard restart never sends its `end`; `setTimeoutAfter(15 min)`
  and the relay's 8 h TTL clear them.
- OkHttp WebSocket: a server close (dashboard restart = 1012) arrives as `onClosing`; close back and reconnect
  there, or RPCs hang until their timeout.
- Location batches: `locate_id` sits at the batch's top level, or the host never marks the locate answered.
- A runtime session id only lives on the WebSocket connection that created/resumed it: anything that keeps one
  across reconnects must `session.resume` it when `graph.connectedEpoch` changes.
- `session.create` takes `model`/`provider`/`reasoning_effort` overrides; a `config.set model` right after create
  doesn't reach the fresh agent.
- A `microphone` foreground service is while-in-use: started from the background it crashes. Watch calls run
  `LiveCallService` as `connectedDevice`.
- Watch audio goes as one Data Layer message (< 90 KB); a ChannelClient channel needs its own `CHANNEL_EVENT`
  intent filter.
- Package visibility: `queryIntentActivities` only sees apps declared in `<queries>`.
- Android ICU regex rejects unescaped `{`, `}`, `]` that JVM tests accept: escape them.
- The chats list passes `exclude_sources`, which replaces Hermes' default hidden set: keep `cron,kanban,tool,oneshot`.
- Never create Kanban test tasks on a real board: even triage tasks get specified and dispatched to a worker.
