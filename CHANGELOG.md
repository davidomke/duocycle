# Changelog

## v0.3.31 — 2026-12-29

- Pair-name matching generalized: names like
  0028_01_Top_Pixar_..._Jessie / 0028_02_Bottom_Pixar_..._Buzz
  (01/02 sequence before the Top/Bottom word, different character
  name after it) now pair up instead of scanning as two half-pairs
  shown on both screens. PairParser first groups by exact prefix
  as before, then merges orphan half-pairs whose prefixes differ
  only by the trailing 01/02 sequence, when exactly one orphan top
  and one orphan bottom share the normalized base; a purely
  numeric base also needs a shared stem after the role word.
  Leading Top_/Bottom_ names pair by leading id. The role word
  must be its own [-_]-delimited token, so laptop/desktop never
  match; existing -top/-bottom packs parse identically and
  orphans stay half-pairs. Diagnostics now shows complete pairs /
  half-pairs / singles. Rescan the folder after installing.
  Unit-tested in build-apk.sh (Jessie/Buzz, Hulkbuster/Hulk,
  leading role, named base, laptop/desktop/mountaintop, orphans,
  numeric-without-stem, ambiguous base).

## v0.3.30 — 2026-12-29

- Shuffle without repeats: new Cycle-card switch under Shuffle.
  Shuffle draws come from a persisted bag holding every picture
  once, so nothing repeats until the whole folder has shown; the
  bag then refills without repeating the showing picture. The bag
  (entry keys, plus a known-keys list) survives restarts and
  updates; favorites shown by the boost and manager tap-to-show
  leave the bag; rescans drop vanished pictures and slot new ones
  into the remaining bag at shuffled positions without resurrecting
  already-shown ones. The switch sub-line and Diagnostics show
  "bag: N of M left/remaining"; Now Showing reads "shuffled, no
  repeats". Turning it on turns Shuffle on, turning Shuffle off
  turns it off; the bag is kept while off. Previous and
  folder-order mode unchanged. Pure ShuffleBag logic unit-tested
  (full-round permutation, refill boundary, stale keys, boost
  removal, rescan reconcile).

## v0.3.29 — 2026-12-27

- Tier counts in the Cycle card: each timer heading now shows how
  many pictures are in that tier — "Gold stay — N pictures" with
  the gold-stars vs priority-name breakdown underneath, "Silver
  stay — N pictures", "Everything else — N pictures" (total minus
  both tier pools). Counts refresh live on star cycling,
  priority-names save, folder rescan, and exclude/restore in the
  favorites manager, from the same FavCounts the boost line and
  Diagnostics read. Count-label/breakdown/others math is pure
  FavoritesPolicy logic with unit tests.

## v0.3.28 — 2026-12-26

- Favorite tiers: gold = most beloved, silver = secondary
  favorites. Tapping the star (app, widget, notification shade)
  cycles none -> silver -> gold -> none, with gold/silver/outline
  star colors and tier toasts/labels. Priority-name pictures are
  auto-gold; existing manual stars migrate to silver untouched
  (favoriteKeys is now the silver set, new goldKeys set, kept
  disjoint). A manual tier wins over auto: manual silver demotes
  an auto-gold picture, excludes suppress only auto-gold, and
  cycling an auto-gold picture to none excludes it. Three timers:
  Gold stay (the old Favorites-stay pref), Silver stay (defaults
  to the old favorites timer, so behavior is preserved until
  separated), Everything else; scheduling, reschedule-on-change
  and the advance guard all follow the showing picture's tier.
  Boost turns pick gold vs silver weighted 3:1 when both pools
  are non-empty (uniform within the chosen tier, no immediate
  repeat, cross-tier rather than repeat), so beloved pictures
  outrank a large silver pool while the rest of the folder still
  cycles normally. Favorites manager gains Gold / Silver /
  Auto-gold / Excluded sections with promote/demote and
  remove/exclude/restore buttons; Diagnostics shows tier counts
  and the current tier. Pure tier/weighted-pick/timer logic
  unit-tested (tier matrix, 75% gold over 400 draws, tier timers).

