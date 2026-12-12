# Szózsák

Szózsák is a daily Hungarian word game. Everyone gets the same five-letter word each day and six guesses to find it. Green marks a letter in the right place, yellow a letter in the word but elsewhere, and grey a letter not in the word. Players can also start a multiplayer match, share its code, and race each other on a word of their own.

A letter here is a Hungarian letter, so `sz`, `gy` or `dzs` counts as one, and a doubled one such as `ssz` counts as two. The keyboard types single characters. Space joins the last two tiles into one letter (`s` + `z` gives `sz`), and joins two equal letters into a doubled one (`sz` + `sz` gives `ssz`).

The game runs in three places, all backed by the same server:

- **Discord**, as an Activity inside a voice or text channel.
- **The website**, at https://szozsak.deaths-coffer.com.
- **The Android app**, a native app that takes guesses from the phone's own keyboard.

The server owns the word list, picks the daily word, and scores every guess. The clients never see the answer before the game ends.

## Repository layout

| Path | What it is |
| --- | --- |
| `backend/` | The game server: Spring Boot on Java 25, with PostgreSQL. Words, the daily puzzle, scoring, matches, accounts and sign-in. |
| `activity/` | The web client: Vite and TypeScript, no framework. The same build is the Discord Activity and the website. |
| `android/` | The Android app: Kotlin and Jetpack Compose. |
| `shared/test-vectors.json` | Tokenizer and scoring cases that the Java, TypeScript and Python tests all read, so the three cannot drift apart. |
| `tools/wordlist/` | Builds `data/answers.tsv`, the pool of answer words, from the Hunspell dictionary and word frequencies. |
| `data/` | The answer pool and the sources and licenses of the word data. |
| `deploy/` | The server's Docker Compose setup, its nginx config, and the deploy scripts. |

## Running it locally

### Backend

You need a JDK (Gradle fetches Java 25 if it is missing) and Docker. In development the server starts its own PostgreSQL container from `backend/compose.yaml`.

```sh
cd backend
./gradlew bootRun
```

The server listens on http://localhost:8080. It starts with no words. Import the answer pool through the admin API, with any admin key you set:

```sh
SZOZSAK_ADMIN_KEY=dev ./gradlew bootRun
curl -X POST -H "X-Admin-Key: dev" -H "Content-Type: text/plain" \
  --data-binary @../data/answers.tsv http://localhost:8080/api/admin/words/import
```

Guesses are checked against the Hunspell dictionary in `backend/src/main/resources/hunspell/`, so any real Hungarian word is a valid guess, not only the answers.

### Web client

```sh
cd activity
npm ci
npx vite
```

Open http://localhost:5173/preview.html. The preview runs the real screens against an in-memory server, so it needs no backend. Add `?mode=` to open a screen directly: `daily`, `match`, `spectate`, `history`, `leaderboard`, `account` or `invite`. The top of `src/preview.ts` lists every option.

### Android app

You need the Android SDK. Point Gradle at it in `android/local.properties`, which git ignores:

```properties
sdk.dir=C:/Users/you/AppData/Local/Android/Sdk
```

```sh
cd android
./gradlew installDebug
```

The debug build installs as `com.deathscoffer.szozsak.dev`, beside the released app, and talks to the live server. Provider sign-ins (Google, Facebook, Discord) work only in release builds signed with the release key, since the providers and the site's `assetlinks.json` know only that key. Username-and-password and guest play work everywhere.

## Tests

| Part | Command | Notes |
| --- | --- | --- |
| Backend | `cd backend && ./gradlew test` | Needs Docker. The tests start PostgreSQL with Testcontainers and fake the sign-in providers. |
| Web client | `cd activity && npm test && npx tsc --noEmit` | |
| Android | `cd android && ./gradlew testDebugUnitTest` | JVM tests of the game logic and the parsers. |
| Android gestures | `cd android && ./gradlew connectedDebugAndroidTest` | Needs a connected phone or a running emulator. CI does not run these. |
| Word tools | `python -I tools/wordlist/test_hungarian.py` | |

## Configuration

The backend reads its settings from the environment. On the server they live in `deploy/.env`. `deploy/.env.example` lists them:

| Variable | Purpose |
| --- | --- |
| `POSTGRES_PASSWORD` | The database password. |
| `SZOZSAK_ADMIN_KEY` | Unlocks the admin API (`/api/admin/...`) through the `X-Admin-Key` header. Blank turns the admin API off. |
| `DISCORD_CLIENT_ID`, `DISCORD_CLIENT_SECRET` | The Discord application, for the Activity and for signing in with Discord. |
| `DISCORD_BOT_TOKEN` | The same application's bot. It posts each finished daily game, without its letters, to the channel it was played in. The bot must be in the server, with permission to view the channel, send messages and attach files. Blank turns this off. |
| `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET` | Signing in with Google. The Android app asks Google Play services for an ID token issued for this same client ID. |
| `FACEBOOK_APP_ID`, `FACEBOOK_APP_SECRET` | Signing in with Facebook. |
| `AUTH_REDIRECT_URIS` | The addresses the providers may send players back to. Defaults to the site's root. |
| `SZOZSAK_CONTACT` | The contact shown on the terms and privacy pages. Blank hides it. |

A login with a blank client ID is simply not offered.

## Deployment and releases

Everything ships from `main`:

- **`deploy.yml`** runs on every push to `main`. It runs the backend and web tests, builds both Docker images, pushes them to the Nexus registry, deploys them to the server over SSH, and checks the public health endpoint. `deploy/deploy.sh` is the manual fallback, which builds on the server itself.
- **`android.yml`** runs when `android/` changes on `main`. It runs the unit tests, builds the signed APK and the Play bundle, and publishes both as the latest GitHub release: `szozsak.apk`, which the website links to, and `szozsak.aab`, the bundle to upload to Google Play. Release signing reads the keystore from the `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` and `ANDROID_KEY_PASSWORD` secrets. `android/create-keystore.sh` creates the key and sets those secrets.
- **`ci.yml`** runs the same tests on every other branch and on pull requests.

The Android app keeps the ID `com.deathscoffer.szozsak` and the release key, so every release installs as an update over the last one. The site's `/.well-known/assetlinks.json` names that key. This is what lets invite links and provider sign-ins open the app.

## Data and licenses

The Hungarian Hunspell dictionary is Magyar Ispell, licensed MPLv2 or LGPLv3+. The word frequencies in `data/answers.tsv` come from wordfreq and are licensed CC BY-SA 4.0. `data/SOURCES.md` has the details.
