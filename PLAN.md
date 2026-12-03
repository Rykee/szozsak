# Szózsák plan

## Goal

Szózsák is a daily Hungarian five-letter word game played inside Discord. A separate Spring Boot service owns the word list, picks the daily word, and scores every guess. The Discord client only renders the game and never sees the answer before the game ends.

## What changes

This repository starts empty. The plan builds these parts:

```
Discord client (Activity iframe)  --HTTPS via Discord proxy-->  Spring Boot game service  -->  PostgreSQL
  activity/  Vite + TypeScript                                    backend/  Java 21+, Gradle
```

- `backend/` is the Spring Boot service. It handles the word admin API, daily puzzle selection, guess scoring, the attempt limit, and the Discord OAuth2 token exchange.
- `activity/` is a Discord Activity. It is a web page that Discord shows in an iframe, with the tile grid and the on-screen keyboard.
- `shared/test-vectors.json` holds the tokenizer and scoring cases. The Java tests and the TypeScript tests both read this one file, so the two tokenizers cannot drift apart.

The split is viable. The answer must stay on a server the player cannot inspect, so a separate service is required for any client.

## Decisions taken, with the reason

1. **The client is a Discord Activity, not a chat bot.** You asked for the same UI. A bot can only post messages, images, and at most 25 buttons per message. That is too few for 44 Hungarian letters, and it cannot show an interactive grid. An Activity is a real web page inside Discord, so the grid, the keyboard, and the flip animation all work. The fallback is a slash-command bot that renders the grid as a PNG. The backend is the same in both cases. Only PR 7 and PR 8 would change.
2. **The look is our own.** The 5×6 grid, the on-screen keyboard, and green, yellow, and grey feedback are the common format of this game genre. Szózsák uses its own palette shades, typography, and name. It does not copy Wordle's exact visual design.
3. **The Spring Boot service also does the OAuth2 token exchange.** An Activity needs a server that holds the client secret and exchanges the authorization code. The game service is that server, so the system has two deployables, not three.
4. **The service derives the Discord user ID from a verified token. The client never sends it.** Your spec puts the user ID in the attempt request. That is safe only when the caller is a trusted server. With an Activity, the browser is the caller. Anyone could send another person's ID and use up their six attempts. The service resolves `Authorization: Bearer <discord token>` through Discord's `GET /users/@me` and caches the result. If you choose the bot fallback, the bot authenticates with a service key and passes `X-Discord-User-Id`, and your original design holds.
5. **The endpoint that returns today's word is admin-only.** A public endpoint would give away the answer. Players get the answer in their game state after they win or use all six attempts.
6. **Guesses arrive as a letter array, not a string.** The client sends `["a","sz","sz","o","ny"]`, exactly the tiles the player saw. This removes tokenizer ambiguity at the API boundary.
7. **Words are stored with their letters, and an admin can force a split with `|`.** The prototype showed that greedy digraph matching is wrong for compounds:

   | Input | Greedy result | Correct |
   |---|---|---|
   | `pácsó` | `p á cs ó` (4) | `pác\|só` gives `p á c s ó` (5) |
   | `házsor` | `h á zs o r` (5) | `ház\|sor` gives `h á z s o r` (6) |
   | `vadzab` | `v a dz a b` (5) | `vad\|zab` gives `v a d z a b` (6) |

   Greedy matching would drop `pácsó` from the five-letter pool and wrongly admit `házsor` and `vadzab`. The admin API takes an optional `|` split. The import tool writes the token list for human review.
8. **Game status is derived, not stored.** The service computes WON, LOST, or IN_PROGRESS from the attempt rows, so the database has no status column that can disagree with them.
9. **Daily selection is lazy and idempotent.** The first request of a Budapest calendar day runs `INSERT ... ON CONFLICT (puzzle_date) DO NOTHING` and then reads the row. Two concurrent first requests get the same word. A crash leaves no partial state. No scheduler is needed.

## Decisions for you

These are product calls. No prototype can settle them. Each has a default, so work can start without them.

