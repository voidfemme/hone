#!/usr/bin/env python3
"""Draws the design directions at the tablet's own scale (1 unit = 1 dp, 800 x 1333).
Usage: python3 docs/design/draw.py   (needs chromium and ImageMagick)"""
import base64, io, math, pathlib, random, subprocess, tempfile
HERE = pathlib.Path(__file__).resolve().parent
ROOT = HERE.parent.parent
INST = ROOT / "hone/src/test/resources/instrument"
G, K, R, B, Y, L = "#f3f0e7", "#141414", "#d4281c", "#1e4fa3", "#f5c518", "#6e6a60"
S = "#faf8f2"

def crop(name, x, y, w, h):
    """A piece of a recorded picture of the real instrument (they are 2 px to a dp)."""
    d = subprocess.run(["magick", str(INST / name), "-crop", f"{w*2}x{h*2}+{x*2}+{y*2}", "+repage", "png:-"], capture_output=True, check=True).stdout
    return "data:image/png;base64," + base64.b64encode(d).decode()
APP = crop("stored.png", 685, 445, 100, 100)
PIV = crop("stored.png", 700, 620, 70, 46)

MIRROR = False
def flip(cx): return f' transform="translate({2*cx},0) scale(-1,1)"' if MIRROR else ""

def rect(x, y, w, h, f="none", s=None, sw=2): return f'<rect x="{x}" y="{y}" width="{w}" height="{h}" fill="{f}"' + (f' stroke="{s}" stroke-width="{sw}"' if s else "") + "/>"
def line(x1, y1, x2, y2, w=2, c=K, dash=None): return f'<line x1="{x1}" y1="{y1}" x2="{x2}" y2="{y2}" stroke="{c}" stroke-width="{w}"' + (f' stroke-dasharray="{dash}"' if dash else "") + "/>"
def circ(x, y, r, f=R, s=None, sw=2): return f'<circle cx="{x}" cy="{y}" r="{r}" fill="{f}"' + (f' stroke="{s}" stroke-width="{sw}"' if s else "") + "/>"
def tri(x, y, r, a=0, f=K): return f'<path d="M0,{-r} L{r*.8},{r*.7} L{-r*.8},{r*.7} Z" fill="{f}" transform="translate({x},{y}) rotate({a})"/>'
def text(x, y, t, s=15, c=K, w=400, a="start", rot=None):
    tr = f' transform="rotate({rot},{x},{y})"' if rot is not None else flip(x)
    if MIRROR: a = {"start": "end", "end": "start"}.get(a, a)
    return f'<text x="{x}" y="{y}" font-size="{s}" fill="{c}" font-weight="{w}" text-anchor="{a}"{tr}>{t}</text>'
def app(cx, cy): return f'<image href="{APP}" x="{cx-50}" y="{cy-50}" width="100" height="100" style="mix-blend-mode:multiply"'+flip(cx)+"/>"
def piv(cx, cy): return f'<image href="{PIV}" x="{cx-35}" y="{cy-23}" width="70" height="46" style="mix-blend-mode:multiply"'+flip(cx)+"/>"

def word(rnd, x, y, w, xh=9):
    """A word-like squiggle standing in for handwriting."""
    n = max(2, int(w / 9)); d = f"M{x:.1f},{y:.1f}"; px = x
    for i in range(n):
        st = w / n; up = xh * rnd.uniform(.8, 1.15)
        if rnd.random() < .22: up = xh * 2.1
        dn = xh * .9 if rnd.random() < .1 else 0
        d += f" C{px+st*.5:.1f},{y-up:.1f} {px+st*.75:.1f},{y-up:.1f} {px+st*.5:.1f},{y-up*.35:.1f} S{px+st*.6:.1f},{y+dn+1:.1f} {px+st:.1f},{y:.1f}"
        px += st
    return f'<path d="{d}" fill="none" stroke="{K}" stroke-width="1.8" stroke-linecap="round"/>'

