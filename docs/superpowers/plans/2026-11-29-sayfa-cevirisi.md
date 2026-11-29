# Sayfa Çevirisi Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Full-screen balloon selection (auto or manual box/freehand) behind a collapsed bubble, translations painted onto the frozen page, and a page memory.

**Architecture:** Pure, JVM-tested logic (regions, text fitting, AI line cache, page store) in small files; thin Compose layers on top (`PageSelect`, `PageOverlay`) driven by one state holder (`PageFlow`). `CaptureActivity.kt` keeps the single-crop flow and delegates the whole-page flow.

**Tech Stack:** Kotlin, Jetpack Compose (BOM 2024.12.01), tess-two (`Ocr`), ML Kit (`Translator`), `Notes.askBalloons`, `org.json`, JUnit 4.

**Spec:** `docs/superpowers/specs/2026-11-29-sayfa-cevirisi-design.md`

All paths below are relative to `app/src/main/java/app/puzyr/` unless they start with `app/` or `docs/`.
Test command: `./gradlew -q testReleaseUnitTest` (add `--tests app.puzyr.<Class>` for one class).

## Global Constraints

- Everything happens inside Puzyr on the frozen screenshot; no overlay on the live comic app.
- Selecting: nothing but the draggable bubble (and, in manual mode, a thin tool strip) may cover the page.
- The existing "draw a box → Çevir" flow stays as it is.
- Text that does not fit: shrink to the minimum size; grow the white area by at most 25 % in width and height; never into another region's rect; then cut with "…".
- Page memory: keyed on a page fingerprint plus same image size; image JPEG, long side ≤ 1280, quality 80; deleted 10 days after it was **last opened**.
- AI cache keyed per Russian line + language: all lines cached → zero requests; any line new → exactly one `askBalloons` call with all lines.
- Every UI string goes through `S("Türkçe")` with FR and EN entries in `ui/I18n.kt`.
- Screenshots and translations never leave the phone, except the page image sent to Gemini under the existing `Notes.sendImage` setting.
- Commits: local only, only if Faruk allowed them; never push or release (release only on "Güncellemeyi yolla"). `ocr-samples/`, `ocr-train/` never enter git. The training session edits `ocr-samples/`, `ocr-train/`, `docs/tasarim.md`, `scripts/ocr-train.md`: do not stage those.
- The working tree already holds the uncommitted language check (`ai/LangCheck.kt`, `ai/Notes.kt`, one hunk in `CaptureActivity.kt`, `LangCheckTest.kt`); keep it.

## Review Focus

1. A region whose OCR is blank, or whose translation failed (no language pack, no AI): it must **not** be painted white; the original stays visible and tapping says "Yazı bulunamadı". (Task 5)
2. Overlapping regions (a small box inside a freehand shape): a tap picks the smallest one. (Task 1)
3. A corrupt or half-written `page.json`: that page is ignored, the app opens normally. (Task 4)
4. AI fails or Puzyr is closed mid-translation: the page is saved with what exists; reopening asks only if some line is missing from the AI cache. (Tasks 3, 6)
5. A tap or tiny scribble while drawing (smaller than 24×24 image px): no region is created. (Task 1)

---

### Task 1: Region model and selection logic

**Files:** Create `ocr/Regions.kt` · Test `app/src/test/java/app/puzyr/RegionsTest.kt`

