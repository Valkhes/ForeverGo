local addonName, ns = ...
if not ns.app then return end
-- The addon's half of the app's Debug Log. While it is off (ns.debugOn is nil) nothing here runs and every caller stops at that check.
--
--   ns.Debug(part, text, level, private)  one line. level "D", "I" (default), "W" or "E". private: only in the saved copy.
--   ns.DebugCVar(name)                    before writing a CVar, so the change is logged as ours.
--   ns.DebugBox(frame)                    a frame's place as text, with "outside the screen" when it is.
--
-- Two ways out. Live: a strip of colour cells in the picture, which the app reads from each frame and writes down at once, so it
-- survives a crash (layout: the app's DebugStrip.kt). Saved: ForeverGoDebug in SavedVariables, written at a reload or logout.
-- Combat, health and spells never go out live (Beacon.lua says why): they are private lines, only in the saved copy.
-- Never log chat, mail, typed text or a name.
local COLUMNS, ROWS, CELL_PX = 160, 2, 4
local CELLS, BYTES = COLUMNS * ROWS, COLUMNS * ROWS * 3 / 8
local HEADER, MAGIC, VERSION, NO_START = 5, 0x44, 3, 255
local TEXT = BYTES - HEADER - 2
-- Each strip frame stays for two pictures: one the app misses would lose its lines.
local HOLD, SYNC_EVERY = 2, 10
local QUEUE_MAX, LINE_MAX, RING_MAX, SAVED_MAX = 600, 900, 1000, 1500
local SAMPLE, MEMORY_EVERY = 10, 6
local WHITE = "Interface\\Buttons\\WHITE8X8"

local queue, first, last, dropped = {}, 1, 0, 0
local ring, ringAt = {}, 0
local rest, held, seq, syncedAt = "", 0, 0, nil
local strip, cells, painted = nil, {}, {}
local lastPress, lastPressAt

local function secret(v) return issecretvalue and issecretvalue(v) end

local function plain(v)
	if secret(v) then return "secret" end

	return tostring(v)
end

-- As text: GetTime() is the phone's uptime, and the game's %d refuses numbers from 2^31, which is 24.9 days.
local function ms() return ("%.0f"):format(math.floor(GetTime() * 1000)) end

-- The log must never show the player an error: what fails in here is written down once and goes no further.
local failed
local function quiet(fn)
	return function(...)
		local ok, err = pcall(fn, ...)
		if ok or failed then return end

		failed, last = true, last + 1
		-- No time, as the clock may be what failed: the app takes its own.
		queue[last] = "? log E the log itself failed: " .. plain(err):gsub("%c", " "):sub(1, LINE_MAX)
	end
end

local write = quiet(function(part, text, level, private)
	text = plain(text):gsub("%s*\n%s*", " < "):gsub("%c", " "):sub(1, LINE_MAX)
	local line = ("%s %s %s %s"):format(ms(), part, level or "I", text)
	ringAt = ringAt % RING_MAX + 1
	ring[ringAt] = line
	if private then return end
	-- A full queue keeps the errors and counts the rest.
	if last - first >= QUEUE_MAX and level ~= "E" then dropped = dropped + 1 return end

	last = last + 1
	queue[last] = line
end)

function ns.Debug(...) if ns.debugOn then write(...) end end
local log = ns.Debug

-- ---- live: the strip ----

local function fletcher(bytes, count)
	local a, b = 0, 0
	for n = 1, count do
		a = (a + bytes[n]) % 255
		b = (b + a) % 255
	end

	return b, a
end

-- The next piece of the stream and where its first whole line starts.
local function nextText()
	local out, start = rest, rest == "" and 0 or NO_START
	if #out < TEXT and rest ~= "" then start = #out end
	local now = GetTime()
	if #out < TEXT - 16 and (not syncedAt or now - syncedAt >= SYNC_EVERY) then
		out, syncedAt = out .. "~" .. ms() .. "\n", now
	end
	while #out < TEXT and first <= last do
		out = out .. queue[first] .. "\n"
		queue[first] = nil
		first = first + 1
	end
	rest = out:sub(TEXT + 1)

	return out:sub(1, TEXT), start
end

-- Cell values 0-7 (red * 4 + green * 2 + blue) of one frame. Three bytes are eight cells.
local function frameCells(number, start, text)
	local bytes = { MAGIC, VERSION, math.floor(number / 256) % 256, number % 256, start }
	for n = 1, TEXT do bytes[HEADER + n] = text:byte(n) or 0 end
	bytes[BYTES - 1], bytes[BYTES] = fletcher(bytes, BYTES - 2)

	local out = {}
	for n = 0, BYTES / 3 - 1 do
		local v = bytes[3 * n + 1] * 65536 + bytes[3 * n + 2] * 256 + bytes[3 * n + 3]
		for k = 8, 1, -1 do
			out[8 * n + k] = v % 8
			v = math.floor(v / 8)
		end
	end

	return out
end

local function paint()
	if held > 0 then held = held - 1 return end
	if first > last and rest == "" then return end
	if dropped > 0 then
		local count = dropped
		dropped = 0
		log("log", count .. " lines left out: too many at once", "E")
	end

	local text, start = nextText()
	seq = seq % 65535 + 1
	local values = frameCells(seq, start, text)
	for i = 1, CELLS do
		local v = values[i]
		if painted[i] ~= v then
			painted[i] = v
			cells[i]:SetVertexColor(math.floor(v / 4), math.floor(v / 2) % 2, v % 2)
		end
	end
	held = HOLD - 1
end

local function place()
	local _, height = GetPhysicalScreenSize()
	local size = CELL_PX * 768 / (height > 0 and height or 768)
	strip:SetSize(COLUMNS * size, ROWS * size)
	strip:SetPoint("BOTTOMLEFT", nil, "BOTTOMLEFT", 0, size)
	for i = 1, CELLS do
		cells[i]:SetSize(size, size)
		cells[i]:SetPoint("BOTTOMLEFT", strip, "BOTTOMLEFT", (i - 1) % COLUMNS * size, math.floor((i - 1) / COLUMNS) * size)
	end
end

-- No parent, like the beacon's second strip: a movie hides UIParent.
local function build()
	strip = CreateFrame("Frame", "ForeverGoDebugStrip")
	strip:SetFrameStrata("TOOLTIP")
	for i = 1, CELLS do
		cells[i] = strip:CreateTexture(nil, "OVERLAY")
		cells[i]:SetTexture(WHITE)
		cells[i]:SetVertexColor(0, 0, 0)
		painted[i] = 0
	end
	place()
	strip:SetScript("OnUpdate", quiet(paint))
end

-- ---- what the game says ----

-- Graphics and interface only: other CVars can hold an account, a realm or a chat choice.
local CVARS = {
	"^gx", "^graphics", "^raidgraphics", "^render", "^resample", "^shadow", "^ffx", "^msaa", "^vsync", "^maxfps", "^targetfps", "^texture", "^terrain", "^particle",
	"^ssao", "^weather", "^water", "^view", "^farclip", "^lod", "^dynamic", "^ground", "^spell.*density", "^projected", "^physics", "^uiscale", "^useuiscale", "^gamepad", "^camera", "^soft",
	"^inputdevice", "^autoloot", "^nameplate", "^actionbutton", "^combinedbags", "^minimap", "^scripterrors", "^taintlog", "^lowlatency", "^brightness", "^contrast", "^gamma",
}
local LOGIN_CVARS = {
	"gxApi", "gxMaximize", "GxFullscreenResolution", "RenderScale", "ResampleQuality", "VSync", "maxFPS", "maxFPSBk", "targetFPS", "useTargetFPS", "graphicsQuality", "graphicsShadowQuality",
	"graphicsTextureResolution", "graphicsViewDistance", "graphicsEnvironmentDetail", "graphicsGroundClutter", "graphicsLiquidDetail", "graphicsParticleDensity", "graphicsSSAO", "uiScale", "useUiScale",
	"GamePadEnable", "InputDeviceInterfaceStyle", "cameraSmoothStyle", "SoftTargetInteract", "SoftTargetEnemy", "ActionButtonUseKeyDown", "autoLootDefault", "combinedBags", "taintLog",
}
local wrote = {}

function ns.DebugCVar(name) wrote[name:lower()] = true end

local function call(fn, ...)
	if type(fn) ~= "function" then return nil end

	local ok, a, b, c, d, e = pcall(fn, ...)
	if ok and not secret(a) then return a, b, c, d, e end
end

local function knownCVar(name)
	local lower = name:lower()
	for _, pattern in ipairs(CVARS) do if lower:find(pattern) then return true end end
end

local function onCVar(name, value)
	if secret(name) or type(name) ~= "string" or not knownCVar(name) then return end

	local mine = wrote[name:lower()]
	wrote[name:lower()] = nil
	log("cvar", ("%s = %s, %s"):format(name, plain(value or call(GetCVar, name)), mine and "by ForeverGo" or "by the game, the player or another addon"))
end

local function round(v) return math.floor(v * 1000 + 0.5) / 1000 end

function ns.DebugBox(frame)
	local ok, text = pcall(function()
		local left, top, right, bottom, scale = frame:GetLeft(), frame:GetTop(), frame:GetRight(), frame:GetBottom(), frame:GetEffectiveScale()
		if secret(left) or secret(top) or secret(scale) then return "place is secret" end
		if not (left and top and right and bottom) then return "no place" end

		local w, h = ns.Screen()
		local k = scale / UIParent:GetEffectiveScale()
		left, right, top, bottom = left * k / w, right * k / w, 1 - top * k / h, 1 - bottom * k / h
		local point, _, relPoint, x, y = frame:GetPoint(1)
		local anchor = point and not secret(x) and ("%s to %s %.0f,%.0f"):format(plain(point), plain(relPoint), x or 0, y or 0) or "no anchor"
		local out = (left < -0.01 or top < -0.01 or right > 1.01 or bottom > 1.01) and ", reaches outside the screen" or ""
		return ("scale %s, left %s top %s right %s bottom %s of the screen, %s%s"):format(round(frame:GetScale()), round(left), round(top), round(right), round(bottom), anchor, out)
	end)

	return ok and text or "place can't be read"
end

local function addonOf(text) return text:match("AddOns[\\/]([^\\/]+)[\\/]") end

-- A chunk run from typed text, /run or a macro, is named after that text. Per line, so one name can't swallow the next frame.
local function chunks(text)
	return (text:gsub("[^\n]+", function(line) return (line:gsub('%[string "@([^"]*)"%]', "%1"):gsub('%[string ".*"%]', "[string]")) end))
end

local function short(text) return (text:gsub("Interface[\\/]AddOns[\\/]", "")) end

local function stack(level) return debugstack and short(chunks(debugstack(level, 8, 0) or "")) or "" end

-- The Lua runtime's own messages name only code. Any other message is the addon's own text and can carry chat, a name or a command.
local RUNTIME = { "^attempt to ", "^bad argument #", "^table index is ", "^stack overflow", "^invalid key to 'next'", "^'for' " }
local function known(message)
	if #message > 160 or message:find("[^%w_ #'(),.:?<>%-]") then return false end

	for _, prefix in ipairs(RUNTIME) do if message:find(prefix) then return true end end
	return false
end

-- Where the error came from, file by file, its addon, and its message only when the runtime wrote it.
local function errorText(message)
	local text, where, addon = chunks(message), ""
	while true do
		local at, rest = text:match("^(%[string%]:%d+): (.*)$")
		if not at then at, rest = text:match("^([^:\n]-%.[lx][um][al]:%d+): (.*)$") end
		if not at then break end

		if where == "" then addon = addonOf(at) end
		where, text = where .. at .. ": ", rest
	end

	return short(where) .. (known(text) and text or "(text left out)"), addon
end

local errors, reported = {}, 0

-- One line per different error, then its count: an OnUpdate can fail 60 times a second.
local function onError(message, level)
	if secret(message) then return log("lua", "error: secret", "E") end

	local text, addon = errorText(tostring(message))
	errors[text] = (errors[text] or 0) + 1
	if errors[text] > 1 then
		if errors[text] % 100 == 0 then log("lua", ("error again, %d times: %s"):format(errors[text], text:sub(1, 120)), "W") end
		return
	end
	reported = reported + 1
	if reported > 200 then return end

	local version = addon and call(C_AddOns and C_AddOns.GetAddOnMetadata or GetAddOnMetadata, addon, "Version")
	local who = addon and version and not secret(version) and ("%s %s"):format(addon, tostring(version):gsub("[^%w%.%-_]", ""):sub(1, 20)) or addon or "Blizzard"
	log("lua", ("error: [%s] %s < %s"):format(who, text, stack(level)), "E")
end
ns.DebugError = quiet(function(message) onError(message, 6) end)

local function onBlocked(kind, addon, func)
	local before = lastPress and ("last button %s, %.1f s before"):format(lastPress, GetTime() - lastPressAt) or "no button before"
	log("blocked", ("%s %s (%s), %s < %s"):format(plain(addon), plain(func), kind, before, stack(6)), "E")
end

local function nameOf(frame)
	local name = call(frame.GetDebugName or frame.GetName, frame)
	return name and plain(name) or "a frame without a name"
end

-- Which frame the finger, mouse or pad cursor is on, also one of the game's own: "the button did nothing" starts here.
local function onMouse(what, button)
	local all = call(GetMouseFoci) or { call(GetMouseFocus) }
	local names = {}
	for i = 1, math.min(3, #all) do names[i] = nameOf(all[i]) end
	local on = names[1] and table.concat(names, ", above ") or "nothing"
	if what == "down" then lastPress, lastPressAt = on, GetTime() end
	log("input", ("%s %s on %s"):format(plain(button), what, on))
end

-- Our own buttons also get pressed by a key or a pad, without the mouse. What a press casts or targets is private.
-- ForeverGo_Touch hooks it on (ns.HookButtons): the core hooks nothing.
local function onClick(button, mouse, down)
	if not ns.debugOn then return end

	lastPress, lastPressAt = nameOf(button), GetTime()
	log("button", ("%s clicked by %s%s"):format(lastPress, plain(mouse), down and ", down" or ""))
	if not button.GetAttribute then return end

	local kind = call(button.GetAttribute, button, "type")
	local action = kind and call(button.GetAttribute, button, kind)
	if kind then log("button", ("%s runs %s %s, combat %s"):format(lastPress, plain(kind), type(action) == "number" and action or "", plain(InCombatLockdown())), "I", true) end
end

local function where()
	local map = call(C_Map and C_Map.GetBestMapForUnit, "player")
	local name, kind, difficulty = call(GetInstanceInfo)
	local zone = call(GetRealZoneText)
	return ("zone %s, map %s, instance %s %s, difficulty %s"):format(plain(zone), plain(map), plain(kind), plain(kind ~= "none" and name or ""), plain(difficulty))
end

local function pads()
	local all = call(C_GamePad and C_GamePad.GetAllDeviceIDs)
	return ("%s gamepads listed, active %s, enabled %s"):format(type(all) == "table" and #all or "?", plain(call(C_GamePad and C_GamePad.GetActiveDeviceID)), plain(call(C_GamePad and C_GamePad.IsEnabled)))
end

local function count(list)
	local n = 0
	for _ in pairs(type(list) == "table" and list or {}) do n = n + 1 end
	return n
end

local enteredAt = 0

-- What happened, with the numbers that matter and no text the game passes along: it can hold names.
local EVENTS = {
	LOADING_SCREEN_ENABLED = function() return "state", "loading screen on" end,
	LOADING_SCREEN_DISABLED = function() return "state", "loading screen off" end,
	PLAYER_ENTERING_WORLD = function(login, reload) enteredAt = GetTime() return "state", ("world entered (%s), %s"):format(login and "login" or reload and "reload" or "travel", where()) end,
	PLAYER_LEAVING_WORLD = function() return "state", "world left" end,
	PLAYER_LOGOUT = function() return "state", "logout or reload" end,
	ZONE_CHANGED_NEW_AREA = function() return "state", where() end,
	PLAYER_MOUNT_DISPLAY_CHANGED = function() return "state", call(IsMounted) and "mounted" or "not mounted" end,
	UNIT_ENTERED_VEHICLE = function() return "state", "vehicle entered" end,
	UNIT_EXITED_VEHICLE = function() return "state", "vehicle left" end,
	GROUP_ROSTER_UPDATE = function() return "state", ("group of %s%s"):format(plain(call(GetNumGroupMembers)), call(IsInRaid) and " (raid)" or "") end,
	PLAYER_REGEN_DISABLED = function() return "state", "combat on", "I", true end,
	PLAYER_REGEN_ENABLED = function() return "state", "combat off", "I", true end,
	PLAYER_DEAD = function() return "state", "dead", "I", true end,
	PLAYER_ALIVE = function() return "state", "alive or released", "I", true end,
	PLAYER_UNGHOST = function() return "state", "alive again", "I", true end,
	UNIT_PET = function() return "state", call(UnitExists, "pet") and "pet there" or "no pet", "I", true end,
	PET_BAR_UPDATE = function() return "state", "pet bar changed", "D", true end,
	UNIT_SPELLCAST_SENT = function(_, _, _, spell) return "cast", "sent " .. plain(spell), "I", true end,
	UNIT_SPELLCAST_SUCCEEDED = function(_, _, spell) return "cast", "done " .. plain(spell), "I", true end,
	UNIT_SPELLCAST_INTERRUPTED = function(_, _, spell) return "cast", "interrupted " .. plain(spell), "W", true end,
	UNIT_SPELLCAST_FAILED = function(_, _, spell) return "cast", "failed " .. plain(spell), "W", true end,
	-- The game's own name for the message, never its text: "ERR_NOT_IN_COMBAT".
	UI_ERROR_MESSAGE = function(kind) return "cast", "red message " .. plain(call(GetGameMessageInfo, kind) or kind), "W", true end,
	BANKFRAME_OPENED = function() return "window", "bank opened, " .. plain(call(C_Bank and C_Bank.FetchNumPurchasedBankTabs, 0)) .. " tabs" end,
	BANKFRAME_CLOSED = function() return "window", "bank closed" end,
	MAIL_SHOW = function() return "window", ("mailbox opened, %s letters"):format(plain(call(GetInboxNumItems))) end,
	MAIL_CLOSED = function() return "window", "mailbox closed" end,
	MAIL_SEND_SUCCESS = function() return "window", "mail sent" end,
	MAIL_FAILED = function() return "window", "mail failed", "W" end,
	MERCHANT_SHOW = function() return "window", "vendor opened" end,
	MERCHANT_CLOSED = function() return "window", "vendor closed" end,
	TRAINER_SHOW = function() return "window", "trainer opened" end,
	GOSSIP_SHOW = function() return "window", "talking to somebody" end,
	LOOT_OPENED = function() return "window", ("loot opened, %s slots"):format(plain(call(GetNumLootItems))) end,
	LOOT_CLOSED = function() return "window", "loot closed" end,
	QUEST_ACCEPTED = function(quest) return "quest", "accepted " .. plain(quest) end,
	QUEST_TURNED_IN = function(quest) return "quest", "turned in " .. plain(quest) end,
	QUEST_REMOVED = function(quest) return "quest", "removed " .. plain(quest) end,
	QUEST_WATCH_LIST_CHANGED = function(quest, added) return "quest", ("%s %s"):format(added and "tracked" or "untracked", plain(quest)) end,
	CURSOR_CHANGED = function(_, new, old) return "cursor", ("holds %s, held %s before, kind %s"):format(plain(new), plain(old), plain(call(GetCursorInfo))) end,
	-- Entering the world reports every slot.
	ACTIONBAR_SLOT_CHANGED = function(slot) if GetTime() - enteredAt > 5 then return "button", "action slot changed: " .. plain(slot), "D" end end,
	ACTIONBAR_PAGE_CHANGED = function() return "button", "action page " .. plain(call(GetActionBarPage)), "D" end,
	BAG_UPDATE_DELAYED = function() return "window", "bags changed, " .. #ns.BagsShown() .. " open", "D" end,
	GAME_PAD_CONNECTED = function() return "input", "gamepad connected, " .. pads() end,
	GAME_PAD_DISCONNECTED = function() return "input", "gamepad gone, " .. pads(), "W" end,
	GAME_PAD_ACTIVE_CHANGED = function(on) return "input", ("gamepad %s, %s"):format(on and "in use" or "not in use", pads()) end,
	INPUT_DEVICE_INTERFACE_TRANSITION = function() return "input", "interface style changed" end,
	DISPLAY_SIZE_CHANGED = function() local w, h = GetPhysicalScreenSize() return "screen", ("size %sx%s"):format(plain(w), plain(h)) end,
	UI_SCALE_CHANGED = function() return "screen", "interface scale " .. plain(UIParent:GetEffectiveScale()) end,
	DISPLAY_SIZE_CHANGE_FAILED = function() return "screen", "size change failed", "W" end,
	LUA_WARNING = function(kind, text) return "lua", "warning: " .. plain(text or kind), "W" end,
	ADDON_ACTION_BLOCKED = function(addon, func) onBlocked("blocked", addon, func) end,
	ADDON_ACTION_FORBIDDEN = function(addon, func) onBlocked("forbidden", addon, func) end,
	MACRO_ACTION_BLOCKED = function(func) onBlocked("macro", "macro", func) end,
	MACRO_ACTION_FORBIDDEN = function(func) onBlocked("macro, forbidden", "macro", func) end,
	CVAR_UPDATE = onCVar,
	GLOBAL_MOUSE_DOWN = function(button) onMouse("down", button) end,
	GLOBAL_MOUSE_UP = function(button) onMouse("up", button) end,
}

-- ---- states written in full: at login, and when the player marks a problem ----

local function addonInfo(i)
	local api = C_AddOns or {}
	local name = call(api.GetAddOnInfo or GetAddOnInfo, i)
	if not name then return nil end

	local loaded = call(api.IsAddOnLoaded or IsAddOnLoaded, i)
	return ("%s %s %s"):format(plain(name), plain(call(api.GetAddOnMetadata or GetAddOnMetadata, i, "Version") or "?"), loaded and "on" or "off")
end

local function dumpAddons()
	local api, list = C_AddOns or {}, {}
	for i = 1, call(api.GetNumAddOns or GetNumAddOns) or 0 do
		list[#list + 1] = addonInfo(i)
		if #list == 12 then log("addons", table.concat(list, "; ")) list = {} end
	end
	if #list > 0 then log("addons", table.concat(list, "; ")) end
end

local function dumpCVars()
	local list = {}
	for _, name in ipairs(LOGIN_CVARS) do list[#list + 1] = name .. "=" .. plain(call(GetCVar, name)) end
	for n = 1, #list, 10 do log("cvar", "now " .. table.concat(list, " ", n, math.min(n + 9, #list))) end
end

local function dumpSettings()
	local list = {}
	for key, default in pairs(ns.DEFAULTS) do
		local value = ns.Get(key)
		if value ~= default then list[#list + 1] = key .. "=" .. plain(value) end
	end
	table.sort(list)
	log("settings", "differ from default: " .. (#list > 0 and table.concat(list, " ") or "none"))
end

local function shown(frame) return type(frame) == "table" and frame.IsShown and not (frame.IsForbidden and frame:IsForbidden()) and call(frame.IsShown, frame) end

local function dumpFrames()
	for _, name in ipairs(ns.DumpNames and ns.DumpNames() or {}) do
		if shown(_G[name]) then log("window", name .. ": " .. ns.DebugBox(_G[name])) end
	end
	for _, def in ipairs(ns.Elements and ns.Elements() or {}) do
		if def.frame then log("layout", ("%s %s: %s"):format(plain(def.id), shown(def.frame) and "shown" or "hidden", ns.DebugBox(def.frame))) end
	end
end

local function dumpState()
	for _, line in ipairs(ns.Status()) do log("state", line) end
	log("state", where())
	log("input", pads())
	log("state", ("bags open %d, cursor %s, hub %s, saved data waiting %s, reload wanted %s"):format(#ns.BagsShown(), plain(call(GetCursorInfo)), tostring(not not (ns.Hub and ns.Hub.IsOpen())), tostring(ns.IsDirty()), tostring(not not ns.reloadWanted)))
	log("state", ("pet %s, pet bar %s, combat %s"):format(plain(call(UnitExists, "pet")), plain(call(PetHasActionBar)), plain(call(InCombatLockdown))), "I", true)
	log("quest", ("%s quests tracked, tracker %s"):format(plain(call(C_QuestLog and C_QuestLog.GetNumQuestWatches)), shown(ObjectiveTrackerFrame) and "shown" or "hidden"))
	log("layout", ("%d places saved, %d frames moved"):format(count(ns.char and ns.char.layout), count(ns.db and ns.db.hud)))
end

ns.DebugDump = quiet(function(why)
	if not ns.debugOn then return end

	local w, h = GetPhysicalScreenSize()
	log("log", "full state: " .. why)
	if ns.HookButtons then pcall(ns.HookButtons, quiet(onClick)) end
	log("screen", ("%sx%s, interface %.0fx%.0f, scale %s, cutout %.0f"):format(plain(w), plain(h), UIParent:GetWidth(), UIParent:GetHeight(), plain(UIParent:GetEffectiveScale()), ns.Cutout()))
	for _, part in ipairs({ dumpState, dumpSettings, dumpCVars, dumpFrames }) do
		local ok, err = pcall(part)
		if not ok then log("log", "part of the state failed: " .. plain(err), "W") end
	end
end)

-- ---- sampled ----

local sampled, rounds = 0, 0

local function perAddon()
	local profiler, metric = C_AddOnProfiler, Enum and Enum.AddOnProfilerMetric
	local rows = {}
	local api = C_AddOns or {}
	local memory = rounds % MEMORY_EVERY == 0 and not InCombatLockdown()
	if memory then call(UpdateAddOnMemoryUsage) end
	for i = 1, call(api.GetNumAddOns or GetNumAddOns) or 0 do
		if call(api.IsAddOnLoaded or IsAddOnLoaded, i) then
			local name = call(api.GetAddOnInfo or GetAddOnInfo, i)
			local cpu = profiler and metric and call(profiler.GetAddOnMetric, name, metric.RecentAverageTime) or 0
			rows[#rows + 1] = { name = plain(name), cpu = tonumber(cpu) or 0, kb = memory and tonumber(call(GetAddOnMemoryUsage, i)) or 0 }
		end
	end
	local function top(key, text)
		table.sort(rows, function(a, b) return a[key] > b[key] end)
		local out = {}
		for i = 1, math.min(5, #rows) do if rows[i][key] > 0 then out[#out + 1] = text:format(rows[i].name, rows[i][key]) end end
		return table.concat(out, ", ")
	end
	local cpu = top("cpu", "%s %.2f ms")
	if cpu ~= "" then log("addons", "time per frame: " .. cpu) end
	if memory then log("addons", "memory: " .. top("kb", "%s %.0f KB")) end
end

local function sample(_, dt)
	sampled = sampled + dt
	if sampled < SAMPLE then return end

	sampled, rounds = 0, rounds + 1
	local _, _, home, world = call(GetNetStats)
	-- GetNetStats' first value is a number even when nothing came in.
	log("fps", ("%.0f FPS, latency home %s ms, world %s ms"):format(call(GetFramerate) or 0, plain(home), plain(world)))
	pcall(perAddon)
end

-- ---- on and off ----

local listener = CreateFrame("Frame")
local chained

local function start()
	ns.debugOn = true
	if strip then strip:Show() else build() end
	for event in pairs(EVENTS) do
		if not (C_EventUtils and C_EventUtils.IsEventValid) or C_EventUtils.IsEventValid(event) then pcall(event:find("^UNIT_") and listener.RegisterUnitEvent or listener.RegisterEvent, listener, event, "player") end
	end
	listener:SetScript("OnUpdate", quiet(sample))
	-- Ours stays in the chain once set, because another addon may have put its own on top; off, it only passes the error on.
	if not chained and geterrorhandler and seterrorhandler then
		chained = geterrorhandler()
		seterrorhandler(function(message, ...)
			if ns.debugOn then pcall(onError, message, 5) end
			if chained then return chained(message, ...) end
		end)
	end
	local version = C_AddOns and C_AddOns.GetAddOnMetadata and C_AddOns.GetAddOnMetadata(addonName, "Version")
	local build, number, _, toc = call(GetBuildInfo)
	log("log", ("on, ForeverGo %s, game %s.%s (%s), locale %s"):format(plain(version), plain(build), plain(number), plain(toc), plain(call(GetLocale))))
end

local function stop()
	log("log", "off")
	ns.debugOn = nil
	listener:UnregisterAllEvents()
	listener:SetScript("OnUpdate", nil)
	if strip then strip:Hide() end
end

ns.SetDebug = quiet(function(on)
	if not not on == not not ns.debugOn then return end
	if on then start() ns.DebugDump("switched on") else stop() end
end)

listener:SetScript("OnEvent", function(_, event, ...)
	local ok, part, text, level, private = pcall(EVENTS[event], ...)
	if not ok then return log("log", event .. ": " .. plain(part), "W") end
	if part then log(part, text, level, private) end
end)

-- The whole ring, oldest first, after what earlier loads left.
local function save()
	if not ns.debugOn then return end

	local out = type(ForeverGoDebug) == "table" and ForeverGoDebug or {}
	out[#out + 1] = ("~%d %s"):format(time(), ms())
	for n = 1, RING_MAX do
		local line = ring[(ringAt + n - 1) % RING_MAX + 1]
		if line then out[#out + 1] = line end
	end
	local extra = #out - SAVED_MAX
	if extra > 0 then
		local kept = {}
		-- The clock line before the first kept one goes along, or its lines would have no time.
		for n = extra, 1, -1 do if out[n]:sub(1, 1) == "~" then kept[1] = out[n] break end end
		for n = extra + 1, #out do kept[#kept + 1] = out[n] end
		out = kept
	end
	ForeverGoDebug = out
end

local function listen(event, fn) ns.Listen(event, quiet(fn)) end

local clock = GetTimePreciseSec or GetTime
local started = clock()
listen("ADDON_LOADED", function(name)
	if name == addonName and not ns.debugOn then ForeverGoDebug = nil end
	if ns.debugOn then log("addons", ("loaded %s, %.0f ms after ForeverGo"):format(plain(name), (clock() - started) * 1000)) end
end)
listen("PLAYER_LOGIN", function()
	if not ns.debugOn then return end

	place()
	dumpAddons()
	ns.DebugDump("login")
end)
listen("PLAYER_LOGOUT", save)
listen("FWT_SCREEN", function() if strip then place() end end)
listen("FWT_SETTING", function(key) if ns.debugOn then log("settings", ("%s = %s"):format(plain(key), plain(ns.Get(key)))) end end)
listen("FWT_DOCK_CHANGED", function() if ns.debugOn then log("window", "docked up to " .. plain(ns.PanelRight())) end end)
listen("FWT_ENABLED", function(on) if ns.debugOn then log("state", "touch session " .. (on and "on" or "off")) end end)
listen("FWT_EDIT", function(on) if ns.debugOn then log("layout", "Edit Mode " .. (on and "on" or "off")) end end)

ns.DebugStrip = { Cells = frameCells, Text = TEXT }
if ns.app.debug then quiet(start)() end