## v0.3.27 — 2026-12-25

- Offset-aware draw fix: a picture could sit shifted right with a
  flat solid column down the left of both Duo screens. A launcher
  may give the wallpaper a scrolling surface wider than the display
  and report the visible window through onOffsetsChanged; the
  engine ignored offsets/desired size, centred on the whole
  surface, drew to cached surface dims, and never painted behind a
  centre-crop frame, so stale columns could survive at an edge.
  Now: backdrop painted over the full canvas before every frame,
  drawing uses actual canvas dims, cover-crop centres on the
  visible window clamped to cover the whole canvas, Top/Collage
  lay out inside the visible window, role/buildFrame use visible
  dims, and Diagnostics shows surface/desired/offset per engine
  and on the Last draw line. New pure WallpaperLayout + tests.

## v0.3.26 — 2026-12-24

- Notification-shade controls: opt-in toggle (default off) in a new
  NOTIFICATION CONTROLS card posts one quiet ongoing low-importance
  notification naming the current picture, with Prev / Star / Next
  actions and the next-change countdown; tapping it opens DuoCycle.
  POST_NOTIFICATIONS is asked only when the toggle is tapped on
  (Android 13+); denying keeps it off with the Settings route
  explained on the card. Actions reuse the widget advance/previous/
  star paths and repaint widgets + notification together. No
  foreground service: the wallpaper service posts/cancels, every
  change path refreshes via the widget update funnel, and the
  notification removes itself when toggled off or when DuoCycle is
  no longer the live wallpaper. Filename hidden on the lock screen
  (generic public version). Diagnostics shows toggle/permission/
  wallpaper state.

## v0.3.25 — 2026-12-24

- Portrait-fit root fix: Top/Collage contain only engages when a
  picture is meaningfully wider than the screen (containing would
  leave over ~28% spare). Near-matching portrait art (e.g. aspect
  0.56 on a 0.45 phone, ~20% spare) was being pushed up with
  gradient below in Top mode even though centre-crop fill is
  perfect; it now always fills, whatever Portrait fit says.
  Smart zoom (<=18% spare) unchanged; square/landscape pictures
  and trimmed wide baked bands still Top/Collage. Diagnostics
  "Last draw" shows effective=fillPortrait spare=N%.

## v0.3.24 — 2026-12-24

- Adaptive backdrop: Top/Collage spare screen no longer always
  uses the fixed teal-purple gradient, which seamed hard against
  white-background product shots. The backdrop gradient is now
  derived from the picture's own border colour (robust edge mean,
  desaturated, blended toward the teal-purple identity with weight
  growing as the picture darkens): light pictures get a light
  backdrop continuing their background, dark pictures stay near
  the identity gradient. Collage blends both panels' borders.
  Diagnostics "Last draw" shows backdrop=#RRGGBB.

## v0.3.23 — 2026-12-24

- Letterbox false-positive fix 2: a bright subject centred in a
  dark scene (original-Xbox green orb on near-black) was still
  trimmed — its empty dark background is indistinguishable from
  baked bars by row detail alone, with no sharp run to veto.
  Detection now requires positive baked-padding evidence per bar:
  solid near-black/near-white uniform fill, or blurred fill whose
  mean colour tracks the band's mean colour (or nearest band edge
  strip) at 0.35x-1.25x magnitude with matching hue direction, so
  darkened blurred fill still counts. The Xbox bars measured
  ~0.15x the band mean magnitude with high luminance variance —
  scene background, not padding — and no longer trim. True
  blurred/solid baked bars, including small ones, still trim.

## v0.3.22 — 2026-12-24

