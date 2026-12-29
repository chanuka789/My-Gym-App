# Build and update Spotter

## Tools

JDK 21 and Android SDK with `platforms;android-37.2` and `build-tools;37.0.0`. Put the SDK path in `local.properties` as `sdk.dir=...`.

```
./gradlew :app:testDebugUnitTest     # content, logic and screen tests; pictures go to build/shots
./gradlew :app:assembleRelease       # signed APK when the signing folder is present
./gradlew :app:assembleDebug -Pemulator   # small x86_64 build for an emulator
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

## Machines and exercises

`tools/animation/make.py` builds `machines/`, `clips/`, `floor.glb` and `catalog.json`. Copy the result into `app/src/main/assets`. See `tools/animation/README.md`.
