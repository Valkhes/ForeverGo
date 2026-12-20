#!/usr/bin/env python3
"""Reads the frames WoW Forever loads from a checkout of Blizzard's published interface source (Gethe/wow-ui-source, branch
forever) and solves their XML anchors, so measure.lua can dock them with the real Windows.lua. No game client is involved.

  python3 -I tools/window-bounds/extract.py <checkout>/Interface/AddOns <out.lua> [--show Frame]

Only XML is solved. What Lua places at run time (tab systems, frames without an anchor) is listed as unplaced, never guessed;
placed.lua holds those, each with the Blizzard file and line it was read from."""
import os, re, sys
import xml.etree.ElementTree as ET

GAMES = {"mainline", "camelot"}
CONTROLS = {"Button", "CheckButton", "EditBox", "Slider", "ItemButton", "DropdownButton", "DropDownToggleButton", "EventButton"}
POINTS = {p: (0 if "LEFT" in p else 1 if "RIGHT" in p else .5, 0 if "TOP" in p else 1 if "BOTTOM" in p else .5)
          for p in "TOPLEFT TOP TOPRIGHT LEFT CENTER RIGHT BOTTOMLEFT BOTTOM BOTTOMRIGHT".split()}


def loads(spec):
    """The [AllowLoadGameType ...] conditions of one .toc line (or of the whole .toc)."""
    for kind, names in re.findall(r"(AllowLoadGameType|ExcludeLoadGameType|AllowLoad\b):?\s+([^\]\n]+)", spec):
        got = {n.strip() for n in re.split(r"[,\s]+", names) if n.strip()}
        if kind == "AllowLoadGameType" and not got & GAMES: return False
        if kind == "ExcludeLoadGameType" and got & GAMES: return False
        if kind == "AllowLoad" and {g.lower() for g in got} == {"glue"}: return False
    return True


def toc_files(root):
    for addon in sorted(os.listdir(root)):
        toc = next((t for t in (os.path.join(root, addon, addon + e) for e in (".toc", "_Mainline.toc")) if os.path.isfile(t)), None)
        if not toc: continue
        lines = open(toc, encoding="utf-8-sig", errors="replace").read().splitlines()
        if not all(loads(l) for l in lines if re.match(r"##\s*(AllowLoad|AllowLoadGameType|ExcludeLoadGameType)\s*:", l)): continue
        for line in lines:
            line = line.strip()
            if not line or line.startswith("#") or not loads(line): continue
            path = re.sub(r"\s*\[(?!Family|Game|TextLocale)[^\]]*\]", "", line).strip()
            path = path.replace("[Family]", "Mainline").replace("[Game]", "Camelot").replace("\\", "/")
            yield os.path.join(root, addon, path)


def tag(e): return e.tag.split("}")[-1]


class Node:
    def __init__(self, kind, parent):
        self.kind, self.parent, self.name, self.key, self.size, self.anchors = kind, parent, None, None, [0, 0], []
        self.all, self.hidden, self.scale, self.kids, self.keys, self.insets, self.atlas = False, False, 1.0, [], {}, [0] * 4, False
        self.src, self.rect = None, None


