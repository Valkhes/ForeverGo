-- GoActions: catalog macros (names, bodies, combat guard), the flat list and the Spellbook edge.
dofile("app/src/test/lua/guard.lua")
local function fail(msg) error(msg, 2) end
local function eq(a, b, msg) if a ~= b then fail((msg or "") .. " expected " .. tostring(b) .. " got " .. tostring(a)) end end

local listeners, printed, fired = {}, {}, {}
local function fire(e, ...) for _, fn in ipairs(listeners[e] or {}) do fn(...) end end
local combat, cursor = false, nil
local macros, picked, placed, cleared, places, added = {}, nil, nil, 0, {}, 0

local moves = 0
local function frame(template)
	local f = { shown = true, scripts = {}, template = template, points = {} }
	local function noop() end
	for _, m in ipairs({ "SetFrameStrata", "SetAllPoints", "SetSize", "SetTexCoord", "RegisterForDrag", "SetJustifyH", "SetTextColor", "SetColorTexture", "SetFrameLevel", "SetAlpha", "SetNormalTexture", "SetPushedTexture", "SetDisabledTexture", "SetHighlightTexture", "SetHeight", "SetWidth", "SetJustifyV" }) do f[m] = noop end
	function f:SetPoint(...) moves = moves + 1 self.points[#self.points + 1] = { ... } end
	function f:ClearAllPoints() self.points = {} end
	function f:SetScale(v) moves = moves + 1 self.scale = v end
	function f:SetText(t) self.text = t end
	function f:SetTexture(t) self.texture = t end
	function f:SetAtlas(a) self.atlas = a end
	function f:SetEnabled(v) self.enabled = v end
	function f:GetFrameLevel() return 10 end
	function f:GetFrameStrata() return "MEDIUM" end
	function f:GetEffectiveScale() return self.effective or 1 end
	function f:SetTabSelected(v) self.selected = v end
	function f:SetScript(k, fn) self.scripts[k] = fn end
	function f:Hide() self.shown = false end
	function f:Show() self.shown = true end
	function f:SetShown(v) self.shown = not not v end
	function f:IsShown() return self.shown end
	function f:EnableMouse(v) self.mouse = v end
	function f:CreateTexture() return frame() end
	function f:CreateFontString() return frame() end
	f.attrs = {}
	function f:RegisterForClicks(...) self.clicks = { ... } end
	function f:SetAttribute(k, v) self.attrs[k] = v end
	function f:GetAttribute(k) return self.attrs[k] end
	function f:WrapScript(target, script, body) target.wrapped = { script = script, body = body } end
	return f
end

local frames = {}
CreateFrame = function(_, name, _, template) local f = frame(template) frames[#frames + 1] = f if name then _G[name] = f end return f end
drivers = {}
RegisterAttributeDriver = function(f, k, v) drivers[#drivers + 1] = { f = f, k = k, v = v } end
UIParent = frame()
UIParent.effective = 2
UIParent.GetWidth, UIParent.GetHeight = function() return 1000 end, function() return 500 end
InCombatLockdown = function() return combat end
GetCursorInfo = function() return cursor end
GetCursorPosition = function() return 400, 300 end
ClearCursor = function() cleared = cleared + 1 cursor = nil end
GetMacroIndexByName = function(name) return macros[name] and 1 or 0 end
CreateMacro = function(name, icon, body, perChar) macros[name] = { icon = icon, body = body, perChar = perChar } return 1 end
EditMacro = function(_, name, icon, body) macros[name] = { icon = icon, body = body, perChar = true } end
PickupMacro = function(name) picked = name end
PlaceAction = function(slot) placed = slot end

local ns = {
	app = {},
	Dp = function(v) return v * 2 end,
	Print = function(m) printed[#printed + 1] = m end,
	Session = function() return true end,
	On = function() return true end,
	Listen = function(e, fn) listeners[e] = listeners[e] or {} table.insert(listeners[e], fn) end,
	Fire = function(e, ...) fired[#fired + 1] = { e, ... } end,
	SetPlace = function(id, place) places[id] = place end,
	AddQuick = function() added = added + 1 return added end,
	Buttons = { quickAction = function(i) return 36 + i end },
}
-- Wheel.lua's reader (wheel_spec covers it): the Spellbook child of PlayerSpellsFrame, never Talents.
function ns.Spellbook()
	local book = PlayerSpellsFrame and PlayerSpellsFrame:IsShown() and PlayerSpellsFrame.SpellBookFrame
	if book and book:IsShown() then return book end
end

-- The mount journal: id -> { usable, favorite, hidden, collected }.
local mounts, summoned, mounted, dismissed = {}, nil, false, 0
IsMounted = function() return mounted end
C_MountJournal = {
	GetMountIDs = function() local ids = {} for id in pairs(mounts) do ids[#ids + 1] = id end return ids end,
	GetMountInfoByID = function(id) local m = mounts[id] return "Mount " .. id, 1000 + id, 1, false, m[1], 0, m[2], false, nil, m[3], m[4] end,
	SummonByID = function(id) summoned = id end, Dismiss = function() dismissed = dismissed + 1 end,
}

local chunk = assert(loadfile("app/src/main/assets/wow/addons/ForeverGo_Touch/GoActions.lua"))
ForeverGoUI = ns
chunk("ForeverGo", ns)
local api = ns.GoActions

local function rowOf(short) for _, row in ipairs(api.CATALOG) do if row[2] == short then return row end end end
local function entryOf(short) for _, item in ipairs(api.List()) do if item.entry[1] == short then return item end end end

-- Catalog: FCT's list (Actions.lua GAME, main 97bac24) less every press-and-hold action (Jump, Interact, Back, Inspect,
-- Look behind), Auto-run (a binding), Buy a full stack (the gamepad cursor) and Peek map (being
-- removed); the nine raid markers last, as in FCT. Every name fits WoW's 16 characters and is unique; no /run.
local LABELS = {
	"Sit", "Stand", "Target nearest enemy", "Target nearest friend", "Target yourself", "Target party member 1",
	"Target party member 2", "Target party member 3", "Target party member 4", "Set focus", "Target focus", "Assist target",
	"Clear target", "Ping", "Mark next (skull, cross, square... clear)", "Start attack", "Stop attack", "Stop casting",
	"Cancel (stop cast, ground target, target)", "Best healing potion", "Best mana potion", "Best bandage", "Best grenade", "Pet attack",
	"Pet follow", "Pet stay", "Pet passive", "Pet defensive", "Pet aggressive", "Pet assist", "Extra action button", "Backpack",
	"Character", "Spellbook", "Talents", "Professions", "Map & Quest Log", "Group finder", "Collections", "Guild & Communities",
	"Adventure guide", "Calendar", "Shop", "Game menu", "Random favorite mount", "Dismount", "Leave vehicle", "Wave", "Thank", "Cheer", "Dance", "Bow", "Hello",
	"Toggle FPS", "Sort bags", "Eat & drink", "Quest item", "Track nearest quest", "Ready check", "Pull countdown (5 s)", "Minimap zoom",
	"Zoom in", "Zoom out",
	"Clear raid marker", "Raid marker 1", "Raid marker 2", "Raid marker 3", "Raid marker 4", "Raid marker 5",
	"Raid marker 6", "Raid marker 7", "Raid marker 8",
}
eq(#api.CATALOG, #LABELS, "FCT's 70 rows and 9 markers, less 8, and the random mount") eq(#LABELS, 72)
for _, gone in ipairs({ "LookBehind", "Jump", "Interact", "Back", "Inspect", "AutoRun", "BuyStack", "PeekMap" }) do eq(rowOf(gone), nil, gone .. ": left out") end
eq(ForeverGoLookBehind, nil, "no hold buttons built")
local seen = {}
for i, row in ipairs(api.CATALOG) do
	eq(row[3], LABELS[i], "FCT's name and order")
	local name = api.MacroName(row[2])
	assert(#name <= 16 and name:sub(1, 3) == "FG:", name)
	assert(not seen[name], "duplicate " .. name)
	seen[name] = true
	assert(not (row.text or ""):find("/run", 1, true), name .. ": no /run")
end
eq(rowOf("Enemy")[4], "Ability_Hunter_SniperShot", "FCT's icon") eq(rowOf("Mark8").text, "/tm 8") eq(rowOf("MarkClear").text, "/tm 0")

-- The list: our own buttons always; a game button only while it exists, as a /click; Extra action down and up.
local list = api.List()
eq(list[1].name, "Sit") eq(list[1].icon, "Interface\\Icons\\Spell_Nature_Sleep") eq(list[1].group, "Movement") eq(list[1].entry[3], "/sit")
eq(entryOf("Character"), nil, "no CharacterMicroButton: not offered") eq(entryOf("ExtraAction"), nil)
CharacterMicroButton, ExtraActionButton1 = frame(), frame()
eq(entryOf("Character").entry[3], "/click CharacterMicroButton")
eq(entryOf("ExtraAction").entry[3], "/click ExtraActionButton1 LeftButton 1\n/click ExtraActionButton1 LeftButton", "an action button: down and up")
eq(entryOf("MarkNext").entry[3], "/click ForeverGoMarkNext")
eq(entryOf("EatDrink").entry[3], "/click ForeverGoEatDrink\n/click ForeverGoEatDrink2")
for _, row in ipairs(api.CATALOG) do
	if (row.button or ""):find("^ForeverGo") and row[2] ~= "GameMenu" then assert(entryOf(row[2]), row[2] .. ": our button exists, offered") end
end
eq(entryOf("GameMenu"), nil, "its button comes from Buttons.lua (gamemenu_spec)")
eq(#api.List(), #LABELS - 13 + 1, "the 13 window buttons not made in the spec are left out; Character is")

-- Random favorite mount: a usable favorite; none: any usable mount; none: the game refuses one and says why. Mounted: off it.
do
	local press = ForeverGoRandomMount.scripts.OnClick
	local function pick(list)
		local got = {}
		mounts = list
		for _ = 1, 200 do summoned = nil press() if summoned then got[summoned] = true end end
		local ids = {}
		for id in pairs(got) do ids[#ids + 1] = id end
		table.sort(ids)
		return table.concat(ids, ",")
	end
	eq(entryOf("RandomMount").entry[3], "/click ForeverGoRandomMount")
	local all = { [1] = { true, true, false, true }, [2] = { true, true, false, true }, [3] = { true, false, false, true }, [4] = { false, true, false, true }, [5] = { true, true, false, false }, [6] = { true, true, true, true } }
	eq(pick(all), "1,2", "the usable favorites, never one not collected or hidden")
	eq(pick({ [3] = all[3], [4] = all[4] }), "3", "no usable favorite: any usable mount")
	eq(pick({ [4] = all[4], [7] = { false, false, false, true } }), "4", "nothing usable (indoors): the favorite, for the game's own message")
	local said = #printed
	eq(pick({ [5] = all[5] }), "", "no mounts") eq(#printed, said + 200) eq(printed[#printed], api.T.NO_MOUNT)
	mounted, mounts, summoned = true, all, nil press() eq(dismissed, 1) eq(summoned, nil, "mounted: dismounts") mounted = false
end

-- Pickup: the macro is made only when placed, once, then edited; never in combat.
local enemy = entryOf("Enemy").entry
for _ in pairs(macros) do error("no macro made up front") end
eq(api.Pickup(enemy, "icon"), "FG:Enemy")
eq(picked, "FG:Enemy") eq(macros["FG:Enemy"].body, "/targetenemy") eq(macros["FG:Enemy"].perChar, true)
eq(api.Pickup(enemy, "icon2"), "FG:Enemy") eq(macros["FG:Enemy"].icon, "icon2", "existing macro edited, not duplicated")
-- A texture path becomes the bare icon name CreateMacro takes (or the path's file ID where the client has one).
api.Pickup(entryOf("Friend").entry, "Interface\\Icons\\Spell_Holy_FlashHeal") eq(macros["FG:Friend"].icon, "Spell_Holy_FlashHeal")
GetFileIDFromPath = function(path) return path == "Interface\\Icons\\INV_Misc_Note_02" and 133471 or nil end
api.Pickup(entryOf("Stand").entry, "Interface\\Icons\\INV_Misc_Note_02") eq(macros["FG:Stand"].icon, 133471, "the file ID when known")
GetFileIDFromPath = nil
-- Character slots full: an account macro instead. Both full: nothing picked, the engine's reason in chat.
local realCreate = CreateMacro
CreateMacro = function(name, icon, body, perChar) if perChar then error("Too many character macros") end return realCreate(name, icon, body, perChar) end
picked = nil eq(api.Pickup(entryOf("Sit").entry, "icon"), "FG:Sit") eq(macros["FG:Sit"].perChar, false, "an account macro") eq(picked, "FG:Sit")
CreateMacro = function() error("Too many macros") end
picked = nil eq(api.Pickup(entryOf("Dance").entry, "icon"), nil) eq(picked, nil)
assert(printed[#printed]:find("Too many macros", 1, true), "the reason in chat")
CreateMacro = realCreate
combat = true picked = nil
eq(api.Pickup(enemy, "icon"), nil, "no macro work in combat") eq(picked, nil)
combat = false

-- Camera zoom: one tap is a fifth of the farthest distance; the camera here stops at both ends, as the game's does.
do
	local at, factor, farthest = 0, "2", 30
	GetCVar = function(name) return name == "cameraDistanceMaxZoomFactor" and factor or nil end
	CameraZoomIn = function(by) at = math.max(0, at - by) end
	CameraZoomOut = function(by) at = math.min(farthest, at + by) end
	-- As the client runs the placed macro: /click presses the named button on release.
	local function tap(name)
		local button = _G[macros[name].body:match("^/click (%S+)$")]
		eq(button.template, nil, "a plain button, nothing protected") eq(table.concat(button.clicks, ","), "AnyUp", "once per tap")
		button.scripts.OnClick(button, "LeftButton", false)
	end
	local function taps(name, goal) local n = 0 while at ~= goal and n < 99 do tap(name) n = n + 1 end return n end

	local into, out = entryOf("ZoomIn"), entryOf("ZoomOut")
	eq(into.group, "Misc") assert(into.icon ~= out.icon and into.icon ~= entryOf("MinimapZoom").icon and out.icon ~= entryOf("MinimapZoom").icon, "icons of their own")
	eq(api.Pickup(into.entry, into.icon), "FG:ZoomIn") eq(picked, "FG:ZoomIn") eq(macros["FG:ZoomIn"].body, "/click ForeverGoZoomIn")
	eq(api.Pickup(out.entry, out.icon), "FG:ZoomOut") eq(picked, "FG:ZoomOut") eq(macros["FG:ZoomOut"].body, "/click ForeverGoZoomOut")

	tap("FG:ZoomOut") eq(at, 6, "one even step out") tap("FG:ZoomIn") eq(at, 0) tap("FG:ZoomIn") eq(at, 0, "fully in: stays")
	eq(taps("FG:ZoomOut", farthest), 5) tap("FG:ZoomOut") eq(at, farthest, "fully out: stays") eq(taps("FG:ZoomIn", 0), 5)
	factor, farthest = "1", 15 eq(taps("FG:ZoomOut", farthest), 5, "a shorter maximum distance: still five")
	factor = nil tap("FG:ZoomIn") eq(at, 9, "setting unknown: 6 yards")
	combat, factor, farthest, at = true, "2", 30, 12
	tap("FG:ZoomIn") eq(at, 6, "in combat") tap("FG:ZoomOut") eq(at, 12, "in combat")
	combat, GetCVar, CameraZoomIn, CameraZoomOut = false, nil, nil, nil
end

-- Mark next: skull (8) down to star (1), then 0 (clears), on each release only; back to skull after combat.
local markBtn = ForeverGoMarkNext
eq(markBtn.attrs.type, "raidtarget") eq(markBtn.attrs.action, "set") eq(markBtn.attrs.unit, "target") eq(markBtn.wrapped.script, "OnClick")
local snippet = assert(load("local self, button, down = ...\n" .. markBtn.wrapped.body))
local marks = {}
for _ = 1, 10 do snippet(markBtn, "LeftButton", true) snippet(markBtn, "LeftButton", false) marks[#marks + 1] = markBtn.attrs.marker end
eq(table.concat(marks, ","), "8,7,6,5,4,3,2,1,0,8")
fire("PLAYER_REGEN_ENABLED") eq(markBtn.attrs["fg-next"], 1, "skull again after combat")

-- Best items: the highest required level the character meets, then the item level. Kinds come from the spell id
-- (aura stats, or the description's HEALTH / MANA) and from class ids, not from the item's name.
local HEAL, MANA_SPELL, FOOD, DRINK, BOMB = 439, 431, 433, 430, 4064
local bags = {
	{ id = 1, name = "Minor Healing Potion", spell = "Healing Potion", spellID = HEAL, class = 0, sub = 1, min = 1, ilvl = 5 },
	{ id = 2, name = "Lesser Healing Potion", spell = "Healing Potion", spellID = HEAL, class = 0, sub = 1, min = 3, ilvl = 15 },
	{ id = 3, name = "Healing Potion", spell = "Healing Potion", spellID = HEAL, class = 0, sub = 1, min = 12, ilvl = 25 },
	{ id = 4, name = "Minor Mana Potion", spell = "Restore Mana", spellID = MANA_SPELL, class = 0, sub = 1, min = 5, ilvl = 10 },
	{ id = 5, name = "Linen Bandage", spell = "First Aid", class = 0, sub = 7, min = 0, ilvl = 5 },
	{ id = 6, name = "Rough Copper Bomb", spell = "Explode", spellID = BOMB, class = 0, sub = 0, min = 1, ilvl = 5 },
	{ id = 7, name = "Tough Jerky", spell = "Food", spellID = FOOD, class = 0, sub = 5, min = 5, ilvl = 15 },
	{ id = 8, name = "Refreshing Spring Water", spell = "Drink", spellID = DRINK, class = 0, sub = 5, min = 1, ilvl = 5 },
	{ id = 9, name = "Copper Bar", spell = "", class = 7, sub = 7, min = 0, ilvl = 10 },
}
local useAura, descriptions = true, {}
local level, power = 10, 1
UnitLevel = function() return level end
UnitPowerType = function() return power end
UnitClass = function() return "Warrior", "WARRIOR" end
NUM_BAG_SLOTS = 0
C_Container = { GetContainerNumSlots = function() return #bags end, GetContainerItemInfo = function(_, slot) return bags[slot] and { itemID = bags[slot].id } end }
local function byId(id) for _, b in ipairs(bags) do if b.id == id then return b end end end
C_Item = {
	GetItemInfoInstant = function(id) local b = byId(id) if b then return id, nil, nil, nil, nil, b.class, b.sub end end,
	GetItemInfo = function(id) local b = byId(id) if b then return b.name, nil, nil, b.ilvl, b.min end end,
	GetItemSpell = function(id) local b = byId(id) if b and b.spell ~= "" then return b.spell, b.spellID end end,
	IsHarmfulItem = function(id) return id == 6 end,
}
C_Spell = {
	GetAuraStatChanges = function(id)
		if not useAura then return 0, {} end
		if id == HEAL or id == FOOD then return 100, {} end
		if id == MANA_SPELL or id == DRINK then return 0, { { powerType = 0, amount = 80 } } end
		return 0, {}
	end,
	GetSpellDescription = function(id) return descriptions[id] end,
}
api.RefreshItems()
eq(api.items.heal.attrs.item, "item:2", "level 10: Lesser, not Healing Potion (12)") eq(api.items.mana.attrs.item, "item:4")
eq(api.items.bandage.attrs.item, "item:5") eq(api.items.grenade.attrs.item, "item:6") eq(api.eat.attrs.item, "item:7")
eq(api.drink.attrs.item, nil, "a rage user drinks nothing") eq(drivers[1].f, api.items.bandage) eq(drivers[1].v, "[help]target;player")
power = 0 level = 12 api.RefreshItems() eq(api.drink.attrs.item, "item:8", "mana: the drink too") eq(api.items.heal.attrs.item, "item:3", "level 12")
combat = true bags[3] = nil api.RefreshItems() eq(api.items.heal.attrs.item, "item:3", "no writes in combat") combat = false
-- A press out of combat rescans; with none, it says so.
bags = { bags[9] }
local before = #printed
api.items.heal.scripts.PreClick(api.items.heal, "LeftButton", false)
eq(api.items.heal.attrs.item, nil) eq(printed[#printed], api.T.NO_HEAL) eq(#printed, before + 1)
api.eat.scripts.PreClick(api.eat, "LeftButton", false) eq(printed[#printed], api.T.NO_FOOD)

-- German names, and the aura reports nothing: the description's Gesundheit / Mana still picks the same items.
-- Decoys would win on item level if a kind were "any potion" or "any food" or "any explosive subclass".
useAura = false
HEALTH, MANA = "Gesundheit", "Mana"
descriptions[HEAL] = "Stellt 90 Gesundheit wieder her."
descriptions[MANA_SPELL] = "Stellt 80 Mana wieder her."
descriptions[FOOD] = "Stellt Gesundheit über Zeit wieder her."
descriptions[DRINK] = "Stellt Mana über Zeit wieder her."
descriptions[888] = "Ihr werdet unsichtbar."
descriptions[887] = "Schmeckt würzig."
level, power = 10, 1
bags = {
	{ id = 1, name = "Schwacher Heiltrank", spell = "Heiltrank", spellID = HEAL, class = 0, sub = 1, min = 1, ilvl = 5 },
	{ id = 2, name = "Geringer Heiltrank", spell = "Heiltrank", spellID = HEAL, class = 0, sub = 1, min = 3, ilvl = 15 },
	{ id = 3, name = "Heiltrank", spell = "Heiltrank", spellID = HEAL, class = 0, sub = 1, min = 12, ilvl = 25 },
	{ id = 4, name = "Geringer Zaubertrank", spell = "Zauberkraft", spellID = MANA_SPELL, class = 0, sub = 1, min = 5, ilvl = 10 },
	{ id = 5, name = "Leinenverband", spell = "Erste Hilfe", class = 0, sub = 7, min = 0, ilvl = 5 },
	{ id = 6, name = "Sprengladung", spell = "Knall", spellID = BOMB, class = 0, sub = 0, min = 1, ilvl = 5 },
	{ id = 7, name = "Zähes Stockfleisch", spell = "Mahl", spellID = FOOD, class = 0, sub = 5, min = 5, ilvl = 15 },
	{ id = 8, name = "Quellwasser", spell = "Schluck", spellID = DRINK, class = 0, sub = 5, min = 1, ilvl = 5 },
	{ id = 9, name = "Kupferbarren", spell = "", class = 7, sub = 7, min = 0, ilvl = 10 },
	{ id = 30, name = "Unsichtbarer Trank", spell = "Verschwinden", spellID = 888, class = 0, sub = 1, min = 1, ilvl = 100 },
	{ id = 31, name = "Gewürzter Käse", spell = "Würze", spellID = 887, class = 0, sub = 5, min = 1, ilvl = 50 },
	{ id = 32, name = "Zielpuppe", spell = "Lockvogel", spellID = 886, class = 0, sub = 0, min = 1, ilvl = 50 },
}
api.RefreshItems()
eq(api.items.heal.attrs.item, "item:2", "German heal potion, not the invisibility decoy")
eq(api.items.mana.attrs.item, "item:4", "mana from the description, not the name")
eq(api.items.bandage.attrs.item, "item:5") eq(api.items.grenade.attrs.item, "item:6", "harmful item, not the target dummy")
eq(api.eat.attrs.item, "item:7", "food restores health; the cheese does not") eq(api.drink.attrs.item, nil)
power = 0 api.RefreshItems() eq(api.drink.attrs.item, "item:8", "German drink")
descriptions[999] = "Stellt Gesundheit und Mana wieder her."
bags = { { id = 20, name = "Herbeigerufenes Brot", spell = "Mahl", spellID = 999, class = 0, sub = 5, min = 1, ilvl = 1 } }
api.RefreshItems()
eq(api.eat.attrs.item, "item:20", "a refreshment restores both") eq(api.drink.attrs.item, nil, "the same item is not drunk twice")
HEALTH, MANA = nil, nil

-- Quest item: the super-tracked quest's item, else the nearest quest's that has one.
local quests = { { questID = 10, title = "Far" }, { questID = 11, title = "Near" }, { questID = 12, title = "None" } }
local special = { [1] = "|Hitem:500|h", [2] = "|Hitem:501|h" }
local dist = { [10] = 900, [11] = 100, [12] = 50 }
local tracked
C_QuestLog = {
	GetNumQuestLogEntries = function() return #quests end, GetInfo = function(i) return quests[i] end,
	GetDistanceSqToQuest = function(id) return dist[id] end, GetLogIndexForQuestID = function(id) return id - 9 end,
}
C_SuperTrack = { GetSuperTrackedQuestID = function() return tracked end, SetSuperTrackedQuestID = function(id) tracked = id end }
GetQuestLogSpecialItemInfo = function(i) return special[i] end
eq(api.QuestItemID(), 501, "the nearest with an item") tracked = 10 eq(api.QuestItemID(), 500, "the super-tracked one first")
api.RefreshQuestItem() eq(api.questItem.attrs.item, "item:500")
-- Track nearest quest: the nearest, then the next nearest on each press.
tracked = nil
ForeverGoTrackQuest.scripts.OnClick(ForeverGoTrackQuest) eq(tracked, 12)
ForeverGoTrackQuest.scripts.OnClick(ForeverGoTrackQuest) eq(tracked, 11)
ForeverGoTrackQuest.scripts.OnClick(ForeverGoTrackQuest) eq(tracked, 10)
ForeverGoTrackQuest.scripts.OnClick(ForeverGoTrackQuest) eq(tracked, 12, "round again")

-- The wheel's Spellbook edge: fires once when the book shows, once when it goes.
local poller = frames[#frames]
local book = false
ns.Spellbook = function() return book and {} or nil end
poller.scripts.OnUpdate(poller, 1) eq(#fired, 0, "no edge, no event")
book = true poller.scripts.OnUpdate(poller, 1) eq(#fired, 1) eq(fired[1][1], "FWT_SPELLBOOK") eq(fired[1][2], true)
poller.scripts.OnUpdate(poller, 1) eq(#fired, 1, "steady state fires nothing")
book = false poller.scripts.OnUpdate(poller, 1) eq(fired[2][2], false)
print("goactions_spec: ok")
