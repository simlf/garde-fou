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

The other files in `instagram/`, and all of `tiktok/` and `snapchat/`, are **not** phone readings.
They are written by hand from the view ids Curbox's detectors look for, so they prove the port
follows Curbox, not that the apps still look like this.
