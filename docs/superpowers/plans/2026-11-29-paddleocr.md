# PaddleOCR Engine Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Read comic pages on the phone with PaddleOCR (detection + recognition) at the measured accuracy, keeping Tesseract as a fallback.

**Architecture:** Both models are converted to ONNX. A pure Kotlin pipeline (no Android imports) operating on pixel arrays is compiled into both the app and the `samples` JVM module, so the PC test measures exactly what the phone runs. `Ocr` becomes a facade over two engines.

**Tech Stack:** Kotlin, ONNX Runtime (Android and Java), paddle2onnx (PC only), JUnit 4, existing `samples` module.

**Spec:** `docs/superpowers/specs/2026-11-29-paddleocr-design.md` (the numbered clarifications at its end win)

Paths are relative to the repo root; `ocr/` means `app/src/main/java/app/puzyr/ocr/`.
App tests: `./gradlew -q testReleaseUnitTest`. PC reading test: `./gradlew -q :samples:test -Psamples=1 -Pengine=paddle -Psplit=test`.
Python: `ocr-train/paddle/venv/Scripts/python.exe`.

## Global Constraints

- Gates on the 93 test pages, on the phone's full-page flow: trained model F1 ≥ 82, built-in model F1 ≥ 73.
- Phone targets: full page ≤ 5 s, single area ≤ 1.5 s. **Accuracy wins**: never downscale below the measured size to meet them; report the times.
- Measured detection settings: image near native size (side multiple of 32, min side ≥ 64, max side ≤ 4000), `thresh 0.3`, `box_thresh 0.6`, `unclip 1.5`.
- Recognition: height 48, width by aspect ratio, minimum padded width 320 (built-in) / 480 (trained), stored in ONNX metadata key `puzyr.min_width`, default 480. Classes = 517 characters + blank + space = 519.
- Models trained on Faruk's pages never enter git or the APK. Built-in models are Apache 2.0; state source and licence in `docs/tasarim.md` and the app's about text.
- `ocr-samples/`, `ocr-train/` stay out of git. Do not stage `docs/tasarim.md` / `scripts/ocr-train.md` hunks made by the training session without reading them.
- Tesseract stays selectable; if Paddle fails to open or run, use Tesseract, never crash.
- UI strings via `S()` with FR and EN. Commits only if Faruk allowed; release only on "Güncellemeyi yolla".

## Review Focus

1. A corrupt, truncated or unrelated `.onnx` picked in Settings: rejected with a message, the previous model keeps working. (Task 6)
2. A screenshot much larger than 921×2048, or a very small crop (a few pixels high): no out-of-memory, no crash, sensible output. (Task 3)
3. A very long text line (wider than 3200 px at height 48): width capped at 3200, still decoded. (Task 3)
4. A page with no text, or a free-hand area with none: empty result, nothing painted. (Tasks 3, 5)
5. App closed while models load or a read runs; two reads at once: no crash, one engine session reused under a lock. (Task 5)

---

### Task 1: Convert the models and prove parity

**Files:** Create `scripts/paddle-export.py` · Outputs `app/src/main/assets/paddle/{det.onnx,rec.onnx,chars.txt}`, `ocr-train/paddle/export/rec-puzyr.onnx`

**Interfaces:** Produces the three asset files; `chars.txt` = one dictionary entry per line, UTF-8, 517 lines, in model order.

- [ ] Install `paddle2onnx` and `onnxruntime` into the experiment venv.
- [ ] Write the script: converts `~/.paddlex/official_models/PP-OCRv5_mobile_det`, `.../eslav_PP-OCRv5_mobile_rec` and `ocr-train/paddle/ft1/infer`; writes `chars.txt` from `PostProcess.character_dict` of `inference.yml`; sets metadata `puzyr.min_width` (320 / 480).
- [ ] Add `--check <n images>`: runs Paddle and ONNX Runtime on the same inputs; Expected: max absolute output difference < 1e-3 for all three models, recognizer output has 519 classes.
- [ ] Commit `feat: PaddleOCR modellerini ONNX'e çevirme`.

