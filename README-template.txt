DuoCycle — dual-screen wallpaper cycler + widgets
BUILD: __STAMP__  (check this matches the app header and the APK filename)
Package: com.davidomke.duocycle
Status: v0.3.31, github.com/davidomke/duocycle
  - PAIR NAMES (v0.3.31): pair detection now understands names
    like 0028_01_Top_Pixar_..._Jessie / 0028_02_Bottom_Pixar_...
    _Buzz, where a 01/02 sequence sits before the Top/Bottom word
    and the character name differs after it. Before, those scanned
    as two half-pairs, so Jessie showed on both screens instead of
    Jessie on top and Buzz below. Leading Top_/Bottom_ names pair
    too. Existing -top/-bottom packs are unchanged, and words like
    laptop/desktop still do not count. After installing, tap
    Rescan in the WALLPAPER FOLDER card so the folder is re-read
    with the new matching; Diagnostics now shows complete pairs,
    half-pairs, and singles.
  - SHUFFLE WITHOUT REPEATS (v0.3.30): new switch in the CYCLE
    card under Shuffle. Shuffle draws come from a bag holding
    every picture once, so nothing repeats until the whole folder
    has shown; then the bag refills (never repeating the picture
    on screen). The bag survives restarts and updates, favorites
    shown by the boost leave the bag too, and a rescan drops
    deleted pictures and slots new ones into the remaining bag
    without bringing back ones already shown this round. The
    switch shows "bag: N of M left", and Diagnostics shows the
    same count. Turning it on turns Shuffle on; turning Shuffle
    off turns it off. Previous and folder-order mode are
    unchanged.
  - TIER COUNTS (v0.3.29): the CYCLE card now shows how many
    pictures are in each tier beside its timer — "Gold stay —
    N pictures" with the breakdown of gold stars vs priority-name
    pictures underneath, "Silver stay — N pictures", and
    "Everything else — N pictures". Counts update live when you
    cycle a star, save priority names, rescan the folder, or
    exclude/restore a picture in View favorites.
  - FAVORITE TIERS (v0.3.28): gold = most beloved, silver =
    secondary favorites. Tap the star (app, widget, or shade) to
    cycle a picture none -> silver -> gold -> none; the star shows
    gold, silver, or outline. Priority-name pictures are auto-gold;
    your existing stars become silver, untouched. Three timers in
    the CYCLE card: Gold stay (your old Favorites-stay setting),
    Silver stay (starts at that same value), Everything else.
    Boost turns favor gold 3-to-1 over silver when both exist, so
    beloved pictures come up most, silver still visits, and the
    rest of the folder stays an occasional surprise. View
    favorites now has Gold / Silver / Auto-gold / Excluded
    sections with promote/demote buttons; a manual silver demotes
    an auto-gold picture, and cycling an auto-gold picture to
    none excludes it. Diagnostics shows tier counts + current tier.
  - OFFSET-AWARE DRAW (v0.3.27): fixes a picture shifted right
    with a flat solid column down the left of both Duo screens.
    A launcher can give the wallpaper a scrolling surface wider
    than the display and report the visible window via offsets;
    DuoCycle ignored that, centred on the whole surface, and
    never painted behind a centre-crop frame, so stale columns
    could survive at an edge. Now every frame paints the backdrop
    over the full canvas first, draws to the actual canvas size,
    centres the crop on the visible window (clamped to cover the
    whole canvas), and lays Top/Collage out in the visible
    window. Diagnostics shows surface/desired/offset per engine
    and on the Last draw line.
  - NOTIFICATION CONTROLS (v0.3.26): new NOTIFICATION CONTROLS
    card with a "Prev / Next in notification shade" switch, OFF by
    default. Turning it on asks for notification permission
    (Android 13+, only from that tap) and posts one quiet ongoing
    notification naming the current picture, with ‹ Prev, ★ and
    Next › buttons and the next-change countdown. Tap the
    notification to open DuoCycle. It updates on every picture
    change, never makes a sound, hides the filename on the lock
    screen, and removes itself if you switch wallpapers or flip
    the switch off. Denying permission keeps it off, with the
    Settings route explained on the card.
  - NEAR-MATCHING PORTRAIT FILLS (v0.3.25): Top/Collage contain
    only engages when a picture is meaningfully wider than the
    screen (containing would leave over ~28% spare). Portrait art
    close to the screen's shape always centre-crop fills instead
    of being pushed up with gradient below. Diagnostics "Last
    draw" shows effective=fillPortrait. Square/landscape pictures
    and trimmed wide baked bands still Top/Collage as before.
  - ADAPTIVE BACKDROP (v0.3.24): Top/Collage spare screen no
    longer always uses the fixed teal-purple gradient, which seamed
    hard against white-background product shots. The backdrop is
    now derived from the picture's own border colour, blended
    toward the teal-purple identity: light pictures get a light
    backdrop that continues their background, dark pictures stay
    near the identity gradient. Collage blends both panels'
    borders. Diagnostics "Last draw" shows backdrop=#RRGGBB.
  - LETTERBOX FALSE-POSITIVE FIX 2 (v0.3.23): a bright subject
    centred in a dark scene (original-Xbox green orb on near-black)
    was still trimmed, because its empty dark background looks like
    baked bars by detail alone. A bar now needs positive evidence
    it is baked padding: solid near-black/near-white uniform fill,
    or blurred fill whose mean colour tracks the picture band's
    mean colour (darkened blurred fill still counts). Dark scene
    background around a bright subject no longer trims; true
    blurred/solid baked bars, including small ones, still do.
  - LETTERBOX FALSE-POSITIVE FIX (v0.3.22): a full-body figure
    on a solid backdrop (dark head/legs, bright torso) could be
    misread as a wide picture with baked blurred bars, trimming
    head and legs. Detection now vetoes when sharp content sits
    inside a supposed bar and requires bars to be much lower
    detail; true blurred/solid baked bars still trim.
  - LOCATE / DELETE (v0.3.21): NOW SHOWING gains "Open in Files"
    (opens the showing picture, or its parent folder if no viewer
    handles it) and "Delete picture" (confirm first; a matched pair
    deletes BOTH top and bottom files). After deleting, the cycle
    rescans and lands on the following picture; its star/exclude are
    cleared. Folders picked before this build are read-only, so the
    first delete asks for a one-time re-pick of the same folder to
    grant write access — place, stars and history are preserved.
  - SEPARATE TIMERS (v0.3.20): the CYCLE card now has two timers —
    "Favorites stay" (5/15/30/60/120 min) for starred and
    priority-name pictures, and "Everything else" (1/5/15/30/60)
    for the rest. Both start at your current interval, so nothing
    changes until you separate them (e.g. favorites 60, others 15).
    The showing picture's class sets how long it stays; starring or
    unstarring it, excluding it, or editing priority names moves it
    to the matching timer from that moment. Widget "next change"
    and Diagnostics show the current class and scheduled timer.
  - SMART ZOOM (v0.3.19): a picture that nearly fills the screen
    (or its collage half) no longer shows small bars — when
    showing it whole would leave 18% or less of the panel spare,
    DuoCycle zooms in slightly and centre-crops to fill, minimal
    crop. Small baked-in blurred bars (a near-full picture pasted
    into a tall canvas) are now detected and trimmed too, then
    smart-zoomed. Pictures with lots of spare space keep the
    Top/Collage gradient layout exactly. Diagnostics "Last draw"
    notes effective=smartZoom with the spare percent.
  - FAVORITES MANAGER (v0.3.18): CYCLE card -> "View favorites"
    opens the whole pool: starred pictures first (gold, "Remove
    star"), then auto-favorites by priority name (teal, labeled with
    the name they matched), thumbnails + names, counts header. Tap a
    picture to show it now (Previous still walks back). Auto-favorites
    you don't want boosted can be Excluded per picture — they stay
    listed, dimmed, with Restore; excluding never touches the
    priority-names list, and starring an excluded picture brings it
    back. Empty pool explains how to add favorites.
  - COLOUR-HARMONY COLLAGE FALLBACK (v0.3.17): when no picture
    matches by name, the bottom panel is no longer just the next
    wide file — nearby suitable pictures are scored by colour
    harmony with the top one (similar or complementary hue, similar
    brightness, from a tiny decode cached per picture), so galaxy
    art pairs with deep blue/purple instead of a beige daylight
    band photo. Name matches still win, and may now be somewhat
    portrait (character art usually is) instead of needing to be
    square-or-wider. Compound names match too: powergirl finds
    power_girl. Diagnostics "Last draw" shows the harmony score.
  - SMARTER COLLAGE PAIRING (v0.3.16): the bottom collage picture
    now MATCHES the top one. DuoCycle scores the whole folder by
    shared filename words (band/franchise/person names, rare words
    count most), same subfolder, and close numbering, then picks the
    best match that panels well — a Switchfoot live photo pairs with
    Switchfoot art anywhere in the folder, not whatever band is
    next. No name match anywhere falls back to the old next-suitable
    picture. Same picture always pairs the same way; Diagnostics
    "Last draw" shows the partner and match score.
  - GRADIENT BACKDROP (v0.3.15): wherever a picture doesn't fill the
    screen — Collage gaps, Top mode below the photo, the fallback
    screen — the backdrop is now a richer teal-to-deep-purple
    diagonal gradient matching the app header and widget frame. The
    old gradient was so dark it read as flat navy. Dim setting still
    applies on top; nothing else changes.
  - LAUNCH FIX (v0.3.14): v0.3.12/13 shipped broken — a compile
    error was swallowed by the build script and the APK contained
    only part of the app, so it crashed / would not launch. Fixed
    at the source, and the build now fails loudly if compilation
    fails or any required class is missing from the APK. Settings,
    folder, stars and cycle position are untouched by the bad
    builds; install this over them, no uninstall, no re-apply.
  - BAKED-IN BARS TRIMMED (v0.3.12): many downloaded wallpapers are a
    wide picture pasted into a tall canvas with blurred bars baked
    into the file. That file IS portrait, so Portrait fit Top/Collage
    never engaged and the band + blurred fill showed in every mode.
    DuoCycle now detects the sharp band between low-detail bars and
    trims to it before Top/Collage layout (collage partners with
    baked bars count too). True portrait photos are untouched;
    Center mode keeps the original look exactly. Diagnostics shows
    the last draw decision (mode, surface, image aspect, effective
    fit, partner/fallback), and every draw logs it to SEND-ME.log.
  - PORTRAIT FIT (v0.3.11, single-screen phones): new setting in the
    SINGLE SCREEN card for wide photos that don't fill a tall screen.
    Center = original centre-crop fill (default, nothing changes until
    you pick otherwise). Top = whole photo shown fit-by-width anchored
    up high, teal-purple gradient below. Collage = whole photo in the
    top half plus the next wide/square picture in your folder stacked
    in the bottom half with a thin divider (deterministic: same picture
    always pairs with the same partner; if none is found nearby it
    falls back to Top). Prev/Next/history and the widget filename still
    refer to the main (top) picture only — the collage partner is
    display-only. Photos that already fill the screen, and both Duo
    screens, are untouched in every mode.
  - PRIORITY-NAME MATCHING FIX (v0.3.10): names now match against the
    FULL filename plus the subfolder name, not just the pair prefix.
    Before, a name after -top/-bottom (beach-top-alex.jpg) or only in
    the subfolder (Alex/IMG_1234.jpg) scored "no filenames match".
    First app open silently rescans once to pick this up — cycle
    position, Previous history and schedule are preserved. Save now
    toasts "X of Y pictures match by name"; 0 matches explains the
    filename/subfolder rule. Camera names (IMG_1234.jpg) in the root
    folder still match nothing — rename or sort into named subfolders.
  - WIDGET TRANSLUCENCY, ROUND 2 (v0.3.9): v0.3.8 still looked opaque
    because the gradient frame filled the whole widget behind the card.
    Now the frame is border-only and the Mini card is 33% alpha (Prev
    pill 45%, Next 75%), so the wallpaper genuinely shows through;
    Countdown strip 55%. Long picture names wrap onto a second line
    (breaks after _ and -) instead of ellipsizing into one solid line,
    on both widgets. Pills still stretch + text still scales with
    placed height. Existing placed widgets update in place on the next
    repaint (~1 min awake); remove+re-add only if one keeps the old
    opaque look.
  - SELF-UPDATE IS LIVE: UPDATES card -> "Check for updates" checks
    GitHub Releases (also a quiet check about once a day on app open).
    When a newer release exists: Download & install, Android asks you
    to confirm (once: allow DuoCycle to install updates). The same
    releases work with Obtainium.
  - PRIORITY NAMES are yours to choose: CYCLE card -> "Priority names"
    (comma-separated, one word each) + Save. Any picture whose filename
    contains one of those names as a word joins the favorites pool and
    gets extra turns (boost cadence default: every 3rd change). Names
    start empty on every install — type yours once. Starred pictures
    (gold star) join the pool too; teal star = priority-name match.
  - GENERIC DEFAULTS: bundled samples are DuoCycle's own generated art
    (moonlit hills + aurora lake pairs); fresh-install countdown is
    "Countdown", 7 days out. Explicit countdown title/target/photo
    settings from earlier builds are kept; absent ones use generic.
