-- Your own code colours, fitted to one of Hone's themes: each keeps its hue, near enough, and stays as easy to tell apart.
local M = {}
local function lin(v) v = v / 255; return v <= 0.04045 and v / 12.92 or ((v + 0.055) / 1.055) ^ 2.4 end
local function gam(v) return v <= 0.0031308 and v * 12.92 or 1.055 * v ^ (1 / 2.4) - 0.055 end
local function rgb(n) return math.floor(n / 65536) % 256, math.floor(n / 256) % 256, n % 256 end
function M.num(s) return tonumber(s:sub(2, 7), 16) end

-- OKLCH: lightness, vividness, hue in degrees, as the eye judges them
function M.lch(n)
  local r, g, b = rgb(n); r, g, b = lin(r), lin(g), lin(b)
  local l = (0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b) ^ (1 / 3)
  local m = (0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b) ^ (1 / 3)
  local s = (0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b) ^ (1 / 3)
  local A = 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s
  local B = 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s
  return 0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s, math.sqrt(A * A + B * B), math.deg(math.atan2(B, A)) % 360
end
local function raw(L, C, h)
  local A, B = C * math.cos(math.rad(h)), C * math.sin(math.rad(h))
  local l = (L + 0.3963377774 * A + 0.2158037573 * B) ^ 3
  local m = (L - 0.1055613458 * A - 0.0638541728 * B) ^ 3
  local s = (L - 0.0894841775 * A - 1.2914855480 * B) ^ 3
  return 4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s, -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
    -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s
end
-- a colour a screen can show: less vivid until it fits
function M.rgb(L, C, h)
  L = math.max(0, math.min(1, L))
  local r, g, b
  for _ = 1, 60 do
    r, g, b = raw(L, C, h)
    if math.min(r, g, b) > -0.002 and math.max(r, g, b) < 1.002 then break end
    C = C * 0.95
  end
  local function q(v) return math.floor(255 * gam(math.max(0, math.min(1, v))) + 0.5) end
  return q(r) * 65536 + q(g) * 256 + q(b)
end
local function lum(n) local r, g, b = rgb(n); return 0.2126 * lin(r) + 0.7152 * lin(g) + 0.0722 * lin(b) end
function M.contrast(a, b) local x, y = lum(a), lum(b); return (math.max(x, y) + 0.05) / (math.min(x, y) + 0.05) end
function M.far(a, b)
  local L, C, h = M.lch(a); local l, c, i = M.lch(b)
  local x, y = C * math.cos(math.rad(h)) - c * math.cos(math.rad(i)), C * math.sin(math.rad(h)) - c * math.sin(math.rad(i))
  return math.sqrt((L - l) ^ 2 + x * x + y * y)
end
local function turn(a, b) return (b - a + 180) % 360 - 180 end

-- the lightness that gives hue h the wanted contrast on `page`
local function lit(C, h, want, page)
  local dark = lum(page) < 0.18
  local lo, hi = 0, 1
  for _ = 1, 24 do
    local mid = (lo + hi) / 2
    local enough = M.contrast(M.rgb(mid, C, h), page) >= want and (lum(M.rgb(mid, C, h)) > lum(page)) == dark
    if dark then if enough then hi = mid else lo = mid end else if enough then lo = mid else hi = mid end end
  end
  return dark and hi or lo
end

--- colours: list of numbers (the scheme's text colours), from: its page. t: page, ink, keys (theme colours). Returns old -> new.
function M.map(colours, from, t, opt)
  opt = opt or {}
  local seen, list = {}, {}
  for _, c in ipairs(colours) do if not seen[c] then seen[c] = true; list[#list + 1] = c end end
  table.sort(list)
  local keys, viv = {}, 0
  for _, k in ipairs(t.keys) do local _, C, h = M.lch(k); if C > 0.04 then keys[#keys + 1] = h; viv = math.max(viv, C) end end
  local lo, hi = math.huge, 0
  for _, c in ipairs(list) do local x = math.log(M.contrast(c, from)); lo, hi = math.min(lo, x), math.max(hi, x) end
  local top = math.min(lum(t.page) < 0.18 and 9 or 6.5, M.contrast(t.ink, t.page))
  local low = math.min(opt.min or 4.5, top)
  local out, made = {}, {}
  local ok = {}
  for _, c in ipairs(list) do
    local L, C, h = M.lch(c)
    local f = hi > lo and (math.log(M.contrast(c, from)) - lo) / (hi - lo) or 1
    local want = low * (top / low) ^ f
    if C < 0.03 then -- a grey stays a grey, warm or cool as the theme's own words
      local _, ic, ih = M.lch(t.ink); C, h = ic, ih
    else
      -- half way to the nearest of the theme's hues, never more than 15 degrees
      local best
      for _, k in ipairs(keys) do local d = turn(h, k); if not best or math.abs(d) < math.abs(best) then best = d end end
      if best then h = (h + (best < 0 and -1 or 1) * math.min(math.abs(best) / 2, 15)) % 360 end
      if viv > 0 then C = math.sqrt(C * viv) end
    end
    ok[#ok + 1] = { c = c, C = C, h = h, want = want }
  end
  -- two colours that were easy to tell apart stay so: try other lightnesses, then small turns
  table.sort(ok, function(a, b) return a.want == b.want and a.c < b.c or a.want < b.want end)
  for _, o in ipairs(ok) do
    local best, score
    for _, dh in ipairs({ 0, 8, -8, 16, -16, 24, -24 }) do
      for _, m in ipairs({ 1, 1.15, 0.87, 1.35, 0.74, 1.6 }) do
        local want = math.max(low, math.min(M.contrast(t.ink, t.page), o.want * m))
        local n = M.rgb(lit(o.C, o.h + dh, want * 1.01, t.page), o.C, o.h + dh)
        local near = 1
        for _, p in ipairs(made) do near = math.min(near, M.far(n, p.n) / math.min(opt.gap or 0.06, M.far(o.c, p.c))) end
        local s = math.min(near, 1) - 0.004 * math.abs(dh) - 0.1 * math.abs(math.log(m))
        if near < 1 then s = s - 1 end
        if not score or s > score + 1e-9 then best, score = n, s end
      end
    end
    made[#made + 1] = { c = o.c, n = best }; out[o.c] = best
  end
  return out, made
end
return M
