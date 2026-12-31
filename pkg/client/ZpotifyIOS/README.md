# Zpotify iOS

Install Xcode from the Mac App Store (or Apple Developer downloads) and install XcodeGen. Select the full Xcode installation, or set `DEVELOPER_DIR` to `/Applications/Xcode.app/Contents/Developer`.

From this directory, generate the project and open it:

```sh
xcodegen generate
open ZpotifyIOS.xcodeproj
```

`ZpotifyIOS.xcodeproj` is gitignored and left on disk for immediate opening; run `xcodegen generate` after pulling or adding Swift files.

Select a signing team for a device build. To build for a simulator with full Xcode installed:

```sh
xcodebuild -scheme ZpotifyIOS -destination 'platform=iOS Simulator,name=iPhone 17' build
```

Run the Core package tests with `cd ZpotifyCore && swift test`. Telegram sign-in requires a registered iOS callback and matching server configuration.
