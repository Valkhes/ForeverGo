-- Docks Blizzard's windows with the real Windows.lua on several screen shapes and lists every control that ends off the screen or
-- under the app's Shift/Ctrl/Alt keys. Calculated only: no game, no device. Run from the repo root:
--   python3 -I tools/window-bounds/extract.py <wow-ui-source>/Interface/AddOns /tmp/frames.lua
--   lua tools/window-bounds/measure.lua /tmp/frames.lua [--all] [--windows <Windows.lua>] [--height <UIParent height>] [--only <window>]
--       [--scale <0.7-1>] [--keys <a name in KEYS>]
unpack = unpack or table.unpack
local FRAMES, PLACED = dofile(arg[1]), dofile("tools/window-bounds/placed.lua")
local opt = {}
for i = 2, #arg do
	if arg[i] == "--all" then opt.all = true elseif arg[i]:find("^%-%-") then opt[arg[i]:sub(3)] = arg[i + 1] end
end
local WINDOWS = opt.windows or "app/src/main/assets/wow/addons/ForeverGo_Touch/Windows.lua"
local UI_HEIGHT = tonumber(opt.height) or 768

-- w, h: the screen in px. dp: its short side in dp. cut: camera cutout in dp.
SCREENS = {
	{ name = "OnePlus 12R at 2376x1080", w = 2376, h = 1080, dp = 411, cut = 36 },
	{ name = "OnePlus 12R full panel 2780x1264", w = 2780, h = 1264, dp = 411, cut = 36 },
	{ name = "19.5:9 phone 3120x1440", w = 3120, h = 1440, dp = 384, cut = 36 },
	{ name = "21:9 phone 2520x1080", w = 2520, h = 1080, dp = 411, cut = 0 },
	{ name = "16:9 phone 1920x1080", w = 1920, h = 1080, dp = 411, cut = 0 },
	{ name = "16:10 tablet 2560x1600", w = 2560, h = 1600, dp = 800, cut = 0 },
	{ name = "4:3 tablet 2048x1536", w = 2048, h = 1536, dp = 768, cut = 0 },
	{ name = "Z Fold 8 Ultra unfolded 2448x1848", w = 2448, h = 1848, dp = 704, cut = 0 },
	{ name = "Z Fold 7 unfolded 2184x1968", w = 2184, h = 1968, dp = 750, cut = 0 },
	{ name = "Fold cover screen 2520x1080", w = 2520, h = 1080, dp = 411, cut = 36 },
}

-- Windows Windows.lua docks, by the names this game version registers.
NAMES = {
	"MailFrame", "CharacterFrame", "CharacterFrame:collapsed", "InspectFrame", "DressUpFrame", "PlayerSpellsFrame", "PlayerSpellsFrame:maximized",
	"PlayerSpellsFrame:talents", "ProfessionsFrame", "ClassTrainerFrame", "MacroFrame", "WorldMapFrame", "WorldMapFrame:nolog", "QuestLogPopupDetailFrame",
	"QuestFrame", "GossipFrame", "ItemTextFrame", "MerchantFrame", "TaxiFrame", "FlightMapFrame", "PetitionFrame", "TabardFrame", "GuildRegistrarFrame",
	"PetStableFrame", "TradeFrame", "LootFrame", "BankFrame", "GuildBankFrame", "AuctionHouseFrame", "BlackMarketFrame", "FriendsFrame", "SocialUIFrame",
	"CommunitiesFrame", "CommunitiesFrame:minimized", "ChannelFrame", "LFGParentFrame", "CollectionsJournal", "LegacySystemFrame", "CalendarFrame",
	"SettingsPanel", "AddonList", "HelpFrame", "ChatConfigFrame", "ItemSocketingFrame", "ClickBindingFrame", "GuildControlUI", "GuideFrame", "CurrencyTransferMenu",
}

-- Where the Shift/Ctrl/Alt keys are, dp: left edge, distance from the bottom, size factor. Left unset starts right of the cutout, as the app
-- places them (TouchLayoutStore.kt:35-36, :60).
KEYS = { default = { y = 8, s = 1 }, ["higher on the left"] = { x = 8, y = 150, s = 1 }, ["twice the size"] = { y = 8, s = 2 }, ["moved inward"] = { x = 260, y = 8, s = 1 } }