- **Guess dictionary.** Default: a guess must be a known Hungarian word, as in the original game. This needs a word list. Candidates are the Hunspell `hu_HU` dictionary (MPL/LGPL/GPL tri-license) expanded to full forms, or a frequency list. The alternative is to accept any five valid letters, which allows guesses like `aaaaa`. Only PR 5 and PR 6 change.
- **Inflected forms.** Default: lemmas only in the answer pool, but inflected forms such as `házak` are accepted as guesses.
- **Time zone.** Default: `Europe/Budapest`, with a new puzzle at local midnight.
- **Sharing results to the channel.** Default: deferred to PR 10.

## Domain model

All business logic is pure Java with no Spring imports. Spring is a thin layer around it.

```java
enum Letter { A("a"), AA("á"), B("b"), C("c"), CS("cs"), D("d"), DZ("dz"), DZS("dzs"), /* ... 44 total */ ZS("zs"); }
record Word(List<Letter> letters)            // invariant: exactly 5 letters
enum Mark { GREEN, YELLOW, GREY }
record Feedback(List<Mark> marks)            // 5 marks
record DiscordUserId(long snowflake)
record PuzzleNumber(int value)               // days since launch, starting at 1

final class Tokenizer { static List<Letter> tokenize(String raw); }   // throws on non-Hungarian input
final class Scorer    { static Feedback score(Word answer, Word guess); }
record Game(Word answer, List<Attempt> attempts) {
    Status status();                         // derived: WON, LOST, IN_PROGRESS
    Attempt play(Word guess);                // throws GameOver
}
```

The Hungarian alphabet has 44 letters: a á b c cs d dz dzs e é f g gy h i í j k l ly m n ny o ó ö ő p q r s sz t ty u ú ü ű v w x y z zs.

**Tokenizer rules.** These were verified in the prototype.
- Lowercase the input and normalize it to Unicode NFC. Map the look-alikes `õ` and `ô` to `ő`, and `ũ` and `û` to `ű`.
- Read doubled digraphs as two letters: `ccs` gives `cs cs`, `ssz` gives `sz sz`, `ggy` gives `gy gy`, `ddz` gives `dz dz`, and `ddzs` gives `dzs dzs`.
- Otherwise match the longest letter first, so `dzs` wins over `dz`, and `dz` wins over `d`.
- `|` forces a split and is not a letter.

**Scoring rule.** The scorer makes two passes. Pass one marks every exact position match GREEN and counts the answer letters that are left over. Pass two goes left to right over the remaining positions. A guess letter is YELLOW if an unmatched copy of it is left in the answer, and that copy is then used up. Otherwise the letter is GREY. GREEN must run first. A single left-to-right pass would wrongly mark the first `a` of `aorta` as YELLOW.

Verified prototype output:

| Answer | Guess | Result | Why |
|---|---|---|---|
| darab | harap | GREY GREEN GREEN GREEN GREY | Both `a` positions match, so both are GREEN. This example does not test the duplicate rule. |
| torna | aorta | GREY GREEN GREEN YELLOW GREEN | The only `a` is already GREEN at the end, so the first `a` is GREY. |
| torna | kapta | GREY GREY GREY YELLOW GREEN | Same rule. |
| darab | alapa | YELLOW GREY YELLOW GREY GREY | The answer has two `a`s, so two guess `a`s are YELLOW and the third is GREY. |
| kosár | hosszú | GREY GREEN GREY GREY GREY | `sz` is a different letter from `s`. |

The throwaway prototype is at `C:\Users\Mark\AppData\Local\Temp\claude\19944951af425b87\fe70c1c5-0811-425d-86bd-2bfe5c742352\scratchpad\Proto.java`. PR 1 moves these cases into `shared/test-vectors.json`.

## Data model

