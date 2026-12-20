# Game windows with controls off screen at default settings

This is the state in Beta 4.2. The fixes for Beta 4.3 are in [FIXES.md](FIXES.md). `checks.lua` now checks the fixed code, so its numbers differ from this report.

20 December 2026. Tested code: `origin/main` at 4c5c081, which contains the Beta 4.2 tag (`v0.0.1-beta.4.2+402`).

**Every result here is calculated. None of it was seen on a phone, tablet or emulator, or in the running game.**

## Short answer

- The cut-off mail tabs are real and come from the default layout. On a 2376x1080 screen, 60% of the height of the Inbox and Send Mail tabs is below the edge of the screen.
- The merchant and friends windows have the same fault, for the same reason. The auction house has it on 21:9 screens. One small change in `Windows.lua` should fix all four.
- It is not specific to the OnePlus 12R. Every shape tested has it for mail, except the nearly square Z Fold 7 inner screen.
- All 13 tags in the repo, from `alpha-2` to Beta 4.2, cut the mail tabs by the same amount. The reporter's unknown app version makes no difference.
- The "Window scale" setting does nothing. No layout code reads it, in any tag. It cannot be what fixed the reporter's phone.
- The opened-letter fix in Beta 4.2 holds on every shape tested.
- A second, separate fault: the popup for editing an equipment set runs off the right side of most screens.
- The app's Shift/Ctrl/Alt keys stay on top of open windows and cover controls in their bottom-left corner.

## How it was checked

1. `extract.py` reads the sizes and anchors of Blizzard's windows from the published interface source: Gethe/wow-ui-source, branch `forever`, version 1.60.1.71542, commit d3c9f5a.
2. `measure.lua` runs the app's real `Windows.lua` against stand-ins for those windows and compares each control with the screen and with the Shift/Ctrl/Alt keys.
3. `checks.lua` covers Window scale, density, game UI scale, the letter before and after the fix, and the suggested fix.

"Calculated" means worked out from the code and the XML. "Stubbed" means the real `Windows.lua` ran with stand-in windows. "Seen running" applies to nothing in this report.

Screens used:

| Screen | Pixels | Short side | Cutout |
|---|---|---|---|
| OnePlus 12R, as in the screenshot | 2376x1080 | 411 dp | 36 dp |
| OnePlus 12R, full panel | 2780x1264 | 411 dp | 36 dp |
| 19.5:9 phone | 3120x1440 | 384 dp | 36 dp |
| 21:9 phone | 2520x1080 | 411 dp | none |
| 16:9 phone | 1920x1080 | 411 dp | none |
| 16:10 tablet | 2560x1600 | 800 dp | none |
| 4:3 tablet | 2048x1536 | 768 dp | none |
| Z Fold 8 Ultra, unfolded | 2448x1848 | 704 dp | none |
| Z Fold 7, unfolded | 2184x1968 | 750 dp | none |
| Fold cover screen | 2520x1080 | 411 dp | 36 dp |

The 19.5:9 density is the real S26 Ultra value from the app's tests. The other dp and cutout values are assumptions. For the OnePlus I tried 340 to 600 dp and cutouts of 0 to 48 dp: the tabs lose 52% to 71% of their height, and the cutout makes no difference.

The game fills the screen at the default render size (`fitScreenSize`), so shares of the screen are the same at 720p and at native size. The app sets no game UI scale. The base case is the stock interface height of 768 units; 668, 724.5 and 1181 units gave the same failures.

## The OnePlus 12R case

The method shows the mail tabs cut off on Beta 4.2 at 2376x1080:

- The mailbox is 424 units tall. The addon scales it by 1.723 so that it fills the height between two 10 dp margins.
- The tabs hang 30 units below the mailbox (`MailFrame.xml:870`). At that scale they need 52 units of screen, and the margin is only 19.
- 46 of each tab's 77 px are off screen. 31 px stay visible.

Two parts of the report do not match the code:

- **"Could not be tapped."** The addon makes these tabs' touch area taller, reaching up over the bottom edge of the window. By calculation a strip of about 65 px still reacts, 31 px of it on the visible part. Tapping should be hard but not impossible. Only a real phone can settle this.
- **"Lowering Window scale fixed it."** I changed the setting from 1.0 to 2.4, before and after opening the window. The mailbox stayed at 1.723 each time. The setting is stored and shown (`Core.lua`, `Options.lua`, `HubSettings.lua`, `TouchSettings.kt`) but never used. The reporter may have changed something else, such as docking; it is worth asking.

## Windows that fail

"Scale that fits" is the window's own scale at which the control just touches the screen edge. No value of the Window scale setting achieves it, because that setting has no effect. All rows are stubbed.