- Letterbox false-positive fix: a full-body figure on a solid
  backdrop (dark head/legs, bright torso) could be misread as a
  wide picture with baked blurred bars, trimming head and legs.
  Detection now vetoes when a sharp run sits inside a supposed
  bar (blurred bars have none; a figure's head/feet do) and
  requires bar detail under 20% of band detail (was 35%). True
  blurred/solid baked bars, including small ones, still trim.

## v0.3.21 — 2026-12-24

- Locate / delete the showing picture: NOW SHOWING gains "Open in
  Files" (ACTION_VIEW on the SAF document, falling back to opening
  the parent folder) and "Delete picture" with a confirm dialog —
  a matched pair deletes both top and bottom files. After deleting,
  the folder rescans preserving cycle state, the following picture
  shows, and the deleted entry's star/exclude are cleared.
- Folder picks now request write access too. Folders picked by
  older builds are read-only, so the first delete offers a one-time
  re-pick of the same folder; a same-folder re-pick now rescans
  preserving position/history/stars instead of resetting the cycle,
  then reopens the delete confirm.

## v0.3.20 — 2026-12-23

- Separate cycle timers: "Favorites stay" (5/15/30/60/120 min)
  for starred and priority-name pictures, "Everything else"
  (1/5/15/30/60) for the rest. Both start at the existing
  interval, so behaviour is unchanged until separated. The
  showing picture's class sets its stay; starring/unstarring,
  excluding, editing priority names, or toggling auto-favorites
  reschedules it under its new class. The scheduled interval is
  stored with the next-change time so the advance guard uses
  the timer that governed the showing picture.

## v0.3.19 — 2026-12-22

- Smart zoom: a picture that nearly fills the portrait screen
  (or its collage half) no longer shows small bars. When
  contain-fitting would leave 18% or less of the panel spare,
  DuoCycle zooms in slightly and centre-crops to fill the panel
  (clipped, so collage overflow never crosses the divider).
  Larger spare keeps the Top/Collage gradient layout exactly.
- Small baked-in blurred bars are now detected too (each bar
  >=3%, total <=22%, stricter detail ratio) — a near-full
  picture pasted into a tall canvas, e.g. a Mario pattern with
  ~8% + ~5% blurred bars, previously filled the screen
  bars-and-all because each bar was under the old 10% floor.
  The trimmed band then smart-zooms to fill. Diagnostics
  "Last draw" notes effective=smartZoom with the spare percent.

## v0.3.18 — 2026-12-22

- Favorites manager: CYCLE card "View favorites (N)" opens the
  whole boost pool — starred pictures first (gold, Remove star),
  then auto-favorites by priority name (teal, labeled with the
  matched name), counts header, lazy capped thumbnails, scrollable
  list that recycles rows. Tap a picture to show it now (Previous
  history push, schedule reset). Empty pool explains how to add.
- Per-picture exclude for auto-favorites: Exclude keeps a
  name-matched picture out of the pool without editing priority
  names; it stays listed dimmed with Restore. Excludes are keyed by
  entry prefix like stars (survive rescans); a star beats an
  exclude, and starring clears it. Pool counts, widget star, and
  boost picks all honor excludes.

## v0.3.17 — 2026-12-22

- Colour-harmony collage fallback: when no picture matches by
  filename/subfolder, the bottom panel is no longer the next wide
  file in line (Rosalina galaxy art over a Relient K band photo).
  Nearby suitable pictures (scan capped at 240 entries, at most 72
  suitable) are scored by visual harmony with the current one —
  saturation-weighted mean hue, saturation and brightness from a
  tiny <=48px decode, cached per URI; similar hues score highest,
  complementary hues well, the clash zone lowest, achromatic
  pictures neutral. Name matches still win. Diagnostics "Last
  draw" shows the harmony score and hues.
- Name-matched partners may now be somewhat portrait (aspect
  >= 0.60 instead of square-or-wider): character art is usually
  portrait, so portrait variants of the matched subject were all
  rejected and the pairing fell through to an unrelated picture.
  A shared character token always cleared the score threshold;
  suitability was the blocker.
- Compound filename tokens match: powergirl finds power_girl
  (prefix/suffix containment at 60% score; buried substrings like
  a-name-in-a-longer-word still do not match).

