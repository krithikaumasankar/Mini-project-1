# Voice Snake

A desktop Snake game you play by talking to it. Speech recognition runs **entirely offline** on your
own machine — no internet, no API keys, no usage charges.

Built as a hands-free input experiment: everything the game does with a keyboard it can also do with
a spoken word, which is the same problem an accessibility tool has to solve for someone who cannot
comfortably use a keyboard.

```
say "left"  ->  microphone  ->  voice activity detection  ->  Vosk  ->  keyword spotting  ->  snake turns left
```

## What is actually built here

The speech recogniser ([Vosk](https://alphacephei.com/vosk/)) is a library, and wiring a library into
a game loop is not by itself interesting. The work in this project is the layer between the two:

| Component | File | What it does |
|---|---|---|
| Voice activity detection | `VoiceActivityDetector` | Tracks the room's noise floor and only opens the recogniser while somebody is actually speaking |
| Keyword spotting | `KeywordSpotter` | Rejects out-of-vocabulary speech, low-confidence words, duplicates and unstable guesses |
| Restricted grammar | `CommandGrammar` | Constrains the recogniser to ten words instead of the model's full dictionary |
| Latency instrumentation | `LatencyTracker`, `VoicePipeline` | Measures onset-to-action time so tuning is based on numbers rather than feel |
| Benchmark harness | `LatencyBenchmark` | Replays labelled clips in real time across every buffer size and partial-hypothesis policy |

Without that layer the game moves whenever anyone in the room speaks, reacts about a second late, and
occasionally turns the wrong way. The measurements below are what those problems look like once they
are quantified.

## Requirements

- JDK 17 or newer
- Maven 3.6+
- A working microphone
- The Vosk small English model (~40 MB)

## Running it

```bash
# 1. get the acoustic model
curl -O https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip
unzip vosk-model-small-en-us-0.15.zip
mv vosk-model-small-en-us-0.15 model

# 2. build
mvn clean package

# 3. play
java -jar target/voice-snake.jar
```

The model directory can live anywhere:

```bash
java -jar target/voice-snake.jar --model /path/to/vosk-model-small-en-us-0.15
```

### Commands

| Say | Effect |
|---|---|
| `up` / `north` / `climb` | turn up |
| `down` / `south` / `drop` | turn down |
| `left` / `west` | turn left |
| `right` / `east` | turn right |
| `faster` / `speed` | shorten the tick interval |
| `slower` / `slow` | lengthen the tick interval |
| `pause` / `stop` / `freeze` | pause |
| `go` / `resume` / `continue` | resume |
| `restart` / `again` / `reset` | new game |
| `quit` / `exit` | end the game |

Synonyms exist because short words are the least reliable to recognise. `up` is barely 200 ms of
audio and is regularly confused with `stop`; `north` and `climb` give the player a longer, more
distinctive alternative for exactly that case.

Arrow keys, `space`, `R` (restart), `M` (mute the microphone) and `Esc` still work. Voice is an
additional input channel, not a replacement for one.

### Options

```
--model <dir>          Vosk model directory (default: $VOSK_MODEL or ./model)
--buffer <bytes>       microphone read size, 3200 = 100 ms (default: 3200)
--confidence <0..1>    minimum acoustic confidence to accept (default: 0.65)
--partials <mode>      ignore | immediate | confirmed (default: confirmed)
--grid <WxH>           board size (default: 20x18)
--benchmark <dir>      measure accuracy and latency over labelled .wav clips
```

## How it works

### 1. Capture

`MicrophoneVoiceInput` reads 16 kHz mono 16-bit PCM on a dedicated thread and publishes recognised
commands to a `BlockingQueue`. The game loop drains that queue once per frame. Decoding a chunk takes
tens of milliseconds, which would be a visible stutter if it happened on the Swing thread.

### 2. Voice activity detection

Every chunk's RMS level is compared against an adaptive noise floor. Audio only reaches the
recogniser while the level sits `12 dB` above the floor, with a `250 ms` hangover so the silent stop
inside a word like "restart" does not split the utterance in two.

The hangover is specified in milliseconds and converted to frames per buffer size. An early version
expressed it in frames directly, which meant a 400 ms buffer held an utterance open for 4.8 seconds
and merged separate commands into one — visible in the benchmark as a mean onset latency of 45
seconds before the fix.

The chunk immediately preceding the trigger is replayed as pre-roll, because the first consonant of
a short word is usually already half-captured by the time the energy threshold is crossed.

### 3. Recognition

Vosk is constructed with a JSON grammar containing only the ten command words plus `[unk]`. Anything
outside that list is reported as unknown instead of being force-fitted to the nearest command.

### 4. Keyword spotting

`KeywordSpotter` applies four filters and counts each rejection separately, all of which are visible
live in the HUD:

- **out of vocabulary** — the phrase contains no command word
- **low confidence** — Vosk's weakest per-word score is below the threshold
- **unconfirmed** — a partial hypothesis that has not yet repeated (see below)
- **duplicate** — the same command within a 900 ms debounce window, which is what stops a partial and
  its matching final hypothesis counting twice

### 5. Partial hypotheses: the latency/accuracy trade-off

Vosk only finalises an utterance after it detects trailing silence, so waiting for a final result
costs hundreds of milliseconds. Acting on *partial* results removes that wait but risks committing to
a word the recogniser is about to revise — mid-word, "down" is briefly decoded as "up".

Three policies are implemented and benchmarked:

| Policy | Behaviour |
|---|---|
| `ignore` | only finalised utterances count — most accurate, slowest |
| `immediate` | the first partial containing a command wins — fastest, commits to revisions |
| `confirmed` | fires once the same command survives two consecutive partials — one extra chunk of latency, no early commits |

`confirmed` is the default.

## Measurements

Reproduce with:

```bash
java -jar target/voice-snake.jar --model model --benchmark clips
```

Clips are labelled by file name (`left_01.wav`) and replayed **in real time**, so the reported
latencies are what a player experiences rather than how fast the machine can decode a file.

Results below are over 30 clips (10 commands × 3 synthetic voices, `espeak-ng`), decoded with
`vosk-model-small-en-us-0.15` at a confidence threshold of 0.65:

| buffer | chunk | partials | accuracy | response mean | p95 | onset mean | rejected |
|-------:|------:|:---------|---------:|--------------:|----:|-----------:|---------:|
| 1600 B | 50 ms | ignore | 26/30 | 60 ms | 64 ms | 851 ms | 2 |
| 1600 B | 50 ms | immediate | 28/30 | 56 ms | 58 ms | 509 ms | 187 |
| 1600 B | 50 ms | confirmed | 28/30 | 51 ms | 55 ms | 554 ms | 187 |
| 3200 B | 100 ms | ignore | 29/30 | 109 ms | 111 ms | 976 ms | 1 |
| 3200 B | 100 ms | immediate | 29/30 | 106 ms | 108 ms | 503 ms | 138 |
| 3200 B | 100 ms | confirmed | 29/30 | 101 ms | 106 ms | 595 ms | 138 |
| 6400 B | 200 ms | ignore | 28/30 | 207 ms | 211 ms | 1222 ms | 2 |
| 6400 B | 200 ms | immediate | 29/30 | 206 ms | 207 ms | 658 ms | 84 |
| 6400 B | 200 ms | **confirmed** | **30/30** | 206 ms | 207 ms | 860 ms | 85 |
| 12800 B | 400 ms | ignore | 29/30 | 409 ms | 416 ms | 1459 ms | 0 |
| 12800 B | 400 ms | immediate | 29/30 | 412 ms | 416 ms | 836 ms | 49 |
| 12800 B | 400 ms | confirmed | 29/30 | 410 ms | 412 ms | 1128 ms | 54 |

What the numbers say:

- **Response latency is almost entirely buffer size.** Decoding a chunk costs 1–6 ms; the rest is
  waiting for the buffer to fill. Vosk's small model is not the bottleneck.
- **Ignoring partials costs roughly 350–600 ms of onset latency** for no accuracy gain. Waiting for
  end-of-speech is the single most expensive thing the pipeline can do.
- **Confirming partials fixes the errors that firing immediately introduces.** At 200 ms buffers,
  `immediate` turned `down` into `UP` because "down" is transiently decoded as "up" mid-word;
  `confirmed` waits one extra chunk and gets it right, reaching 30/30.
- **Short words are the failure mode.** Nearly every remaining miss is `up`, which is ~200 ms of
  audio and is repeatedly decoded as `stop`. This is why the grammar offers `north` and `climb` as
  alternatives.

Caveat: these clips are synthesised speech, which is cleaner and more uniform than a real voice in a
real room. Treat the accuracy column as an upper bound and the latency columns as representative.

Two latency metrics are reported because they answer different questions:

- **response** — from the end of the audio chunk that triggered the command to the command reaching
  the game, plus the chunk duration. This is the cost of the pipeline itself.
- **onset** — from the moment the player starts speaking to the snake changing direction. This is
  what the player actually feels, and it is dominated by how long the word takes to say.

## Testing

```bash
mvn test
```

The tests cover the grammar, the detector, the spotter's four rejection paths, the JSON shapes Vosk
emits, the pipeline (using a scripted recogniser, so no model or microphone is required) and the game
rules.

## Project layout

```
src/main/java/com/voicesnake/
  Main.java                       CLI entry point
  voice/
    CommandGrammar.java           closed vocabulary and Vosk grammar JSON
    VoiceActivityDetector.java    adaptive energy gate
    KeywordSpotter.java           rejection filters and debounce
    PartialPolicy.java            latency/accuracy trade-off setting
    VoicePipeline.java            VAD -> recogniser -> spotter, no I/O
    MicrophoneVoiceInput.java     capture thread and command queue
    VoskSpeechEngine.java         Vosk binding and result parsing
    LatencyTracker.java           rolling latency statistics
  game/SnakeGame.java             rules, no rendering
  ui/                             Swing rendering and game loop
  bench/LatencyBenchmark.java     offline accuracy and latency harness
```

## Licences

Everything used here is free and open source: Vosk (Apache 2.0), JNA (Apache 2.0), Gson (Apache 2.0),
JUnit (EPL 2.0), and the `vosk-model-small-en-us-0.15` acoustic model (Apache 2.0).