class World:
    def __init__(self, root):
        self.root, self.templates, self.intrinsic, self.tops, self.globals, self.seen, self.missing = root, {}, {}, [], {}, set(), []
        for path in toc_files(root):
            if path.lower().endswith(".xml"): self.load(path)
        for e, src in self.tops: self.top(e, src)

    def load(self, path):
        path = os.path.normpath(path)
        if path in self.seen: return
        self.seen.add(path)
        if not os.path.isfile(path): return self.missing.append(path)
        for e in ET.parse(path).getroot():
            t = tag(e)
            if t == "Include": self.load(os.path.join(os.path.dirname(path), e.get("file").replace("\\", "/")))
            elif e.get("intrinsic") == "true": self.intrinsic[e.get("name")] = (e, path)
            elif e.get("virtual") == "true": self.templates[e.get("name")] = (e, path)
            elif t == "ScopedModifier": [self.tops.append((c, path)) for c in e if c.get("virtual") != "true"]
            elif e.get("name"): self.tops.append((e, path))

    def top(self, e, src):
        if tag(e) in ("Script", "Font", "FontFamily", "KeyBinding", "Actor"): return
        parent = self.globals.get(e.get("parent") or "")
        node = self.build(e, parent, src)
        if parent: parent.kids.append(node)

    def build(self, e, parent, src):
        node = Node(tag(e), parent)
        node.src = os.path.relpath(src, self.root)
        self.apply(node, e, e)
        return node

    def apply(self, node, e, own):
        kind = tag(e)
        if kind in self.intrinsic and self.intrinsic[kind][0] is not e: self.apply(node, self.intrinsic[kind][0], own)
        for name in filter(None, (n.strip() for n in (e.get("inherits") or "").split(","))):
            if name in self.templates: self.apply(node, self.templates[name][0], own)
        if e is own or (e.get("virtual") != "true" and e.get("intrinsic") != "true"): self.named(node, e)
        if e.get("parentKey"): self.keyed(node, e.get("parentKey"))
        if e.get("hidden"): node.hidden = e.get("hidden") == "true"
        if e.get("setAllPoints") == "true": node.all = True
        if e.get("scale"): node.scale = float(e.get("scale"))
        if e.get("useAtlasSize") == "true": node.atlas = True
        for c in e:
            t = tag(c)
            if t == "Size":
                d = c if c.get("x") or c.get("y") else next((x for x in c if tag(x) == "AbsDimension"), c)
                for i, a in enumerate("xy"):
                    if d.get(a): node.size[i] = float(d.get(a))
            elif t == "Anchors":
                node.anchors, node.all = [x for x in c if tag(x) == "Anchor"], False
            elif t == "HitRectInsets":
                d = c if c.get("left") else next((x for x in c if tag(x) == "AbsInset"), c)
                node.insets = [float(d.get(k) or 0) for k in ("left", "right", "top", "bottom")]
            elif t in ("Frames", "ScrollChild"): self.add(node, c, node.src)
            elif t == "Layers":
                for layer in c: self.add(node, layer, node.src)
            elif t in ("NormalTexture", "ButtonText", "ThumbTexture"): node.kids.append(self.build(c, node, os.path.join(self.root, node.src)))

    def add(self, node, holder, src):
        for c in holder:
            if tag(c) == "ScopedModifier": self.add(node, c, src)
            else: node.kids.append(self.build(c, node, os.path.join(self.root, src)))

    def named(self, node, e):
        name = e.get("name")
        if not name: return
        node.name = self.expand(name, node.parent)
        self.globals[node.name] = node

    @staticmethod
    def expand(name, parent):
        while parent and not parent.name: parent = parent.parent
        return re.sub(r"^\$parent", lambda _: parent.name if parent else "", name, flags=re.I)

    @staticmethod
    def keyed(node, key):
        node.key = key
        if node.parent: node.parent.keys[key] = node

    def target(self, node, a):
        key, to = a.get("relativeKey"), a.get("relativeTo")
        if key:
            at = node
            for part in key.split("."):
                at = at and (at.parent if part == "$parent" else at.keys.get(part))
            return at
        if to: return None if to == "UIParent" else self.globals.get(self.expand(to, node.parent))
        return node.parent

    def solve(self, node, root, stack=()):
        """(left, top, right, bottom) in root units, y down, or None where a position or size is not in the XML."""
        if node is root: return (0, 0, node.size[0], node.size[1])
        if node.rect is not None: return node.rect or None
        if node in stack or node is None: return None
        scale, at = 1.0, node
        while at and at is not root: scale, at = scale * at.scale, at.parent
        if node.all: return self.keep(node, node.parent and self.solve(node.parent, root, stack + (node,)))
        fixed, unknown = ([], []), False
        for a in node.anchors:
            to = self.target(node, a)
            box = to and self.solve(to, root, stack + (node,))
            if not box: unknown = True; continue
            p = a.get("point").upper()
            q = (a.get("relativePoint") or p).upper()
            off = next((x for x in a if tag(x) == "Offset"), None)
            d = a if off is None else next((x for x in off if tag(x) == "AbsDimension"), off)
            x, y = float(d.get("x") or 0) * scale, float(d.get("y") or 0) * scale
            fixed[0].append((POINTS[p][0], box[0] + (box[2] - box[0]) * POINTS[q][0] + x))
            fixed[1].append((POINTS[p][1], box[1] + (box[3] - box[1]) * POINTS[q][1] - y))
        if unknown or not node.anchors: return None
        out = []
        for i in (0, 1):
            size, spots = node.size[i] * scale, dict(reversed(fixed[i]))  # two anchors for one edge: the first one wins
            # TOP with LEFT and RIGHT: the edge decides an axis, the centre the other points imply on it does not stretch the frame.
            if len(spots) > 1: spots.pop(.5, None)
            if len(spots) > 1:
                (f1, v1), (f2, v2) = sorted(spots.items())[0], sorted(spots.items())[-1]
                size = (v2 - v1) / (f2 - f1)
                out.append((v1 - f1 * size, size))
            elif size == 0 and node.kind not in ("Frame",): return None
            else:
                (f, v), = spots.items()
                out.append((v - f * size, size))
        return self.keep(node, (out[0][0], out[1][0], out[0][0] + out[0][1], out[1][0] + out[1][1]))

    @staticmethod
    def keep(node, rect):
        node.rect = rect or ()
        return rect


