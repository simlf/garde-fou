# Garde-fou

A small Android app that caps reels across YouTube, Instagram, Facebook, TikTok, Snapchat, X
and Reddit with one daily allowance, shares one daily time budget between the social apps you choose, closes
an app that shows adult content, and stops endless scrolling in X and Reddit. It is one
`AccessibilityService` with no internet permission, built for one phone (a Pixel 6a) and
installed once over `adb`.

**Daily reels allowance** (10 minutes by default): one clock shared by YouTube Shorts,
Instagram Reels, Facebook Reels, TikTok, Snapchat Spotlight, X video and Reddit video. While
there is time left, reels play untouched. Once it is spent, every reel screen gets BACK and a
card until local midnight.

**Social time** (30 minutes a day by default, in Reddit, Instagram and X): one clock shared by the
apps you choose, whichever of them you use. Once it is spent, every one of them is sent home with a
card until local midnight; only Instagram's messages stay open. Any app with a launcher icon can be chosen, except the home screen,
Settings, the phone app and Garde-fou itself. A card warns once a day when 5 minutes are left.

**Adult content:** while a chosen app is in front (Reddit, X, Instagram and every browser unless
you change the list), its window is pictured every 1.5 s and checked on the phone by a small
nudity model. A flag is checked again 0.5 s later; two in a row send the app home, show a card
and keep that app closed for 10 minutes. Reddit's NSFW tag and mature-profile notice and X's
sensitive-content notice do the same with no picture, except where the tag passes
([Adult-content check](#adult-content-check)). It needs Android 14 for the pictures. A
block presses BACK, then HOME, so that a full-screen video does not carry on in a floating window.

For X and Reddit there are also three layers, from most to least robust:

1. **Time windows** per app (for example `12:00-12:20, 19:00-19:30`). Outside them, the app
   is sent to the home screen.
2. **A per-session budget**: screens scrolled downward and minutes in the app. When either is
   spent, the app is sent home and a cooldown starts. Both depend only on the package name, so
   they keep working whatever X or Reddit change in their layouts. Swiping reels in X or Reddit
   counts towards this budget too.
3. **For You kick-out**: on X's For You timeline it switches to Following.

Reel and For You detection depend on the apps' layouts, which change with updates. Which ones
have been seen on the phone is listed under "Fixing selectors".

Each action shows a short card with a title and a detail line, such as "X: scroll budget used" and
"Back in 30 min." An ongoing
notification shows the social and reel minutes and session progress, and a self-check alerts you if the
accessibility service gets turned off or stops without coming back.

## Privacy

- No `INTERNET` permission, no analytics, no Firebase. The merged manifest asks for
  `POST_NOTIFICATIONS` and `RECEIVE_BOOT_COMPLETED` only; check any build with `aapt2` (below).
- Settings (the adult-content choices and ticked apps among them), cooldowns, closed apps and
  today's social and reel time live in a local DataStore. Backup and device transfer are disabled.
- For each closure by the adult-content check, the same store keeps the time, the app, the rule and,
  for a picture, the body part and score the model read: never a picture, address, search or screen
  text. **Setup > Diagnostics** lists them and has an Erase button; each is deleted after 7 days.
  Anyone holding the unlocked phone can read the list.
- The adult-content check pictures the window of every app it checks. By default that includes
  every browser, so browser pages are pictured, bank and webmail sites included, unless the window
  refuses pictures. The pictures stay in memory and are dropped when the app is left: they are never
  written to disk, logged or sent. The system log holds only model times and errors.
- The app can see which apps have a launcher icon and which are browsers, to offer and choose the
  apps to check or count. It also asks which apps are home screens, the Settings app and the phone
  app, so that none of them can be counted.
- Screen dumps are written only when you press a dump button, to the app's own folder.

## Build

Requirements: JDK 17 to 21 and the Android SDK (platform 37). Gradle comes from the wrapper.

On the build Mac these were installed in user space, without sudo:

| Tool | Location |
|---|---|
| Temurin JDK 21 | `~/.local/share/jdk/jdk-21.0.13+9/Contents/Home` |
| Android SDK (cmdline-tools, platform-tools, platforms 36 and 37, build-tools) | `~/Library/Android/sdk` |

```sh
export JAVA_HOME=~/.local/share/jdk/jdk-21.0.13+9/Contents/Home
export ANDROID_HOME=~/Library/Android/sdk
echo "sdk.dir=$ANDROID_HOME" > local.properties   # once; local.properties is gitignored

./gradlew testDebugUnitTest   # clocks, rules, detectors, picture thresholds (plain JVM)
./gradlew assembleDebug       # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease     # app/build/outputs/apk/release/app-release.apk (the one to install)
```

The unit tests cover everything under `engine/`, `detect/` and `vision/`, and the wording of the
screens and the card. Those three folders hold no Android
types (`EngineIsolationTest` enforces that), so they run on a bare JVM with no device or
emulator. In them the model is stood in for by its real output on public-domain pictures and one
CC BY drawing (credited in [NOTICE.md](NOTICE.md)), recorded with [`tools/record_model_readings.py`](tools/record_model_readings.py).

### Release signing

Updates must be signed with the same key, so create one personal keystore and keep it safe
(outside this repo; `*.jks` is gitignored):

```sh
keytool -genkeypair -v -keystore ~/keys/x-scroll-guard.jks -alias xsg \
  -keyalg RSA -keysize 4096 -validity 10000
```

Then add to `~/.gradle/gradle.properties`:

```properties
xsg.storeFile=/Users/<you>/keys/x-scroll-guard.jks
xsg.storePassword=...
xsg.keyAlias=xsg
xsg.keyPassword=...
```

Without these properties `assembleRelease` signs with the debug key, so a release build installs
over a debug one and back. Moving from the debug key to your own requires uninstalling first.
Install the release build for daily use: the picture check is as fast in both, but the debug build takes
about 30 MB more memory while it runs.

### Check the permissions

```sh
$ANDROID_HOME/build-tools/37.0.0/aapt2 dump permissions app/build/outputs/apk/release/app-release.apk
```

There must be no `android.permission.INTERNET` line.

## Install on the phone

1. On the phone: Settings > About phone > tap "Build number" 7 times, then
   Settings > System > Developer options > USB debugging (or Wireless debugging).
2. Connect it and accept the debugging prompt, then:

   ```sh
   $ANDROID_HOME/platform-tools/adb devices
   $ANDROID_HOME/platform-tools/adb install -r app/build/outputs/apk/release/app-release.apk
   ```

   An `adb install` is not subject to Android 13+ "restricted settings" or to Google's
   developer verification, so the accessibility toggle is not greyed out. If it ever is:
   `adb shell cmd appops set dev.xscrollguard ACCESS_RESTRICTED_SETTINGS allow`.
3. Open **Garde-fou**, allow notifications, then under **Setup** tap "Open accessibility settings"
   and turn on Garde-fou under Accessibility > Installed apps.
4. Set the social budget and its apps (**Social time**), the reels limit and the apps it covers
   (**Reels limit**), the adult-content check
   (**Picture check**, with what passes Reddit's NSFW tag) and each X and Reddit limit
   (**X and Reddit**). A change applies as soon as it is made; a typed value applies on Done or when you leave the field. Defaults: 30 minutes a day of
   social time in Reddit, Instagram and X; 10 minutes of reels a day in all seven apps; 20 screens and 20 minutes per session, 30-minute cooldown, no time windows
   (any time), For You kick-out on.

**Setup > Theme** chooses light (the default, even on a dark phone), dark or the phone's own theme,
for the screens and the block card.

Updates: the same `adb install -r`. Keep Android's Advanced Protection mode off: it revokes
accessibility access from apps that are not assistive tools, and this app does not claim to be one.

### How the rules behave

- The **reels clock** runs only while a reel screen of a covered app is in front with the
  screen on. Messages, search, ordinary videos and posts do not use it. A reel opened from a
  message does. Instagram's Home feed opens on a reel, so it counts from the first swipe.
- It resets at local midnight and survives service restarts and reboots.
- A **higher allowance** starts the next day; a lower one applies at once. 0 means no reels.
  Switching an app off in the reels list takes effect at once.
- The **social clock** runs while the window in front belongs to a chosen app and the screen is on.
  Everything in the app counts, messages included, except Instagram's message screens. A reel in a
  chosen app uses both the social budget and the reels allowance. A gap of more than 15 seconds
  between two readings is not counted.
- **Instagram messages** stay open once the social budget is spent, and do not count at any time.
  On arriving in Instagram with nothing left, Garde-fou taps the messages tab for you. It recognises
  the message list, a conversation, message requests and a new message. The last two come from
  recordings of Instagram 447 and are not seen on the phone, whose version draws the message list
  another way, so requests may still close there. Any other screen reached from them that stays for a
  second, a conversation's details included, is treated like the rest of the app and sent home, so
  the feed can show for about a second after you leave your messages. A reel is still a reel there.
  In every other app, messages close with the rest.
- The social budget resets at local midnight and survives service restarts and reboots. **Raising**
  it or **removing** an app starts the next day; lowering it or adding an app applies at once. 0
  closes the chosen apps.
- A **session** starts when you open the app and ends when you have been away for 10 minutes.
  A shorter break keeps the budget you have used.
- **Screens** count only downward scrolling of a view at least 60% of the screen tall, so
  DMs, settings and horizontal tabs barely count, and scrolling back up is free.
- **Minutes** count foreground time with the screen on.
- When the scroll or time budget is spent, the app goes home and stays closed for the cooldown.
  After the cooldown the next session starts with a full budget. A cooldown of 0 sends you home
  and resets the session immediately.
- Outside the time windows the app is closed; no cooldown starts.
- **If the guard's process ends**, it comes back by itself: after about a second the first time, and
  within two minutes when it keeps ending. A crash in the app's own code is written to the system log
  (`adb logcat`) and shows no Android dialog while the guard is on: closing that dialog would stop the
  service for good. If Android does stop it for good, a notification says that the guard is off: turn
  Garde-fou off and on again under Accessibility.

## Adult-content check

- **Sensitivity:** Relaxed flags exposed genitals and anus only, at a high bar. Balanced (the
  default) adds exposed female breasts and buttocks. Strict lowers the bar and adds covered
  genitals and buttocks. A man on screen with no woman's face raises the bar for the parts the
  model misreads on a bare male chest.
- **Softer in browsers (Strict only):** in every installed browser and the Google app, sites opened
  from a search included, an exposed female breast needs 0.55 instead of 0.40, and a breast,
  buttocks or female genitals read on grey or black-and-white pixels needs 0.65. Grey drawings of
  bare-chested men, common in exercise searches, read as a breast. It costs some painted and
  black-and-white nudes. It rests on a filter the network already applies to searches, such as
  SafeSearch forced by DNS; the app does not check for one. Every other app keeps Strict's own bars.
- **Closer look (Strict only):** a window that looks clean whole is read again as three overlapping
  squares, each shrunk less than half as much. A changed, clean screen then costs four model runs
  instead of one: about 0.14 s instead of 0.03 s on a Pixel 6a. With the screen changing at every
  look, Strict used about 0.6% of its battery an hour.
- **What it misses:** small thumbnails, drawings, text, and much painted nudity. On paintings shown
  full width on a phone, Balanced flags only Modigliani's nude. Strict, with its closer look, also
  flags those by Titian, Giorgione and Manet, but not Goya's or Ingres'; Relaxed flags none. These
  are Strict's bars outside browsers and the Google app. No real explicit photo has been measured.
- **False alarms:** of the neutral pictures in the tests, Strict flags a photograph of a shirtless boxer,
  in which the model reads the man too faintly for the rule about men to apply, and, outside browsers
  and the Google app, a grey muscle drawing.
- **Secure windows** (private tabs, banking apps, protected video) cannot be pictured and are
  skipped.
- **Split screen:** only the half in use is pictured.
- A closed app stays closed for its 10 minutes even if you untick it or switch the check off,
  and across restarts.
- **Labels:** [`TextSignals.kt`](app/src/main/kotlin/dev/xscrollguard/detect/TextSignals.kt) holds
  Reddit's NSFW tag and mature-profile gate and X's French notices as read on the phone. X's English
  wording is not seen on a phone.
- **Posts that pass Reddit's tag** (**Picture check > Reddit's NSFW label**; the rule is in
  [`RedditPosts.kt`](app/src/main/kotlin/dev/xscrollguard/detect/RedditPosts.kt)). A tagged post
  from an allowed subreddit (none to start with; you add them under Picture check) passes in the home feed, on the subreddit's page
  and opened. Any other tagged post passes when it is made of its header, tag, title, flair, text and
  footer, or votes, unless text posts are turned off. A picture, a link, anything new, or room in a
  feed post that no block accounts for closes Reddit; a thumbnail drawn inside the title's own block
  would not be seen. Reddit reads a moving list out of place, so a post made of text blocks that only sit
  wrong closes Reddit once the screen has stood still for 0.6 s; a picture block closes at once.
  A sheet or a notice moving over a page can hide its name while its posts are still read. The name
  read in the last 2 s then stands for a feed post, unless another page's name was read since or Reddit
  left the front. With no name held, and on an opened post, which holds none, the screen is read again
  about 0.6 s later, so there a picture can stay up to about a second before Reddit closes.
  A flung list may also refuse some of the blocks: a feed post without its tag row, an opened post
  that does not read as text, or a home feed post whose sentence cannot be read is read again the
  same way.
  Link posts and the Compact view carry the tag only in the post's sentence, which
  is read for it. In the Compact view Reddit reports a post's text and pictures as one unnamed block,
  so there every tagged post of an unlisted subreddit closes Reddit, text posts too. The mature community dialog does not name its community, so it never closes Reddit,
  for any subreddit; the posts behind it are judged as above. A mature profile's dialog still closes
  Reddit. A tag anywhere else closes Reddit, and the picture check runs everywhere all
  the same. No tagged picture post has been recorded in the home feed, so that case rests on a text
  post there and a picture post on a subreddit's page.
- **Tuning:** the interval, recheck delay, closure length, thread count and model file are in
  `NsfwConfig` ([`NsfwGate.kt`](app/src/main/kotlin/dev/xscrollguard/engine/NsfwGate.kt)). Each
  picture the model reads logs its time: `adb logcat -s XsgPicture`.

## Fixing selectors

The detectors live in one data table,
[`app/src/main/kotlin/dev/xscrollguard/detect/Surfaces.kt`](app/src/main/kotlin/dev/xscrollguard/detect/Surfaces.kt);
the rules that look at a whole layout are in `ReelShapes.kt` beside it.
"Phone" means seen on a Pixel 6a (Android 17, French) with the version named:

| Row | What it matches | Status |
|---|---|---|
| `youtube.shorts` | the Shorts pager `reel_recycler` | phone, YouTube 21.51.370 |
| `instagram.reels` | `clips_viewer_view_pager`, unless its current page has no reel controls | phone, Instagram 460.0.0.45.74 |
| `instagram.home_reels` | the same inside Home's `merged_feed_view_pager`, after a swipe | from Curbox, not seen |
| `facebook.reels` | a full-width list page whose first views lead to a video frame | phone, Facebook 591.1.0 |
| `tiktok.feed` | the full-screen video pager, without the comment box | from Curbox, app not installed |
| `snapchat.spotlight` | the Spotlight container or a video's like button (not stories) | from Curbox, app not installed |
| `x.video_feed` | a node tagged `VideoTab`, without `PostDetail` | phone, X 12.54.3 |
| `reddit.fullscreen_video` | the player's pager `fbp_vertical_pager` | phone, Reddit 2026.50.0 |
| `x.for_you` | the selected tab "Pour vous" or "For you" above the timeline | phone, French only |
| `x.for_you` click target | the tab "Abonnements" or "Following" | phone, French only |

A selector that stops matching lets that feed play without using the allowance. X's and
Reddit's time windows and budgets keep working. **Setup > Diagnostics** lists each row's status.
Sources and licence: [NOTICE.md](NOTICE.md).

### Take a dump

From the app (easiest):

1. Open the screen to check (a reel feed, or X's For You).
2. Pull down the shade and tap **Dump screen in 3 s** on the guard's notification, or press
   **Dump screen in 5 s** under **Setup > Diagnostics** and switch to the app.
3. A card confirms the file. Pull the dumps:

   ```sh
   adb pull /sdcard/Android/data/dev.xscrollguard/files/dumps/
   ```

   A dialog's dump comes with one more file for each other window of the same app that Android lets
the service read, such as the page behind it. Each dump lists the window class, what each string name in the table resolves to on this
   phone (or `<missing>`), and the node tree: class, id, description, text, selected/clickable,
   bounds.

From the Mac, with the debug build only:

```sh
adb shell am broadcast -n dev.xscrollguard/.DumpReceiver
```

Do not use `uiautomator dump` for this: it suspends accessibility services, the guard included,
while it runs.

To find X's own string-resource names (for a locale-independent `AppString`), decode the X APK:

```sh
adb shell pm path com.twitter.android            # base.apk path
adb pull <that path> x.apk
$ANDROID_HOME/build-tools/37.0.0/aapt2 dump resources x.apk | grep -i "string/.*for_you"
```

### Edit the table

1. In the dump, find the node or window class that identifies the surface. Prefer, in order:
   window class (`Predicate.WindowClass`), the app's string resource (`Text.AppString`),
   a framework id like `android:id/list`, an app view id, and literal text last
   (`Text.Literal`, which needs one value per language).
2. Edit the row in `Surfaces.kt`, and set `matchStatus = SelectorStatus.DEVICE_VERIFIED` once
   the dump confirms it.
3. Add or adjust a case in `ReelDetectorTest` or `SurfaceDetectorTest` built from the dump
   (with post text and names removed), run
   `./gradlew testDebugUnitTest`, then rebuild and `adb install -r`.

## Layout

```
app/src/main/kotlin/dev/xscrollguard/
  engine/      ClosureLog (why apps closed, 7 days), DailyClock (daily allowance), Social (the shared
               budget, and Clocks, which runs it beside the reels one), RuleEngine (session clock,
               scroll budget, windows, cooldown), FrontApp (what to look at when no event says so),
               NsfwGate (two flags, closure), ScrollMeter, TimeWindows, Messages, GuardAlert (why the
               guard is off). Plain Kotlin.
  vision/      Detections (model output, thresholds, letterbox). Plain Kotlin.
  detect/      Surfaces (the selector table), ReelShapes, ReelGate, SurfaceDetector,
               TextSignals, RedditPosts (what passes Reddit's tag), ScreenDump. Plain Kotlin.
  ui/          The screens (Jetpack Compose) and the mascot; Wording.kt is plain Kotlin.
  GuardService.kt     accessibility events in, HOME/BACK/click and overlay card out
  ScreenScanner.kt    pictures the app window; NudeDetector.kt runs the model (LiteRT, CPU)
  OverlayCard.kt      TYPE_ACCESSIBILITY_OVERLAY card, plain Views; CardText.kt holds its words
  GuardCheck.kt       status notification, self-check that the guard runs, boot/dump receivers
  SettingsStore.kt    DataStore
  SettingsActivity.kt the one activity that hosts the screens
```

## Not in v1

Overlay hiding of feeds, swipe-eating overlays, statistics, a budget per app or per week, extra
time the same day, and delayed loosening of settings other than the reels and social budgets. Time
windows, session budgets and For You kick-out cover X and Reddit only.

## Licence

Garde-fou is licensed under the GNU Affero General Public License v3.0 or later
([LICENSE](LICENSE)). Parts taken from GPL-3.0 projects, and the bundled AGPL-3.0 picture model,
keep their notices and terms: see [NOTICE.md](NOTICE.md) and [LICENSES/](LICENSES/).

## Maintainer notes

This public repository starts from a single commit. The development history lives in the
maintainer's private clone and is not published. To publish a later change, apply it there as a
new commit on top of this one: copy the changed files into a fresh clone of this repository, commit
with the public author identity, and push that clone. Never push the private history.
