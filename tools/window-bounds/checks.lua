-- The questions measure.lua's table does not answer. Calculated only. Run from the repo root:
--   lua tools/window-bounds/checks.lua /tmp/frames.lua /tmp/windows_4.1.lua     (the second: git show v0.0.1-beta.4.1+401:<Windows.lua>)
local frames, old = arg[1], arg[2]
arg = { frames, "--library", "1" }
dofile("tools/window-bounds/measure.lua")
local PATH = "app/src/main/assets/wow/addons/ForeverGo_Touch/Windows.lua"

local function find(d, name) for _, c in ipairs(d.list) do if c.name == name then return c end end end
local function tab(d) return find(d, "MailFrameTab1") end
local function worst(d, tabsOnly)
	local top
	for _, c in ipairs(d.list) do if (not tabsOnly or c.name:find("Tab")) and c.cut.T < c.worst and (not top or c.worst > top.worst) then top = c end end
	return top
end

print("1. Window scale: the mailbox on the OnePlus 12R at 2376x1080")
local phone, first = SCREENS[1]
for _, value in ipairs({ 1, 1.15, 1.6, 2, 2.4 }) do
	local d = Dock(phone, "MailFrame", nil, false, { windowScale = value })
	first = first or d.scale
	assert(d.scale == first and Dock(phone, "MailFrame", nil, false, { windowScale = 1.15, change = value }).scale == first, "the setting moved the window")
	print(("   windowScale %.2f: frame scale %.3f, tabs cut by %.1f units"):format(value, d.scale, tab(d).cut.B))
end

print("2. The same case over the short side in dp and the cutout (the 12R's display size setting is unknown)")
for _, dp in ipairs({ 340, 360, 384, 411, 432, 480, 600 }) do
	local low, high
	for _, cut in ipairs({ 0, 24, 48 }) do
		local c = tab(Dock({ w = 2376, h = 1080, dp = dp, cut = cut }, "MailFrame"))
		local share = c.cut.B / (c.box.b - c.box.t)
		low, high = math.min(low or share, share), math.max(high or share, share)
	end
	print(("   %d dp: %.0f%%..%.0f%% of the tab's height is off the screen"):format(dp, low * 100, high * 100))
end

print("3. Game UI scale (UIParent height): the windows whose worst cut changes by more than 2% of the screen height")
for _, height in ipairs({ 668, 724.5, 1181 }) do
	local moved = {}
	for _, screen in ipairs(SCREENS) do
		for _, name in ipairs(NAMES) do
			local a, b = worst(Dock(screen, name)), worst(Dock(screen, name, nil, false, { height = height }))
			if a and b and math.max(a.worst, b.worst) > 0 and math.abs(a.worst / 768 - b.worst / height) > 0.02 then
				moved[#moved + 1] = ("%s on %s: %s %.1f%% -> %.1f%%"):format(name, screen.name, b.name, a.worst / 7.68, b.worst / height * 100)
			end
		end
	end
	print(("   height %.1f: %s"):format(height, #moved == 0 and "none" or "\n      " .. table.concat(moved, "\n      ")))
end

print("4. The opened letter: right edge of the letter against the right edge of the screen, before (4.1) and after (4.2) the fix")
for _, screen in ipairs(SCREENS) do
	local line = {}
	for _, path in ipairs({ old, PATH }) do
		local d = Dock(screen, "MailFrame", nil, true, { windows = path })
		local edge, out = find(d, "letter: frame edge"), 0
		for _, c in ipairs(d.list) do if c.name:find("^letter") and c.worst > 0.5 then out = out + 1 end end
		line[#line + 1] = ("scale %.3f, %+.0f units (%+.0f px), %d parts out"):format(d.scale, edge.cut.R, edge.cut.R * d.px, out)
	end
	print(("   %-36s 4.1: %-48s 4.2: %s"):format(screen.name, line[1], line[2]))
end

-- The suggested fix, only here and only in memory: the height fit uses the window plus what its shown direct children hang below it.
print("5. Suggested fix, simulated: count the overhang below the frame in dockPanel's height fit")
for _, screen in ipairs(SCREENS) do
	local line = {}
	for _, name in ipairs({ "MailFrame", "MerchantFrame", "FriendsFrame", "GuildBankFrame", "AuctionHouseFrame" }) do
		local d, low = Dock(screen, name), 0
		for _, c in ipairs(d.list) do if c.name:find("Tab") and c.b > low then low = c.b end end
		local s = math.min(d.scale, (d.H - 2 * d.top) / low)
		local after = d.top + low * s - d.H
		assert(after <= 0.01 or s < 0.75, "still off")
		line[#line + 1] = ("%s %.3f -> %.3f (%.0f%%)"):format(name:gsub("Frame", ""), d.scale, s, (s / d.scale - 1) * 100)
	end
	print(("   %-36s %s"):format(screen.name, table.concat(line, "; ")))
end

print("6. Windows left at the stock place: the game menu at its longest (11 buttons, 3 gaps; MainMenuFrameTemplates.xml:11-25)")
local menu = 48 + 34 + 11 * 36 + 3 * 20
for _, height in ipairs({ 668, 768, 1181 }) do print(("   UIParent height %d: %d units tall, %s"):format(height, menu, menu <= height and "fits" or "too tall")) end
print("checks ok")
