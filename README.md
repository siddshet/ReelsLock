# Reels Lock

Blocks Reels inside the Instagram app on Android. When you open the Reels tab, or a reel from your feed, a DM or Explore, the app sends you back to your home feed. You can still use everything else in Instagram. A PIN unlocks Reels for 10 minutes.

## How it works
Reels Lock runs as an Android **Accessibility Service** that only listens to `com.instagram.android`.
- It reads Instagram's view ids. Instagram calls Reels "clips" internally: `clips_tab`, `clips_viewer…`.
- When Reels is on screen, it taps the Home tab, or presses Back if the tab bar is hidden.
- It collects and sends nothing, and it needs no internet permission.

## Build and install (Nothing Phone 3a)
1. **On your laptop:** install Android Studio. Then use **File → Open** to open this `ReelsLock` folder and wait for Gradle sync to finish. If Studio offers to upgrade the Gradle plugin, accept.
2. **On your phone, turn on Developer options:** go to Settings → About phone and tap **Build number** 7 times.
3. **Turn on USB debugging:** go to Settings → System → Developer options → **USB debugging**.
4. Connect the phone by USB and tap **Allow** on the debugging prompt. In Android Studio, pick the phone from the device list and press **Run ▶**.
5. Open **Reels Lock** on the phone and set a PIN.
6. Tap **Turn on blocker**, then go to Downloaded apps (or Installed apps) → **Reels Lock** → turn it on → Allow.
7. **Keep it running:** long-press Reels Lock → App info → Battery → **Unrestricted**.

> If the switch is greyed out with "Restricted setting", go to App info → ⋮ (top right) → **Allow restricted settings**, then try again. This only happens if you install the APK from a file instead of through Android Studio.

## If an Instagram update breaks it
Instagram sometimes renames its views. To find the new names:
1. In `ReelsBlockerService.kt`, set `DEBUG = true` and press Run again.
2. Open Reels in Instagram. In Android Studio, open **Logcat** and filter by `ReelsLock`.
3. Find the id of the Reels viewer or tab and add it to `REELS_VIEWER_IDS` (or change `REELS_TAB_ID_SUFFIX`).

## Ideas for v2
- A daily allowance, such as 15 minutes of Reels per day
- A delay before unlocking (wait 30 seconds before the PIN works)
- Blocking YouTube Shorts too: add `com.google.android.youtube` and its Shorts ids