def label(node):
    if node.name: return node.name
    up = node.parent
    return (label(up) + "." if up else "") + (node.key or node.kind)


def controls(world, root):
    """Every control under root with its box, its stock hit insets, and whether something above it starts hidden or scrolls it."""
    out, lost = [], []
    def walk(node, hidden, scrolled):
        for kid in node.kids:
            hid = hidden or kid.hidden
            if kid.kind in CONTROLS and not scrolled:
                box = world.solve(kid, root)
                (out if box else lost).append((kid, box, hid))
            walk(kid, hid, scrolled or kid.kind == "ScrollFrame")
    walk(root, False, False)
    return out, lost


def write(f, world, root, name, src):
    def gate(node):
        """The topmost part above a control that starts hidden: a popup or page that has to be opened first."""
        top = None
        while node is not root: top, node = (node if node.hidden else top), node.parent
        return top
    out, lost = controls(world, root)
    f.write("\t[%s] = { w = %g, h = %g, src = %s, unplaced = %d, controls = {\n" % (lua(name), *root.size, lua(src), len(lost)))
    for kid, box, _ in out:
        top = gate(kid)
        f.write("\t\t{ %s, %g, %g, %g, %g, kind = %s%s },\n" % (lua(label(kid)), *box, lua(kid.kind), ", gate = " + lua(label(top)) if top else ""))
    f.write("\t}, kids = {")
    for kid in root.kids:
        box = world.solve(kid, root) if kid.kind not in ("Texture", "FontString", "MaskTexture", "Line") else None
        if box: f.write(" { %s, %g, %g, kind = %s, hidden = %s }," % (lua(label(kid)), box[2], box[3], lua(kid.kind), str(kid.hidden).lower()))
    f.write(" } },\n")