def writing(x, y, w, lines, seed=4, sel=None, maxw=560):
    rnd = random.Random(seed); o = []; w = min(w, maxw)
    o.append(word(rnd, x, y, 210, 15)); y += 58
    for i in range(lines):
        px = x; end = x + w * (rnd.uniform(.35, .7) if i % 5 == 4 else 1); j = 0
        while True:
            ww = rnd.uniform(28, 96)
            if px + ww > end: break
            if sel and i == sel[0] and sel[1] <= j < sel[2]: o.append(rect(px - 5, y - 26, ww + 14, 38, Y + "80"))
            o.append(word(rnd, px, y, ww)); px += ww + 14; j += 1
        y += 38 + (14 if i % 5 == 4 else 0)
    return f'<g{flip(x + w / 2)}>' + "".join(o) + "</g>"

def screen(W, H, body):
    zones = rect(0, 0, W, 28, "#00000008") + text(14, 19, "13:39", 12, L) + rect(W/2-55, H-10, 110, 3, L)
    return rect(0, 0, W, H, G) + body + zones + rect(0, 0, W, H, "none", L, 3)

def key(x, y, w, h, t, on=False, form=None, s=15):
    o = rect(x, y, w, h, R if on else "none"); c = G if on else K
    if form: o += form(x + w/2, y + h/2 - 8, c) + text(x + w/2, y + h - 8, t, 12, c, 500, "middle")
    else: o += text(x + 14, y + h/2 + 5, t, s, c, 500)
    return o
# small constructed signs
def f_write(x, y, c): return line(x-9, y+7, x+9, y+7, 2, c) + tri(x, y-2, 7, 180, c)
def f_draw(x, y, c): return f'<path d="M{x-9},{y+7} A 14 14 0 0 1 {x+9},{y-7}" fill="none" stroke="{c}" stroke-width="2"/>' + tri(x+7, y-6, 5, 60, c)
def f_sel(x, y, c): return f'<rect x="{x-9}" y="{y-8}" width="18" height="16" fill="none" stroke="{c}" stroke-width="2" stroke-dasharray="4 3"/>'
def f_erase(x, y, c): return line(x-10, y, x-4, y, 2, c) + line(x+4, y, x+10, y, 2, c) + rect(x-3, y-8, 6, 16, c)
def f_undo(x, y, c): return line(x-3, y, x+10, y, 2, c) + tri(x-6, y, 6, -90, c)
def f_redo(x, y, c): return line(x-10, y, x+3, y, 2, c) + tri(x+6, y, 6, 90, c)
PAIRS = [("write", f_write, "draw", f_draw), ("select", f_sel, "erase", f_erase), ("undo", f_undo, "redo", f_redo)]
STATIONS = ["tools", "text", "insert", "page", "map", "hand", "settings"]

PAGE_KEYS = ["find", "headings", "title, tags", "as written", "history", "paper", "export"]
BLADE = ["b", "i", "u", "ink", "mark", "head", "list", "link", "copy", "cut"]
def blade(x, y, n=10, handle_left=True):
    w = 56 * n + 44; o = rect(x, y, w, 56, S) + line(x, y, x + w, y, 4) + line(x, y+56, x+w, y+56, 2)
    for i, t in enumerate(BLADE[:n]):
        kx = x + 4 + i*56
        if t == "b": o += rect(kx, y+2, 56, 53, R) + text(kx+28, y+36, t, 20, G, 700, "middle")
        else: o += text(kx+28, y+34, t, 15, K, 500, "middle")
    return o + tri(x + w - 22, y + 28, 9, 90)

def node(x, y, t, here=False, w=None, far=False):
    w = w or 14 + 7*len(t)
    return rect(x-w/2, y-20, w, 40, R if here else S, None if here else (L if far else K), 1 if far else 2) + text(x, y+5, t, 13 if far else 15, G if here else (L if far else K), 500, "middle")

