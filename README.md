# Winston for Android

<img src="https://locafe.app/assets/winston.png" alt="Winston icon" width="104" height="104">

A native Android Reddit client written in Kotlin and Jetpack Compose, built for phones, tablets and foldables.

This is an Android port of [Winston](https://github.com/lo-cafe-ltda/winston), the open-source iOS Reddit client by [lo.cafe](https://locafe.app/). The iOS app was written in Swift and SwiftUI; this fork replaces it with a from-scratch Android implementation of the same app: the same screens, settings, themes and "bring your own API key" model.

## Features

- Home, Popular, All, Saved, subreddit and custom feeds, with sorting, search inside a feed, flair and custom filters, compact or card layouts, and a grid on wide screens.
- Posts with threaded comments: collapsing, "load more", "continue this thread", comment sorting, a comment skipper, and swipe actions on posts and comments.
- Replies and edits with locally saved drafts, votes, saves, hiding, the Posts Box (posts kept for later), sharing and opening links in custom tabs.
- Images, galleries, GIFs, Reddit-hosted video (HLS/DASH), YouTube and Streamable, with a zoomable lightbox and a full-screen video player.
- Inbox, user profiles, search for subreddits, users and posts, and subreddit info with rules.
- Multiple accounts, an app lock, and Winston's theme system.

## Foldables and large screens

Winston adapts to the window it has, not to a device list:

- **Two panes.** On wide windows (840dp and up, or any window split by a fold) the app shows a list and the page you opened side by side, for example a feed on the left and the post on the right. On a foldable the split sits exactly on the hinge, so nothing is drawn on the crease.
- **Navigation.** A navigation rail replaces the bottom bar on medium and wide windows.
- **Fold and unfold without losing your place.** The activity is not recreated when the device folds, unfolds or rotates. Scroll positions, open posts and drafts carry over between the outer and inner screens.
- **Tabletop posture.** Half-open with the fold horizontal, posts put their media above the fold and the comments below it, and the image and video viewers put their controls on the lower half.
- **Book posture.** Half-open with the fold vertical, the two panes follow the fold.
- **Sheets and messages beside the fold.** On an unfolded device the reply composer, the account switcher and snackbars open on the page's side of the fold instead of straddling it.

Settings → Foldables & large screens controls when two panes are used, the feed layout, whether to avoid the hinge, and the tabletop layouts.

There is no device-specific code: the hinge and postures come from Jetpack WindowManager, which Samsung Galaxy Z Fold, Pixel Fold and other foldables implement. Day-to-day testing used the Pixel 9 Pro Fold emulator.

## Requirements

- Android 8.0 (API 26) or newer.
- To build: JDK 17 and the Android SDK with platform 35.

## Building

```sh
./gradlew :app:assembleDebug            # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:installDebug             # build and install on a connected device or emulator
```

Debug builds use the application id `lo.cafe.winston.debug`, so they can sit next to a release build. Release builds (`./gradlew :app:assembleRelease`) are minified with R8. They're signed with the key described in a `release-signing.properties` file in the project root (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`), or with the debug key when that file is missing. Keystores and `release-signing.properties` are ignored by git.

Prebuilt APKs are on the [releases page](https://github.com/FuadPoroshtica/winston-android/releases).

## Signing in with your own Reddit API key

Like the iOS app, Winston uses your own Reddit API app, so requests count against your quota and not a shared one.

1. Open [reddit.com/prefs/apps](https://www.reddit.com/prefs/apps) and create an app.
2. Choose **installed app**, and set the redirect URI to `winstonapp://auth-success`.
3. Copy the app id (shown under the app's name) into Winston's onboarding, or Settings → Credentials, then sign in.

A **web app** works too: also paste its secret. An app you already have works as well: set its redirect URI to `winstonapp://auth-success`. Reddit currently refuses to create new API apps for many accounts ("Max clients have been reached"), so an existing app may be your only option.

## Running without a Reddit account

Reddit no longer serves its JSON to anonymous clients. For development there is a small mock of Reddit's API in `tools/mock-reddit` that serves realistic, deterministic data: feeds with every media type, comment threads, an inbox, profiles and subreddits. It needs Python 3.9+ and ffmpeg 6+.

```sh
tools/mock-reddit/make_media.sh                    # once: sample images and videos
python3 tools/mock-reddit/server.py                # serves http://127.0.0.1:8765
adb reverse tcp:8765 tcp:8765
adb shell am start -n lo.cafe.winston.debug/lo.cafe.winston.MainActivity \
  --es mockServer http://127.0.0.1:8765 --ez mockAccount true
```

The `mockServer` and `mockAccount` launch extras only work in debug builds. The choice is remembered: pass `--es mockServer off` to go back to reddit.com. Without `mockAccount`, sign in through the normal flow with any app id; the mock approves it.

## Project layout

```
app/src/main/java/lo/cafe/winston/
  data/        Reddit API client, OAuth, models, settings, themes, Room cache
  ui/adaptive/ window size classes, hinge and posture handling, pane splitting
  ui/nav/      per-tab back stacks and the one- or two-pane navigation host
  ui/feed, ui/post, ui/media, ui/inbox, ui/user, ui/search, ui/subreddit,
  ui/subreddits, ui/postsbox, ui/settings, ui/onboarding, ui/account
tools/mock-reddit/  mock Reddit server for development
```

## License and credits

Winston is licensed under [GPL-3.0](LICENSE.md), and so is this port. The original app, its design, theme format and artwork are by [lo.cafe](https://locafe.app/) and the [Winston contributors](https://github.com/lo-cafe-ltda/winston/graphs/contributors).
