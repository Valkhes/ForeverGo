-- Run from the repo root: lua app/src/test/lua/debug_spec.lua
-- The debug log: nothing runs while it is off, what goes out live and what only into the saved copy, and the strip's bytes.
dofile("app/src/test/lua/guard.lua")
local DIR = "app/src/main/assets/wow/addons/ForeverGo/"
local TEXT = 113
local SECRET = {}

-- A phone on for 25.4 days: past 2^31 milliseconds.
local clock, combat, cvars, created, said = 2195256.758, false, { uiScale = "1" }, {}, {}
local handler = function(message) said[#said + 1] = "stock " .. tostring(message) end

function GetTime() return clock end
function GetTimePreciseSec() return clock end
function time() return 5000 end
function InCombatLockdown() return combat end
function GetCVar(name) return cvars[name] end
function SetCVar(name, value) cvars[name] = value end
function GetPhysicalScreenSize() return 1920, 1080 end
function GetFramerate() return 58.4 end
function GetNetStats() return 1, 1, 40, 50 end
function geterrorhandler() return handler end
function seterrorhandler(fn) handler = fn end
function issecretvalue(v) return rawequal(v, SECRET) end
function GetMouseFoci() return { { GetDebugName = function() return "ForeverGoMenu" end } } end
function print(message) said[#said + 1] = tostring(message) end
-- An addon's version, and a stack with a typed /run command and a name in it.
C_AddOns = { GetAddOnMetadata = function(name, key) if name == "Other" and key == "Version" then return "1.2.3" end end }
function debugstack() return "[string \"@Interface/AddOns/Other/x.lua\"]:7: in function 'Fail'\n[string \"Whisper('Elmer', 'hi token=abc123secret')\"]:1: in main chunk\n[C]: in function 'pcall'\n" end

local function newFrame(_, name)
	local f = { name = name, scripts = {}, events = {}, textures = {}, shown = true }
	function f:SetScript(event, fn) self.scripts[event] = fn end
	function f:RegisterEvent(event) self.events[event] = true end
	function f:RegisterUnitEvent(event, unit) assert(unit == "player") self.events[event] = true end
	function f:UnregisterAllEvents() self.events = {} end
	function f:SetFrameStrata() end
	function f:SetSize() end
	function f:SetPoint() end
	function f:Show() self.shown = true end
	function f:Hide() self.shown = false end
	function f:IsShown() return self.shown end
	function f:GetWidth() return 1664 end
	function f:GetHeight() return 768 end
	function f:GetEffectiveScale() return 1 end
	function f:CreateTexture()
		local t = { c = 0, SetTexture = function() end, SetSize = function() end, SetPoint = function() end }
		function t:SetVertexColor(r, g, b) self.c = r * 4 + g * 2 + b end
		self.textures[#self.textures + 1] = t
		return t
	end
	created[#created + 1] = f
	return f
end
CreateFrame = newFrame
UIParent = newFrame()

local function load(debugOn)
	created = {}
	local ns = {}
	assert(loadfile("app/src/test/lua/Settings.lua"))("ForeverGo", ns)
	ForeverGoAppSettings.debug = debugOn
	assert(loadfile(DIR .. "Core.lua"))("ForeverGo", ns)
	assert(loadfile(DIR .. "Debug.lua"))("ForeverGo", ns)
	local listener
	for _, f in ipairs(created) do if f.events.CVAR_UPDATE then listener = f end end
	return ns, listener
end

local function strip()
	for _, f in ipairs(created) do if f.name == "ForeverGoDebugStrip" then return f end end
end

-- The strip's cells back to bytes, checked against Fletcher-16.
local function read()
	local bits, bytes = {}, {}
	for _, t in ipairs(strip().textures) do
		bits[#bits + 1], bits[#bits + 2], bits[#bits + 3] = math.floor(t.c / 4), math.floor(t.c / 2) % 2, t.c % 2
	end
	for n = 0, 119 do
		local v = 0
		for k = 1, 8 do v = v * 2 + bits[8 * n + k] end
		bytes[n + 1] = v
	end
	local a, b = 0, 0
	for n = 1, 118 do a = (a + bytes[n]) % 255; b = (b + a) % 255 end
	assert(bytes[1] == 0x44 and bytes[2] == 3 and bytes[119] == b and bytes[120] == a, "a whole frame")
	local text = {}
	for n = 6, 118 do if bytes[n] > 0 then text[#text + 1] = string.char(bytes[n]) end end
	return bytes[3] * 256 + bytes[4], bytes[5], table.concat(text)
end

-- Everything waiting, as the app would put it together.
local function live()
	local out, number = {}, nil
	for _ = 1, 4000 do
		strip().scripts.OnUpdate()
		local n, start, text = read()
		if n ~= number then
			assert(number == nil or n == number + 1, "no number left out")
			local before = table.concat(out)
			if before ~= "" and before:sub(-1) ~= "\n" then
				local at = text:find("\n", 1, true)
				assert(start == 255 and (not at or at == TEXT) or start == (at or #text), "first whole line of frame " .. n)
			elseif before ~= "" then
				assert(start == 0, "a frame that begins with a line")
			end
			out[#out + 1], number = text, n
		end
	end
	return table.concat(out)
end

-- ---- off ----
local ns, listener = load(nil)
assert(not ns.debugOn and not listener and not strip(), "off: no listener and no strip")
local stock = handler
ns.Debug("state", "never")
ns.DebugError("never")
ForeverGoDebug = { "old" }
ns.Fire("ADDON_LOADED", "ForeverGo")
ns.Fire("PLAYER_LOGOUT")
assert(ForeverGoDebug == nil and handler == stock, "off: the saved copy is gone and the error handler is the game's")

-- ---- the strip's bytes ----
for line in io.lines("app/src/test/lua/debug_strip_fixture.txt") do
	if not line:find("^#") then
		local number, start, hex, cells = line:match("^(%d+) (%d+) (%x+) (%d+)$")
		local text = hex:gsub("%x%x", function(pair) return string.char(tonumber(pair, 16)) end)
		assert(table.concat(ns.DebugStrip.Cells(tonumber(number), tonumber(start), text)) == cells, "fixture frame " .. number)
	end
end

-- ---- on from the app's file ----
ns, listener = load(true)
assert(ns.debugOn and listener.events.ADDON_ACTION_BLOCKED and strip().shown, "on from Settings.lua")
local function fire(event, ...) listener.scripts.OnEvent(listener, event, ...) end

ns.Fire("ADDON_LOADED", "ForeverGo")
ns.Fire("PLAYER_LOGIN")
fire("PLAYER_ENTERING_WORLD", true, false)
fire("GLOBAL_MOUSE_DOWN", "LeftButton")
fire("ADDON_ACTION_BLOCKED", "BadAddOn", "UseAction()")
fire("UNIT_SPELLCAST_FAILED", "player", "guid", 133)
fire("UI_ERROR_MESSAGE", SECRET, "Elmer is too far away")
fire("PLAYER_REGEN_DISABLED")
ns.DebugCVar("uiScale")
fire("CVAR_UPDATE", "uiScale", "0.8")
fire("CVAR_UPDATE", "uiScale", "0.9")
fire("CVAR_UPDATE", "accountName", "elmer@example.com")
handler("Interface/AddOns/Other/x.lua:3: attempt to index a nil value")
handler("Interface/AddOns/Other/x.lua:3: attempt to index a nil value")
handler(SECRET)
for _ = 1, 100 do handler("Interface/AddOns/Other/x.lua:7: Interface/AddOns/Other/y.lua:2: Elmer whispers: meet me\nat the inn, token=abc123secret") end
handler("[string \"SendChatMessage('hi Elmer')\"]:1: attempt to call a nil value (global 'SendChatMessage')")
ns.Listen("FWT_TEST", function() local t return t.listener end)
ns.Fire("FWT_TEST")

local out = live()
assert(out:sub(1, 12) == "~2195256758\n", "the clock comes first")
local function has(text) return out:find(text, 1, true) ~= nil end
assert(has("2195256758 state I world entered (login)"), "world entered")
assert(has("2195256758 blocked E BadAddOn UseAction() (blocked), last button ForeverGoMenu, 0.0 s before"), "blocked, and what was pressed")
assert(has("2195256758 input I LeftButton down on ForeverGoMenu"), "the press and its target")
assert(has("uiScale = 0.8, by ForeverGo") and has("uiScale = 0.9, by the game"), "who changed a CVar")
local frames = " < Other/x.lua:7: in function 'Fail' < [string]:1: in main chunk < [C]: in function 'pcall'"
assert(has("2195256758 lua E error: [Other 1.2.3] Other/x.lua:3: attempt to index a nil value" .. frames), "an addon's error, its version and its stack")
assert(select(2, out:gsub("x.lua:3: attempt", "")) == 1, "the same error once")
assert(has("lua E error: [Other 1.2.3] Other/x.lua:7: Other/y.lua:2: (text left out)" .. frames), "an error's own text stays out, its places stay")
assert(has("lua W error again, 100 times: Other/x.lua:7: Other/y.lua:2: (text left out)"), "and when it comes again")
assert(has("lua E error: [Blizzard] [string]:1: attempt to call a nil value (global 'SendChatMessage')"), "a typed command stays out")
assert(not has("abc123") and not has("whispers") and not has("inn") and not has("hi "), "no chat and no token")
assert(has("lua E error: secret") and has("attempt to index a nil value (local 't')"), "a secret error and one of ours")
assert(#said >= 3 and said[#said]:find("t.listener", 1, true) == nil and said[#said]:find("local 't'", 1, true), "the stock handler still runs")
assert(not has("elmer") and not has("Elmer"), "no account and no name")
assert(not has("133") and not has("combat on") and not has("cast "), "combat and spells stay out of the picture")

-- ---- too much at once ----
for i = 1, 900 do ns.Debug("test", "line " .. i, "D") end
ns.Debug("test", "an error", "E")
out = live()
assert(has("an error") and has("lines left out"), "errors stay, the rest is counted")

-- ---- saved ----
clock = 2195276.5
ns.Debug("test", "last one")
ns.Fire("PLAYER_LOGOUT")
local saved = table.concat(ForeverGoDebug, "\n")
assert(ForeverGoDebug[1] == "~5000 2195276500" and saved:find("2195276500 test I last one", 1, true), "the saved copy has its own clock")
for _ = 1, 4 do ns.Fire("PLAYER_LOGOUT") end
assert(#ForeverGoDebug <= 1501 and ForeverGoDebug[1]:sub(1, 1) == "~", "the saved copy is limited and starts with a clock")

-- ---- off and on while playing ----
ns.SetDebug(false)
assert(not ns.debugOn and not strip().shown and not next(listener.events) and not listener.scripts.OnUpdate, "off while playing")
local count = #said
handler("Interface/AddOns/Other/y.lua:1: later")
assert(#said == count + 1, "off: the handler only passes on")
ns.SetDebug(true)
assert(ns.debugOn and strip().shown and live():find("full state: switched on", 1, true), "on while playing")
fire("UNIT_SPELLCAST_FAILED", "player", "guid", 133)
ns.Fire("PLAYER_LOGOUT")
assert(table.concat(ForeverGoDebug, "\n"):find("cast W failed 133", 1, true), "a failed cast is in the saved copy")

-- ---- the log itself fails ----
local now, before = GetTime, #said
function GetTime() error("no clock") end
for _ = 1, 3 do
	ns.Debug("test", "lost")
	ns.DebugDump("lost")
	ns.DebugError("lost")
	fire("GLOBAL_MOUSE_DOWN", "LeftButton")
	fire("PLAYER_ENTERING_WORLD", true, false)
	strip().scripts.OnUpdate()
	strip().scripts.OnUpdate()
	listener.scripts.OnUpdate(listener, 11)
	ns.Fire("PLAYER_LOGIN")
	ns.Fire("ADDON_LOADED", "Other")
	ns.Fire("PLAYER_LOGOUT")
end
ns.SetDebug(false)
ns.SetDebug(true)
load(true)
assert(#said == before, "the player sees nothing: " .. tostring(said[#said]))
GetTime = now
out = live()
assert(select(2, out:gsub("the log itself failed", "")) == 1 and has("? log E the log itself failed: "), "written down once")

assert(TEXT == ns.DebugStrip.Text)
io.write("debug_spec: ok\n")
