# Build and update Spotter

## Tools

JDK 21 and Android SDK with `platforms;android-37.2` and `build-tools;37.0.0`. Put the SDK path in `local.properties` as `sdk.dir=...`.

```
./gradlew :app:testDebugUnitTest     # content, logic and screen tests; pictures go to build/shots
./gradlew :app:assembleRelease       # signed APK when the signing folder is present
./gradlew :watch:assembleRelease     # small heart rate app for a Wear OS watch
./gradlew :app:assembleRelease -Pemulator   # x86_64 build for a virtual phone, see below
```

## Signing key

Every update must be signed with the same key, or Android refuses to install it over the old version and the data would be lost.

The key is **not** in this repository. Put these two files in `signing/`:

- `spotter.jks`
- `keystore.properties`

The owner has them in `spotter-signing-key.zip`.

## Release a new version

1. Raise `versionCode` by 1 and change `versionName` in `app/build.gradle.kts`.
2. When the database changes, raise the version in `data/Db.kt` and add a migration. Never use destructive migration.
3. Run the tests, build the release APK, and install it over the old one.

## 3D content

All content is in the repository. To build it again you need Blender as a Python module (`bpy`), Node with Playwright, the Filament tools (`matc`, `cmgen`) and `astcenc`. `$W` is a work folder.

```
export SPOTTER_WORK=$W
python tools/animation/make.py                 # machines, movements, sounds list, catalog -> $W/kitout
python tools/person/body.py                    # head and skin (needs private photos, not in this repository)
python tools/person/drape.py learn             # rule for the folds of the clothes
python tools/person/dress.py                   # character file
python tools/look/gym.py bake                  # room and light
python tools/look/assets.py $W $W/npm          # writes app/src/main/assets
node   tools/look/thumbs.js $W/th 0 1          # still pictures
python tools/look/pack_thumbs.py $W/th app/src/main/assets/thumbs
python tools/muscles/figure.py $W              # needs isa.zip and elements.txt from BodyParts3D in $W/anat
python tools/muscles/pack.py $W app/src/main/assets/muscles
python tools/sound/make.py                     # needs the recordings listed in the script
```

`tools/look/preview` draws pictures on the computer with the same engine, materials and light as the app.

## Virtual phone

A virtual phone cannot read ASTC pictures. `python tools/look/emulator_textures.py app/src/main/assets/stage/tex build/emulator-assets/stage/tex` writes simple copies that are only used with `-Pemulator`. That build also talks to `http://127.0.0.1:8787` instead of DeepSeek, so the coach can be tested with a pretend server (`adb reverse tcp:8787 tcp:8787`).

## Watch app

`watch/` is a small app for Wear OS watches. It reads the heart sensor and shares the value with the standard Bluetooth Heart Rate service. Install it with `adb install` over Wi-Fi debugging.
