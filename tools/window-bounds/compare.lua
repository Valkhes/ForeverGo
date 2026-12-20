-- Before and after the Beta 4.3 fixes: every window, popup and the open letter, on every screen, with the Shift/Ctrl/Alt keys in every
-- place and Window scale at 100% and at its lowest. Fails when a part that was on the screen is cut off now, or cut more than before.
-- Calculated only. Run from the repo root (the second file: git show v0.0.1-beta.4.2+402:<Windows.lua>):
--   lua tools/window-bounds/compare.lua /tmp/frames.lua /tmp/windows_4.2.lua
local frames, old = arg[1], arg[2]
arg = { frames, "--library", "1" }
dofile("tools/window-bounds/measure.lua")
local FRAMES, SLACK = dofile(frames), 0.5
local PLACES, SHARES = { "default", "higher on the left", "twice the size", "moved inward", "hidden" }, { 1, 0.7 }

-- The report's "Windows that fail" table: window, what is open, a pattern for its controls.
local FAILED = {
	{ "MailFrame", nil, "^MailFrameTab" }, { "MerchantFrame", nil, "^MerchantFrameTab" }, { "FriendsFrame", nil, "^FriendsFrameTab" },
	{ "AuctionHouseFrame", nil, "Tab$" }, { "CharacterFrame", "GearManagerPopupFrame", "" }, { "CharacterFrame:collapsed", "GearManagerPopupFrame", "" },
	{ "GuildBankFrame", "GuildBankPopupFrame", "" }, { "PlayerSpellsFrame:maximized", nil, "CloseButton" }, { "PlayerSpellsFrame:maximized", nil, "^frame edge" },
}

local runs, parts, worse, still, left, smallest = 0, 0, {}, {}, {}, {}
local function each(fn)
	for _, screen in ipairs(SCREENS) do
		for _, name in ipairs(NAMES) do
			if FRAMES[name] then
				fn(screen, name)
				if name == "MailFrame" then fn(screen, name, nil, true) end
				for _, open in ipairs(Opens(name)) do fn(screen, name, open) end
			end
		end
	end
end