```sql
create table word (
  id          bigserial   primary key,
  letters     text        not null unique,             -- 'p|á|c|s|ó', read back by Word.parse
  is_answer   boolean     not null default false,      -- false: valid guess only
  created_at  timestamptz not null default now(),
  deleted_at  timestamptz,                             -- soft delete keeps past puzzles valid
  constraint word_has_five_letters check (cardinality(string_to_array(letters, '|')) = 5)
);

create table daily_puzzle (
  puzzle_date   date   primary key,                   -- puzzle number = days since launch + 1, computed
  word_id       bigint not null references word(id)
);

create table attempt (
  puzzle_date      date     not null references daily_puzzle(puzzle_date),
  discord_user_id  bigint   not null,
  attempt_no       smallint not null check (attempt_no between 1 and 6),
  letters          text     not null,                  -- 'k|a|p|t|a'; marks are recomputed, not stored
  created_at       timestamptz not null default now(),
  primary key (puzzle_date, discord_user_id, attempt_no)
);
```

The letter sequence is the identity of a word. The spelling is not, because one spelling can map to two letter sequences: `asszony` is `a sz sz o ny`, and `as|szony` is `a s sz o ny`. The API shows the spelling computed from the letters.

The primary key on `attempt` enforces the six-attempt limit even under concurrent double submits. A second insert with the same `attempt_no` fails, and the service returns 409.

## API

### Player API

The caller sends `Authorization: Bearer <discord access token>`.

| Method and path | Body | Response |
|---|---|---|
| `POST /api/auth/token` | `{ "code": "..." }` | `{ "access_token": "..." }`. Exchanges the Activity's OAuth2 code with Discord. This call needs no bearer token. |
| `GET /api/puzzle/today` | | `{ puzzleNumber, wordLength: 5, maxAttempts: 6, status, attemptsLeft, attempts: [{ letters, marks }], answer }`. The client uses this to restore a game in progress. `answer` is `null` until status is WON or LOST. |
| `POST /api/puzzle/today/attempts` | `{ "puzzleNumber": 42, "letters": ["h","a","r","a","p"] }` | The same game state as `GET /api/puzzle/today`, with the new attempt last. |

Attempt errors. None of them use up an attempt.
- 422 `INVALID_WORD`: the request has a wrong length or a string that is not a Hungarian letter.
- 422 `NOT_IN_WORD_LIST`: the guess is not in the dictionary.
- 409 `GAME_OVER`: the player already won or used all six attempts.
- 409 `PUZZLE_EXPIRED`: `puzzleNumber` is not today's puzzle. This stops a guess typed at 23:59:59 from being scored against the next day's word.
- 409 `ATTEMPT_CONFLICT`: another guess from the same player was stored at the same moment. The client reloads the game.

### Admin API

The caller sends the `X-Admin-Key` header. The service compares it in constant time with an environment variable.

| Method and path | Purpose |
|---|---|
| `PUT /api/admin/words/{word}` body `{ "answer": true }` | Creates or updates a word. This call is idempotent. `{word}` may contain `\|`, for example `pác\|só`. Returns 422 if the word does not have exactly five letters. |
| `DELETE /api/admin/words/{word}` | Soft-deletes a word. Returns 204 even if the word is absent. A word that is already today's puzzle stays today's puzzle and leaves future selection. |
| `GET /api/admin/words?answer=true&page=0` | Lists words. |
| `POST /api/admin/words/import` (`text/plain`, one word per line, optional `\tanswer`) | Bulk upsert. Returns counts and the rejected lines with their reasons. |
| `GET /api/admin/puzzle/today` | Returns today's word and puzzle number. |

## Landing order and dependency graph

```
Step 0 git repository
 └─ PR0 scaffold
     ├─ PR1 domain core ── PR2 words + admin API ─┬─ PR3 daily puzzle ─┐
     │                                            └─ PR6 seed lists    ├─ PR5 attempts + state ── PR9 containers + deploy ── PR7 Activity shell ── PR8 gameplay UI ── PR10 share
     └─ PR4 Discord identity ──────────────────────────────────────────┘
```