def web(cx, cy, sx, sy):
    """The pages round this one: what links here on the left, where it leads on the right."""
    L1 = [(-1, -1.1, "index"), (-1, 0, "letters to m."), (-1, 1.1, "spring list")]
    R1 = [(1, -1.5, "garden"), (1, -.5, "gear curves"), (1, .5, "recipes"), (1, 1.5, "a new page")]
    o = ""
    for x, y, t in L1 + R1: o += line(cx, cy, cx+x*sx, cy+y*sy, 2)
    for (x, y, t), f in ((R1[0], [(1.75, -1.95, "seeds"), (1.75, -1.2, "frost")]), (R1[1], [(1.75, -.5, "string ovals")])):
        for fx, fy, ft in f: o += line(cx+x*sx, cy+y*sy, cx+fx*sx, cy+fy*sy, 1, L)
    for f in [(1.75, -1.95, "seeds"), (1.75, -1.2, "frost"), (1.75, -.5, "string ovals")]: o += node(cx+f[0]*sx, cy+f[1]*sy, f[2], far=True)
    for x, y, t in L1 + R1:
        o += tri(cx+x*sx*.5, cy+y*sy*.5, 6, math.degrees(math.atan2(y*sy, x*sx))+90 if x > 0 else math.degrees(math.atan2(-y*sy, -x*sx))+90, B) + node(cx+x*sx, cy+y*sy, t)
    return o + node(cx, cy, "morning pages", True)

def drawer(x, y, w, h, title, side=1):
    """The map drawer: the pages one step from this one, in order, and a way to find any other."""
    o = rect(x, y, w, h, S) + text(x+24, y+50, title, 28, K, 700)
    o += text(x+24, y+96, "find or make a page", 15, L) + line(x+24, y+108, x+w-24, y+108, 4)
    yy = y + 140
    for head, rows in (("links here", ["index", "letters to m.", "spring list"]), ("leads to", ["garden", "gear curves", "recipes"]), ("been", ["gear curves", "index"])):
        if yy + 180 > y + h and head == "been": break
        o += text(x+24, yy, head, 13, L); yy += 12
        for t in rows: o += tri(x+32, yy+26, 7, 90 if head != "links here" else -90, B) + text(x+52, yy+32, t, 20) + line(x+24, yy+52, x+w-24, yy+52, 1); yy += 52
        yy += 36
    if yy + 70 < y + h: o += rect(x+24, yy, w-48, 56, "none", K) + text(x+40, yy+34, "whole map", 15, K, 500) + tri(x+w-48, yy+28, 8, 90)
    return o

# ---------------------------------------------------------------- 1. the rail
def rail(W, H, state="rest"):
    c = 112; top = 28; bot = H - 32; right = W - 24
    o = "" if state == "blank" else writing(c+44, 110, right-c-88, int((bot-150)/41), sel=(8, 1, 4) if state == "blade" else None, maxw=760)
    o += app(c/2, top+52) + piv(c/2, top+104+34); y = top + 104 + 68
    o += line(0, y, c, y, 2)
    for a, fa, b, fb in PAIRS:
        o += key(0, y, 56, 56, a, a == "write", fa) + key(56, y, 56, 56, b, False, fb); y += 56
    o += line(0, y, c, y, 2); y += 4; at = {}
    for s in STATIONS:
        at[s] = y; o += key(0, y, c, 52, s, state == "drawer" and s == "map"); y += 52
    o += line(right, top, right, bot, 2) + line(c, top, right, top, 2) + line(c, bot, right, bot, 2)
    o += text(c+8, bot+21, "morning pages", 13, L) + text(right, bot+21, "saved   3 of 5", 13, L, 400, "end")
    if state == "drawer":
        dw = 336
        o += drawer(c, top, dw, bot-top, "map") + line(c, top, c, bot, 2) + line(c+dw, top, c+dw, bot, 4)
        o += circ(c+dw, at["map"]+26, 11) + line(c, at["map"]+26, c+20, at["map"]+26, 4)
    else:
        o += line(c, top, c, bot, 2) + line(c, top+30, c, top+30+(bot-top)*.35, 6)
        o += circ(c, at["page"]+26, 9, K)
    if state == "pull":
        y0 = at["tools"]; o += rect(c, y0, 176, 52*7, S)
        for i, t in enumerate(PAGE_KEYS):
            o += key(c, y0+i*52, 176, 52, t, t == "paper")
            if i: o += line(c, y0+i*52, c+176, y0+i*52, 1)
        o += line(c, y0, c+176, y0, 2) + line(c, y0+364, c+176, y0+364, 2) + line(c+176, y0, c+176, y0+364, 4)
        yp, yq = at["page"]+26, y0+52*PAGE_KEYS.index("paper")+26
        o += f'<path d="M84,{yp} L{c+128},{yp} L{c+128},{yq}" fill="none" stroke="{B}" stroke-width="5"/>' + circ(84, yp, 9, G, B, 4) + circ(c+128, yq, 12, B)
    if state == "blade":
        by = 110+58+38*8+14+24
        o += blade(c, by) + circ(c, by+28, 11)
    return screen(W, H, o)

