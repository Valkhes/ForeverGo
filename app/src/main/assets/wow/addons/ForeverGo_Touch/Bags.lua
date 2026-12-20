-- ForeverGo bags: the combined bag, or a column of bag frames, opens top-right (16 dp from the right, 10 dp from the top)
-- unless the player dragged it: drag the empty title strip, double-tap it to go back. The dropped spot is saved per character
-- (ns.char.bagPos = distances of the window's top-right corner from the screen's top-right, UIParent units).
-- Never call UpdateContainerFrameAnchors or SetCVar from here: both taint Blizzard's bag layout. Blizzard frames are only read and
-- anchored; the drag handles are our own frames.
-- Enchanting tapped in the spell wheel opens the bags too: on the left, with the Enchanting window on the right (ns.bagsLeft, read by
-- Windows.lua), until that window closes. A drag is off meanwhile, so the player's own spot stays as it was.
local ns = ForeverGoUI
if not (ns and ns.app) then return end

local COLUMN_GAP = 11
local DRAG_SLOP, DOUBLE_TAP, POLL = 6, 0.35, 0.1
-- Title strip when the frame has no TitleContainer: clear of the portrait (left) and the close button (right), in frame units.
local STRIP = { left = 64, right = 34, top = 2, height = 24 }
local hooked
local refresh

local function clamp(right, top, w, h)
	local W, H = ns.Screen()

	return math.min(math.max(right, 0), math.max(0, W - ns.Cutout() - w)), math.min(math.max(top, 0), math.max(0, H - h))
end

-- Width of the columns the bags fill at scale s, in frame units.
local function columnsWidth(frames, s, height)
	local total, column, avail = -COLUMN_GAP, 0, 0
	for i, frame in ipairs(frames) do
		local w, h = frame:GetWidth(), frame:GetHeight()
		if i == 1 or frames[i - 1]:IsCombinedBagContainer() or avail / s < h then total, column, avail = total + column + COLUMN_GAP, 0, height end
		column, avail = math.max(column, w), avail - (h + 4) * s
	end

	return total + column
end