**Interfaces:**
- Consumes: `PageText.Box(l, t, r, b)`, `TextFinder.OrderMode`.
- Produces:
```kotlin
data class Pt(val x: Int, val y: Int)
enum class RegionKind { BOX, FREE }
data class Region(val id: Int, val kind: RegionKind, val box: PageText.Box,
                  val path: List<Pt> = emptyList(), val ru: String = "", val confidence: Int = 0) {
    fun contains(x: Int, y: Int): Boolean   // FREE: inside the closed polygon; BOX: inside box
}
object Regions {
    const val MIN_SIDE = 24
    fun box(id: Int, a: Pt, b: Pt, imgW: Int, imgH: Int): Region?          // clamped; null if a side < MIN_SIDE
    fun free(id: Int, pts: List<Pt>, imgW: Int, imgH: Int): Region?        // clamped, closed; null if < 3 points or too small
    fun hit(list: List<Region>, x: Int, y: Int): Region?                   // smallest box area wins
    fun order(list: List<Region>, mode: TextFinder.OrderMode, manual: List<Int>): List<Region>
}
data class Selection(val regions: List<Region> = emptyList(), val manual: List<Int> = emptyList()) {
    fun add(r: Region): Selection        // appends to regions and manual
    fun remove(id: Int): Selection
    fun toggle(id: Int): Selection       // give next number / take it back
    fun undo(): Selection                // removes the last added region
    fun nextId(): Int
}
```
`order`: MANUAL returns the numbered ids in `manual` order (unnumbered excluded); AUTO/AUTO_RTL use the row rule of `TextFinder.autoOrder` (move that rule here and make `autoOrder` call it).

- [ ] **Step 1: Write the failing tests**
```kotlin
@Test fun tinyShapeIgnored() { assertNull(Regions.box(1, Pt(10,10), Pt(20,200), 1000, 2000))
    assertNull(Regions.free(1, listOf(Pt(1,1), Pt(5,5)), 1000, 2000)) }
@Test fun boxClamped() { assertEquals(PageText.Box(0,0,100,50), Regions.box(1, Pt(100,50), Pt(-9,-9), 1000, 2000)!!.box) }
@Test fun freeContainsOnlyInside() { val tri = Regions.free(1, listOf(Pt(0,0), Pt(100,0), Pt(0,100)), 1000, 1000)!!
    assertTrue(tri.contains(10,10)); assertFalse(tri.contains(90,90)) }
@Test fun smallestWinsOnOverlap() { val big = Regions.box(1, Pt(0,0), Pt(500,500), 1000,1000)!!
    val small = Regions.box(2, Pt(100,100), Pt(200,200), 1000,1000)!!
    assertEquals(2, Regions.hit(listOf(big, small), 150,150)!!.id) }
@Test fun manualNumbering() { var s = Selection().add(a).add(b)          // ids 1, 2
    s = s.toggle(1); assertEquals(listOf(2), s.manual); s = s.toggle(1); assertEquals(listOf(2,1), s.manual)
    assertEquals(listOf(2,1), Regions.order(s.regions, MANUAL, s.manual).map { it.id })
    assertEquals(listOf(1), s.undo().regions.map { it.id }) }
@Test fun autoRtl() { /* two boxes on one row: AUTO → left first, AUTO_RTL → right first */ }
```
- [ ] **Step 2:** Run `--tests app.puzyr.RegionsTest` → compile failure.
- [ ] **Step 3:** Implement. Polygon test: even-odd ray casting.
- [ ] **Step 4:** Run → PASS. **Step 5:** Commit `feat: alan modeli ve seçim mantığı`.

### Task 2: Text fitting

**Files:** Create `capture/Fit.kt` · Test `app/src/test/java/app/puzyr/FitTest.kt`

**Interfaces:**
- Consumes: `PageText.Box`.
- Produces:
```kotlin
data class Fitted(val area: PageText.Box, val lines: List<String>, val size: Float, val cut: Boolean)
object Fit {
    const val GROW = 0.25f        // total growth cap per dimension, centred on the box
    const val LINE_HEIGHT = 1.2f
    fun fit(text: String, box: PageText.Box, others: List<PageText.Box>, imgW: Int, imgH: Int,
            minSize: Float, maxSize: Float, width: (String, Float) -> Float): Fitted
}
```
Order: largest size in [minSize, maxSize] (step 1f) whose word-wrapped lines fit `box`; else at `minSize` grow toward the cap, stopping at image edges and any `others` rect, per side; else cut lines to what fits and end the last with "…" (`cut = true`). A word wider than the area is broken by characters.