# ---------------------------------------------------------------- 2. the calipers
def cali(W, H, state="rest"):
    top = 28; st = top + 104; bot = H - 32; l, r = 24, W - 24
    dl = 336 if state == "drawer" else 0; dr = 232 if state == "blade" else 0
    a, b = l + dl, r - dr
    sel = (8, 1, 4) if state == "blade" else None
    o = f'<clipPath id="p{state}{W}"><rect x="{a}" y="{st}" width="{b-a}" height="{bot-st}"/></clipPath><g clip-path="url(#p{state}{W})">' + writing(a+44, st+82, (r-l)-88 if state == "drawer" else b-a-88, int((bot-st-150)/41), sel=sel, maxw=900) + "</g>"
    o += app(l+52, top+52) + piv(l+140, top+52)
    x = l + 190
    for p, fp, q, fq in PAIRS:
        o += key(x, top+24, 56, 56, p, p == "write", fp) + key(x+56, top+24, 56, 56, q, False, fq); x += 124
    o += text(r, top+58, "morning pages", 15, L, 400, "end")
    o += line(l, st, r, st, 2) + line(l, bot, r, bot, 2)
    if dl: o += drawer(l, st, dl, bot-st, "where")
    if dr:
        o += rect(b, st, dr, bot-st, S) + text(b+24, st+50, "what", 28, K, 700); yy = st+76
        for i, t in enumerate(["bold", "italic", "underline", "strike", "ink", "highlight", "heading", "list", "quote", "indent", "link", "copy", "cut", "delete", "more"]):
            if (yy + 52) > bot: break
            o += key(b+10, yy, dr-20, 52, t, i == 0); yy += 52
    mid = (st + bot) / 2
    o += line(a, st, a, bot, 8) + line(b, st, b, bot, 8)
    o += circ(a, mid, 13, R if dl else K) + circ(b, mid, 13, R if dr else K)
    o += line(l, mid, a, mid, 1.2) + line(b, mid, r, mid, 1.2)
    return screen(W, H, o)

# ---------------------------------------------------------------- 3. the compass
def comp(W, H, state="rest"):
    top = 28; bot = H - 32; sb = bot - 112; l, r = 24, W - 24
    cx, cy = l, bot
    o = writing(l+44, top+82, r-l-88, int((sb-top-120)/41), sel=(8, 1, 4) if state == "blade" else None, maxw=900)
    o += line(l, top, r, top, 2) + line(l, top, l, sb, 2) + line(r, top, r, sb, 2) + line(l, sb, r, sb, 2)
    x = l + 230
    for p, fp, q, fq in (PAIRS if state == "rest" else []):
        o += key(x, sb+28, 56, 56, p, p == "write", fp) + key(x+56, sb+28, 56, 56, q, False, fq); x += 124
    def ring(r0, r1, labels, on=None, fill=S):
        q = f'<path d="M{cx},{cy-r1} A{r1},{r1} 0 0 1 {cx+r1},{cy} L{cx+r0},{cy} A{r0},{r0} 0 0 0 {cx},{cy-r0} Z" fill="{fill}" stroke="{K}" stroke-width="2"/>'
        n = len(labels); st = 90 / n
        for i, t in enumerate(labels):
            a0, a1 = math.radians(90 - i*st), math.radians(90 - (i+1)*st); am = (a0 + a1) / 2; rm = (r0 + r1) / 2
            P = lambda rr, a: (cx + rr*math.cos(a), cy - rr*math.sin(a))
            if t == on:
                a_, b_, c_, d_ = P(r0, a0), P(r1, a0), P(r1, a1), P(r0, a1)
                q += f'<path d="M{a_[0]},{a_[1]} L{b_[0]},{b_[1]} A{r1},{r1} 0 0 1 {c_[0]},{c_[1]} L{d_[0]},{d_[1]} A{r0},{r0} 0 0 0 {a_[0]},{a_[1]} Z" fill="{R}"/>'
            (u, v), (s, w_) = P(r0, a1), P(r1, a1)
            if i < n-1: q += line(u, v, s, w_, 1)
            q += text(*P(rm - (5 if False else 0), am), t, 13, G if t == on else K, 500, "middle", rot=90 - math.degrees(am))
        return q
    if state != "rest":
        lab = ["b", "i", "u", "ink", "mark", "head", "list", "link", "copy", "more"] if state == "blade" else ["new", "find", "pinned", "recent", "links", "history"]
        o += ring(224, 288, lab, "b" if state == "blade" else "recent") + ring(150, 214, STATIONS, "text" if state == "blade" else "map")
        a = math.radians(48 if state == "drawer" else 84); o += line(cx, cy, cx + 312*math.cos(a), cy - 312*math.sin(a), 4) + circ(cx + 312*math.cos(a), cy - 312*math.sin(a), 13)
        if state == "drawer": o += drawer(l+320, top+300, 400, 660, "recent") + rect(l+320, top+300, 400, 660, "none", K, 2)
    else: o += circ(l+196, sb+56, 11, K)
    if state != "rest": o += rect(cx+1, cy-112, 112, 112, G)
    o += app(l+54, sb+56) + (piv(l+140, sb+56) if state == "rest" else "")
    return screen(W, H, o)