- Step 0 comes first and creates the repository. PR0 lands next. PR1 and PR4 both branch from trunk after PR0 and do not depend on each other.
- PR2 waits for PR1. PR3 and PR6 both wait for PR2 and do not depend on each other.
- PR5 waits for PR3 and PR4. PR9 waits for PR5. PR7 waits for PR9. PR8 waits for PR7. PR10 waits for PR8.
- PR9 lands before PR7 because the Activity is developed against the deployed service on the server, not on this PC.
- PR8 and PR10 change interactions. They wait for your review before merge.
- PR9 deploys to your server. It pauses for your explicit go and your SSH access.

## PR sections

Every live check runs against the real running service in its own worktree, with Postgres started by `./gradlew bootRun` through `backend/compose.yaml`. The service is driven with the `run` skill. The Activity is driven with a project verify skill made by `/create-verification-skill` in PR 7.

### Step 0: Git repository
- [ ] Depends on: nothing.
- [ ] Files: `.gitignore`, `.gitattributes`, `PLAN.md`.
- [ ] Change: run `git init -b main` in `C:\Coding\Szózsák`. Add a `.gitignore` for Gradle, IntelliJ, Node, `.env` files, and `.claude/settings.local.json`. Add a `.gitattributes` that normalizes line endings, with `gradlew` kept as LF. Commit `PLAN.md` as the first commit. Each later PR is a branch stacked on the previous one, so you can review and merge them in order.
- [ ] Result: `git log` shows one commit on `main`, and `git status` is clean.
- [ ] Verify: `git status --ignored` lists `.claude/settings.local.json` as ignored.
- [ ] Remote: none in this step. Creating a GitHub repository publishes code, so it waits for your choice of name and visibility.

### PR0: Scaffold
- [ ] Depends on: Step 0.
- [ ] Files: `backend/**` (Gradle wrapper, `build.gradle.kts`, `settings.gradle.kts`, `compose.yaml`, `SzozsakApplication.java`, `SecurityConfig.java`, `application.properties`), `.github/workflows/ci.yml`.
- [ ] Change: generate a Spring Boot project with Web, Security, Data JDBC, Flyway, PostgreSQL, Actuator, and Testcontainers, using the current Spring Boot release from start.spring.io. Add a CI job that runs `./gradlew test`.
- [ ] Result: `./gradlew bootRun` in `backend/` starts Postgres through Spring Boot's Docker Compose support and serves on :8080.
- [ ] Unit: one Testcontainers context-load test passes locally and in CI.
- [ ] Live: `curl localhost:8080/actuator/health` returns `{"status":"UP"}`.
- [ ] Perf: does not apply, because there is no request path yet. Record cold start time as the baseline.

### PR1: Domain core (pure Java)
- [ ] Depends on: PR0.
- [ ] Files: `backend/src/main/java/.../domain/{Letter,Word,Mark,Feedback,Tokenizer,Scorer,Game,Attempt,GameStatus,InvalidWordException,GameOverException}.java`, `shared/test-vectors.json`, `backend/src/test/java/.../domain/**`.
- [ ] Change: the tokenizer, scorer, and game state from the domain model section, with no Spring imports.
- [ ] Result: the code can tokenize and score any word pair.
- [ ] Unit: a parameterized test reads `shared/test-vectors.json`. It holds every row of the two prototype tables, plus `szoba` with 4 letters, `asszony` as `a sz sz o ny`, `bridzs` with 4 letters, `eddzük` as `e dz dz ü k`, and `Lõcs` as `l ő cs`. A property test runs random 5-letter pairs and checks that `score(w, w)` is all GREEN, that the GREEN plus YELLOW count of a letter never exceeds its count in the answer, and that GREEN positions match exactly. The game test checks WON on all GREEN, LOST after the sixth non-winning attempt, and that a seventh attempt throws.
- [ ] Live: a throwaway `main` that runs `Scorer` prints the five prototype rows unchanged.
- [ ] Perf: one million `score` calls finish in under 1 s. Measure first and record the number.