- [ ] **Step 1: Failing tests** (measure: `val m = { s: String, z: Float -> s.length * z * 0.5f }`)
```kotlin
@Test fun shortTextUsesLargestSize()   // "Oui" in 200x100, max 40 → size 40, one line, area == box, !cut
@Test fun longTextShrinks()            // size < max, every line m(line,size) <= box width, lines*size*1.2 <= height
@Test fun growsAtMost25Percent()       // needs more room: area width <= 1.25*w and height <= 1.25*h, !cut
@Test fun neverEntersNeighbour()       // neighbour 2 px to the right: area.r <= neighbour.l
@Test fun cutsWithEllipsis()           // huge text: cut == true, lines.last().endsWith("…")
@Test fun longWordIsBroken()           // 80-char word: no line wider than area
```
Write each with concrete boxes and asserts as in the comments.
- [ ] **Step 2:** Run → FAIL. **Step 3:** Implement. **Step 4:** PASS. **Step 5:** Commit `feat: çeviriyi kutuya sığdırma`.

### Task 3: Persistent AI line cache

**Files:** Create `ai/AiCache.kt` · Modify `app/build.gradle.kts` (add `testImplementation("org.json:json:20240303")`) · Test `app/src/test/java/app/puzyr/AiCacheTest.kt`

**Interfaces:**
```kotlin
class AiCache(private val file: File, private val max: Int = 4000) {
    data class Hit(val tr: String, val fixed: String?, val source: String)
    fun get(ru: String, lang: String): Hit?          // null if stored text fails LangCheck.foreign(tr, lang)
    fun all(lines: List<String>, lang: String): List<Hit>?   // null if any line is missing
    fun put(lines: List<String>, lang: String, b: Notes.Balloons)   // writes file (tmp + rename)
}
```
- [ ] **Step 1: Failing tests:** `roundTripAcrossInstances` (put, new `AiCache(file)`, `get` equals); `allIsNullIfOneLineMissing`; `otherLanguageIsSeparate`; `corruptFileIsEmpty` (write `"{oops"`, `get` returns null, `put` then works); `foreignTextIgnored` (put "tout pequeño" fr → `get` null).
- [ ] **Step 2:** FAIL. **Step 3:** Implement (oldest entries dropped beyond `max`). **Step 4:** PASS. **Step 5:** Commit `feat: kalıcı yapay zeka satır önbelleği`.

### Task 4: Page memory

**Files:** Create `store/Pages.kt` · Test `app/src/test/java/app/puzyr/PagesTest.kt`

**Interfaces:**
```kotlin
data class RegionText(val machine: String?, val ai: String?, val source: String?, val fixed: String? = null)  // fixed: AI-corrected Russian
data class SavedPage(val id: String, val lastOpened: Long, val hash: List<Long>, val width: Int, val height: Int,
                     val regions: List<Region>, val texts: Map<String, List<RegionText>>)  // lang → per region
object PageHash {
    fun of(lum: IntArray, w: Int, h: Int): List<Long>    // 256 bits: 17x16 block means, top 8 % and bottom 12 % excluded
    fun distance(a: List<Long>, b: List<Long>): Int
    const val MAX_DISTANCE = 8
}
class Pages(private val root: File) {
    fun save(p: SavedPage, jpeg: ByteArray?)           // root/<id>/page.json (+ page.jpg)
    fun find(hash: List<Long>, w: Int, h: Int): SavedPage?   // closest within MAX_DISTANCE, same size
    fun touch(id: String, now: Long); fun delete(id: String); fun deleteAll(); fun count(): Int
    fun cleanup(now: Long)                              // removes pages with now - lastOpened > KEEP_MS, and unreadable folders
    companion object { const val KEEP_MS = 10L * 24 * 60 * 60 * 1000 }
}
```
- [ ] **Step 1: Failing tests** (`TemporaryFolder`): `roundTrip` (FREE region path and two languages survive); `findNeedsSameSizeAndCloseHash` (flip 8 bits → found, 9 → null, other height → null); `cleanupByLastOpened` (age KEEP_MS+1 removed; old page `touch`ed now stays); `corruptPageIgnored` (garbage `page.json`: `find` skips it, no throw, `cleanup` removes it); `hashIgnoresBars` (change only top 5 % of `lum` → distance 0; change the middle → distance > MAX_DISTANCE).
- [ ] **Step 2:** FAIL. **Step 3:** Implement. **Step 4:** PASS. **Step 5:** Commit `feat: sayfa hafızası`.