| Window | Control | Screens | Cut off | Scale now | Scale that fits |
|---|---|---|---|---|---|
| Mailbox | Inbox and Send Mail tabs | Both OnePlus sizes, 21:9, 16:9, cover screen | 33 units, 60% of the tab (46 px at 1080p, 54 px on the full panel) | 1.723 | 1.650 |
| | | 19.5:9 | 59 px, 57% | 1.717 | 1.648 |
| | | 16:10 tablet | 90 px, 77% | 1.766 | 1.670 |
| | | 4:3 tablet | 86 px, 76% | 1.764 | 1.670 |
| | | Z Fold 8 Ultra unfolded | 101 px, 74% | 1.760 | 1.668 |
| Merchant | Merchant and Buyback tabs | Same screens as the mailbox | 45 to 99 px, 59% to 79% | 1.640 to 1.686 | 1.575 to 1.597 |
| Friends | Bottom tabs (Contacts, Raid, Quick Join) | All phones, cover screen, 16:10 tablet | 46 to 90 px, 57% to 77% | 1.717 to 1.766 | 1.648 to 1.670 |
| Auction house | Buy, Sell and Auctions tabs | 21:9, cover screen | 16 px, 26% | 1.344 | 1.324 |
| Character, equipment set popup | Cancel button | Both OnePlus sizes, 19.5:9, cover screen, Z Fold 7; 16:9 by 4 px | 32 to 137 px, 19% to 65% | 0.750 to 1.510 | 0.735 to 1.490 |
| | Icon list scroll arrows | All except 21:9 without a cutout | 14 to 165 px, 37% to 100% | 0.750 to 1.510 | 0.729 to 1.476 |
| Guild bank, tab icon popup | Okay, Cancel, scroll arrows, type menu | Z Fold 7 unfolded only | 118 to 292 px; Cancel is fully off screen | 0.750 | 0.661 |
| Spellbook, enlarged with its maximize button | Close button (top right) and the window's right edge | Z Fold 7 unfolded only | Window 60 px past the edge, about 90% of the close button | 0.750 | 0.730 |

Smaller cuts where the button stays usable:

- The round "i" help button at the top of professions, the spellbook, the wardrobe page and click bindings loses 3% to 24% of its height at the top, on every screen.
- On the Z Fold 7, one spellbook button (the combat rotation button) loses 10 px on the right.

## Controls under the Shift/Ctrl/Alt keys

These are on screen but partly covered. The keys are 30x114 dp, sit 3 dp from the cutout and 8 dp from the bottom (`TouchLayoutStore.kt:35`, `:60`), and are on by default. The stick, voice and chat buttons hide while a window is open. These keys do not (`WowTouchLayer.kt:156`).

On the phone shapes, controls with at least a quarter covered:

| Window | Control | Covered |
|---|---|---|
| Merchant | Previous page button | 53% to 60% |
| Merchant | A bottom-left item button | 41% to 46% |
| Mailbox | Previous page button | 34% to 40% |
| Trade | A bottom-left item button | 33% to 38% |
| Tabard | Rotate left button | 31% to 37% |
| Chat channels | New button | 30% to 32% |
| Macros | Delete button | 26% to 28% |
| Guild bank | First bottom tab (not on 16:9) | Its left 25 to 30 units |
| Auction house | First bottom tab (not on 21:9) | Its left 14 to 22 units |

Three more reach 26% to 33% on one or two phone shapes: "Enable all" in the addon list, a mount slot button, and buttons on the professions overview. Tablets and unfolded screens are nearly free of this; only the first friends tab loses 9 to 11 units there.

## Windows that are fine

43 windows were docked on all ten screens. The ones not named in the tables or lists above had their frame and every control I could place on screen, on every shape:

character (without the popup), inspect, dressing room, talents, trainer, map with quest log, quest giver, quest details, gossip, readable items, flight master (both versions), petition, guild registrar, pet stable, loot, bank, black market, new social window, group finder, Legacy (which holds achievements here), calendar, settings, help, chat settings, item socketing, guild control, new player guide, currency transfer.

Bottom tabs by screen shape:

| Screen | Off screen | Fine |
|---|---|---|
| 21:9 and cover screen | Mail, merchant, friends, auction house | Guild bank |
| Other phones and 16:10 tablet | Mail, merchant, friends | Auction house, guild bank |
| 4:3 tablet, Z Fold 8 Ultra unfolded | Mail, merchant | Friends, auction house, guild bank |
| Z Fold 7 unfolded | None | All five |

Side tabs (character, inspect, professions, bank, collections, group finder, Legacy) stay on screen everywhere, because the width calculation counts parts on the right. The macro icon popup also fits for that reason. The map's own side tabs are switched off in this game version.

Read from the code, not run:

- Bags cannot leave the screen as one combined bag, the default. Their scale is capped by both the height and the free width (`Bags.lua:45-50`).
- The game menu keeps its stock place and size. At its longest (11 buttons) it is 538 units tall on a screen of at least 668.
- A second window opened beside a docked one keeps Blizzard's place and scale. Blizzard holds its lower edge 140 units above the bottom if it is short enough, so 30-unit tabs fit.