Everything else retained: Mini + Countdown widgets in sync, Prev/Next
history (Previous revisits actually-shown pictures), strict double-tap
+ toggle (default OFF phone / ON Duo), interval guards, card UI, icon.
Installs over the previous build (same signing key); settings, folder
pick and widgets carry over; NO wallpaper re-apply needed.

Verify this build:
1. Install over; header reads "Build __STAMP__".
2. Favorites manager: CYCLE card -> "View favorites (N)". Starred and
   auto-by-name pictures listed with thumbnails; Remove star /
   Exclude / Restore update the pool counts; tap a picture and it
   shows immediately, Previous returns to what was showing.
3. Portrait fit (phone): SINGLE SCREEN card -> Portrait fit. It starts
   on Center (unchanged look). Tap Collage, go home: a wide photo now
   shows whole in the top half with another wide/square picture below
   it; Next/Prev still step one picture at a time and the widget name
   is the top picture. Tap Top: whole photo up high, gradient below.
   A tall/portrait photo fills the screen in all three modes. A wide
   picture with blurred bars baked into the file is trimmed to the
   sharp band in Top/Collage (v0.3.12) — Diagnostics "Last draw"
   shows effective=Top/Collage with bakedBars=trimmed.
4. UPDATES card: "Check for updates" — with this release being the
   latest, it should say you're up to date (needs internet).