### Task 5: Reading and translating regions

**Files:** Create `capture/PageFlow.kt` · Modify `ocr/TextFinder.kt` (return unchanged; add `fun toRegions(list: List<Balloon>): List<Region>`) · Test `app/src/test/java/app/puzyr/PageFlowTest.kt`

**Interfaces:**
- Consumes: Tasks 1, 3, 4; `Ocr.read(ctx, bmp, fullScreen=false)`, `Ocr.cleanBlock`, `Translator.translate(ru, lang)`, `History.findTranslation/add/save`, `Notes.askBalloons(ctx, lines, lang, img, onTry)`, `Notes.worthAsking`, `Notes.sources`.
- Produces:
```kotlin
enum class Phase { IDLE, CHOOSE, SELECTING, CONFIRM, TRANSLATED }
class PageDeps(val read: suspend (Region) -> Pair<String, Int>,
               val machine: suspend (String, String) -> String?,
               val ai: (suspend (List<String>, String) -> Notes.Balloons)?,   // null: no source
               val cache: AiCache)
object PageTranslator {
    /** Emits after each step: read texts, machine translations, then AI. force=true skips the cache. */
    suspend fun run(regions: List<Region>, lang: String, deps: PageDeps, force: Boolean,
                    onUpdate: (List<Region>, List<RegionText>) -> Unit)
    fun shown(t: RegionText): String?      // ai ?: machine; null → region is not painted
}
```
Rules: `RegionText.fixed` is filled from `Balloons.fixed` (and from the cache hit). Regions that already have `ru` (auto-found) are not re-read. Blank `ru` → `RegionText(null,null,null)`, not sent to AI. AI is called only if some non-blank line is `worthAsking`, and the cache lacks a line or `force`. AI exception → keep machine texts and report through `onUpdate` unchanged. Freehand read (in the `read` wiring of Task 6): crop the bounding box, paint everything outside the path white, then OCR.

- [ ] **Step 1: Failing tests** (`runBlocking`, fake deps counting calls): `cachedPageSendsNoRequest` (aiCalls == 0); `oneNewLineSendsOneRequestWithAllLines` (aiCalls == 1, sent size == 3); `forceAsksAgain` (aiCalls == 1 with full cache); `blankRegionNotPaintedNotSent` (`shown` == null; sent list excludes it); `aiFailureKeepsMachine`; `machineFailureAndNoAi` (`shown` == null).
- [ ] **Step 2:** FAIL. **Step 3:** Implement. **Step 4:** PASS. **Step 5:** Commit `feat: alanları oku ve çevir`.

### Task 6: Selection layer, painted page, memory (three reviewable parts: 6a, 6b, 6c)

**Files:** Create `capture/PageSelect.kt`, `capture/PageOverlay.kt`, `capture/PagePanel.kt` · Modify `capture/CaptureActivity.kt` (remove `balloons/balloonTr/active/manualOrder/numbering/aiTr…/balloonAiCache/BalloonList` and the numbering gesture/badge code; host the new flow)

- **6a** selection layer, bubble, tool strip, CHOOSE/SELECTING/CONFIRM.
- **6b** `PageTranslator` wiring, painted overlay, detail tap, language switch.
- **6c** page memory on open, Yeniden çevir, Sil.

