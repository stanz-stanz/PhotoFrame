# Performance

Results of the design D14 measurements. The targets count on the reference tablet only; the emulator runs on the development computer's processor and only rehearses the scripts.

## Frame times (task 9.3)

`scripts/perf/frame-times.sh` resets `dumpsys gfxinfo`, waits, and passes when the 95th percentile is 33 ms or less.

| Run | Effect | Duration | Frames | 95th percentile | Result |
|---|---|---|---|---|---|
| Emulator rehearsal, 2026-12-16 | confetti, high | 1 min | 1945 (about 32 per second, the 30 fps cap) | 11 ms | pass |
| Emulator, `check-effect-perf.sh`, 2026-12-16 | snow, high | 10 min | 18075 | 12 ms | pass |
| Emulator, `check-effect-perf.sh`, 2026-12-16 | confetti, high | 10 min | 18062 | 13 ms | pass |
| Tablet | confetti, high | 10 min | dropped (D-019) | | |
| Tablet | snow, high | 10 min | dropped (D-019) | | |

## Indexing (task 11.1)

`scripts/perf/index-benchmark.sh` generates 10,000 photos at 1280x800 with keywords and dates (`scripts/perf/make-photos`, about 29 KB each), indexes them once in full and once unchanged, and checks that the first run reads every photo and the second reads none. Targets: under 240 s for the first full index, under 5 s for the unchanged rescan.

| Run | Photos | First full index | Unchanged rescan | Result |
|---|---|---|---|---|
| Emulator rehearsal, 2026-12-16 | 10,000 | 1.2 s | 0.5 s | pass |
| Tablet | 10,000 | dropped (D-019) | | |

## Soak (task 11.3)

Not yet run. `scripts/perf/soak.sh 72 release` samples the screen state and memory every 10 minutes over adb, so the tablet must stay connected for the whole 72 hours. An earlier attempt stopped after one sample when the tablet was unplugged.