### PR2: Word storage and admin API
- [ ] Depends on: PR1.
- [ ] Files: `V1__word.sql`, `backend/.../words/**`, `backend/.../security/{AdminKeyFilter,SecurityConfig}.java`, `backend/.../web/{ApiError,ApiErrorHandler}.java`, `Word.key()`, tests.
- [ ] Change: the `word` table and the admin word endpoints, behind the admin key.
- [ ] Result: an admin can add, list, delete, and bulk-import words.
- [ ] Unit: running PUT twice leaves one row. DELETE of an absent word returns 204. `pác|só` stores `{p,á,c,s,ó}`. A 4-letter word returns 422. A missing or wrong key returns 401.
- [ ] Live: curl `PUT /api/admin/words/asszony`, then `GET`. The response shows `["a","sz","sz","o","ny"]`. The same calls without the key return 401.
- [ ] Perf: importing 50,000 lines finishes in under 10 s.

### PR3: Daily puzzle
- [ ] Depends on: PR2.
- [ ] Files: `V2__daily_puzzle.sql`, `backend/.../puzzle/**`, `application.properties` (time zone and launch date), tests.
- [ ] Change: lazy, idempotent daily selection. It picks a random unused answer word. When every answer word has been used, it reuses the least recently used one. With no answer words at all, it returns 503. `GET /api/admin/puzzle/today` returns the word. `PuzzleCalendar` reads the time from a `Clock`, so tests use fixed clocks.
- [ ] Result: every caller on a Budapest calendar day gets the same word.
- [ ] Unit: 20 concurrent first requests produce one `daily_puzzle` row. A fixed `Clock` at 23:59:59 and at 00:00:00 Budapest time gives two different puzzles. With an empty pool the service returns 503.
- [ ] Live: two curl calls to `/api/admin/puzzle/today` return the same word.
- [ ] Perf: does not apply, because the call is one indexed read after the first request.

### PR4: Discord identity
- [ ] Depends on: PR0.
- [ ] Files: `backend/.../discord/{DiscordClient,AuthController,MeController}.java`, `backend/.../security/BearerTokenFilter.java`, `DiscordUserId.java`, `application.properties` (client ID and secret from `DISCORD_CLIENT_ID` and `DISCORD_CLIENT_SECRET`), tests with a fake Discord built on the JDK `HttpServer`.
- [ ] Change: `POST /api/auth/token`, plus a bearer filter that resolves a `DiscordUserId` through `GET /users/@me` with a 10-minute Caffeine cache.
- [ ] Result: a request with a valid Discord token has a known player.
- [ ] Unit: WireMock stands in for Discord. A valid token resolves the user. An invalid token returns 401. The second request is served from the cache and makes no extra Discord call.
- [ ] Live: moved to PR7. An Activity code is exchanged without a `redirect_uri`, while a code from the portal's OAuth2 URL generator needs one, so only the Activity proves the real flow. PR7's live check shows `GET /api/me` returning your real user ID.
- [ ] Perf: a cached token adds under 1 ms per request.

### PR5: Attempts and game state
- [ ] Depends on: PR3, PR4.
- [ ] Files: `V3__attempt.sql`, `backend/.../game/**`, `ApiErrorHandler.java`, `Word.ofLetters`, `PuzzleService` (read before pick), tests.
- [ ] Change: `GET /api/puzzle/today` and `POST /api/puzzle/today/attempts`, with all error codes from the API section. The handler parses the request into `Word`, replays the stored guesses into a `Game`, calls `play`, and inserts the attempt. The primary key turns a concurrent duplicate into 409 `ATTEMPT_CONFLICT`.
- [ ] Result: a player can play today's puzzle to WON or LOST, and reopening restores the game.
- [ ] Unit: a full game ends in WON and returns the answer. Six misses end in LOST. A seventh attempt returns 409 `GAME_OVER`. A stale `puzzleNumber` returns 409 `PUZZLE_EXPIRED`. Words outside the dictionary and bad letters do not use up an attempt. Two concurrent submits of attempt 3 give one 200 and one 409.
- [ ] Live: with a real token from PR4 and the answer set through the admin API to `torna`, curl `aorta` and get `GREY GREEN GREEN YELLOW GREEN`. Curl `torna` and get WON with the answer. One more attempt returns 409.
- [ ] Perf: the attempt endpoint has a p95 latency under 50 ms at 50 requests per second against local Postgres. Measure first.

