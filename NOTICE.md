# Third-party code and data

Some parts of this repository come from GPL-3.0 projects, and the bundled picture model is
AGPL-3.0. The licence texts are [LICENSES/GPL-3.0.txt](LICENSES/GPL-3.0.txt) and
[LICENSES/AGPL-3.0.txt](LICENSES/AGPL-3.0.txt). Passing a build of this app to anyone else means
distributing it under those licences, with its source.

| Here | From | Change |
|---|---|---|
| `app/src/main/kotlin/dev/xscrollguard/detect/ReelShapes.kt` (except `xForYou`), and the rows in `Surfaces.kt` that use it | [Curbox](https://github.com/nethical6/curbox) `app/src/main/java/neth/iecal/curbox/hardcoded/ReelAppConfig.kt`, commit `aadf3ee09e21a8716911ea3a990ff371987ed58d`, GPL-3.0 | Rewritten from Curbox's script language into Kotlin; detection only; no Snapchat stories; the Facebook walk skips empty layers |
| `instagram.home_reels` swipe rule in `ReelGate.kt` | Curbox `blockers/ReelBlocker.kt`, same commit | Rewritten; applies to counting as well as blocking |
| `x.video_feed` row in `Surfaces.kt` | [shorts-braker](https://github.com/wangxuerui2003/shorts-braker) `app/src/main/assets/rules/com.twitter.android.json`, commit `bf1f6252f472eb49836541e50285eda1ac87fd2f`, GPL-3.0 | Tag and exclusion only; its pager condition is not ported |
| `vision/Detections.kt`, `vision/Tiles.kt`, `NudeDetector.kt`, `ScreenScanner.kt` | [NoXXX](https://github.com/Benbone21/NoXXX) `app/src/main/java/com/noxxx/guard/vision/`, commit `fdb1f105fd4d0e66f1378eacd2642a450ca672e4`, GPL-3.0 | Decoder, per-class thresholds, the male-chest rule and Strict's closer look over window-wide squares kept; no half-width tiles or drawing model; one app window only; unchanged pictures skipped; nothing archived; in browsers and the Google app Strict has this project's own higher breast bar and grey-pixel rule |
| `app/src/main/assets/nudenet_320n_f16.tflite` | [NudeNet](https://github.com/notAI-tech/NudeNet) 3.4 320n by notAI-tech, AGPL-3.0, as converted to float16 TFLite by [Focus Fence](https://github.com/flyboy-byte/focusfence) `tools/convert_nudenet_model.py`, commit `6052754344d2b5d0f67a414e50125d70be938325` | Unchanged; SHA-256 `a2f3db7ca3bd5223ecebbf31742598a3be4a3b1ebab375512f872c7249d04195` |
| `app/src/test/resources/trees/x/`, `trees/facebook/`, except the `phone_*` files | shorts-braker `app/src/test/resources/trees/`, same commit | Unchanged |
| `requests.txt`, `new_message.txt` and `profile.txt` in `app/src/test/resources/trees/instagram/` | [taktik-bot](https://github.com/masterFuf/taktik-bot) `tests/unit/social_media/instagram/fixtures/`, commit `88e906c7dc73be895c411e0d4622b0f5ac330266`, GPL-3.0 | Rewritten in the app's dump format, every word replaced by `…` |
| `app/src/test/resources/model/drawing-ecorche.*` | "Male ecorche figure" by J. Tinney, [Wellcome Collection](https://wellcomecollection.org/works/bgg6u2wa), [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) | The model's readings of it on a white phone window |