### Task 2: Speed spike on the phone

**Files:** Create `app/src/main/java/app/puzyr/ocr/paddle/Bench.kt` · Modify `app/build.gradle.kts` (add `com.microsoft.onnxruntime:onnxruntime-android`, `noCompress += "onnx"`), `settings/SettingsActivity.kt` (Gelişmiş: button "Hız ölç")

**Interfaces:** Produces `suspend fun bench(ctx): String` — runs det on a 928×2048 zero tensor and rec on 20 inputs 48×480, returns "bul: X ms · oku (20 satır): Y ms".

- [ ] Implement; `./gradlew -q assembleRelease` passes; report the APK size change.
- [ ] **Stop and ask Faruk** to install and read the numbers (needs a release only if he says "Güncellemeyi yolla", otherwise transfer the APK over the LAN server + QR used before).
- [ ] Record numbers in the ledger; continue regardless (accuracy wins); commit `feat: PaddleOCR hız ölçümü`.

### Task 3: Pure Kotlin pipeline

**Files:** Create `ocr/paddle/Img.kt`, `ocr/paddle/DetPost.kt`, `ocr/paddle/Rec.kt`, `ocr/paddle/PaddlePipeline.kt` · Test `app/src/test/java/app/puzyr/PaddleTest.kt`

**Interfaces (all free of `android.*` and `onnxruntime` imports):**
```kotlin
class Img(val w: Int, val h: Int, val rgb: IntArray)                       // 0xRRGGBB
data class Quad(val pts: List<Pair<Float, Float>>, val score: Float)       // 4 corners, image px
object DetPost { fun input(img: Img): Pair<FloatArray, IntArray>            // CHW tensor, [h, w]
                 fun boxes(prob: FloatArray, w: Int, h: Int, imgW: Int, imgH: Int): List<Quad> }
object Rec { fun input(line: Img, minWidth: Int): Pair<FloatArray, Int>     // CHW tensor, width
             fun decode(out: FloatArray, steps: Int, chars: List<String>): Pair<String, Float> }  // text, mean confidence
fun interface Runner { fun run(input: FloatArray, shape: LongArray): Pair<FloatArray, LongArray> }
class PaddlePipeline(det: Runner, rec: Runner, chars: List<String>, minWidth: Int) {
    data class Line(val box: PageText.Box, val text: String, val confidence: Float)
    fun lines(img: Img): List<Line>      // detect → crop → recognise; Latin look-alikes → Cyrillic; lines without Cyrillic dropped
    fun line(img: Img): Line             // whole image as one line
}
```
Normalisation, resize and CTC rules are copied from PaddleX's OCR pipeline for these models (read them in the venv: `paddlex/inference/models/text_detection`, `text_recognition`). Start with axis-aligned cropping.

- [ ] Failing tests: `ctcCollapsesRepeatsAndBlanks` (class 0 = blank, chars `[a,b,c,d,e]` = classes 1..5; per-step best classes `[0,3,3,0,3,5,5]` decode to `"cce"`); `spaceIsLastClass`; `recWidthKeepsRatioMinAndCap` (200×48 → minWidth; 960×48 → 960; 10000×48 → 3200); `detSideMultipleOf32`; `boxesFromBlobs` (two rectangles in a synthetic map → two quads, expanded by unclip 1.5; a blob with mean < 0.6 dropped); `tinyAndHugeImagesDoNotCrash` (3×3 and 4000×6000); `noTextGivesNoLines` (zero map).
- [ ] Implement until PASS; commit `feat: PaddleOCR Kotlin boru hattı`.

### Task 4: PC measurement and score parity

**Files:** Modify `samples/build.gradle.kts` (include `app/puzyr/ocr/paddle/**` except `Bench.kt`; `testImplementation("com.microsoft.onnxruntime:onnxruntime")`; pass `-Pengine`, `-PrecModel`), `samples/src/test/kotlin/app/puzyr/SamplesTest.kt`

