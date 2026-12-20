dofile("app/src/test/lua/guard.lua")
unpack = unpack or table.unpack
-- Run from the repo root: /opt/homebrew/bin/lua app/src/test/lua/bags_spec.lua
local DIR = "app/src/main/assets/wow/addons/ForeverGo/"
local TOUCH = "app/src/main/assets/wow/addons/ForeverGo_Touch/"

local function newFrame(w, h)
	local f = { w = w, h = h, scale = 1, points = {}, protected = false, visible = true, scripts = {} }
	function f:GetWidth() return self.w end
	function f:GetHeight() return self.h end
	function f:SetScale(s) self.scale = s end
	function f:ClearAllPoints() self.points = {} end
	function f:SetPoint(...) self.points[#self.points + 1] = { ... } end
	function f:IsProtected() return self.protected end
	function f:IsCombinedBagContainer() return self.combined end
	function f:Raise() self.raised = true end
	function f:SetAllPoints() end
	function f:SetSize(w, h) self.w, self.h = w, h end
	function f:Hide() self.visible = false end
	function f:IsShown() return self.visible end
	function f:GetRect() end
	function f:RegisterEvent() end
	function f:SetScript(k, fn) self.scripts[k] = fn end
	function f:GetScale() return self.scale end
	function f:GetEffectiveScale() return 1 end
	function f:EnableMouse() end
	function f:SetFrameStrata() end
	function f:GetFrameStrata() return "MEDIUM" end
	function f:SetFrameLevel() end
	function f:GetFrameLevel() return 1 end
	function f:SetShown(on) self.visible = not not on end
	function f:SetHeight(h) self.h = h end
	return f
end

local lockdown, cvars, shown = false, { combinedBags = "0" }, {}
UIParent = newFrame(1664, 768)
local created = {}
function CreateFrame() local f = newFrame(0, 0) created[#created + 1] = f return f end
local cursorX, cursorY, now = 0, 0, 100
function GetCursorPosition() return cursorX, cursorY end
function GetTime() return now end
function InCombatLockdown() return lockdown end
function time() return os.time() end
function GetCVar(k) return cvars[k] end
function SetCVar(k, v) cvars[k] = v end
-- Like Blizzard's: the first call stores its list, so a call from addon code leaves a tainted field behind.
ContainerFrameSettingsManager = { GetBagsShown = function(self)
	self.bagsShown = self.bagsShown or shown
	return self.bagsShown
end }
ContainerFrameContainer = { ContainerFrames = shown }
local restored = 0
function UpdateContainerFrameAnchors() restored = restored + 1 end
local hook
function hooksecurefunc(_, fn) hook = fn end

local ns = {}
-- Core files from ForeverGo/, touch files from ForeverGo_Touch/.
local function load(name) assert(loadfile((name == "Settings.lua" and "app/src/test/lua/" or io.open(TOUCH .. name) and TOUCH or DIR) .. name))("ForeverGo", ns) end
load("Settings.lua")
load("Core.lua")
load("TouchCore.lua")

-- Two wheel buttons and a quick button, as Slotless.lua makes them (its own PreClick clears "type" for a tap that fills the slot).
local function slotButton(index, entry)
	local f = newFrame(40, 40)
	f.fwtIndex, f.fgEntry, f.attrs, f.hooks = index, entry, { type = "spell", spell = entry.id }, {}
	function f:GetAttribute(k) return self.attrs[k] end
	function f:SetAttribute(k, v) assert(not lockdown, "attribute set in combat") self.attrs[k] = v end
	function f:HookScript(k, fn) self.hooks[k] = fn end
	return f
end
-- Any rank has the profession's name, in the client's language: here not English, and not the base spell's ID.
local NAMES = { [7411] = "Verzauberkunst", [7412] = "Verzauberkunst", [3908] = "Schneiderei" }
C_Spell = { GetSpellName = function(id) return NAMES[id] end }
local enchant = slotButton(1, { kind = "spell", id = 7412, name = "Enchanting" })
local tailor = slotButton(2, { kind = "spell", id = 3908, name = "Schneiderei" })
local quick = slotButton(nil, { kind = "spell", id = 7411, name = "Verzauberkunst" })
ns.Slotless = { buttons = { enchant, tailor, quick } }
ns.Buttons = { BAGS_MACRO = "/click AllBags LeftButton 1" }
ns.LeftInset = function() return 150 end
local slots, line = {}, 0
function GetUIPanel(key) return slots[key] end
C_TradeSkillUI = { GetBaseProfessionInfo = function() return { professionID = line } end }
load("Bags.lua")
ForeverGoDB = nil
ns.Fire("ADDON_LOADED", "ForeverGo")

local function near(a, b, msg) assert(math.abs(a - b) < 0.01, (msg or "") .. " got " .. tostring(a) .. " want " .. tostring(b)) end
local function bag()
	for i = 2, #shown do shown[i] = nil end
	shown[1] = newFrame(430, 330)
	shown[1].combined = true
	return shown[1]
end

assert(cvars.combinedBags == "0", "the addon never sets CVars (the app writes combinedBags to Config.wtf)")

-- 40 dp slot cap times bagScale inside it; width <= 46% of the screen (less beside a left sheet); height <= the sheet height.
local function sheetScale(w, h, panelRight)
	local W, H = ns.Screen()
	local top, bottom, gutter = ns.Dp(10), ns.Dp(10), ns.Dp(16)
	local cap = ns.Dp(40) / 37
	local s = math.min(cap, cap * ns.Get("bagScale"))
	if w > 0 and h > 0 then
		local room = W * 0.46
		if panelRight then room = math.min(room, W - panelRight - 2 * gutter) end
		s = math.min(s, (H - top - bottom) / h, room / w)
	end

	return s, top, gutter
end

local function assertRight(b, label)
	local s, top, gutter = sheetScale(b.w, b.h, ns.PanelRight())
	local point = b.points[1]
	near(b.scale, s, label .. " scale")
	assert(point[1] == "TOPRIGHT" and point[2] == UIParent and point[3] == "TOPRIGHT", label .. " anchor")
	assert(point[1] ~= "BOTTOMLEFT" and point[1] ~= "BOTTOMRIGHT", label .. " not a bottom dock")
	near(point[4], -gutter / s, label .. " x")
	near(point[5], -top / s, label .. " y")
	assert(point[5] < 0, label .. " top, not the bottom")
	local rightEdge = ns.Screen() + point[4] * b.scale
	local leftEdge = rightEdge - b.w * b.scale
	local panelRight = ns.PanelRight()
	if panelRight then assert(leftEdge >= panelRight + gutter - 0.05, label .. " overlaps the left sheet") end

	return leftEdge
end

-- Solo: top-right sheet. A 330-tall bag is clamped by the sheet height, not parked at the bottom.
local b = bag()
hook()
assertRight(b, "solo")
assert(not b.raised)

-- Beside a docked panel ending at 541: still top-right, and it stays clear of the panel.
b = bag()
ns.SetPanelRight(541)
assertRight(b, "beside")

-- Narrow gap (panel ends at 900): shrink so the 16 dp gap and the right inset both survive.
b = bag()
ns.SetPanelRight(900)
local leftEdge = assertRight(b, "narrow")
near(leftEdge, 900 + ns.Dp(16), "16 dp gap")
assert(b.scale < ns.Dp(40) / 37, "shrunk below the slot cap")

-- bagScale multiplies the 40 dp slot cap but never exceeds it.
ns.SetPanelRight(nil)
for i = 2, #shown do shown[i] = nil end
shown[1] = newFrame(80, 40)
shown[1].combined = true
ns.Set("bagScale", 2)
hook()
near(shown[1].scale, ns.Dp(40) / 37, "bagScale stays inside the 40 dp cap")
ns.Set("bagScale", 0.5)
hook()
near(shown[1].scale, ns.Dp(40) / 37 * 0.5, "bagScale multiplies the fitted slot")
ns.Set("bagScale", 1.5)

-- Separate bags stack downward from the top-right at the same scale.
shown[1] = newFrame(200, 100)
shown[2] = newFrame(200, 100)
hook()
assert(shown[1].points[1][1] == "TOPRIGHT", "column starts at the top-right")
assert(shown[1].points[1][1] ~= "BOTTOMLEFT" and shown[1].points[1][1] ~= "BOTTOMRIGHT", "column is not a bottom dock")
assert(shown[2].scale == shown[1].scale and shown[2].points[1][2] == shown[1] and shown[2].points[1][3] == "BOTTOMRIGHT")
assert(shown[2].points[1][1] == "TOPRIGHT", "stacked bag hangs from the one above")

-- Combat: protected frame in lockdown is untouched.
b = bag()
b.protected, lockdown = true, true
hook()
assert(#b.points == 0 and b.scale == 1, "no change in combat")
lockdown = false

-- Disabled: Blizzard's anchor function is not called from addon code, and the hook no longer places.
b = bag()
ns.Set("bags", false)
assert(restored == 0 and cvars.combinedBags == "0")
hook()
assert(#b.points == 0, "no placement when off")
ns.Set("bags", true)

-- The bag window is no Edit Mode element.
for _, d in ipairs(ns.Elements()) do assert(d.id ~= "bagwindow", "no bagwindow element") end

-- Drag handle: found by its OnMouseDown script; the poller by its OnUpdate.
local poller
for _, f in ipairs(created) do if f.scripts.OnUpdate then poller = f end end
local function handle()
	poller.scripts.OnUpdate(poller, 1)
	for _, f in ipairs(created) do if f.scripts.OnMouseDown and f.visible and f.window == shown[1] then return f end end
end
local function drag(h, dx, dy)
	cursorX, cursorY = 500, 400
	h.scripts.OnMouseDown(h)
	cursorX, cursorY = 500 + dx, 400 + dy
	if h.scripts.OnUpdate then h.scripts.OnUpdate(h, 0.016) end
	h.scripts.OnMouseUp(h)
end
b = bag()
hook()
local h = handle()
assert(h, "a handle follows the open window")
local s1 = b.scale
local startX = b.points[1][4]
drag(h, -100, -50)
local saved = ns.char.bagPos
near(saved.right, ns.Dp(16) + 100, "drag left grows the right offset")
near(saved.top, ns.Dp(10) + 50, "drag down grows the top offset")
near(b.points[1][4], -saved.right / s1, "window follows the drag")
local savedRight = saved.right

-- Reopen: hook restores the saved spot, even beside a docked panel.
ns.SetPanelRight(541)
b = bag()
hook()
near(b.points[1][4], -savedRight / b.scale, "reopen restores")
ns.SetPanelRight(nil)

-- Clamp: far past every edge stays fully on screen and right of the cutout.
b = bag()
hook()
h = handle()
drag(h, 5000, 5000)
local W, H = ns.Screen()
saved = ns.char.bagPos
assert(saved.right == 0 and saved.top == 0, "clamped to the top-right corner")
drag(h, -9000, -9000)
saved = ns.char.bagPos
near(saved.right, W - ns.Cutout() - b.w * b.scale, "left edge stops at the cutout")
near(saved.top, H - b.h * b.scale, "bottom edge stops at the screen bottom")

-- Double-tap the title strip: back to the default spot.
cursorX, cursorY = 500, 400
h.scripts.OnMouseDown(h) h.scripts.OnMouseUp(h)
now = now + 0.2
h.scripts.OnMouseDown(h) h.scripts.OnMouseUp(h)
assert(ns.char.bagPos == nil, "double-tap resets")
near(b.points[1][4], -ns.Dp(16) / b.scale, "default x again")
near(b.points[1][5], -ns.Dp(10) / b.scale, "default y again")
now = now + 5

-- Combat: no drag.
lockdown = true
drag(h, -50, -50)
lockdown = false
assert(ns.char.bagPos == nil, "no move in combat")

-- Both phone sizes, alone and beside a left sheet at 60% of the width.
for _, wh in ipairs({ { 1472, 652 }, { 1734, 768 } }) do
	UIParent.w, UIParent.h = wh[1], wh[2]
	local label = wh[1] .. "x" .. wh[2]
	ns.SetPanelRight(nil)
	b = bag()
	hook()
	assertRight(b, label .. " solo")
	assert(b.w * b.scale <= wh[1] * 0.46 + 0.01, label .. " bag sheet is at most 46% of the width")
	local panelRight = wh[1] * 0.6
	ns.SetPanelRight(panelRight)
	b = bag()
	hook()
	leftEdge = assertRight(b, label .. " beside")
	near(leftEdge, panelRight + ns.Dp(16), label .. " gap")
end

-- Enchanting from the spell wheel ------------------------------------------------------------------------------------------------
UIParent.w, UIParent.h = 1706, 768
ns.SetPanelRight(nil)
ns.Set("bags", true)
ProfessionsFrame = newFrame(673, 594)
ProfessionsFrame.visible = false
for i = #shown, 1, -1 do shown[i] = nil end
local theBags, casts, secureHides, cantOpen = { newFrame(430, 430) }, {}, 0, false
theBags[1].combined = true
local function setBags(on)
	for i, f in ipairs(theBags) do f.visible, shown[i] = on, f end
	if on then hook() end
end
setBags(false)
-- SecureHandlers: the only way the addon may hide a bag frame, and only out of combat.
local ref
ns.Secure.SetFrameRef = function(_, label, f) assert(not lockdown, "frame ref in combat") ref = f end
ns.Secure.Execute = function(_, body)
	assert(not lockdown, "snippet in combat")
	assert(body:find("Hide(true)", 1, true), "hides without writing an attribute on the bag frame")
	ref.visible, secureHides = false, secureHides + 1
end
local function bagsUp() return #ns.BagsShown() > 0 end
local function poll(seconds) now = now + (seconds or 0.1) poller.scripts.OnUpdate(poller, 1) end
-- A tap: PreClick, the secure action, PostClick.
local function tap(button)
	if button.hooks.PreClick then button.hooks.PreClick(button, "LeftButton") end
	local attrs = button.attrs
	if attrs.type == "macro" then
		for text in attrs.macrotext:gmatch("[^\n]+") do
			if text == ns.Buttons.BAGS_MACRO then if not cantOpen then setBags(not bagsUp()) end
			else casts[#casts + 1] = text end
		end
	elseif attrs.type == "spell" then
		casts[#casts + 1] = attrs.spell
	end
	if button.hooks.PostClick then button.hooks.PostClick(button, "LeftButton") end
end
local function openWindow(skill) line, ProfessionsFrame.visible, slots.left = skill or 333, true, ProfessionsFrame poll() end
local function closeWindow() line, ProfessionsFrame.visible, slots.left = 0, false, nil poll() end
local function boxes()
	local s = theBags[1].scale
	return s, theBags[1].points[1]
end

-- The tap casts by name and presses the Bags button; the slot is a plain spell again after it.
tap(enchant)
assert(casts[1] == "/cast Verzauberkunst", "casts the profession in the client's language")
assert(bagsUp(), "the bags open with it")
assert(enchant.attrs.type == "spell" and enchant.attrs.spell == 7412 and enchant.attrs.macrotext == nil, "the slot is a spell again")
local s, point = boxes()
assert(point[1] == "TOPLEFT" and point[3] == "TOPLEFT", "bags on the left")
near(point[4] * s, 150, "right of the Shift/Ctrl/Alt keys")
-- The window comes (Windows.lua puts it right and says where it starts): the bags end before it.
openWindow()
assert(ns.bagsLeft, "still beside the window")
ns.panelLeft = 750
ns.SetPanelRight(1676)
s, point = boxes()
near(point[4] * s, 150, "still on the left")
assert(150 + 430 * s <= 750 - ns.Dp(16) + 0.01, "clear of the window")
-- A drag would overwrite the player's own spot.
cursorX, cursorY = 500, 400
h = handle()
h.scripts.OnMouseDown(h) cursorX = 700 if h.scripts.OnUpdate then h.scripts.OnUpdate(h, 0.016) end h.scripts.OnMouseUp(h)
assert(ns.char.bagPos == nil, "no drag while beside the window")
now = now + 5
-- A second tap: the window is open, so it only casts, as before.
tap(enchant) assert(casts[2] == 7412 and bagsUp(), "a tap with the window open is the plain spell")
closeWindow()
assert(not bagsUp() and secureHides == 1, "closing the window closes the bags it opened")
assert(ns.bagsLeft == nil and ns.panelLeft == nil, "side given back")
ns.SetPanelRight(nil)
setBags(true) assert(select(2, boxes())[1] == "TOPRIGHT", "the usual place again") setBags(false)

-- The player's own spot is ignored meanwhile and comes back.
ns.char.bagPos = { right = 300, top = 90 }
tap(enchant) openWindow() assert(select(2, boxes())[1] == "TOPLEFT", "left, not the saved spot") closeWindow()
setBags(true) s, point = boxes() near(point[4] * s, -300, "the saved spot is back") setBags(false)
ns.char.bagPos = nil

-- Bags the player opened stay open and where they are.
setBags(true)
tap(enchant) openWindow()
assert(bagsUp() and select(2, boxes())[1] == "TOPRIGHT" and not ns.bagsLeft, "already open: left alone")
closeWindow() assert(bagsUp(), "and they stay open") setBags(false)
-- Closed and opened again by the player while the window is open: theirs now.
tap(enchant) openWindow() setBags(false) poll() setBags(true) poll() closeWindow()
assert(bagsUp() and not ns.bagsLeft and select(2, boxes())[1] == "TOPRIGHT", "reopened by the player: stay, usual place") setBags(false)

-- Another profession, a quick button, a slot that is being filled, controller mode: the plain spell.
local n = #casts
tap(tailor) assert(casts[n + 1] == 3908 and not bagsUp(), "Tailoring opens no bags")
tap(quick) assert(casts[n + 2] == 7411 and not bagsUp(), "only the wheel")
enchant.attrs.type = nil tap(enchant) assert(#casts == n + 2 and not bagsUp(), "a tap that fills the slot") enchant.attrs.type = "spell"
ns.SetSessionOff(true) tap(enchant) assert(casts[n + 3] == 7412 and not bagsUp(), "touch mode only") ns.SetSessionOff(false)

-- Tailoring's window is open: the tap switches it to Enchanting, with the bags.
openWindow(197) tap(enchant) assert(bagsUp(), "another profession's window is open") line = 333 poll() closeWindow() assert(not bagsUp())

-- The window never comes (the cast failed): the bags close again.
tap(enchant) poll(1) assert(bagsUp(), "still waiting") poll(3) assert(not bagsUp() and not ns.bagsLeft, "given up")

-- Combat: the tap is the plain spell, and nothing is closed until it ends.
n = #casts
lockdown = true tap(enchant) assert(casts[n + 1] == 7412 and not bagsUp(), "in combat: only the spell") lockdown = false
tap(enchant) openWindow() lockdown = true closeWindow() poll() assert(bagsUp(), "not closed in combat")
lockdown = false poll() assert(not bagsUp(), "closed after it")

-- Another window: usual places. One that is open when Enchanting closes may need the bags (merchant, trade).
slots.center = newFrame(300, 400)
tap(enchant) assert(bagsUp() and not ns.bagsLeft, "another window may be on the left") slots.center = nil
openWindow() assert(ns.bagsLeft, "it closed: side by side")
slots.center = newFrame(300, 400) poll() assert(not ns.bagsLeft and select(2, boxes())[1] == "TOPRIGHT", "it opened: usual place")
closeWindow() assert(bagsUp(), "left open for it") slots.center = nil setBags(false)

-- Docking off: the bags open, where they always do.
ns.Set("dockLeft", false) tap(enchant) openWindow() assert(bagsUp() and not ns.bagsLeft) closeWindow() assert(not bagsUp()) ns.Set("dockLeft", true)
-- The Bags button does nothing (its window rules): no error, nothing to close.
cantOpen = true local before = secureHides tap(enchant) openWindow() closeWindow() assert(secureHides == before) cantOpen = false

-- Separate bags: columns grow to the right and all of them stay between the keys and the window, on every width.
theBags = { newFrame(190, 260), newFrame(190, 260), newFrame(190, 340), newFrame(190, 260), newFrame(190, 340) }
for i = #shown, 1, -1 do shown[i] = nil end
for _, edge in ipairs({ 500, 750, 1000 }) do
	tap(enchant) openWindow()
	ns.panelLeft = edge ns.Fire("FWT_DOCK_CHANGED")
	local at = {}
	for i, f in ipairs(theBags) do
		local p = f.points[1]
		local x, y = 150 / f.scale, ns.Dp(10) / f.scale
		if i > 1 then x, y = at[p[2]].x + (p[3] == "TOPRIGHT" and p[2].w + p[4] or 0), at[p[2]].y + (p[3] == "BOTTOMRIGHT" and p[2].h + 4 or 0) end
		at[f] = { x = x, y = y }
		assert((x + f.w) * f.scale <= edge - ns.Dp(16) + 0.05, "bag " .. i .. " clear of the window at " .. edge)
		assert((y + f.h) * f.scale <= 768 + 0.05, "bag " .. i .. " on the screen at " .. edge)
	end
	closeWindow() assert(not bagsUp(), "every bag frame closed")
end
ns.SetPanelRight(nil)
for i = #shown, 1, -1 do shown[i] = nil end

-- The list itself: the combined bag first, hidden frames left out, and Blizzard's own cache never written.
ContainerFrameCombinedBags = newFrame(430, 330)
shown[1], shown[2] = newFrame(200, 100), newFrame(200, 100)
shown[1].visible = false
local open = ns.BagsShown()
assert(#open == 2 and open[1] == ContainerFrameCombinedBags and open[2] == shown[2], "combined bag first, hidden bags skipped")
assert(ContainerFrameSettingsManager.bagsShown == nil, "Blizzard's bag list is never written from addon code")

print("bags_spec ok")