local function stub(name, w, h)
	local f = { name = name, w = w, h = h, scale = 1, shown = true, insets = { 0, 0, 0, 0 }, kids = {} }
	local noop = function() end
	for _, key in ipairs({ "EnableMouse", "SetAllPoints", "SetFrameStrata", "SetAlpha", "HookScript", "SetTexture", "SetVertexColor" }) do f[key] = noop end
	function f:GetAttribute(key) return self.layout and self.layout[key:gsub("^UIPanelLayout%-", "")] end
	function f:GetName() return self.name end
	function f:IsShown() return self.shown end
	function f:Show() self.shown = true end
	function f:Hide() self.shown = false end
	function f:GetScale() return self.scale end
	function f:GetEffectiveScale() return self.scale end
	function f:SetScale(s) self.scale = s end
	function f:GetWidth() return self.w end
	function f:GetHeight() return self.h end
	function f:GetLeft() return 0 end
	function f:GetTop() return 0 end
	function f:IsVisible() return self.shown end
	function f:GetPoint() return unpack(self.point or {}) end
	function f:ClearAllPoints() self.point = nil end
	function f:SetPoint(...) self.point = { ... } end
	function f:GetChildren() return unpack(self.kids) end
	function f:GetParent() return self.parent end
	function f:GetObjectType() return self.kind or "Frame" end
	function f:GetFrameStrata() return "MEDIUM" end
	function f:CreateTexture() return stub("texture") end
	function f:SetScript(_, fn) self.script = fn end
	function f:GetHitRectInsets() return unpack(self.insets) end
	function f:SetHitRectInsets(...) self.insets = { ... } end
	return f
end

local function unused(name, window)
	if PLACED.unusedIn[window] and name:find(PLACED.unusedIn[window]) then return true end
	for _, pattern in ipairs(PLACED.unused) do if name:find(pattern) then return true end end
end