**Interfaces:** Consumes Task 3; creates `ocr/paddle/PaddlePage.kt` (signature in Task 5) as the place for the grouping and cleanup steps kept here; `-Pengine=paddle` writes `ocr-samples/report-paddle[-model].tsv`; `-PrecModel=<path>` replaces the recognizer.

- [ ] Run raw pipeline (spec clarification 1) with built-in and trained recognizers. Expected: within 1.5 F1 of 74.9 and 84.4.
- [ ] If short by more: measure rotated (min-area rectangle + perspective) cropping in Python with `measure.py`; if it explains more than 1.5, implement it in `DetPost`/`Img` with a test, and re-run.
- [ ] Add, one at a time and keeping only those that raise F1: `PageText.group` balloon order, `TextCleaner.clean`, dictionary correction, `isRussian` balloon filter. Record each score in `docs/tasarim.md`.
- [ ] Expected: final full-page flow ≥ 82 (trained) and ≥ 73 (built-in). If not, stop and report.
- [ ] Release gate: default `-Psamples=1` also runs the paddle built-in flow against `ocr-samples/baseline-paddle.tsv` (created on first run; same thresholds as today).
- [ ] Commit `test: PaddleOCR bilgisayar ölçümü`.

### Task 5: Engine on the phone

**Files:** Create `ocr/paddle/PaddleEngine.kt` (Android: ONNX sessions, `Bitmap` → `Img`) · Modify `ocr/Ocr.kt`, `ocr/TextFinder.kt` · Delete `Bench.kt` and its button · Test `PaddleTest.kt`

**Interfaces:**
```kotlin
enum class Engine { PADDLE, TESSERACT }
// Ocr: fun engine(ctx): Engine; fun setEngine(ctx, e: Engine)
//      read(ctx, src, fullScreen): OcrResult  — unchanged signature
// pure, created in Task 4 so the PC test runs it too (ocr/paddle/PaddlePage.kt):
object PaddlePage { fun balloons(lines: List<PaddlePipeline.Line>): List<Pair<PageText.Box, Pair<String, Int>>> }   // box → (text, confidence 0..100), reading order
```
`TextFinder.find` takes the Paddle path when the engine is PADDLE (no ML Kit, no per-balloon Tesseract). `read` for one area: `lines()` joined in reading order, fallback `line()` when empty. Any exception while opening or running → Tesseract for that call.

- [ ] Failing tests: `balloonsGroupAndOrder` (three synthetic lines, two stacked → two balloons in reading order); `emptyLinesGiveNoBalloons`; `fallbackOnFailure` (a helper `withFallback(primary, secondary)` returns secondary's value when primary throws, rethrows cancellation).
- [ ] Implement; one session pair created lazily behind the existing `Ocr` mutex; app tests and `assembleRelease` pass.
- [ ] Commit `feat: telefonda PaddleOCR motoru`.

### Task 6: Settings and custom model

**Files:** Modify `settings/SettingsActivity.kt`, `ocr/Ocr.kt`, `ui/I18n.kt`, `app/src/test/java/app/puzyr/I18nTest.kt` · Test `PaddleTest.kt`

**Interfaces:** `Ocr.installModel(ctx, uri)` dispatches on the selected engine; Paddle: copy to cache, open session, run one 48×480 input, require class count `chars.size + 2`, then move to `filesDir/ocr-custom/rec.onnx`. `customModelSize` / `removeModel` per engine.

- [ ] Failing test `classCountMustMatch` for the pure check `fun validClasses(outputClasses: Long, chars: Int): Boolean` (519/517 true; 520/517 false).
- [ ] UI: card "OCR motoru" with chips PaddleOCR · Tesseract; model card text follows the engine. Strings + test keys.
- [ ] App tests, `assembleRelease`, PC reading test pass; commit `feat: OCR motoru seçimi ve model yükleme`.
- [ ] Copy `rec-puzyr.onnx` to the phone only when Faruk asks (QR + one-file LAN server).
