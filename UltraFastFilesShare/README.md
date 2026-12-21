# Ultra Fast Files Share

A native Android app (Kotlin + Jetpack Compose, Material 3) for fast phone-to-phone
file sharing. Files travel directly between the two phones over a peer-to-peer link
using Google's **Nearby Connections** API with the `P2P_POINT_TO_POINT` strategy,
which negotiates the highest-bandwidth radio available between the devices.

There is **no cloud, no account, no ads and no analytics** — nothing is uploaded
anywhere. Files go directly from one phone to the other.

## Features

- Send any file type, several files at once, via the system file picker
- QR-code pairing: the receiver shows a QR code; the sender scans it to connect
- Both phones display a pairing code that must be checked and confirmed before
  anything is accepted — connections are never auto-accepted from strangers
- Live progress per file and overall, with **measured** speed (MB/s) and ETA
  computed from actual bytes transferred over actual elapsed time
- Every file is verified after transfer (size check + SHA-256 checksum) before
  it is reported as successful
- Cancel and retry, transfer history, open/share received files with one tap
- Foreground service with a progress notification keeps long transfers running
  in the background and with the screen off
- Premium dark theme (default) with a light theme option
- Received files land in `Downloads/UltraFastFilesShare` — never overwriting an
  existing file (a ` (1)`, ` (2)` … suffix is added instead)

## Requirements

**Phones:** Android 10 (API 29) or newer on both devices.

**To build:** Android Studio (current version) with **SDK Platform 36** installed,
or JDK 17 + the Android SDK command-line tools. The Gradle wrapper (Gradle 8.14.3)
is included — no separate Gradle installation is needed.

**During a transfer, on both phones:**

- Bluetooth ON and Wi-Fi ON — the app tells you if either is off and how to turn
  it on; it never changes system settings silently
- Android 10–11 only: Location must also be ON (an Android platform requirement
  for Wi-Fi/Bluetooth discovery on those versions)
- No internet connection is required
- The phones must be within direct radio range of each other (same room is ideal)

## Build

Open the project folder in Android Studio and press **Run**, or from a terminal:

```bash
./gradlew assembleDebug      # -> app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease    # -> app/build/outputs/apk/release/app-release.apk
./gradlew testDebugUnitTest  # -> runs the JVM unit tests
```

## Install on two phones (testing)

1. Copy `app-debug.apk` to both phones (USB cable, e-mail it to yourself, …).
2. On each phone, tap the APK to install it. Android will ask you to allow
   installs from that source (Settings → Apps → Special app access → Install
   unknown apps) — allow it once, then install.
3. Open the app on both phones. No sign-in, no account — just use it.

## How to send files

1. On the **receiving** phone, tap **Receive**. A QR code and pairing code are
   shown while it waits for a sender.
2. On the **sending** phone, tap **Send** → **Add files** → pick one or more
   files → tap **Scan QR** and point the camera at the receiver's QR code.
3. The phones connect. Compare the pairing digits shown on both screens — they
   must match — then confirm. The receiver taps **Accept**.
4. The transfer starts. Progress, measured MB/s and time remaining update live.
   You can cancel at any time; retry re-sends that file from the beginning
   (Nearby Connections cannot resume a partial file).
5. Finished files appear on the receiver in `Downloads/UltraFastFilesShare` and
   in **History** on both phones, where they can be opened or shared.

## How receiving works

- Tap **Receive**, wait for a sender, check the pairing digits and the sender's
  device name, then **Accept** or **Reject**.
- Incoming files are written to a temporary location first, verified (size +
  SHA-256), and only then moved to their final folder — a failed or cancelled
  transfer never leaves a half-written file behind pretending to be finished,
  and existing files are never overwritten.

## Permissions — and why each is asked

Permissions are requested **only when a feature needs them**, never all at first
launch, and each request is preceded by a short explanation. If you deny one,
the app explains what to do instead of crashing.

| Permission | Used for | When |
| --- | --- | --- |
| Bluetooth scan / connect / advertise | Finding and connecting to the other phone (required by Android 12+ and Nearby Connections) | Send / Receive |
| Nearby Wi-Fi devices (Android 13+) / Location (Android 10–11 only) | Wi-Fi discovery, required by the platform on those versions | Send / Receive |
| Camera | Scanning the pairing QR code | Only when you tap "Scan QR" |
| Notifications (Android 13+) | Transfer progress and completion notifications | Long transfers |