def render(name, o, W, H):
    svg = f'<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{H}" viewBox="0 0 {W} {H}" font-family="Jost">{o}</svg>'
    font = base64.b64encode((ROOT / "hone/src/main/assets/fonts/Jost.ttf").read_bytes()).decode()
    html = f'<meta charset="utf-8"><style>@font-face{{font-family:Jost;font-weight:100 900;src:url(data:font/ttf;base64,{font})}}body{{margin:0}}svg{{display:block}}</style>{svg}'
    with tempfile.TemporaryDirectory() as t:
        p = pathlib.Path(t) / "a.html"; p.write_text(html)
        subprocess.run(["chromium", "--headless", "--disable-gpu", "--hide-scrollbars", f"--user-data-dir={t}/p", f"--window-size={int(W)},{int(H)}", f"--screenshot={HERE / (name + '.png')}", p.as_uri()], check=True, capture_output=True)

def sheet(name, title, sub, fn, caps):
    sc = .5; ph, pw = 1333*sc, 800*sc; W = 40 + 3*(pw+36) + ph + 40; H = 130 + ph + 70
    o = rect(0, 0, W, H, "#ffffff") + text(40, 58, title, 40, K, 700) + text(40, 92, sub, 19, L)
    x = 40
    for st, cap in zip(("rest", "blade", "drawer"), caps):
        o += f'<g transform="translate({x},120) scale({sc})">' + fn(800, 1333, st) + "</g>" + text(x, 120+ph+28, cap, 16, K, 500); x += pw + 36
    o += f'<g transform="translate({x},120) scale({sc})">' + fn(1333, 800, "rest") + "</g>" + text(x, 120+pw+28, "sideways, at rest", 16, K, 500)
    for i, (f, c, t) in enumerate(caps[3]): o += (circ(x+8, 600+i*34, 7, c) if f == "c" else rect(x, 593+i*34, 16, 14 if f == "r" else 5, c)) + text(x+30, 606+i*34, t, 16)
    render(name, o, W, H)

sheet("1-rail", "1. the rail", "one track beside the page. a carriage rides it; drawers and the style blade are bolted to the carriage.", rail,
      ("at rest", "words selected: the blade slides to their line", "map, pulled out of the rail",
       [("c", K, "the carriage: drag it along the rail, or press a name"), ("c", R, "the same, while it holds something out"), ("r", K, "the heavy part of the rail is the part of the document in view")]))
sheet("2-calipers", "2. the calipers", "the page is held between two bars, like the apparatus's own legs. pull one in to see what is behind it.", cali,
      ("at rest", "right bar pulled: what to do with the words", "left bar pulled: where to go",
       [("c", K, "each bar has one handle: left is where, right is what"), ("c", R, "a bar that is pulled out"), ("r", K, "the page slides or narrows between them")]))