**Interfaces:**
```kotlin
@Composable fun PageSelectLayer(shotW: Int, shotH: Int, sel: Selection, tool: RegionKind, auto: Boolean,
                                mode: TextFinder.OrderMode, onChange: (Selection) -> Unit)
@Composable fun FloatingBubble(label: String, onClick: () -> Unit)          // draggable "П" with region count
@Composable fun PageOverlayLayer(shotW: Int, shotH: Int, regions: List<Region>, texts: List<RegionText>,
                                 onTap: (Region) -> Unit)                    // white fill = rect or path, text from Fit.fit
```
Behaviour:
- Tüm ekran → `CHOOSE` panel: **Otomatik** / **Elle**, plus the order chips (existing `OrderBar` modes) for auto.
- Otomatik: `TextFinder.find` → `SELECTING`; drag draws a new box, long press deletes, tap toggles the number when mode is MANUAL. If nothing is found, stay in `SELECTING` with a toast "Yazı bulunamadı. Kutuyu sen çizebilirsin." (replaces the old whole-screen OCR fallback).
- Elle: tool strip `▭ kutu · ✎ serbest · ↶`; each shape is the next number. The strip sits on the screen edge and can be dragged.
- Bubble tap → `CONFIRM`: "%d alan seçildi", **Geri dön**, **Onayla** (disabled at 0).
- Onayla → `TRANSLATED`, panel collapsed to the bubble; a small progress line while running. Page saved after each `onUpdate` once something is shown.
- Tap a painted region → existing detail flow (`selection = crop to false; process(crop, false, text.fixed ?: ru)`, so the AI's OCR fix is used as today), with "← Sayfaya dön".
- Changing language with the TR/EN/FR chips re-runs `PageTranslator.run` for the new language on the open page (quick translation, at most one AI call).
- `Fit.fit` is called with `minSize` = 12.sp and `maxSize` = 22.sp converted to image px with the view-to-image scale.
- Bubble tap in `TRANSLATED` → panel: **Yeniden çevir** (`force = true`), **Sil**, **Hepsini sırayla biriktir**, **Kapat**.
- On open: `Pages.cleanup(now)`, then `find` by hash; a hit opens `TRANSLATED` immediately, `touch`es it, and fills the current language if missing (one request at most, spec decision 9).
- Hit-testing and drawing convert view ↔ image coordinates with the same scale as today's `cropFromView`.

- [ ] **6a:** implement; `./gradlew -q testReleaseUnitTest assembleRelease` → no errors; commit `feat: tam ekran alan seçimi`.
- [ ] **6b:** implement; same command → no errors; commit `feat: çeviriyi sayfanın üstüne yazma`.
- [ ] **6c:** implement; same command → no errors; `CaptureActivity.kt` shorter than today (944 lines); commit `feat: sayfa hafızasını bağla`.

### Task 7: Settings card, strings, docs, device check

**Files:** Modify `settings/SettingsActivity.kt` (card "Kayıtlı sayfalar": count + **Hepsini sil** with a confirm tap), `ui/I18n.kt` (every new `S()` string, FR and EN), `docs/tasarim.md` only if the training session is finished · Test `app/src/test/java/app/puzyr/I18nTest.kt`

- [ ] **Step 1: Failing test** `newStringsTranslated`: for each new Turkish key (list them in the test), `I18n.lang.value = "fr"` / `"en"` → `S(key) != key`.
- [ ] **Step 2:** FAIL. **Step 3:** Add strings and the card. **Step 4:** PASS, then `testReleaseUnitTest assembleRelease`.
- [ ] **Step 5:** Manual check on a phone or emulator, record results: auto and manual (box + freehand) selection with the page fully visible; bubble opens panel; white fill follows a freehand shape; tap shows details; reopen the same screen → instant, no AI request; Yeniden çevir; Sil; Settings › Hepsini sil.
- [ ] **Step 6:** Commit `feat: kayıtlı sayfalar ayarı ve metinler`.