No location history, contacts, SMS or broad storage access is ever requested.
Sending uses the system file picker; receiving uses the public Downloads folder
via MediaStore.

## Settings

- **Device name** — the name the other phone sees
- **Save folder** — where received files go (default `Downloads/UltraFastFilesShare`;
  a custom folder can be chosen where Android permits)
- **Theme** — Dark / Light / System
- **Notifications** — on/off for transfer progress
- **Auto-accept connections** — **OFF by default.** Turning it on means any nearby
  device running the app could send you files without you confirming first.
  Leave it off unless you fully understand that risk.
- **Clear history**, **app info** and **version**

## Signing the release build

The release build is **never** signed with the debug key. Signing is wired to a
`release` signing config that reads your keystore from a git-ignored
`keystore.properties` file:

- **Without** `keystore.properties`, `./gradlew assembleRelease` produces an
  unsigned `app-release-unsigned.apk` — sign it yourself (below) before
  installing or publishing. An unsigned APK cannot be installed.
- **With** `keystore.properties`, the same command produces a properly signed
  `app-release.apk` automatically.

To set up production signing:

1. Create your own keystore (store it somewhere safe — losing it means existing
   installs can never be updated by you):

   ```bash
   keytool -genkeypair -v -keystore ultra-fast.keystore -alias ultra-fast \
     -keyalg RSA -keysize 2048 -validity 10000
   ```

2. Copy `keystore.properties.template` to `keystore.properties` and fill in your
   store file path, passwords and alias. `keystore.properties` is already in
   `.gitignore` — **never hardcode passwords in `build.gradle.kts` and never
   commit them**.
3. Run `./gradlew assembleRelease` — the output is signed with your key.

Alternatively, sign an unsigned release APK manually with `apksigner` from the
Android SDK build-tools:

```bash
apksigner sign --ks ultra-fast.keystore --out app-release.apk app-release-unsigned.apk
apksigner verify --print-certs app-release.apk
```

> For quick two-phone testing before you set up a keystore, use the debug APK
> (`./gradlew assembleDebug`) — it is signed with the standard Android debug
> key and installs anywhere. It is for testing only, not for publishing.

## Privacy & security

- Files travel directly phone-to-phone; the app contains no backend, no cloud
  upload and no analytics/trackers of any kind.
- No account or personal information is collected or stored.
- Incoming connections are never auto-accepted (unless you explicitly enable
  that in Settings): the receiver sees the sender's device name and pairing
  digits and must tap **Accept**.
- Pairing QR codes are temporary and session-scoped; advertising stops as soon
  as the receive session ends.
- Received file names are sanitized before being written to disk, and files are
  shared through Android's share sheet with temporary read permission — the app
  never exposes `file://` paths.

## Known limitations

- **No pause/resume.** Nearby Connections transfers a file as one payload; if
  it is cancelled or interrupted, retry starts that file again from byte 0.
  Progress shown during a transfer is always the true byte count.
- **One connection at a time.** `P2P_POINT_TO_POINT` is a single, highest-
  bandwidth link by design (this is what makes it fast), so only one
  receiver can be connected at a time.
- **Both people must be present** and confirm — deliberately, for safety.
- **Large files:** before sending, the app copies the selected files to
  temporary storage (this is also where their checksums are computed), so free
  space roughly equal to the total size being sent is needed while sending.
- **Speed** depends on the two phones' radios, distance and surroundings. The
  app shows the *measured* throughput — it makes no benchmark claims.

## Project structure

```
app/src/main/java/com/ultrafast/filesshare/
├── connection/   Nearby Connections engine, protocol, connection state
├── qr/           Pairing-code format, QR generation, camera QR scanner
├── transfer/     Transfer queue/state management
├── storage/      Writing received files (temp → verify → Downloads/SAF)
├── data/         Settings + transfer-history persistence (DataStore)
├── service/      Foreground transfer service + notifications
├── viewmodel/    MVVM view models (one per screen)
├── ui/           Compose theme, shared components and screens
└── utils/        Hashing/streaming helpers, permission handling
app/src/test/     JVM unit tests (hashing, pairing codes, QR frame rotation)
```
