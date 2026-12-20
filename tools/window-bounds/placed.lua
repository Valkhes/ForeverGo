-- What Blizzard's Lua places at run time, so extract.py cannot solve it. Read from the interface source of WoW Forever 1.60.1.71542
-- (Gethe/wow-ui-source, branch forever, commit d3c9f5a). Frame units from the window's top left, y down.
-- SIDE: the size of a side tab is the size of the atlas common-sidetab, which the source does not hold. 55 x 55 is measured from
-- screenshots of the game (a pitch of 57 with the 2 unit gap); the Collections tab column is 55 wide in the XML too.
local SIDE = 55

return {
	SIDE = SIDE,

	-- count = the most tabs the source can show; x is always the window's right edge.
	sideTabs = {
		CharacterFrame = { y = 30, gap = 2, count = 6, src = "Blizzard_UIPanels_Game/Camelot/CharacterFrame.lua:195" },
		["CharacterFrame:collapsed"] = { y = 30, gap = 2, count = 6, src = "Blizzard_UIPanels_Game/Camelot/CharacterFrame.lua:195" },
		InspectFrame = { y = 30, gap = 0, count = 3, src = "Blizzard_InspectUI/Camelot/Blizzard_InspectUI.lua:77" },
		ProfessionsFrame = { y = 60, gap = 2, count = 8, direct = true, src = "Blizzard_Professions/Camelot/Blizzard_ProfessionsFrame.xml:13" },
		LegacySystemFrame = { y = 60, gap = 2, count = 3, direct = true, src = "Blizzard_LegacySystem/Blizzard_LegacySystem.xml:7" },
		LFGParentFrame = { y = 60, gap = 2, count = 3, direct = true, src = "Blizzard_GroupFinder_VanillaStyle/Mainline/Blizzard_LFGVanilla_ParentFrame.xml:94" },
		BankFrame = { y = 60, gap = 2, count = 7, direct = true, src = "Blizzard_UIPanels_Game/Camelot/BankFrame.lua:124" },
		SocialUIFrame = { y = 122, gap = 3, count = 6, direct = true, src = "Blizzard_SocialUI/Mainline/SocialUI.lua:374" },
	},

	-- The layout width and height a window registers with (UIPanelWindows / RegisterUIPanel); the addon reads them before the frame's own.
	layout = {
		CollectionsJournal = { width = 733 }, MacroFrame = { width = 338 }, BlackMarketFrame = { width = 890 }, GuildBankFrame = { width = 793 },
		BankFrame = { width = 560 }, LegacySystemFrame = { width = 1005 }, TaxiFrame = { width = 605, height = 580 }, GuideFrame = { width = 359, height = 608 },
		PetStableFrame = { width = 384, height = 512 }, ClickBindingFrame = { width = 450, height = 600 }, CalendarFrame = { extraWidth = 20 },
	},

	-- Tabs the XML holds but this game version never shows: both windows use side tabs (Camelot/Blizzard_InspectUI.lua:66,
	-- Mainline/Blizzard_LFGVanilla_ParentFrame.xml:94).
	unused = { "^InspectFrameTab%d", "^LFGParentFrameTab%d" },
	-- The small communities window only shows its chat (Blizzard_Communities/CommunitiesFrame.lua:655); the guild finder needs the large one.
	unusedIn = { ["CommunitiesFrame:minimized"] = "^ClubFinder" },

	-- Icon pickers (IconSelectorPopupFrameTemplate, 525 x 495, 5 above the window) by window: l = the left edge, the window's right edge
	-- when absent. PaperDollFrame.xml:948, Blizzard_GuildBankUI.xml, BankFrameTemplates.xml:653.
	popups = {
		CharacterFrame = { "GearManagerPopupFrame", w = 525, h = 490 }, GuildBankFrame = { "GuildBankPopupFrame", w = 525, h = 490 },
		BankFrame = { "BankPanel.TabSettingsMenu", l = 520, w = 525, h = 490 },
	},

	-- The letter is a frame of its own on UIParent: MailFrame.xml:900, TOPLEFT to the mailbox's TOPRIGHT, x = 46.
	letter = { gap = 46, src = "Blizzard_MailFrame/MailFrame.xml:900" },
}