def main():
    world = World(sys.argv[1])
    if "--show" in sys.argv:
        root = world.globals[sys.argv[sys.argv.index("--show") + 1]]
        print(label(root), root.size, [(a.attrib) for a in root.anchors], root.src)
        out, lost = controls(world, root)
        w, h = root.size
        for kid, (l, t, r, b), hid in out:
            over = "".join(" %s%+.0f" % (k, v) for k, v in (("L", -l), ("T", -t), ("R", r - w), ("B", b - h)) if v > .01)
            print("  %-9s %-60s %6.0f %6.0f %6.0f %6.0f%s%s" % (kid.kind, label(kid), l, t, r, b, " hidden" if hid else "", "  OUT" + over if over else ""))
        for kid, _, hid in lost: print("  UNPLACED %s %s size %s%s" % (kid.kind, label(kid), kid.size, " hidden" if hid else ""))
        return
    panels = [n for n in world.globals.values() if n.parent is None and n.kind.endswith("Frame")]
    with open(sys.argv[2], "w") as f:
        f.write("-- GENERATED by extract.py from Blizzard's published interface source. Frame units, y down from the window's top left.\nreturn {\n")
        for root in panels:
            resize(root)
            for variant, w, h, src in SIZES.get(root.name) or [("", *root.size, root.src)]:
                root.size = [w, h]
                forget(root)
                write(f, world, root, root.name + variant, src)
        f.write("}\n")
    print("%d xml files, %d templates, %d top frames; %d files named by a .toc are not in the checkout" % (len(world.seen), len(world.templates), len(panels), len(world.missing)))


# Sizes Blizzard's Lua gives a window after its XML loads: name -> (variant, w, h, source). The anchors are solved again for each.
SIZES = {
    "CharacterFrame": [("", 631, 484, "Blizzard_UIPanels_Game/Camelot/CharacterFrameConstants.lua:4"),
                       (":collapsed", 398, 484, "Blizzard_UIPanels_Game/Camelot/CharacterFrameConstants.lua:7")],
    "PlayerSpellsFrame": [("", 577, 720, "Blizzard_PlayerSpells/Camelot/Blizzard_PlayerSpellsFrame.xml:6"),
                          (":maximized", 1154, 720, "Blizzard_PlayerSpells/Camelot/Blizzard_PlayerSpellsFrame.xml:7"),
                          (":talents", 1218, 708, "Blizzard_PlayerSpells/Camelot/Blizzard_PlayerSpellsFrame.xml:9")],
    "WorldMapFrame": [("", 1035, 534, "Blizzard_WorldMap/Blizzard_WorldMap.lua:104"), (":nolog", 702, 534, "Blizzard_WorldMap/Blizzard_WorldMap.lua:104")],
    "CommunitiesFrame": [("", 814, 426, "Blizzard_Communities/CommunitiesFrame.xml"), (":minimized", 322, 406, "Blizzard_Communities/CommunitiesFrame.lua")],
}

# Parts Blizzard's Lua sizes: name or label -> (w, h, source). 0 keeps the XML value.
PARTS = {
    "ReputationFrame.ReputationDetailFrame.Footer": (0, 108, "Blizzard_UIPanels_Game/Camelot/ReputationFrame.lua:745"),
    "CalendarCreateEventFrame.HourDropdown": (52, 0, "Blizzard_Calendar/Mainline/Blizzard_Calendar.lua:3236"),
    "CalendarCreateEventFrame.MinuteDropdown": (52, 0, "Blizzard_Calendar/Mainline/Blizzard_Calendar.lua:3259"),
    "CalendarCreateEventFrame.AMPMDropdown": (57, 0, "Blizzard_Calendar/Mainline/Blizzard_Calendar.lua:3283"),
    "CombatConfigColorsUnitColors": (208, 190, "Blizzard_ChatFrame/Mainline/ChatConfigFrame.lua:1023, 7 colours of 26 + 8"),
}


def resize(node):
    w, h, _ = PARTS.get(label(node), (0, 0, None))
    node.size = [w or node.size[0], h or node.size[1]]
    for kid in node.kids: resize(kid)


def forget(node):
    node.rect = None
    for kid in node.kids: forget(kid)


def lua(s): return '"%s"' % str(s).replace("\\", "/").replace('"', "'")


if __name__ == "__main__": main()
