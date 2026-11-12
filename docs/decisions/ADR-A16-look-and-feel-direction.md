# ADR-A16: Look and feel follows Things 3 and Apple Reminders (Phase 4B, Gate D1)

Status: Accepted for decisions 1 to 4 (owner, 2026-11-11). The details marked "Proposed" in the section on the
mock-up are reviewed screen by screen in D5.

## Context
Phase 4B was added on 2026-11-10 at the owner's request so the app looks better and everyday actions take fewer steps.
Gate D1 needed four owner decisions before any design work. On 2026-11-11 the owner gave the direction in their own
words and answered the open questions after seeing a before/after mock-up of My Day:

> UI similar to the Things 3 iOS app and the Apple Reminders app, and convenience similar to Apple Reminders, as in
> how effortless the operations of the app make the user feel.

Today the app is dark only (ARCHITECTURE.md, ADR-A04, `Tokens.kt` rule 5), uses the phone's default sans-serif font
(`InterFontFamily = FontFamily.SansSerif`), and mirrors the desktop's dense look: a 52 dp top bar with three icons, a
progress bar and a text field above the list, a priority bar and a star on every row, a rounded-square floating button
and a tinted four-tab bottom bar.

## Decision
1. **Direction.** Android may look different from the desktop. The model is Things 3 for the look (calm, a lot of
   white space, large screen titles, hairline separators, quiet chrome, content first) and Apple Reminders for the
   feel (type to add, one tap for the common thing, nothing in the way). Parity with the desktop is kept for **data and
   behaviour**, not for pixels. Nothing is copied from either app: no icons, artwork or wording; only the interaction
   ideas and the general calm.
2. **Theme: light and dark, following the phone.** `Tokens.kt` gets a light palette next to the dark one. Settings >
   Appearance gets Light / Dark / System, default System. This changes the "dark only" rule in ARCHITECTURE.md,
   ADR-A04 and `Tokens.kt`. Dynamic colour (Material You) is still not used.
3. **Font: bundle Inter for text and Bricolage Grotesque for screen titles and big numbers** (both SIL Open Font
   Licence 1.1, both sans-serif; no serif anywhere, see the owner rules below). Inter is the closest free font to
   Apple's SF Pro, which cannot be used on Android. Both are added to `DEPENDENCIES.md` in D3 with their sizes; the
   exact files (static weights or variable fonts) are chosen in D3 by measuring APK size and cold start. Fetching the
   font files needs the owner's OK at that time.
4. **Checkbox: a circle** (as in Reminders), thinner than today. Consequence: Things 3 shows projects as a progress
   circle, which would now look like a checkbox. Project and goal progress glyphs must look different from the task
   circle (decided in D4; a filled pie or a labelled bar are the candidates).
5. **Order of work follows the plan:** D2 tokens (light and dark, contrast checked), D3 font, D4 components, D5 screens
   (suggested start: My Day, Inbox, the task row, the task sheet, Quick Add), D6 tap counts and efficiency, D7 close.
6. **Branches.** The goals work was committed on `feat/goals` (`66941b8`, `ba2730f`). Phase 4B runs on
   `feat/look-and-feel`, cut from it. Nothing is pushed or merged.

## Proposed in the mock-up (reviewed per screen in D5)
Mock-up: a private Artifact canvas with seven screens (My Day, Inbox, adding a task, task details, Planned, Browse,
a project), each in light and dark, https://claude.ai/artifact/28JcYo9j3uhk6T6yxmt6CM . Sample data, not the owner's.
Open detail it exposed: OS11 has four priority levels (Low, Medium, High, Critical) and Reminders has three marks, so
the mapping (for example Medium `!`, High `!!`, Critical `!!!`, Low no mark) is decided in D5. Also shown and still
open: Browse reordered as Reminders' home (smart-list tiles first, areas and projects next, modules below), and
projects drawn as a fill-level rounded square so they never look like the task circle (the D4 question above).
- Large screen title with the date and "n left" under it; no coloured top bar; the bell leaves the top bar (it is
  already in the profile menu), search and the profile stay.
- Task row: no priority bar and no star on every row. Priority shows as `!`, `!!`, `!!!` in front of the title only
  when set (as Reminders does); a flag appears only on starred tasks; the second line appears only when there is
  something to show (already true today); hairline separators start at the title, not at the screen edge.
- Overdue dates in red text; tags as small quiet pills; "Show n completed" at the end of the list; suggestions as one
  collapsed line at the end of My Day.
- A round add button at the bottom right instead of the rounded square; tap on the empty space below the list also
  starts a new task.
- Adding a task: the keyboard is already up, the date typed in words is highlighted as it is parsed, one row of chips
  above the keyboard (Today, Date, Tag, Project, Flag), Return saves and opens the next row. The full "Quick Add"
  sheet with a title and a close button goes away.