local function layout()
	if not ns.On("bags") then return end

	-- SetPoint/SetScale on a bag frame waits out of combat. A later layout replaces the waiting one.
	ns.AfterCombat("bags", function()
		if not ns.On("bags") then return end

		local frames = ns.BagsShown()
		local first = frames[1]
		if not first then return end

		for i = 1, #frames do
			if not ns.CanTouch(frames[i]) then
				if ns.debugOn then ns.Debug("window", "bags left alone: locked") end
				return
			end
		end

		local W, H = ns.Screen()
		local onLeft = ns.bagsLeft
		local saved = not onLeft and ns.char and ns.char.bagPos
		local top, bottom, gutter = ns.Dp(10), ns.Dp(10), ns.Dp(16)
		local w, h = first:GetWidth(), first:GetHeight()
		-- 37-unit slot, at most 40 dp, times bagScale inside that cap. The sheet takes at most 46% of the width
		-- (10 columns at 44 dp covered the player frame), the full height, and clears a left sheet.
		local cap = ns.Dp(40) / 37
		local s = math.min(cap, cap * ns.Get("bagScale"))
		if w > 0 and h > 0 then
			local room = W * 0.46
			local panelRight = not onLeft and ns.PanelRight()
			if onLeft then room = math.min(room, (ns.panelLeft or W) - gutter - ns.LeftInset()) end
			if panelRight and not saved then room = math.min(room, W - panelRight - gutter - gutter) end
			s = math.min(s, (H - top - bottom) / h)
			if room > 0 then s = math.min(s, room / w) end
			-- Smaller bags can also stack into fewer columns, so step down instead of dividing once.
			while onLeft and room > 0 and columnsWidth(frames, s, H - top - bottom) * s > room + 0.01 do s = s * 0.98 end
		end

		local right, down = gutter, top
		if saved then right, down = clamp(saved.right, saved.top, w * s, h * s) end
		local avail = H - top - bottom
		local previous, columnStart
		for i = 1, #frames do
			local frame = frames[i]
			local height = frame:GetHeight()
			frame:SetScale(s)
			frame:ClearAllPoints()
			if i == 1 then
				if onLeft then frame:SetPoint("TOPLEFT", UIParent, "TOPLEFT", ns.LeftInset() / s, -top / s)
				else frame:SetPoint("TOPRIGHT", UIParent, "TOPRIGHT", -right / s, -down / s) end
				columnStart = frame
			elseif previous:IsCombinedBagContainer() or avail / s < height then
				if onLeft then frame:SetPoint("TOPLEFT", columnStart, "TOPRIGHT", COLUMN_GAP, 0)
				else frame:SetPoint("TOPRIGHT", columnStart, "TOPLEFT", -COLUMN_GAP, 0) end
				columnStart, avail = frame, H - top - bottom
			else
				frame:SetPoint("TOPRIGHT", previous, "BOTTOMRIGHT", 0, -4)
			end
			previous, avail = frame, avail - (height + 4) * s
		end
		if ns.debugOn then ns.Debug("window", ("%d bags docked%s, first %s"):format(#frames, saved and " where the player put them" or "", ns.DebugBox(first))) end
	end)
end

-- Off: Blizzard re-anchors the bags itself the next time they open (calling its anchor function from here would taint it).
function refresh()
	if ns.On("bags") then return layout() end
end

-- Drag handles: one invisible frame per open bag frame over its title strip, anchored to the window so it follows it. A drag moves
-- the whole column through the first frame; nothing happens in combat.
local handles, press, lastTap = {}, nil, 0

local function cursor()
	local x, y = GetCursorPosition()
	local scale = UIParent:GetEffectiveScale() or 1

	return x / scale, y / scale
end

local function dragStep()
	if not press or ns.bagsLeft or InCombatLockdown() then return end

	local x, y = cursor()
	local dx, dy = x - press.x, y - press.y
	if not press.moved and math.abs(dx) < DRAG_SLOP and math.abs(dy) < DRAG_SLOP then return end

	press.moved = true
	local first = press.first
	local s = first:GetScale() or 1
	local right, top = clamp(press.right - dx, press.top - dy, first:GetWidth() * s, first:GetHeight() * s)
	ns.char.bagPos = { right = right, top = top }
	ns.Dirty(true)
	layout()
end

local function released(handle)
	local was = press
	press = nil
	handle:SetScript("OnUpdate", nil)
	if not was or was.moved then return end

	local now = GetTime()
	if now - lastTap <= DOUBLE_TAP then
		lastTap = 0
		if ns.char then
			ns.char.bagPos = nil
			ns.Dirty(true)
		end
		return layout()
	end

	lastTap = now
end

local function pressed(handle)
	if not ns.char or ns.bagsLeft or InCombatLockdown() then return end

	local first = ns.BagsShown()[1]
	if not first then return end

	local saved = ns.char.bagPos
	local right, top = ns.Dp(16), ns.Dp(10)
	if saved then right, top = saved.right, saved.top end

	local x, y = cursor()
	press = { x = x, y = y, right = right, top = top, first = first }
	handle:SetScript("OnUpdate", dragStep)
end

local function handleAt(i)
	if handles[i] then return handles[i] end

	local handle = CreateFrame("Frame", nil, UIParent)
	handle:EnableMouse(true)
	handle:SetScript("OnMouseDown", pressed)
	handle:SetScript("OnMouseUp", released)
	handles[i] = handle

	return handle
end

local function cover(handle, frame)
	local s = frame:GetScale() or 1
	if handle.window == frame and handle.scale == s then return end

	handle.window, handle.scale = frame, s
	handle:SetScale(s)
	handle:SetFrameStrata(frame:GetFrameStrata())
	handle:SetFrameLevel(frame:GetFrameLevel() + 20)
	handle:ClearAllPoints()
	local title = frame.TitleContainer
	if title then
		handle:SetPoint("TOPLEFT", title, "TOPLEFT", 0, 0)
		handle:SetPoint("BOTTOMRIGHT", title, "BOTTOMRIGHT", 0, 0)
		return
	end

	handle:SetPoint("TOPLEFT", frame, "TOPLEFT", STRIP.left, -STRIP.top)
	handle:SetPoint("TOPRIGHT", frame, "TOPRIGHT", -STRIP.right, -STRIP.top)
	handle:SetHeight(STRIP.height)
end

local function follow()
	local frames = ns.On("bags") and ns.BagsShown() or {}
	for i = 1, math.max(#frames, #handles) do
		local frame = frames[i]
		if frame then cover(handleAt(i), frame) elseif handles[i].window then handles[i].window = nil end
		if handles[i] then handles[i]:SetShown(not not frame) end
	end
end

-- Enchanting from the spell wheel -----------------------------------------------------------------------------------------------
-- The bags only open and close in Blizzard's own execution (see Buttons.lua, bags): the tap runs as a macro that casts and presses the
-- same button the Bags button does, and a secure snippet hides the frames again. Both out of combat only.
-- ENCHANTING: any rank has this spell's name in the client's language. SKILL_LINE: what the open window reports. WAIT: seconds.
local ENCHANTING, SKILL_LINE, WAIT = 7411, 333, 3
local PANEL_SLOTS = { "left", "center", "right", "doublewide", "fullscreen" }
local HIDE_BAG = [[self:GetFrameRef("bag"):Hide(true)]]
-- From the tap until the Enchanting window closes: { till, shown = the window came, ours = the bags are still the ones the tap opened }.
local run

local function isEnchanting(entry)
	local nameOf = C_Spell and C_Spell.GetSpellName or GetSpellInfo
	local name = entry and entry.kind == "spell" and nameOf(entry.id)
	return name and name == nameOf(ENCHANTING) and name
end

local function windowShown()
	local frame = _G.ProfessionsFrame
	return frame and frame:IsShown()
end

local function enchantingOpen()
	local info = windowShown() and C_TradeSkillUI.GetBaseProfessionInfo()
	return info and info.professionID == SKILL_LINE
end

-- No other window is open: one (or our spellbook) may sit on the left, and a merchant or trade still needs the bags.
local function alone()
	for _, slot in ipairs(PANEL_SLOTS) do
		local frame = GetUIPanel(slot)
		if frame and frame ~= _G.ProfessionsFrame then return false end
	end

	return not (ns.Book and ns.Book.Right() > 0)
end

-- Windows.lua has to be the one placing the Enchanting window, else the bags keep their usual place.
local function syncSide()
	local left = run and ns.On("bags") and ns.On("dockLeft") and ns.On("winSpells") and alone() or nil
	if left == ns.bagsLeft then return end

	ns.bagsLeft, ns.panelLeft = left, nil
	layout()
end

local function closeBags()
	for _, frame in ipairs(ns.BagsShown()) do
		ns.Secure:SetFrameRef("bag", frame)
		ns.Secure:Execute(HIDE_BAG)
	end
end

local function watch()
	if not run then return end

	local open = #ns.BagsShown() > 0
	run.ours = open and (run.ours or not run.shown)
	run.shown = run.shown or windowShown()
	if ns.Session() and (windowShown() or not run.shown and GetTime() < run.till) then return syncSide() end
	if InCombatLockdown() then return end

	if run.ours and ns.Session() and alone() then closeBags() end
	run = nil
	syncSide()
end

-- Not while "type" is cleared: Edit Mode, or a tap that only fills the slot (Slotless.lua, which runs first).
local function beforeTap(button)
	if InCombatLockdown() or not ns.Session() or button:GetAttribute("type") ~= "spell" or #ns.BagsShown() > 0 then return end

	local name = isEnchanting(button.fgEntry)
	if not name or enchantingOpen() then return end

	button.fgBags = true
	button:SetAttribute("macrotext", "/cast " .. name .. "\n" .. ns.Buttons.BAGS_MACRO)
	button:SetAttribute("type", "macro")
	run = { till = GetTime() + WAIT }
	syncSide()
end

local function afterTap(button)
	if not button.fgBags or InCombatLockdown() then return end

	button.fgBags = nil
	button:SetAttribute("type", "spell")
	button:SetAttribute("macrotext", nil)
end

for _, button in ipairs(ns.Slotless.buttons) do
	if button.fwtIndex then
		button:HookScript("PreClick", beforeTap)
		button:HookScript("PostClick", afterTap)
	end
end

local elapsed = 0
CreateFrame("Frame"):SetScript("OnUpdate", function(_, dt)
	elapsed = elapsed + dt
	if elapsed < POLL then return end

	elapsed = 0
	watch()
	follow()
end)

ns.Listen("FWT_READY", function()
	if not hooked and UpdateContainerFrameAnchors then
		hooked = true
		hooksecurefunc("UpdateContainerFrameAnchors", layout)
	end
	refresh()
end)

for _, msg in ipairs({ "FWT_DOCK_CHANGED", "FWT_SETTING", "FWT_SCREEN", "FWT_ENABLED" }) do ns.Listen(msg, refresh) end