## v0.3.16 — 2026-12-22

- Smarter Collage pairing: the bottom panel now MATCHES the top
  picture instead of being the next wide file. The whole folder is
  scored by shared filename tokens (band/franchise/person names,
  weighted by rarity so a token two files share beats one hundreds
  share), same-subfolder bonus, and close numeric prefixes; generic
  and scene words (wallpaper, photo, live, beach, album...) are
  stripped first. Best matches are bounds-checked in score order
  (capped), choice cached per picture, deterministic with
  nearest-forward tie-break. No name match anywhere falls back to
  the previous next-suitable-picture scan. Entries now record their
  subfolder (new TSV column, preserving rescan backfills it).
  Diagnostics "Last draw" shows partner + match score/shared tokens.

## v0.3.15 — 2026-12-22

- Gradient backdrop polish: wherever a picture doesn't fill the
  screen (Collage gaps, Top mode below the photo, fallback screen)
  the backdrop is now a richer teal -> teal-blue -> deep purple
  diagonal gradient matching the app header / widget frame palette.
  The old stops were so dark the collage middle gap read as flat
  navy. Dim overlay behavior unchanged.

## v0.3.14 — 2026-12-22

- LAUNCH FIX. v0.3.12/13 were broken builds: three helper methods
  were declared `static` inside the non-static wallpaper engine
  inner class, which javac rejects at Java 8 source level, and the
  build script piped javac through grep with `|| true`, swallowing
  the failure. The shipped APKs contained only 10 of 86 classes —
  no MainActivity, no wallpaper service — so v0.3.12 crashed and
  v0.3.13 would not launch. The helpers are instance methods now;
  the build fails loudly on any compile error, asserts >=40
  compiled classes, and asserts MainActivity/DuoCycleApp/service/
  widgets are present in the APK dex before signing off.
- MainActivity launch hardening: defaults/schedule/refresh/
  backfill/update-check are each guarded so a diagnostics or
  refresh failure logs instead of blocking launch.

## v0.3.13 — 2026-12-22

- Crash hardening after a v0.3.12 crash on install: letterbox
  detection now runs on a tiny (<=128x256) decode, fully guarded —
  HARDWARE-config bitmaps, decoder failures and OOM degrade to
  "no baked bars" and cache a negative instead of killing the
  wallpaper process. Frame building and drawing catch Throwable and
  fall back to the gradient. Image decode catches Throwable (OOM is
  an Error) and caps decoded size at ~10MP so panorama/tall-strip
  files can't decode at full size. Crop rects are clamped/validated.
- Uncaught exceptions now write their stack trace to SEND-ME.log
  before the process dies.

## v0.3.12 — 2026-12-22

- Baked-in letterbox bars trimmed for Portrait fit: many downloaded
  wallpapers are a wide picture pasted into a tall canvas with
  blurred bars baked into the file. That file is portrait, so
  Top/Collage never engaged and the band + blurred fill showed in
  every mode. DuoCycle now detects the sharp band between
  low-detail bars (both bars substantial, band wide) and trims to
  it before Top/Collage layout; collage partners with baked bars
  count as suitable too. True portrait photos and Center mode are
  untouched.
- Diagnostics shows the last draw decision (mode, surface, image
  aspect, effective fit, partner/fallback reason); every draw logs
  the same line to SEND-ME.log.

## v0.3.11 — 2026-12-22

- Portrait fit (single-screen phones): new Center / Top / Collage
  setting in the Single Screen card for wide photos that don't fill a
  tall screen. Center is the original centre-crop fill and stays the
  default. Top shows the whole photo fit-by-width anchored up high
  with a gradient below. Collage stacks the whole photo over the next
  wide/square picture in the folder with a thin divider — pairing is
  deterministic, falls back to Top when no partner is nearby, and
  Prev/Next/history/widget filename still refer to the main picture.
  Portrait-enough photos and dual-screen surfaces are untouched.

## v0.3.10 — 2026-12-22

