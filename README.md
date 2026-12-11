# Passport

A travel passport for the Light Phone III. Stamp it in each city you visit, and turn a stamp over to keep one photo, one handwritten line and ten seconds of sound from that place.

<p align="center">
  <img src="screenshots/page.png" width="240" alt="A passport page with five city stamps">
  <img src="screenshots/back.png" width="240" alt="The back of a stamp, its MEMO tab">
</p>

- **STAMP** reads your location once (the phone's own fix, never the dashboard's default location) and stamps the nearest city of 15,000 people or more, with the date. Each stamp has its own shape and worn ink. Six stamps to a page; swipe between pages.
- **The back of a stamp** has three tabs: **PHOTO** (one picture, dithered to black and white, shown full size), **NOTE** (one line written with your finger) and **MEMO** (ten seconds of sound recorded there).
- **EXPORT** saves the page as a PNG in the `passport/` folder of the Tool Manager.
- The volume keys set the media volume while the tool is open, not the ringer.

## Privacy

No account, no tracking, no analytics, no ads and no network access. Your stamps, photos and recordings stay on the phone. Permissions: location (to find the city; precise, because LightOS only gives live fixes to tools that hold precise location), photos and microphone (both optional, for the back of a stamp).

## Credits and licences

City names and positions from [GeoNames](https://www.geonames.org) (cities with 15,000+ people), CC BY 4.0; the licence notice is in `tool/src/main/assets/`. The code is MIT, see `LICENSE`.

## Build

This repo holds only the `tool/` module. Copy it into a checkout of [light-sdk](https://github.com/lightphone/light-sdk), replacing its `tool/`, then:

```sh
./gradlew :tool:testDebugUnitTest :tool:assembleRelease
```