### PR6: Word lists, Hunspell guesses, and the weighted pick
- [x] Depends on: PR2. Lands after PR9 in the stack.
- [x] Files: `backend/src/main/resources/hunspell/**` (Magyar Ispell 1.9), `HungarianSpelling.java`, `V4__word_frequency.sql`, frequency in the word API and import, the weighted pick in `PuzzleService`, `tools/wordlist/**`, `data/answers.tsv`, `data/SOURCES.md`.
- [x] Change: guesses are valid if Lucene's Hunspell accepts them, so inflected forms count and lowercase names do not. Answers are five-letter dictionary forms of nouns, adjectives, numerals, and verbs from Hunspell, with no capitalized entries, so names and places are out. Vulgar words are allowed. Each answer carries its wordfreq frequency, and the daily pick draws unused answers with probability proportional to it.
- [x] Unit: the Python tokenizer passes all 24 shared vectors. The weighted-pick tests pass over 400 draws.
- [x] Live: on 2026-12-03 the server imported 1,655 answers with no rejected lines, so the Java and Python tokenizers agree on every word. The first pick was `angol`.
- [ ] Open: compounds that greedy tokenizing splits wrong, such as `pácsó`, are counted with the wrong letters. The list has not been checked for them, and no automatic check exists.

### PR7: Activity shell
- [x] Depends on: PR9.
- [x] Files: `activity/**` (Vite, TypeScript, `@discord/embedded-app-sdk`, a multi-stage `Dockerfile` that builds with Node and serves the static files), the `frontend` service in `deploy/compose.yaml` on `127.0.0.1:18081`, `.claude/skills/verify/**` from `/create-verification-skill`, a README section on the portal URL mapping.
- [x] Change: SDK `ready()`, then `authorize` with the `identify` scope, then `/api/auth/token`, then `authenticate`, then `GET /api/puzzle/today`. The page renders a read-only grid with restored attempts. In the portal, one URL mapping sends `/` to `szozsak.deaths-coffer.com`. The host nginx sends `/api/` to the backend container and everything else to the frontend container. Node runs only inside the frontend image's build stage, so this PC needs no Node install. Vitest runs in the same Node image.
- [x] Result: launching the Activity in a test server shows the empty grid, or your restored game.
- [x] Unit: Vitest checks the response parser and the inside-Discord check, 8 tests, and the image build fails if they fail. The client tokenizer moved to PR8, where typing first needs it.
- [x] Live: on 2026-12-03 the operator launched the Activity in their Discord server and saw the grid. That proves the SDK handshake, the OAuth2 code, the server-side token exchange with the real client secret, and the bearer lookup. Mobile is not yet tested.
- [ ] Perf: time to first rendered grid through Discord is not measured. The bundle is 153 kB, 46 kB gzipped.

### PR8: Gameplay UI (review-gated)
- [ ] Depends on: PR7.
- [ ] Files: `activity/src/**`, `activity/index.html`, styles.
- [ ] Change: input from the physical keyboard, where typed text merges into digraph tiles, and from the on-screen keyboard. The on-screen keyboard has digraph keys, and its single-letter keys never merge, so a player can enter `pác|só`. Also: the flip reveal, a shake on an invalid guess, Hungarian toasts ("Nincs ilyen szó", "Túl rövid"), key colors (best mark wins: GREEN, then YELLOW, then GREY), and the end screen. Before building, run a throwaway prototype of two or three keyboard layouts behind a switcher.
- [ ] Result: the player can play a full game in Discord.
- [ ] Unit: tests for key-color merging and the input-to-tiles function.
- [ ] Live: in Discord, play `aorta` then `torna` with the answer `torna`. The tile colors match the PR5 live check. Close and reopen the Activity, and the game is restored. Type `asszony` and see 5 tiles. Record a GIF. Wait for your review.
- [ ] Perf: the reveal animation holds 60 fps in the Chrome performance panel.