5. Quick regression: widget Next/Prev + star, Mini Next/Prev, interval
   change moves both screens (or phone) and both widgets agree.
If anything misbehaves, send a Diagnostics screenshot plus:
    Android/data/com.davidomke.duocycle/files/SEND-ME.log

What it is
----------
A Muzei-like live wallpaper purpose-built for dual-screen devices
(Retroid Pocket Duo, AYN Thor): matched top/bottom wallpaper pairs
cycle in sync every 1 / 5 / 15 / 30 / 60 minutes. It also works as an
ordinary single-screen cycler on a phone. Two home-screen widgets:
  - "DuoCycle Countdown" (about 4x3): countdown over your active
    wallpaper (or a fixed countdown photo), current pair name,
    "next change in Xm", star, and Prev/Next pills.
  - "DuoCycle Mini" (about 4x1): just Prev, the picture name, Next.
Favorites boost: star pictures you love, and/or set Priority names —
every Nth change (Off / Every 4th / Every 3rd / Every 2nd) picks from
that pool instead. Previous walks back through actually-shown pictures
even under Shuffle. Pairs are files named NN-theme-top-....jpg +
NN-theme-bottom-....jpg; unpaired images cycle as singles. The folder
is picked in-app (no storage permission); scan covers the picked folder
plus one level of subfolders. Two generated sample pairs are bundled so
it cycles before you pick a folder. Only redraws on pair change; the
widget repaints about once a minute (inexact, non-wakeup).