local covers = {}
each(function(screen, name, open, letter)
	local title = screen.name .. ", " .. name .. (open and " + " .. open or "") .. (letter and " + letter" or "")
	for _, place in ipairs(PLACES) do
		local was = Dock(screen, name, open, letter, { windows = old, keys = place })
		for _, share in ipairs(SHARES) do
			local is = Dock(screen, name, open, letter, { windowScale = share, keys = place })
			runs = runs + 1
			local tag = ("%s, keys %s, %.0f%%"):format(title, place, share * 100)
			assert(share == 1 or is.scale <= Dock(screen, name, open, letter, { keys = place }).scale + 1e-9, tag .. ": the lower share is larger")
			if share < 1 then smallest[name] = math.min(smallest[name] or 9, is.scale * is.H / 768 * screen.dp / is.H) end
			for i, c in ipairs(is.list) do
				parts = parts + 1
				local b = was.list[i]
				assert(b.name == c.name)
				if c.worst > SLACK and c.worst > math.max(0, b.worst) + 0.01 then worse[#worse + 1] = ("%s: %s %.1f -> %.1f"):format(tag, c.name, b.worst, c.worst) end
				if c.worst > SLACK then left[name .. ": " .. c.name] = math.max(left[name .. ": " .. c.name] or 0, c.worst) end
				for _, f in ipairs(FAILED) do
					if f[1] == name and f[2] == open and c.name:find(f[3]) and (not open or c.gate == open) and c.worst > SLACK then still[#still + 1] = tag .. ": " .. c.name end
				end
				if share == 1 then
					covers[place] = covers[place] or { 0, 0, 0, 0 }
					local row = covers[place]
					if b.covered > 0 then row[1] = row[1] + 1 end
					if c.covered > 0 then row[2] = row[2] + 1 end
					row[3], row[4] = math.max(row[3], b.covered), math.max(row[4], c.covered)
				end
			end
		end
	end
end)

print(("%d docked windows, %d parts checked"):format(runs, parts))
print("Parts of the fail table still off the screen: " .. #still)
for i = 1, math.min(10, #still) do print("   " .. still[i]) end
print("Parts cut more than before: " .. #worse)
for i = 1, math.min(20, #worse) do print("   " .. worse[i]) end
print("Parts still past an edge (worst case, units), all of them there before:")
local names = {}
for name in pairs(left) do names[#names + 1] = name end
table.sort(names)
for _, name in ipairs(names) do print(("   %-90s %.1f"):format(name, left[name])) end
print("Parts under the keys at 100%: before -> after, and the largest share covered")
for _, place in ipairs(PLACES) do local r = covers[place] print(("   %-20s %4d -> %-4d  %3.0f%% -> %.0f%%"):format(place, r[1], r[2], r[3] * 100, r[4] * 100)) end

print("Scale per window, keys in their default place: before -> after at 100% -> after at 70%")
local TABLE = { { "MailFrame" }, { "MerchantFrame" }, { "FriendsFrame" }, { "AuctionHouseFrame" }, { "CharacterFrame" }, { "CharacterFrame", "GearManagerPopupFrame" },
	{ "GuildBankFrame" }, { "GuildBankFrame", "GuildBankPopupFrame" }, { "PlayerSpellsFrame" }, { "PlayerSpellsFrame:maximized" }, { "PlayerSpellsFrame:talents" }, { "WorldMapFrame" }, { "LootFrame" } }
for _, screen in ipairs(SCREENS) do
	print("  " .. screen.name)
	for _, row in ipairs(TABLE) do
		local name, open = row[1], row[2]
		local a = Dock(screen, name, open, false, { windows = old })
		local b, c = Dock(screen, name, open), Dock(screen, name, open, false, { windowScale = 0.7 })
		local function cut(d) local n, w = 0, 0 for _, p in ipairs(d.list) do if p.worst > SLACK and (not open or p.gate == open) then n, w = n + 1, math.max(w, p.worst) end end return n == 0 and "fits" or ("%d off, %.0f px"):format(n, w * d.px) end
		print(("    %-52s %.3f -> %.3f -> %.3f   %-15s -> %-15s -> %s"):format(name .. (open and " + " .. open or ""), a.scale, b.scale, c.scale, cut(a), cut(b), cut(c)))
	end
end

print("Free width beside a window for the bag (Bags.lua: 46% of the screen, or what the window leaves), as the bag's own scale, 338 x 424")
for _, screen in ipairs(SCREENS) do
	local low = { 9, 9 }
	for i, path in ipairs({ old, "app/src/main/assets/wow/addons/ForeverGo_Touch/Windows.lua" }) do
		for _, name in ipairs({ "MerchantFrame", "MailFrame", "BankFrame", "GuildBankFrame", "AuctionHouseFrame", "TradeFrame", "CharacterFrame" }) do
			local d = Dock(screen, name, nil, false, { windows = path })
			local s = math.min(d.dp(40) / 37, (d.H - d.dp(20)) / 424, math.min(0.46 * d.W, d.W - d.right - d.dp(32)) / 338)
			if s < low[i] then low[i], low[i + 2] = s, name end
		end
	end
	print(("   %-36s smallest %.2f (%s) -> %.2f (%s), full size %.2f"):format(screen.name, low[1], low[3], low[2], low[4], math.min(768 * 40 / screen.dp / 37, (768 - 20 * 768 / screen.dp) / 424)))
end

print("Smallest 10 unit text at 70%, dp:")
local min, who = 99, nil
for name, v in pairs(smallest) do if name ~= "LootFrame" and v * 10 < min then min, who = v * 10, name end end
print(("   %.2f dp (%s)"):format(min, who))
assert(#still == 0 and #worse == 0, "not fixed")
print("compare ok")
