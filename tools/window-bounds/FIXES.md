# Off-screen window fixes for Beta 4.3

20 December 2026, branch `racha/offscreen-windows`, on top of `origin/main` at 4c5c081. [REPORT.md](REPORT.md) describes the faults.

**Nothing here was seen in the running game, on a phone or on an emulator.** The sizes are calculated: the real `Windows.lua` runs against stand-ins for Blizzard's windows. The settings, the key position and the combat rules are covered by the repo's tests, which also use stand-ins.

## What changed

**1. Bottom tabs.** The height fit now counts buttons that hang below a window. When a tab appears or goes, the window is fitted again. This is one shared rule, so it covers mail, merchant, friends, the auction house and any other docked window with such tabs. Only buttons count, because the quest and gossip pages are empty holders taller than their window and would have shrunk those windows for nothing. (`Windows.lua`)

**2. Popups and the enlarged spellbook.** While an icon popup is open, the window and popup together end on the screen, even below the 0.75 minimum scale. The window grows back when the popup closes. This covers the equipment set popup and the guild bank tab popup. I added the normal bank's tab popup, which has the same shape and would have been cut on a Z Fold 7 with the keys at double size. The minimum scale no longer wins over the right edge of the screen, which fixes the enlarged spellbook. (`Windows.lua`)

**3. Shift/Ctrl/Alt keys.** Docked windows, the map and talents start 6 dp right of the keys. No new channel was needed:

- The app already writes the keys' real rectangle to `Settings.lua` at every launch, and leaves it out when the keys are off or hidden.
- A move, resize or hide in the in-game Edit Mode is already saved in the addon. The addon uses it after the reload that Edit Mode asks for, because that is when the app moves the keys.
- Keys that start more than 44 dp right of a window's normal left edge do not count as being on the edge. Windows then stay where they are today, and the keys can still lie over them.
- With touch controls hidden (controller or desktop mode), docking is off as before.

Files: `Buttons.lua`, `Windows.lua`.

**4. Window scale.** The setting now works, from 70% to 100% in steps of 5. 100% is the largest size that fits and is the default everywhere. A change applies to an open window at once, or after combat when the window is protected.

- In game the row and `/forevergo status` show a percentage. `/forevergo scale 80` sets it. The old way of typing it (1 to 2.4) gives 100%.
- The app shows the same percentage. The value is still changed in the game and only shown in the app, as before.
- Old values become 100%. The addon corrects a saved value once, when it loads. The app limits what it has stored to the new range, so neither side can send an old value to the other. The app's old default per phone size is gone.

Files: `Core.lua`, `Options.lua`, `HubSettings.lua`, `Windows.lua`, `TouchSettings.kt`, `TouchSettingsLua.kt`, `AccountSettingsScreens.kt`.

No on-screen label changed.

## Choices to confirm

**Lowest value: 70%.** At 70% the mail, merchant and friends windows are still larger than Blizzard's normal size on phones. Tall windows have no such room, so there is a second limit: the setting stops where text of 10 units would be under 5 dp. Today's spellbook has that text at 5.4 dp on a 411 dp phone. On phones, tall or wide windows such as the spellbook therefore shrink less than 30%, or not at all. A window that already has smaller text at 100%, such as talents on a 16:9 phone, stays as it is.

**What follows the setting:**

| Window | Follows it | Why |
|---|---|---|
| Opened letter | Yes | It always has the mailbox's scale. Anything else would break the pair. |
| Map and talents | Yes | They are docked windows, and a smaller map leaves more of the world visible. |
| Loot window | No | Its rows are sized for a finger (46 dp). It is already small. |
| Bags | No | They have their own "Bag scale". They do get more room beside a smaller window. |

**Bags get smaller beside wide windows.** Windows start about 26 to 29 dp further right, so less room is left. Beside the widest of seven windows tried, the bag's scale drops by 7% to 15% on most screens, for example from 1.57 to 1.41 on the OnePlus 12R. It does not change on the 21:9 phone without a cutout or the 16:10 tablet. The bag stays on the screen. I left the windows at full size instead of shrinking both.

**Something else I noticed:** "Bag scale" also has no effect, because `Bags.lua` never lets it go above its own maximum and the setting starts at 1. I did not change it.

## Before and after

`compare.lua` docks 43 windows with their popups and the open letter on all ten screens. It does this with the keys in five places (default, higher on the left edge, double size, moved inward, hidden) and at 100% and 70%. That is 8,600 docked windows and 150,000 parts.

- Every row of the "Windows that fail" table now fits, in every combination.
- No part is cut that was fine before, and no part is cut more than before.
- With the keys anywhere on the left edge, no control lies under them.

Scale of the window, keys in their default place. The last column is at 70%.