### PR9: Containers and server deploy (pauses for your go)
- [ ] Depends on: PR5.
- [ ] Files: `backend/Dockerfile`, `backend/.dockerignore`, `bootJar` named `app.jar` in `build.gradle.kts`, `deploy/compose.yaml` (Postgres and backend, ports on `127.0.0.1` only), `deploy/.env.example`, `deploy/nginx/szozsak.conf`, `deploy/deploy.sh`.
- [ ] Change: one container per service. Postgres 18 keeps its data in a named volume. The backend image builds the jar in a JDK 25 stage and runs it as a non-root user on a JRE 25 image, capped at 512 MB by default. The host nginx terminates TLS for `szozsak.deaths-coffer.com` and proxies `/api/` to `127.0.0.1:18080`.
- [x] Result: `deploy/deploy.sh` ships the committed HEAD to `~/szozsak` on the server, keeps the server's `.env`, and rebuilds. The server is Ubuntu 22.04 on aarch64 with 23 GiB of memory. `docker-compose-v2` was installed for this.
- [x] Unit: the full test suite passes.
- [x] Live, local: the same compose file on this PC migrates a fresh database, imports words, picks a puzzle, and returns 401 without a token.
- [x] Live, server: on 2026-12-03, `https://szozsak.deaths-coffer.com/actuator/health` returned UP over verified TLS. Requests without a token, without the admin key, or with a forged Discord token got 401. The forged token reached Discord's real API. The admin API through nginx returned 503 `NO_ANSWER_WORDS` on the empty database.
- [x] Perf: idle memory fits the server. Measured on the server: backend 251 MiB of its 512 MiB cap, Postgres 46 MiB.

### PR10: Share results (review-gated, optional)
- [ ] Depends on: PR8.
- [ ] Change: the end screen posts `Szózsák #42 4/6` and a grid of green, yellow, and black square emoji to the channel.

### PR11: Terms of service and privacy policy
- [x] Depends on: PR6.
- [x] Files: `backend/src/main/resources/legal/{terms,privacy}.html`, `LegalController.java`, `SecurityConfig.java`, `SZOZSAK_CONTACT` in `deploy/compose.yaml` and `deploy/.env.example`, tests.
- [x] Change: the backend serves bilingual Hungarian and English pages at `/api/legal/terms` and `/api/legal/privacy` without login, for Discord app verification. The privacy policy states what the code stores: the Discord user ID and the guesses with their times. The access token stays in memory for at most 10 minutes. The contact paragraph shows `SZOZSAK_CONTACT` and is left out while it is blank.
- [ ] Open: the operator sets `SZOZSAK_CONTACT` on the server.

### PR13: Harder Fridays
- [x] Depends on: PR6.
- [x] Change: on Fridays, by the puzzle's Budapest date, the daily pick ignores frequency and draws uniformly among unused answers. Other days stay weighted. Unused words still come first every day, so a word does not repeat until the pool is used up.
- [x] Unit: over 400 Friday draws, frequencies 0.0009 and 0.0001 split near 50/50 (asserted 160 to 240), while Thursday stays near 90/10.
- [x] Measured on the 1,655 answers: a weekday pick has an expected Zipf of 4.91 and an 11% chance of a word below Zipf 4. A Friday pick has 3.81 and 67%.

## What stays unproven

- Whether Activities launch from text channels and on mobile in your server is inferred from Discord's documentation. PR7's live check proves it.
- How well physical-keyboard digraph merging works for compound words is a guess until the PR8 prototype.
- The Oracle server's CPU architecture and free memory are unchecked. The images build on the server, so ARM and x86 both work, but a 1 GB instance would be tight.
