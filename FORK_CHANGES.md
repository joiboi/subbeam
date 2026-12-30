# What this fork changes

This is a fork of [mustafakmal/subbeam](https://github.com/mustafakmal/subbeam) by Mustafa Akmal, starting from
commit `b4f26c4`. The changes are on the `netflix-follow` branch. The license is still Apache 2.0 (see `LICENSE`).
Please report problems with these features here, not to the original project.

## AI was used

The changes in this fork were written with AI. Claude Code, by Anthropic, wrote the code, the tests and this page.
joiboi chose the features and tried them on real TVs. The original SubBeam is Mustafa Akmal's work, and this note
says nothing about how that was made. No other person has reviewed the changed code, so read it before you rely on it.

## New features

| Feature | What it does |
|---|---|
| Search without an account | Finds titles with Stremio's public title search and loads files from its public OpenSubtitles add-on. No API key or login. |
| Episode picker | Pick season and episode from a list, on the TV and on the phone page. |
| More languages | Simplified and Traditional Chinese are separate. If a language has no file, SubBeam names the ones that do. |
| Phones stay logged in | Each phone enters the code once. The TV keeps only a hash of the phone's key. |
| Next and Previous episode | Loads the matching file in the same language and keeps the sync shift within a show. |
| Auto next episode | Loads the next file when an episode ends, or when you go to the next one inside Netflix's player. |
| Get show from Netflix | Fills the search box with the title Netflix listed last. − and + correct the episode. |
| Follow Netflix by itself | Loads a new file when the title in that list changes. Can be switched off. |
| Subtitle height | Click a drawn TV screen to place the line, from 3 to 80 percent from the bottom. |
| Page with four tabs | Now, Find, Sync and Look. Tabs sit at the bottom on phones and at the left on tablets and computers. Wide screens get a second panel. |
| Tap to sync | The Sync tab lists all lines of the file. Tap the line you hear and the timing is set, up to 60 seconds either way. |
| Your shows | Lists the shows you used. Pick one, then an episode, and the best file loads. |
| Show picture | The drawn TV screen shows a picture of the show behind the subtitle. |

## Fixes

- A phone connection that sends nothing no longer crashes the app.
- Status checks no longer use up the search limit. Before, searches were blocked after a few seconds.
- The TV shows when the phone remote runs, with its address and code.
- OK on the TV remote opens the marked title in the search results.
- Codes such as `&lrm;`, `&amp;` and `{\an8}` no longer show up in the subtitle text. A file that was loaded before this
  fix must be loaded once more.

## How it knows what Netflix plays

Netflix gives other apps the playback time, but no title. SubBeam uses three clues:

1. **End of an episode** (`EpisodeWatcher`): the file was played to near its end, then playback starts at zero.
2. **Switch inside the player** (`EpisodeSkipWatcher`): playback stops and starts from zero within a few seconds.
   A resumed episode jumps back to its old place instead.
3. **Android TV's Watch Next row** (`NetflixWatchList`, `NetflixFollower`): Netflix writes title, season and
   episode there, but only after a playback stops.

### Extra permission

Reading the Watch Next row needs a permission that SubBeam does not ask for on screen. Grant it once over ADB:

```
adb shell pm grant tv.subtitleoverlay android.permission.READ_TV_LISTINGS
```

Everything else works without it.

## Limits

- Subtitles come from OpenSubtitles, not from Netflix. They may need a sync shift.
- After a switch inside the player, SubBeam always assumes the next episode.
- A different show may need to be left and opened again before Netflix lists it.
- Netflix does not fill the Watch Next row on every TV. On the Sony Bravia below it never did, so the page offers the
  last show instead.
- The show picture is one still per show, not the live scene. The browser loads it from `images.metahub.space`, as it
  does for the pictures in the search results.
- Search depends on public servers run by others. They can change or stop.
- `openSubtitlesConnected()` now always says yes. The old login code is still there, but search does not use it.

## What was tested

- Unit tests for the rules above: `EpisodeFollowTest`, `EpisodeSkipWatcherTest`, `NetflixFollowerTest`,
  `NetflixWatchListTest`, `SubtitleLinesTest`, `SrtParserTest`.
- The page with four tabs: against a fake TV at phone, tablet and computer sizes. It is installed on the Sony Bravia.
- On a Chromecast with Google TV 4K (Android 14, Netflix 13.2.5): search, episode buttons, auto next at the end
  of an episode, and reading the Watch Next row.
- On a Sony Bravia (Android 9): search, download and the phone page.
- **Not yet confirmed with real Netflix playback:** the switch inside the player, "Follow Netflix by itself", and
  subtitles over Netflix on the Sony.

## Files changed

All under `android/app/`:

| File | Change |
|---|---|
| `src/main/java/tv/subtitleoverlay/OpenSubtitlesClient.kt` | New search and download |
| `src/main/java/tv/subtitleoverlay/SubtitleOverlayService.kt` | Episode steps, following Netflix, height range, sync to a line |
| `src/main/java/tv/subtitleoverlay/PhoneRemoteServer.kt` | New requests, saved phones, crash and limit fixes |
| `src/main/java/tv/subtitleoverlay/MainActivity.kt` | Episode picker, episode buttons, remote status |
| `src/main/assets/phone_remote.html` | New page: four tabs, tap to sync, show picture |
| `src/main/java/tv/subtitleoverlay/SrtParser.kt` | Cleans codes out of the text |
| `src/main/AndroidManifest.xml` | `READ_TV_LISTINGS` permission |
| `build.gradle.kts` | JUnit for tests |
| `EpisodeFollow.kt`, `NetflixWatchList.kt`, `PairedPhones.kt`, `SubtitleLines.kt` | New, in the same Java folder |
| `src/test/java/tv/subtitleoverlay/` | New tests |