| Window | Screen | Before | After, 100% | After, 70% |
|---|---|---|---|---|
| Mailbox | OnePlus 12R, 21:9, 16:9, cover screen | 1.723, tabs 46 px off | 1.609, fits | 1.127 |
| | OnePlus full panel | 1.723, tabs 54 px off | 1.609, fits | 1.127 |
| | 19.5:9 | 1.717, tabs 59 px off | 1.604, fits | 1.122 |
| | 16:10 tablet | 1.766, tabs 90 px off | 1.649, fits | 1.155 |
| | 4:3 tablet | 1.764, tabs 86 px off | 1.648, fits | 1.153 |
| | Z Fold 8 Ultra | 1.760, tabs 101 px off | 1.644, fits | 1.151 |
| | Z Fold 7 | 1.513, fits | 1.513, fits | 1.059 |
| Merchant | All but the Z Fold 7 | 1.640 to 1.686, tabs 45 to 99 px off | 1.533 to 1.576, fits | 1.073 to 1.103 |
| Friends | Phones, cover screen, 16:10 tablet | 1.717 to 1.766, tabs 46 to 90 px off | 1.604 to 1.649, fits | 1.122 to 1.155 |
| Auction house | 21:9, cover screen | 1.344, tabs 16 px off | 1.291, fits | 0.934 |
| Character with the equipment set popup | OnePlus 12R | 1.459, 116 px off | 1.340, fits | 0.938 |
| | OnePlus full panel | 1.458, 136 px off | 1.340, fits | 0.938 |
| | 19.5:9 | 1.437, 166 px off | 1.310, fits | 1.000 |
| | Cover screen | 1.510, 55 px off | 1.429, fits | 1.000 |
| | 16:9 | 1.179, 22 px off | 1.118, fits | 0.934 |
| | Tablets | 0.884 and 1.061, 15 to 16 px off | 0.852 and 1.031, fits | 0.596 and 0.721 |
| | Z Fold 8 Ultra | 0.878, 21 px off | 0.843, fits | 0.590 |
| | Z Fold 7 | 0.750, 64 px off | 0.703, fits | 0.512 |
| Guild bank with the tab icon popup | Z Fold 7 | 0.750, 293 px off | 0.637, fits | 0.512 |
| Enlarged spellbook | Z Fold 7 | 0.750, 60 px off | 0.704, fits | 0.512 |

Still cut, the same as before or slightly less: the round "i" help button at the top of professions, the spellbook, the wardrobe page and click bindings loses up to a quarter of its height.

Windows limited by the screen's width get up to 6% smaller because they start further right: talents on most screens, and the map on 16:9, the tablets and the folds. The normal spellbook, guild bank and character windows keep their size.

Two entries in the first report came from the measuring script, not the game, and are corrected: the small communities window never shows the guild finder cards, and three calendar dropdowns are narrower than the XML says.

## Tests

- All Lua specs pass. The new cases fail on the old addon. I also broke each new rule in `Windows.lua` on its own, and a spec failed every time.
- App unit tests: 1,366 run, 7 skipped, 1 failed. `WowClientDownloaderTest.readBuildInfo_parsesHostInstallationIfExists` compares the version of the game installed on this Mac with an older one. It does not touch this work, and it passes on a machine without the game.
- `lintKotlin` fails on this branch and reports about 3,700 errors across the app. CI does not run it. None of those errors is on a line I changed.

## Other branches

Trial merges gave no conflicts. Files that are changed on both sides:

- `racha/full-debug`: `Core.lua`, `Options.lua`, `Windows.lua`, `TouchSettingsLua.kt`, `AccountSettingsScreens.kt`
- `racha/framegen-engines`: `AccountSettingsScreens.kt`

## Not known until a phone check

- Whether Blizzard's tabs, popups and their edges report the positions the XML gives, in the frame they first appear. If not, a window could jump once as it opens.
- Whether 70% is readable and tappable in the hand.
- Parts that Blizzard places in Lua, as listed in the first report.

## Phone checklist

Start the game from the new build with touch controls on.

1. **Tabs.** Open a mailbox. The Inbox and Send Mail tabs are whole, with a small gap below them, and both can be tapped. Repeat at a merchant (Merchant, Buyback), in the friends window, and at the auction house. The window must not jump as it opens.
2. **Letter.** Open a letter. Letter and mailbox are both whole. Close it: the mailbox returns to its size.
3. **Equipment popup.** Open the character window, then the equipment manager, and make a new set. The icon list, its scroll bar, Okay and Cancel are all on the screen. Press Cancel: the window returns to its size.
4. **Guild bank popup** (Z Fold 7 matters most). Open a guild bank tab's settings. Okay and Cancel are on the screen. Close it: the window grows back.
5. **Spellbook.** Enlarge the spellbook. The close button is on the screen and closes it.
6. **Keys, default place.** Open a merchant with several pages. The window starts just right of Shift/Ctrl/Alt. Tap "previous page" and the lowest left item: both react, and no key lights up. Hold Shift and tap an item: Shift still works.
7. **Keys, moved and resized.** In `/forevergo edit`, drag the keys further up the left edge and enlarge them, then save and accept the reload. Windows start right of the larger keys. Now drag them near the middle and reload: windows start at the old left edge.
8. **Keys, off.** Hide them in Edit Mode and reload: windows start at the old left edge. Show them again, switch them off in the app, and restart the game: the same.
9. **Window scale, old value.** On a phone where the setting was changed in Beta 4.2 or earlier, open Windows/HUD in the in-game settings. Window scale shows 100%. The app shows 100% too.
10. **Window scale, change.** With the merchant open, tap the Window scale row down to 70%. The window shrinks at each tap and stays in the top left. Read an item name, tap a tab, the close button and an item. Tap outside the window: the game world reacts.
11. **Window scale, combat.** In combat, change the value with the character window open. Nothing happens and no "action blocked" popup appears. The size changes when combat ends. Then open two other windows in combat: no popup.
12. **Other windows at 70%.** Open the map, talents, a corpse to loot, and the bags beside a merchant. The loot rows keep their size. The bags stay on the screen and do not overlap the merchant.
13. **After closing.** Close everything. The stick, voice and chat buttons return.
14. **Docking off.** Turn off "Dock windows on the left, scaled" and open a window: Blizzard's own place and size.
15. **Restart.** Set 85%, reload, then close the game and look in the app: it shows 85%. Start again: still 85% in the game.
