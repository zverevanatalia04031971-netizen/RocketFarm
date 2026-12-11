# RocketFarm 1.2

Android browser project. Build the debug APK with `gradle assembleDebug` (or run the included GitHub Actions workflow).

## Changes in 1.2
- Replaced default Android button styling with compact rounded controls.
- Improved WebView settings for normal browsing, zoom, caching, and safer content handling.
- Added main-frame HTTP error feedback and WebView renderer-crash recovery.
- Added Activity pause/resume handling for WebViews.
- Added bounds checking when closing tabs and reduced the tab limit to six to limit memory use.
- Fixed the Yandex search form parameter on the local start page.

## Notes
- Websites are rendered by Android System WebView installed on the device. Keep Android System WebView / Chrome updated.
- The private mode is best-effort: it disables cookies and avoids saving browser history, but it is not an anonymity tool and does not provide a separate isolated WebView profile.
- APK size depends on Android build tools, ABI splits, and packaged dependencies. The project does not add dummy files to force an arbitrary size.
- A successful CI build is not a substitute for testing on the target tablet.