## The Z Fold 8 Ultra opened letter

The Beta 4.2 fix holds. Right edge of the opened letter against the screen edge:

| Screen | Beta 4.1 | Beta 4.2 |
|---|---|---|
| Z Fold 8 Ultra unfolded | 636 px off screen | Ends at the edge |
| Z Fold 7 unfolded | 641 px off screen | Ends at the edge |
| 4:3 tablet | 519 px off screen | Ends at the edge |
| 16:10 tablet | 116 px off screen | Ends at the edge |
| All phones and the cover screen | Fits | Fits |

The letter ends exactly at the edge, with no margin. The mailbox shrinks while a letter is open, which also brings the mail tabs fully on screen on the folds and the 4:3 tablet. They go off again when the letter closes.

## Suggested fixes (not built)

**1. Bottom tabs: mail, merchant, friends, auction house.** File: `app/src/main/assets/wow/addons/ForeverGo_Touch/Windows.lua`.

- Cause: line 352 fits the height to the window's own height from `size()` (lines 75-85). Tabs hanging below are not part of it. `unionWidth()` (lines 257-271) already counts parts that stick out on the right; nothing does this for the bottom.
- Fix: add the matching function for the bottom edge and use its result instead of `h` on line 352. Add it to `signature()` (line 531) too, so a tab that appears later triggers a new fit.
- Effect, simulated: mail, merchant and friends shrink by 7% where they fail now, the auction house by 4% on 21:9. The guild bank does not change. The tabs then end 10 dp above the edge.

**2. Equipment set popup, and the guild bank popup and enlarged spellbook on the Z Fold 7.** Same file.

- Cause: the equipment popup belongs to a page inside the character window, and `unionWidth()` only looks at direct children (line 263). The guild bank popup is counted, but the 0.75 minimum scale on line 352 wins. The same minimum pushes the enlarged spellbook off.
- Fix: treat both popups as `letterWidth()` (line 277) treats the opened letter: while one is open, the pair has to end on the screen, even below the minimum scale. They should not go into the `CHILDREN` table, because that also sets a separate scale on the second window. For the spellbook, let the available width override the minimum scale.

**3. Shift/Ctrl/Alt keys.** This is a choice for the owner. Hiding them while a window is open takes one condition at `WowTouchLayer.kt:156`, but shift-clicking in bags and windows needs them. Starting docked windows to the right of the keys keeps both and costs about 23 dp of width.

**4. Window scale.** Either make the setting work or remove it.

## What could not be tested

- The running game. The real client was not used.
- Controls that Blizzard places or sizes in Lua, which are not in the XML. This affects parts of most windows: list rows, some page buttons, auction house sell and buy pages, community pages, hero talents.
- The Shift/Ctrl/Alt overlap on pages that start hidden, unless the page sticks out of its window.
- The exact width of bottom tabs, which depends on the label and language. Only their height and left edge are known. The second and later tabs sit on the same row as the first.
- The exact size of side tabs. 55x55 units was measured from existing screenshots.
- Popups such as "Delete item?", which take their height from their text. They are centred at 1.3 times the normal size and fit up to 590 units tall.
- Separate bags, with the combined bag switched off.
- The raid browser, scoreboards, barber shop, and Blizzard panels this game version does not use.
- Whether the friends window or the newer social window opens. Blizzard's server decides. Only the friends window has the fault.
- The map in its maximised state, which the addon leaves alone.
- Android edge gestures, rounded corners, and a phone turned so the camera is on the right.
- Other addons that add tabs to these windows.

## Still needs a real phone with the real game

1. Open a mailbox on any phone: are the lower 60% of the tabs missing, and can they still be tapped?
2. Do the same at a merchant and in the friends window.
3. On a 21:9 phone, open the auction house and look at the bottom tabs.
4. Edit an equipment set, if the game offers sets: is Cancel cut off on the right?
5. Open a merchant with several pages and tap "previous page" with the Shift/Ctrl/Alt keys showing.
6. On a Z Fold 8 Ultra, unfolded, open a letter: is all of it visible, and does the edge feel too tight?
7. Ask the OnePlus 12R reporter for the app version, display size setting, and which setting they changed.

## Run it again

```sh
python3 -I tools/window-bounds/extract.py <wow-ui-source>/Interface/AddOns /tmp/frames.lua
lua tools/window-bounds/measure.lua /tmp/frames.lua
git show "v0.0.1-beta.4.1+401:app/src/main/assets/wow/addons/ForeverGo_Touch/Windows.lua" > /tmp/windows_4.1.lua
lua tools/window-bounds/checks.lua /tmp/frames.lua /tmp/windows_4.1.lua
```