sheet("3-compass", "3. the compass", "rings swing out of the corner where the apparatus is kept. turn a ring to bring its keys to the thumb.", comp,
      ("at rest", "words selected: the outer ring holds styles", "map: a list opens beside the rings",
       [("c", K, "the arm: pull it to swing the rings out"), ("c", R, "the arm on the current key"), ("r", K, "lists and typing still need an ordinary sheet")]))

def moves():
    """The rail's one stroke, and the rail for either hand."""
    global MIRROR
    sc, W, H = .5, 1330, 860
    o = rect(0, 0, W, H, "#ffffff") + text(40, 58, "1. the rail, moving", 40, K, 700)
    o += text(40, 92, "one stroke: touch a name, pull it out, slide to a key, let go. slow or quick, the same stroke does the same thing.", 19, L)
    x = 40
    for st, m, cap in (("pull", False, "right-handed: page, pulled, slid to paper"), ("pull", True, "left-handed: the same, mirrored"), ("blade", True, "left-handed, words selected")):
        MIRROR = m; g = rail(800, 1333, st); MIRROR = False
        inner = f'<g transform="translate(800,0) scale(-1,1)">{g}</g>' if m else g
        o += f'<g transform="translate({x},120) scale({sc})">{inner}</g>' + text(x, 815, cap, 16, K, 500); x += 430
    return o, W, H

render("1-rail-moves", *moves())

# ---------------------------------------------------------------- drafting, the map, phone, desktop
def draft(W, H):
    """Drafting: construction lines are dashed and grey, ink is black."""
    c = 112
    o = rail(W, H, "blank"); g = ""
    cx, cy, r = 400, 520, 150
    g += line(c, cy, W-24, cy, 1.4, L, "7 5") + circ(cx, cy, r, "none", L, 1.4).replace("/>", ' stroke-dasharray="7 5"/>') + circ(cx+r, cy, 90, "none", L, 1.4).replace("/>", ' stroke-dasharray="7 5"/>')
    pts = []
    for i in range(241):
        t = i/240*2*math.pi; pts.append((cx+r*math.cos(t)+90*math.cos(-2*t), cy+r*math.sin(t)+90*math.sin(-2*t)))
    g += '<path d="M' + " L".join(f"{a:.1f},{b:.1f}" for a, b in pts[:170]) + f'" fill="none" stroke="{K}" stroke-width="2.6"/>'
    g += '<path d="M' + " L".join(f"{a:.1f},{b:.1f}" for a, b in pts[169:]) + f'" fill="none" stroke="{L}" stroke-width="1.4" stroke-dasharray="7 5"/>'
    for a, b, q, w_ in ((cx, cy, cx+r, cy), (cx+r, cy, cx+r+90, cy)): g += circ(a, b, 7) + tri(q-12 if q == cx+r else q-10, w_, 10, 90)
    y = 790
    n = [("radius", "2.6 cm"), ("round", "16.0 cm"), ("centre", "on the line")]
    g += rect(c, y, 640, 56, S) + line(c, y, c+640, y, 4) + line(c, y+56, c+640, y+56) + circ(c, y+28, 11)
    x = c + 24
    for a, b in n: g += text(x, y+22, a, 12, L) + text(x, y+43, b, 15, K, 500); x += 96
    for t in ("keep", "ink it", "match", "fold up"): g += rect(x, y+2, 1, 53, L) + text(x+14, y+34, t, 15, K, 500); x += 82
    g += circ(cx, cy, r, "none", R, 3)
    return screen(W, H, "").replace("</rect>", "") + o + g

def map_page(W, H):
    c = 112; o = rail(W, H, "blank") + rect(c+1, 29, W-24-c-2, H-32-30, S)
    return o + text(c+24, 78, "map", 28, K, 700) + text(c+24, 108, "press a page to walk to it. hold two fingers apart to see more.", 15, L) + web(c+262, H*.47, 185, 150) + text(c+24, H-60, "loose pages, linked from nowhere: 2", 15, B, 500)