Install
-------
Install DuoCycle-__STAMP__.apk (tap it; allow install if asked), or add
github.com/davidomke/duocycle to Obtainium. Upgrading INSTALLS OVER the
previous build — do not uninstall first, do not clear app data. No
re-apply needed; the existing widget updates in place. (If a screen
ever stops following, "Set as live wallpaper" + confirm re-binds both
displays.)
Wallpaper pack layout example:
  Pictures/my-wallpapers/01-moonlit-hills-top-1920x1080.jpg
  Pictures/my-wallpapers/01-moonlit-hills-bottom-1280x960.jpg
Don't flatten or rename; -top/-bottom names are how pairs match.

Add the widgets
---------------
Long-press an empty home-screen spot -> Widgets -> DuoCycle ->
"DuoCycle Mini" (about 4x1) or "DuoCycle Countdown" (about 4x3).
On the Duo, whether the stock launcher / Jump hosts widgets is still
unproven — if DuoCycle doesn't appear in the widget list there, that's
the launcher, not a crash; the wallpaper itself is unaffected.

Known unknowns
--------------
- Self-update download/install path is untested on hardware until a
  release newer than the installed build exists (version-compare logic
  is unit-tested; the installer session flow needs a real update).
- Whether Jump covers the Android wallpaper entirely, and whether the
  Duo launcher / Jump hosts home-screen widgets.
- Widget minute updates are inexact by design (no exact-alarm
  permission): text can lag a minute or so, and pauses in Doze.

How to revert
-------------
Set any other wallpaper, remove the widgets, or uninstall DuoCycle;
your wallpaper folders are untouched.