-- The controls of a window, run-time side tabs included. open: the popup or page that is open (nil = the window as it first shows).
local function controls(name, open)
	local data, out = FRAMES[name], {}
	for _, c in ipairs(data.controls) do
		if (not c.gate or c.gate == open) and not unused(c[1], name) then out[#out + 1] = { name = c[1], l = c[2], t = c[3], r = c[4], b = c[5], kind = c.kind, gate = c.gate } end
	end
	local tabs = PLACED.sideTabs[name]
	for i = 1, tabs and tabs.count or 0 do
		local top = tabs.y + (i - 1) * (PLACED.SIDE + tabs.gap)
		out[#out + 1] = { name = "side tab " .. i, l = data.w, t = top, r = data.w + PLACED.SIDE, b = top + PLACED.SIDE, kind = "CheckButton" }
	end
	return out
end

-- Runs Windows.lua against one window on one screen. Returns every control with its box in UIParent units.
function Dock(screen, name, open, letterOpen, settings)
	settings = settings or {}
	local base = name:gsub(":.*", "")
	local H = settings.height or UI_HEIGHT
	local W = H * screen.w / screen.h
	local data, layout = FRAMES[name], PLACED.layout[base]
	local frame, handlers, poller = stub(base, data.w, data.h), {}, nil
	frame.layout = layout

	for _, kid in ipairs(data.kids) do
		if not kid.hidden or kid[1] == open then
			local child = stub(kid[1], 1, 1)
			child.kind = kid.kind
			function child:GetRight() return kid[2] end
			function child:GetBottom() return -kid[3] end
			frame.kids[#frame.kids + 1] = child
		end
	end
	local tabs = PLACED.sideTabs[name]
	if tabs and tabs.direct then
		local child = stub("side tabs", 1, 1)
		function child:GetRight() return data.w + PLACED.SIDE end
		frame.kids[#frame.kids + 1] = child
	end
	if name == "PlayerSpellsFrame:talents" then frame.TalentsFrame = stub("TalentsFrame", 1, 1) end

	-- No GetRight on the holder: unionWidth must only see the window's real direct children.
	local holder, list = stub("holder"), controls(name, open)
	for _, c in ipairs(list) do
		-- A bottom tab is as wide as its label, set by Lua: the XML's 10 units would make Windows.lua take it for a tall side tab.
		c.text = c.name:find("Tab%d?$") and c.r - c.l <= 10
		c.stub = stub(c.name, c.text and 64 or c.r - c.l, c.b - c.t)
		c.stub.kind, c.stub.parent = c.kind, holder
		holder.kids[#holder.kids + 1] = c.stub
	end
	frame.kids[#frame.kids + 1] = holder

	local env = setmetatable({}, { __index = _G })
	env._G, env[base] = env, frame
	env.UIParent = stub("UIParent", W, H)
	env.UIPanelWindows = { [base] = { area = "left" } }
	env.GetUIPanel = function(slot) return slot == "left" and frame or nil end
	env.CreateFrame = function() local f = stub("own"); poller = poller or f; return f end
	if base == "LootFrame" then env.LootButton1 = nil end
	local letter
	if letterOpen then
		letter = stub("OpenMailFrame", FRAMES.OpenMailFrame.w, FRAMES.OpenMailFrame.h)
		letter:SetPoint("TOPLEFT", frame, "TOPRIGHT", PLACED.letter.gap, 0)
		env.OpenMailFrame = letter
	end

	local popup = PLACED.popups[base]
	if popup then
		local f, parent, key = stub(popup[1], popup.w, popup.h), popup[1]:match("^(%a+)%.(%a+)$")
		f.shown = open == popup[1]
		f.GetRight = function() return (popup.l or data.w) + popup.w end
		if parent then env[parent] = { [key] = f } else env[popup[1]] = f end
	end

	local function dp(v) return v * H / screen.dp end
	-- settings.keys: a name in KEYS, or "hidden".
	local at, keys = KEYS[settings.keys or opt.keys or "default"], nil
	if at then keys = { l = dp(at.x or screen.cut + 3), t = H - dp(at.y + 114 * at.s), b = H - dp(at.y) } keys.r = keys.l + dp(30 * at.s) end
	local right
	env.ForeverGoUI = {
		app = {}, Print = error, Wheel = { GEO = {}, Reach = function() return 262 end },
		WINDOW_SCALE_MIN = 0.7, Buttons = { latchEdges = function() if keys then return keys.l, keys.r end end },
		Get = function(key) return key == "windowScale" and (settings.windowScale or tonumber(opt.scale) or 1) or nil end,
		On = function() return true end,
		Listen = function(event, fn) handlers[event] = handlers[event] or {}; table.insert(handlers[event], fn) end,
		AfterCombat = function(_, fn) fn() end, CanTouch = function() return true end, Screen = function() return W, H end,
		Dp = dp, Cutout = function() return dp(screen.cut) end, Grid = function() return { R = dp(16), L = dp(screen.cut + 10), T = dp(10), B = dp(10) } end,
		Dock = function() return { left = dp(screen.cut + 10), right = W - dp(16), top = dp(10), topWide = dp(10), narrowRight = W, bottom = H - dp(10) } end,
		Fit = function(_, h, target) return math.max(math.min(target, (H - dp(20)) / h), 0.75), dp(10) end,
		BagsShown = function() return {} end, Elements = function() return {} end, SetPanelRight = function(x) right = x end, Fire = function() end,
	}
	local file = assert(io.open(settings.windows or WINDOWS))
	local code = file:read("a")
	file:close()
	assert(load(code, "@" .. WINDOWS, "t", env))()
	for _, fn in ipairs(handlers.PLAYER_LOGIN) do fn() end
	for _ = 1, 3 do for _, f in ipairs({ poller }) do f.script(f, 1) end end
	if settings.change then
		settings.windowScale = settings.change
		for _, fn in ipairs(handlers.FWT_SETTING) do fn("windowScale") end
	end

	local s, point = frame.scale, frame.point
	local left, top = point[4] * s, -point[5] * s
	local function place(c, x0, y0, scale)
		local il, ir, it, ib = 0, 0, 0, 0
		if c.stub then il, ir, it, ib = unpack(c.stub.insets) end
		c.box = { l = x0 + c.l * scale, t = y0 + c.t * scale, r = x0 + c.r * scale, b = y0 + c.b * scale }
		c.touch = { l = c.box.l + il * scale, t = c.box.t + it * scale, r = c.box.r - ir * scale, b = c.box.b - ib * scale }
		c.cut = { L = -c.box.l, T = -c.box.t, R = c.box.r - W, B = c.box.b - H }
		c.worst = math.max(c.cut.L, c.cut.T, c.cut.R, c.cut.B)
		local wide, tall = 0, 0
		if keys then wide, tall = math.min(c.box.r, keys.r) - math.max(c.box.l, keys.l), math.min(c.box.b, keys.b, H) - math.max(c.box.t, keys.t) end
		c.covered = (wide > 0 and tall > 0) and wide * tall / ((c.box.r - c.box.l) * (c.box.b - c.box.t)) or 0
	end
	list[#list + 1] = { name = "frame edge", l = 0, t = 0, r = data.w, b = data.h }
	if popup and open == popup[1] then list[#list + 1] = { name = "popup edge", l = popup.l or data.w, t = 0, r = (popup.l or data.w) + popup.w, b = popup.h, gate = open } end
	for _, c in ipairs(list) do place(c, left, top, s) end
	if letter then
		local ls = letter.scale
		local x0, y0 = left + data.w * s + PLACED.letter.gap * ls, top
		for _, c in ipairs(controls("OpenMailFrame")) do
			place(c, x0, y0, ls)
			c.name = "letter: " .. c.name
			list[#list + 1] = c
		end
		local edge = { name = "letter: frame edge", l = 0, t = 0, r = letter.w, b = letter.h }
		place(edge, x0, y0, ls)
		list[#list + 1] = edge
	end

	return { scale = s, left = left, top = top, W = W, H = H, px = screen.h / H, w = data.w, h = data.h, list = list, dp = dp, keys = keys, right = right, letterScale = letter and letter.scale }
end

-- Popups and pages that start hidden and stick out of their window.
function Opens(name)
	local data, seen, out = FRAMES[name], {}, {}
	for _, c in ipairs(data.controls) do
		if c.gate and not seen[c.gate] and not unused(c[1], name) and (c[4] > data.w + 1 or c[5] > data.h + 1) then
			seen[c.gate] = true
			out[#out + 1] = c.gate
		end
	end
	return out
end

if opt.library then return end

local SLACK = 0.5
local function report(screen, name, open, letterOpen)
	local d, bad, covered = Dock(screen, name, open, letterOpen), {}, {}
	for _, c in ipairs(d.list) do
		-- With a popup open only its own controls are news; the window's are in the row above.
		if open and c.gate ~= open then c.worst, c.covered = 0, 0 end
		if c.worst > SLACK then bad[#bad + 1] = c elseif c.covered >= 0.25 then covered[#covered + 1] = c end
	end
	local title = name .. (open and " + " .. open or "") .. (letterOpen and " + open letter" or "")
	if #bad == 0 and #covered == 0 and not opt.all then return end

	print(("  %-58s scale %.3f  window %.0f,%.0f..%.0f,%.0f of %.0fx%.0f%s"):format(title, d.scale, d.left, d.top, d.left + d.w * d.scale, d.top + d.h * d.scale, d.W, d.H, #bad == 0 and "" or "  OFF"))
	local function line(c, text)
		print(("      %-60s box %5.0f..%-5.0f %5.0f..%-5.0f %s"):format(c.name, c.box.l, c.box.r, c.box.t, c.box.b, text))
	end
	table.sort(bad, function(a, b) return a.worst > b.worst end)
	for i, c in ipairs(bad) do
		if i > 8 then print("      and " .. #bad - 8 .. " more") break end
		local side, cut = nil, 0
		for k, v in pairs(c.cut) do if v > cut then side, cut = k, v end end
		local span = (side == "B" or side == "T") and c.box.b - c.box.t or c.box.r - c.box.l
		local fit = side == "B" and (d.H - d.top) / c.b or side == "R" and (d.W - d.left) / c.r or 0
		line(c, ("cut %s %.1f units = %.0f px, %.0f%% of it; on screen %.0f px, touch %.0f px; fits at scale %.3f"):format(side, cut, cut * d.px,
			100 * math.min(1, cut / span), math.max(0, span - cut) * d.px, math.max(0, math.min(d.H, c.touch.b) - c.touch.t) * d.px, fit))
	end
	for i, c in ipairs(covered) do
		if i > 6 then print("      and " .. #covered - 6 .. " more under the keys") break end
		local share = c.text and ("%.0f units of its left end (width set by the label)"):format((d.keys.r - c.box.l) / d.scale) or ("%.0f%%"):format(c.covered * 100)
		line(c, share .. " under the Shift/Ctrl/Alt keys")
	end
end

for _, screen in ipairs(SCREENS) do
	print(("== %s: %d dp short side, cutout %d dp, UIParent %.0fx%d"):format(screen.name, screen.dp, screen.cut, UI_HEIGHT * screen.w / screen.h, UI_HEIGHT))
	for _, name in ipairs(NAMES) do
		if FRAMES[name] and (not opt.only or opt.only == name) then
			report(screen, name)
			if name == "MailFrame" then report(screen, name, nil, true) end
			for _, open in ipairs(Opens(name)) do report(screen, name, open) end
		elseif not FRAMES[name] then print("  " .. name .. ": not in the source") end
	end
end