- Bottom bar without its own tinted band: outline icons, the selected one in the accent colour.

## Owner rules added after the mock-up review (2026-11-11)
- **Own character.** The app must not read as a Things 3 and Reminders clone. The second half of the mock-up canvas
  ("OS11 character") shows all screens with OS11's own traits: tag shapes, area colours, the `@area /project #tag`
  typing syntax made visible, Anytime / Someday / Waiting For as first-class lists, warm paper-and-ink neutrals, and a
  sans-serif display face.
- **Picks (owner, 2026-11-11):** default accent **Sky blue** (`#0A66D8` light, `#5AAEFF` dark; still user-selectable
  in Settings > Appearance); screen titles and big numbers in **Bricolage Grotesque**, everything else in **Inter**;
  keep **typing-syntax chips** (`@ / #` above the keyboard, highlighted tokens, preview row), **Inbox routing chips**
  (Today, Anytime, Someday, Project), **area colours** (tinted area cards, project header, coloured week dots) and
  **tag shapes**. The remaining character items stay unless the owner says otherwise: Fresh start sheet, the tick,
  warm paper-and-ink neutrals, plain field-list task details. Teal, the earlier candidate, is used as the first area
  colour in the mock-up so area cards do not read as the accent.
- **Contrast follow-up for D2:** Sky as text on its own 12% tint (the Inbox routing chips, reminder chips) is about 4.3
  to 1, just under WCAG AA 4.5; use a darker text shade for accent text on tints. Sky as white text on a Sky fill is
  about 5.4 to 1 and passes.
- **Sans-serif only.** Every font in the app is sans-serif. No serif anywhere, not even for titles. Candidates for
  the title and number face: Inter (also the body face), Bricolage Grotesque, Sora.
- **No timeline on My Day.** The "day rail" (a time-of-day line with a sun marker and task dots) was removed at the
  owner's request. Do not add timeline or chart-like components to My Day.

## Applied in D4 (components, 2026-11-11)
Circle checkbox that draws its own tick; task rows without the priority bar and the always-on star, priority as `!`,
`!!`, `!!!` (medium, high, critical; low shows no mark), 16sp titles, tag shapes with names, hairlines under the title;
pill chips and buttons on a chip surface; 28dp sheet and dialog corners; the project glyph component. Still ahead: the
screens (D5) and the behaviour changes (D6: quick-add row, routing chips). Four priority levels map to three marks, so
Low is visible only in the task sheet.

## Applied in D5 (screens, batch 1, 2026-11-11)
Rule from the owner: every screen must look like its board on the design canvas. Done so far: the bottom bar and add
button on every screen, Browse and the task details sheet. Where the boards leave out something the app needs, it is
kept below or beside the board's layout, never dropped: Browse keeps "+ Area", Tags and a More card; the task sheet keeps
every field control (priority is changed by tapping its row, a tag is removed in the tag picker). My Day is matched in batch 2 (the Day Plan icon
moved to Browse > More; the inline add field and Suggestions sit at the end of the list). Inbox (the top task on a card with four routing
chips; Select and Sort stay as quiet buttons; the drag handle stays) and Planned (week strip, labelled sections, area
colours on rows) follow in batches 3 and 4. Project (the card, label pills; the views moved into the
"more" menu and the status chip onto the card) is batch 5. Adding a task (batch 6) replaces the Quick Add sheet with a panel docked above the keyboard, with
coloured words, pills and one chip bar. The Fresh start sheet (batch 9) follows the board: sun and date, large title, the open tasks, three buttons.

## Consequences
- D2 is the largest change: every colour in `Tokens.kt` needs a light twin, the Material colour scheme is built for
  both, and the Konsist token rules must still pass. Contrast (WCAG AA) is checked for both palettes, including the
  accent on white.
- The appearance choice is a **device-local** setting. It must not use the desktop's `theme` key and must stay out of
  `SYNCED_SETTINGS_ALLOWLIST`, so the phone's look never follows the desktop's. SCHEMA.md line 651 ("`theme` (dark only)")
  is updated when the setting is added; D2 first checks the keys Settings > Appearance already uses.
- ADR-A04, ARCHITECTURE.md, `Tokens.kt` (rule 5), `ANDROID_VS_DESKTOP.md` (three "dark only" rows) and `SCHEMA.md` are
  updated in D2 together with the code, not before.
- The previews in the component gallery need a light and a dark variant (D4).
- Every swipe or other gesture still needs a visible button path (SYSTEM.md); removing the star and the priority bar
  from the row must not remove the ways to set them (task sheet and long-press actions stay).
- Nothing may get slower: cold start and warm scroll are re-measured with `tools/perf/measure.sh` after D3 and in D7.
  The bundled font and a second palette are the two places where a regression is plausible.
- No database change. Sync is unaffected.
