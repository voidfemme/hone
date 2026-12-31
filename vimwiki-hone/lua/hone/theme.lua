-- Neovim in the colours of the tablet's theme, and back.
local H = require('hone.harmony')
local M = {}

function M.parse(text)
  local t = {}
  for line in text:gmatch('[^\n]+') do
    local k, v = line:match('^%s*([%w_-]+)%s*[=:]%s*(.-)%s*$')
    if k and not line:match('^%s*[;]') then t[k] = v end
  end
  return t
end

local function rgba(s)
  local r, g, b, a = s:match('^#(%x%x)(%x%x)(%x%x)(%x?%x?)$')
  return tonumber(r, 16), tonumber(g, 16), tonumber(b, 16), a ~= '' and tonumber(a, 16) / 255 or 1
end

-- a see-through colour as it looks over `under`
local function over(c, under)
  local r, g, b, a = rgba(c)
  local R, G, B = rgba(under)
  local function m(x, y) return math.floor(x * a + y * (1 - a) + 0.5) end
  return ('#%02x%02x%02x'):format(m(r, R), m(g, G), m(b, B))
end

local function lum(c)
  local x = { rgba(c) }
  for i = 1, 3 do
    local v = x[i] / 255
    x[i] = v <= 0.03928 and v / 12.92 or ((v + 0.055) / 1.055) ^ 2.4
  end
  return 0.2126 * x[1] + 0.7152 * x[2] + 0.0722 * x[3]
end
local function contrast(a, b)
  local x, y = lum(a), lum(b)
  return (math.max(x, y) + 0.05) / (math.min(x, y) + 0.05)
end

function M.groups(t)
  local page = over(t.page, '#000000')
  local function on(c) return over(c, page) end
  -- Theme.strong: a see-through accent is strengthened with the words' colour
  local _, _, _, aa = rgba(t.accent)
  local red = t.accent:sub(1, 7)
  if aa < 1 then red = over(t.text:sub(1, 7) .. (t.mode == 'dark' and '40' or '73'), red) end
  local drawer, text = on(t.surface), on(t.text)
  local on_red = contrast(red, page) >= contrast(red, text) and page or text
  local g = {
    Normal = { fg = on(t.ink), bg = page }, NormalFloat = { fg = text, bg = drawer },
    FloatBorder = { fg = text, bg = page }, WinSeparator = { fg = text, bg = page },
    CursorLine = { bg = drawer }, Visual = { bg = on(t.selection) }, Search = { bg = on(t.selection) },
    LineNr = { fg = on(t.labels) }, Comment = { fg = on(t.labels) }, NonText = { fg = on(t.labels) }, EndOfBuffer = { fg = page },
    StatusLine = { fg = text, bg = drawer }, Title = { fg = text, bold = true }, Todo = { fg = red, bold = true },
    Underlined = { fg = on(t.link), underline = true },
    VimwikiLink = { fg = on(t.link), underline = true }, VimwikiHeaderChar = { fg = on(t.labels) },
    VimwikiListTodo = { fg = red, bold = true }, VimwikiCheckBoxDone = { fg = on(t.labels) }, VimwikiTag = { fg = on(t.labels) },
    HoneDrawer = { fg = text, bg = drawer }, HoneRail = { fg = text, bg = page }, HoneMuted = { fg = over(t.text:sub(1, 7) .. 'a0', drawer), bg = drawer },
    HoneBold = { fg = text, bg = drawer, bold = true }, HoneOn = { fg = on_red, bg = red, bold = true },
    HoneRed = { fg = red, bg = drawer, bold = true }, HoneRailRed = { fg = red, bg = page }, HoneOff = { fg = drawer, bg = drawer },
    HoneBox = { fg = text, bg = page }, HoneAlert = { fg = page, bg = text, bold = true },
    HoneLink = { fg = on(t.link), bg = drawer }, HoneSwitch = { fg = text, bg = over(t.text:sub(1, 7) .. '24', drawer) },
  }
  for i = 1, 6 do g['VimwikiHeader' .. i] = { fg = text, bold = true } end
  return g