def phone(state):
    W, H = 360, 780; bot = H-24; ks = bot-116; o = writing(28, 92, 304, 12 if state == "rest" else 7, maxw=300)
    o += line(12, 28, W-12, 28) + line(12, 28, 12, ks-4) + line(W-12, 28, W-12, ks-4) + line(0, ks-4, W, ks-4, 2)
    o += app(40, ks+32).replace('width="100" height="100"', 'width="72" height="72"').replace('x="-10"', 'x="4"').replace(f'y="{ks-18}"', f'y="{ks-4}"') + piv(100, ks+30)
    x = 136
    keys = [("write", f_write, 1), ("draw", f_draw, 0), ("erase", f_erase, 0), ("undo", f_undo, 0)]
    for t, f, on in keys: o += key(x, ks, 56, 56, t, bool(on), f); x += 56
    yb = ks + 64; o += line(0, yb, W, yb)
    for i, t in enumerate(STATIONS): o += text(i*51.4+25.7, yb+34, t, 13, K, 500, "middle")
    if state == "pull":
        o += rect(0, yb-240, W, 240, S) + line(0, yb-240, W, yb-240, 4) + text(16, yb-204, "map", 20, K, 700) + circ(4*51.4+25.7, yb-240, 10)
        for i, t in enumerate(["here", "back", "find", "new", "index", "whole", "loose"]): o += rect(i*51.4, yb-56, 51.4, 56, R if t == "find" else "none") + text(i*51.4+25.7, yb-22, t, 13, G if t == "find" else K, 500, "middle")
        o += f'<path d="M{4*51.4+25.7},{yb+28} V{yb-28} H{2*51.4+25.7}" fill="none" stroke="{B}" stroke-width="4"/>' + circ(4*51.4+25.7, yb+28, 7, G, B, 3) + circ(2*51.4+25.7, yb-28, 9, B)
    return screen(W, H, o)

def desktop(W, H):
    c = 112; mw = 470; o = writing(c+60, 96, W-mw-c-120, 18, maxw=720)
    o += rect(0, 0, W, 28, G) + text(W/2, 19, "hone   morning pages", 13, L, 400, "middle")
    o += app(c/2, 80) + piv(c/2, 166); y = 200
    for a, fa, b, fb in PAIRS: o += key(0, y, 56, 56, a, a == "write", fa) + key(56, y, 56, 56, b, False, fb); y += 56
    y += 4
    for i, s_ in enumerate(STATIONS): o += key(0, y, c, 48, s_, s_ == "map") + text(c-12, y+29, str(i+1), 13, G if s_ == "map" else L, 400, "end"); y += 48
    o += line(c, 28, c, H, 2) + line(0, 28, W, 28, 2) + rect(W-mw, 29, mw, H-29, S) + line(W-mw, 28, W-mw, H, 4) + circ(W-mw, H*.47, 11)
    o += text(W-mw+24, 78, "map", 28, K, 700) + web(W-mw+186, H*.47, 122, 118)
    return rect(0, 0, W, H, G) + o + rect(0, 0, W, H, "none", L, 3)

def more():
    sc = .5; o = text(40, 58, "drafting, the map, and other screens", 40, K, 700) + text(40, 92, "the same rail, the same strokes. grey dashes are construction, black is ink.", 19, L)
    def put(x, y, g, cap, h, s_=sc): return f'<g transform="translate({x},{y}) scale({s_})">{g}</g>' + text(x, y+h*s_+28, cap, 16, K, 500)
    o += put(40, 120, draft(800, 1333), "drafting: a circle touched with a finger tells its size", 1333)
    o += put(476, 120, map_page(800, 1333), "the map: this page in the middle", 1333)
    o += put(912, 120, desktop(1600, 900), "desktop: the map stays open beside the page. 5 then 3 is map, find", 900, .52)
    o += put(1780, 120, phone("rest"), "phone: the rail lies along the bottom", 780, .8)
    o += put(2100, 120, phone("pull"), "map, pulled up, slid to find", 780, .8)
    return rect(0, 0, 2440, 860, "#ffffff") + o, 2440, 860

render("4-drafting-map-screens", *more())
