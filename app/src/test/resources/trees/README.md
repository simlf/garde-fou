# Layout fixtures

Two line formats, one node per line:

- `class id left,top,right,bottom WxH flags`, one space of indent per level.
- The app's own screen dump: `class id=… | desc="…" | text="…" | flags | [left,top][right,bottom]`,
  two spaces of indent per level.

Phone readings, in the app's dump format, from a Pixel 6a with post text, names and handles
replaced by `…`: every `phone_*` file, all of `youtube/` and `reddit/`, and `instagram/home.txt`.

The other files in `x/` and `facebook/` are real layout dumps, copied unchanged from
[shorts-braker](https://github.com/wangxuerui2003/shorts-braker) at commit
`bf1f6252f472eb49836541e50285eda1ac87fd2f` (`app/src/test/resources/trees/`, GPL-3.0).

`instagram/requests.txt`, `instagram/new_message.txt` and `instagram/profile.txt` are recordings of
Instagram 447 in French (`ig447_fr_dm_requests_folder.xml`, `ig447_fr_dm_new_message_picker.xml` and
`ig447_fr_profile_under_conversation.xml`) from [taktik-bot](https://github.com/masterFuf/taktik-bot)
at commit `88e906c7dc73be895c411e0d4622b0f5ac330266`
(`tests/unit/social_media/instagram/fixtures/`, GPL-3.0). They are rewritten in the app's dump format
with every word replaced by `…`.

The other files in `instagram/`, and all of `tiktok/` and `snapchat/`, are **not** phone readings.
They are written by hand from the view ids Curbox's detectors look for, so they prove the port
follows Curbox, not that the apps still look like this.