- Priority-name matching fix: names now match against the full
  filename plus the subfolder name, not just the pair prefix. Before,
  a name after `-top`/`-bottom` (`beach-top-alex.jpg`) or only in the
  subfolder (`Alex/IMG_1234.jpg`) scored "no filenames match".
  First app open after updating silently rescans once to pick this
  up, preserving cycle position, Previous history and schedule.
- Saving Priority names now toasts "X of Y pictures match by name";
  a zero result explains the filename/subfolder rule, and Diagnostics
  shows the same counts plus the hint when nothing matches.

## v0.3.9 — 2026-12-22

- Widget translucency, round 2: the gradient frame is now border-only
  (9-patch with a transparent center) — before, it filled the whole
  widget behind the card, so the "translucent" card only darkened the
  gradient and the wallpaper never showed. Mini card 33% alpha (Prev
  pill 45%, Next 75%), Countdown strip 55%, text shadows for
  readability over bright art.
- Long picture names wrap onto a second line on both widgets (breaks
  after `_`/`-` and at camelCase humps) instead of middle-ellipsizing
  into one solid line.

## v0.3.8 — 2026-12-22

- Widget polish: Mini card is translucent so the wallpaper shows
  through; Prev/Next pills stretch to the widget's full height and
  pill + filename text scale with placed height (resize-aware).
  Countdown widget bottom strip translucent; photo area unchanged.

## v0.3.7 — 2026-12-22 (first public release)

- First public release on GitHub (github.com/davidomke/duocycle):
  matched-pair live wallpaper for dual-screen handhelds + phones,
  Countdown and Mini widgets, Prev/Next history, star favorites with
  user-editable Priority names and boost cadence, strict double-tap,
  and self-update from GitHub Releases (Obtainium works too).
- Priority names start empty — each user types their own.
- Generic generated sample art and countdown defaults; no personal
  photos or names bundled.

## v0.3.6 — 2026-12-22 (public-ready)

- **Priority names are user-editable**: CYCLE card field + Save; any
  filename containing one of your names as a word joins the favorites
  pool. Names start empty; each user types their own.
- **Generic defaults**: bundled sample pairs and the countdown default
  photo are now DuoCycle's own generated art; fresh-install countdown
  is "Countdown", 7 days out. Existing installs' title/target/photo
  are untouched.
- **Self-update from GitHub Releases**: Updates card + quiet daily
  check, download with progress, system installer hand-off. Also works
  with Obtainium.

## v0.3.5 — 2026-12-22

- Second, compact **DuoCycle Mini** widget: Prev | picture name | Next
  in one ~4×1 row. Big widget renamed "DuoCycle Countdown" in the
  picker. Both widgets stay in sync.

## v0.3.4 — 2026-12-22

- **Favorites boost**: star pictures (widget/app) and auto-favorite by
  name; every 2nd/3rd/4th change can pick from the favorites pool.

## v0.3.3 — 2026-12-22

- **Previous button** on the widget and in the app, history-based so
  Shuffle revisits actually-shown pictures in reverse.

## v0.3.2 — 2026-12-20

- Fixed rapid advancing on phones: strict double-tap gesture with a
  visible toggle (off by default on single-screen phones), interval
  guards, last-advance reason in Diagnostics.

## v0.3.1 — 2026-12-20

- Widget polish (gradient frame, countdown chip, Next pill) and a new
  adaptive icon (two screens + cycle arrows).

## v0.3.0 — 2026-12-20

- Card UI redesign: Now Showing thumbnails, chip pickers, collapsed
  diagnostics.

## v0.2.x — 2026-12-19

- Combined countdown + wallpaper-controls widget; widget photo follows
  the active wallpaper; multi-display declaration fix so both Duo
  screens cycle matched pairs.

## v0.1.0 — 2026-12-19

- First build: matched-pair live wallpaper, 1/5/15/30/60-minute cycle,
  shuffle, dim, double-tap, single-screen phone mode, diagnostics.
