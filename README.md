# DualCast — Watch Movies Together on Multiple Bluetooth Headphones

DualCast lets your **OnePlus Pad** play a movie while streaming synchronized, uncompressed stereo audio directly to **both** your **OnePlus Phone** and your wife's **Samsung A51** — each paired to its own Bluetooth headphones.

**Built for travel:** works on **flights, trains, buses, and road trips** with **NO Wi-Fi router, NO internet, NO mobile data, and NO cables** — even in **Airplane Mode** (just keep the Wi-Fi toggle switched ON).

---

## Travel Mode (Zero Router / Airplane Mode)

1. **Install DualCast** on your OnePlus Tab, OnePlus Phone, and Samsung A51.
2. *(Optional on flights/trains)* Keep **Airplane Mode ON**, then turn **Wi-Fi ON** on all 3 devices (do not need any router or network!).
3. **Pair your Bluetooth headphones**:
   - OnePlus Phone → your Bluetooth headphones
   - Samsung A51 → your wife's Bluetooth headphones
4. **On the OnePlus Tab**:
   - Open **DualCast** → tap **Host Movie**.
   - Tap **Start Offline Link** — DualCast creates a private offline Wi-Fi Direct network (`DIRECT-DC-...` at `192.168.49.1`) and shows a **scannable Wi-Fi QR Code**.
   - Pick your downloaded `.mp4` / `.mkv` / `.mov` / `.webm` movie, keep **Mute Tablet Speakers** ON, and tap fullscreen when ready.
5. **On your OnePlus Phone & Samsung A51**:
   - **Fastest:** Scan the QR code on the tablet with each phone's **Camera** app and tap to join `DIRECT-DC-...`.
   - Open **DualCast** → tap **Listen on Headphones** → tap the tablet room (or **Join After QR** to connect straight to `192.168.49.1`).
   - *(Alternative: tap **Find Nearby** for direct Wi-Fi Direct peer linking, or tap **Hotspot** on the tablet if any phone dislikes Wi-Fi Direct.)*
   - Tap **Allow** on *Prevent Screen-Off Dropouts* so Samsung/OnePlus battery killers don't pause audio when you lock your phone screen.
6. **Adjust lip-sync (takes 5 seconds)**:
   - Use **Master Sync Delay** on the OnePlus Tab if both headphones feel slightly ahead of the actors' lips.
   - Use **My Lip-Sync Offset** on either phone to fine-tune just your headphones.
   - Tap **Test All** / **Test Sound** anytime to play a stereo chime!

*(DualCast also binds listener sockets directly to the offline Wi-Fi/Wi-Fi Direct link so 4G/5G mobile data never hijacks the stream when travelling with mobile data on.)*

---

## Building the APK

### Option 1: Android Studio (easiest)
1. Open `C:\Users\CMC\.gemini\antigravity\scratch\DualCast` in Android Studio (Koala / Ladybug or newer).
2. Let Gradle sync (uses Gradle 8.9, AGP 8.7.3, Kotlin 2.0.21, JDK 17, Compile SDK 35).
3. Go to **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
4. Copy `app/build/outputs/apk/debug/app-debug.apk` to your OnePlus Tab, OnePlus Phone, and Samsung A51 and install.

### Option 2: Command Line (`android` CLI / Gradle)
```powershell
cd C:\Users\CMC\.gemini\antigravity\scratch\DualCast
gradle assembleDebug
```
Or install Android CLI + SDK + JDK 17 and generate the Gradle wrapper first with `gradle wrapper`.

---

## Project Structure

- `app/src/main/java/com/dualcast/app/audio/ExoAudioTeeProcessor.kt` — Custom Media3 ExoPlayer audio tap with 5.1/7.1-to-stereo downmix and zero-drift silent tablet speaker mode.
- `app/src/main/java/com/dualcast/app/net/Protocol.kt` — Length-prefixed TCP PCM framing (48 kHz 16-bit stereo), RMS meter, software gain, and stereo chime generator.
- `app/src/main/java/com/dualcast/app/net/HostAudioServer.kt` — Multi-client streaming server with per-phone bounded queues (one slow phone never lags the other), RTT ping/pong, and UDP beacon broadcaster.
- `app/src/main/java/com/dualcast/app/net/ListenerAudioClient.kt` — Low-latency `AudioTrack` receiver with jitter/lip-sync delay queue, WakeLock + low-latency WifiLock, and auto-reconnect.
- `app/src/main/java/com/dualcast/app/net/RoomDiscovery.kt` — Automatic UDP room discovery with `MulticastLock`.
- `app/src/main/java/com/dualcast/app/service/ScreenAudioHostService.kt` — Android 14/15 compliant `MediaProjection` + `AudioPlaybackCapture` foreground service.
- `app/src/main/java/com/dualcast/app/service/MovieHostService.kt` — Foreground service keeping the Movie Player host server alive.
- `app/src/main/java/com/dualcast/app/service/ListenerPlaybackService.kt` — Foreground playback service so audio keeps streaming with phone screens locked.
- `app/src/main/java/com/dualcast/app/util/HeadphoneMonitor.kt` — Detects connected Bluetooth / LE Audio / wired headphones on OnePlus & Samsung devices.
- `app/src/main/java/com/dualcast/app/ui/screens/` — Dark cinema Compose screens (`HomeScreen`, `HostScreen`, `ListenerScreen`).