end

---What Hone looks like before a tablet has said otherwise.
M.BAUHAUS = [[
mode = light
page = #f3f0e7ff
ink = #141414ff
doodle = #141414ff
surface = #faf8f2ff
text = #141414ff
accent = #d4281cff
labels = #6e6a60ff
selection = #f5c51873
link = #1e4fa3ff]]
---A theme's text as colours; one that is left out is as in the first.
function M.of(conf)
  local t = M.parse(M.BAUHAUS)
  for k, v in pairs(M.parse(conf or '')) do if not t[k] or k == 'mode' or v:match('^#%x%x%x%x%x%x%x?%x?$') then t[k] = v end end
  return t
end

---The panel's own colours: they are the tablet's whether Neovim wears them or not.
function M.dress(t)
  for name, hl in pairs(M.groups(t)) do if name:find('^Hone') then vim.api.nvim_set_hl(0, name, hl) end end
end

local kept, busy
function M.busy() return busy end
function M.worn() return kept ~= nil end
---Tells the rest of Neovim (a status line, say) that the colours are others.
local function tell(name) busy = true; pcall(vim.api.nvim_exec_autocmds, 'ColorScheme', { pattern = name or '', modeline = false }); busy = false end

---Neovim wears theme `t`. `fit`: your code colours are fitted to it; if not, they stay as they are.
function M.wear(t, fit)
  if not kept then
    kept = { all = vim.api.nvim_get_hl(0, {}), name = vim.g.colors_name, bg = vim.o.background, tgc = vim.o.termguicolors }
  end
  vim.cmd('highlight clear')
  vim.o.termguicolors = true
  vim.o.background = t.mode == 'dark' and 'dark' or 'light'
  local own = M.groups(t)
  local nb = kept.all.Normal or {}
  local from = nb.bg or (kept.bg == 'dark' and 0 or 0xffffff)
  local page = H.num(own.Normal.bg)
  local th = { page = page, ink = H.num(own.Normal.fg), keys = { H.num(t.accent), H.num(t.link), H.num(t.selection), H.num(t.doodle) } }
  local cols = {}
  for name, hl in pairs(kept.all) do
    if not own[name] and hl.fg and not (hl.bg and hl.bg ~= from) then cols[#cols + 1] = hl.fg end
  end
  local map = fit ~= false and H.map(cols, from, th) or setmetatable({}, { __index = function(_, c) return c end })
  for name, hl in pairs(kept.all) do
    if not own[name] then
      local n = vim.deepcopy(hl)
      n.ctermfg, n.ctermbg, n.cterm = nil, nil, nil
      if hl.fg then n.fg = map[hl.fg] or th.ink end
      if hl.sp then n.sp = map[hl.sp] or th.ink end
      if hl.bg == from then n.bg = page
      elseif hl.bg then n.bg = over(('#%06x33'):format(hl.bg), own.Normal.bg); n.fg = own.Normal.fg end
      own[name] = n
    end
  end
  for name, hl in pairs(own) do vim.api.nvim_set_hl(0, name, hl) end
  vim.g.colors_name = 'hone'; tell('hone')
end

---Every colour back as it was.
function M.take_off()
  if not kept then return end
  local k = kept; kept = nil
  vim.g.colors_name = nil
  vim.o.background, vim.o.termguicolors = k.bg, k.tgc
  vim.cmd('highlight clear')
  for name in pairs(vim.api.nvim_get_hl(0, {})) do vim.api.nvim_set_hl(0, name, k.all[name] or {}) end
  for name, hl in pairs(k.all) do vim.api.nvim_set_hl(0, name, hl) end
  vim.g.colors_name = k.name
  tell(k.name)
end
---You chose another colour scheme while wearing one of Hone's: that is the one to go back to now.
function M.other() if busy or not kept then return false end; kept = nil; return true end
return M
