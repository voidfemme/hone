-- The panel, in the manner of Hone's own screen: names on a rail that never move, and a drawer beside them.
local F, Y, T = require('hone.files'), require('hone.sync'), require('hone.theme')
local H = require('hone')
local M = {}
local ns = vim.api.nvim_create_namespace('hone')
local NAMES = { 'sync', 'pages', 'history', 'themes', 'palettes', 'settings' }
local RAIL, WIDTH, ROOM = 12, 74, 57
local S = H.state
local at, buf, win, keys, chosen, all = 'sync', nil, nil, {}, nil, {}

local wide = vim.fn.strdisplaywidth
---`s` in exactly `n` cells.
local function fit(s, n)
  s = s:gsub('%c', ' ')
  if wide(s) <= n then return s .. (' '):rep(n - wide(s)) end
  while wide(s) > n - 1 do s = vim.fn.strcharpart(s, 0, vim.fn.strchars(s) - 1) end
  return s .. '…' .. (' '):rep(n - 1 - wide(s))
end
---`s` in lines of `n` cells.
local function fold(s, n)
  local out, line = {}, ''
  for w in s:gmatch('%S+') do
    if line ~= '' and wide(line) + 1 + wide(w) > n then out[#out + 1] = line; line = w else line = line == '' and w or line .. ' ' .. w end
  end
  return line == '' and #out > 0 and out or vim.list_extend(out, { line })
end

---The drawer being made: rows of { text, colour, key }.
local rows
local function row(...) rows[#rows + 1] = { ... } end
local function gap() row() end
local function text(s, hl) for _, l in ipairs(fold(s, ROOM)) do row({ l, hl or 'HoneDrawer' }) end end
local function rule() row({ ('━'):rep(ROOM), 'HoneDrawer' }) end
local function heading(s) gap(); rule(); row({ s, 'HoneBold' }); gap() end
---A flat block. `on`: it is what is chosen now.
local function key(name, act, on, letter) return { ' ' .. (letter and letter .. ' ' or '') .. name .. ' ', on and 'HoneOn' or 'HoneSwitch', act, name } end
local function space(n) return { (' '):rep(n or 1), 'HoneDrawer' } end
---Two or more choices in a block, the one that holds filled.
local function choice(name, list, now, set)
  local r = { { fit(name, 34), 'HoneDrawer' } }
  for _, c in ipairs(list) do r[#r + 1] = { ' ' .. c[1] .. ' ', c[2] == now and 'HoneOn' or 'HoneSwitch', function() set(c[2]) end, name .. ': ' .. c[1] } end
  row(unpack(r))
end

local function edit(page)
  local w = vim.tbl_filter(function(x) return vim.api.nvim_win_get_config(x).relative == '' and x ~= win end, vim.api.nvim_tabpage_list_wins(0))[1]
  if w then vim.api.nvim_set_current_win(w) else vim.cmd('topleft vsplit') end
  vim.cmd.edit(vim.fn.fnameescape(S.wiki.dir .. page))
end

local SAYS = {
  send = { '~', 'changed' }, new = { '+', 'new' }, move_there = { '→', 'renamed' }, get = { '~', 'changed' }, born = { '+', 'new' }, ink = { '~', 'a drawing changed' },
  move_here = { '→', 'renamed' }, join = { '=', 'changed on both: joined word by word' }, gone_here = { '−', 'you deleted it here' }, gone_there = { '−', 'deleted on the tablet' },
}
local function name(p) return p:sub(-#S.wiki.ext) == S.wiki.ext and p:sub(1, -#S.wiki.ext - 1) or p end
local function pages(list, most)
  for i, x in ipairs(list) do
    if i > most and #list > most + 1 then row({ (' and %d more'):format(#list - most), 'HoneMuted', function() at = 'pages'; M.draw() end, 'all pages' }); break end
    local s = SAYS[x.does]
    row({ ' ' .. s[1] .. ' ', 'HoneBold' }, { fit(name(x.page), 26), 'HoneBold', function() edit(x.from and x.does == 'move_here' and x.from or x.page) end, x.page }, space(), { fit(x.from and 'was ' .. name(x.from) or x.again and 'kept: deleted on the other side' or s[2], 26), 'HoneMuted' })
  end
end

-- ---------- choosing between two ----------

local PICKS = { { 'tablet', 'here' }, { 'computer', 'there' }, { 'both', 'both' } }
local function clash(page, c)
  row({ ' ! ', 'HoneRed' }, { name(page), 'HoneBold', function() edit(page) end, page }); gap()
  local n = 0
  for i, p in ipairs(c.parts) do
    if not p.text then
      n = n + 1; local k = n
      local before = c.parts[i - 1] and c.parts[i - 1].text or ''; local after = c.parts[i + 1] and c.parts[i + 1].text or ''
      local function near(s, last) local w = vim.split(vim.trim(s:gsub('%s+', ' ')), ' '); return table.concat(last and vim.list_slice(w, math.max(1, #w - 6)) or vim.list_slice(w, 1, 6), ' ') end
      for _, l in ipairs(fold('… ' .. near(before, true) .. ' ▁▁▁ ' .. near(after) .. ' …', ROOM - 3)) do row(space(3), { l, 'HoneMuted' }) end
      local function side(who, s, pick)
        local on = c.picks[k] == pick
        local ls = fold(vim.trim(s) == '' and '(nothing)' or s, ROOM - 16)
        for j, l in ipairs(ls) do
          local act = function() c.picks[k] = pick; c.ready = vim.tbl_count(c.picks) == c.count; M.draw() end
          row(space(3), { fit(j == 1 and (on and '● ' or '○ ') .. who or '', 11), on and 'HoneOn' or 'HoneSwitch', j == 1 and act or nil, ('%s %d: %s'):format(name(page), k, who) }, space(), { l, on and 'HoneBold' or 'HoneDrawer' })
        end
      end
      side('tablet', p.tablet, 'here'); side('computer', p.computer, 'there')
      side('both', vim.trim(p.tablet) .. ' ' .. vim.trim(p.computer), 'both'); gap()
    end
  end
  c.count = n
end

-- ---------- the drawers ----------

local D = {}
function D.sync()
  if S.pairing then
    if S.pairing.digits then
      text(('Does %s show the same number?'):format(S.pairing.device)); gap()
      row(space(2), { '  ' .. S.pairing.digits:sub(1, 3) .. ' ' .. S.pairing.digits:sub(4) .. '  ', 'HoneAlert' }); gap()
      text('Answer on the tablet.', 'HoneMuted')
    else text(S.pairing.what .. ' …') end
    gap(); row(key('stop', function() S.pairing.off = true; text('…'); M.draw() end)); return
  end
  if not H.paired() then
    text('No tablet yet. On the tablet, in Hone: settings, machine, turn on “sync with a wiki” and press “pair a computer”.'); gap()
    row(key('pair', function() H.pair() end, true, 'p'), space(2), key('type its address', function() vim.ui.input({ prompt = "The tablet's address: " }, function(a) if a then H.pair(a) end end) end, false, 'a'))
    if S.said then gap(); text(S.said, S.bad and 'HoneRed' or 'HoneMuted') end
    return
  end
  row({ S.device or 'tablet', 'HoneDrawer' }, space(), { S.online and '●' or '○', 'HoneRed' },
    { (S.online and ' connected' or S.connecting and ' connecting …' or ' not connected') .. (S.last and S.last.when and ' · last sync ' .. os.date(os.date('%F', S.last.when) == os.date('%F') and '%H:%M' or '%d %b %H:%M', S.last.when) or ''), 'HoneMuted' })
  if not S.online and S.why then text(S.why, 'HoneMuted') end
  gap()
  local busy = S.step and ('syncing %d of %d'):format(S.step[1], S.step[2]) or S.busy
  if busy then row({ ' ' .. busy .. ' … ', 'HoneSwitch' })
  elseif S.online then row(key('sync', function() H.sync() end, true, 's'), space(2), key('look again', function() H.look() end, false, 'r'), space(2), key('undo last', function() H.undo() end, false, 'u'))
  else row(key('connect', function() H.attach() end, true, 'c'), space(2), key('undo last', function() H.undo() end, false, 'u')) end
  if S.said and not busy then gap(); text(S.said, S.bad and 'HoneRed' or 'HoneDrawer') end
  if S.changed and not busy then gap(); text('Something was changed on the tablet since: look again.', 'HoneMuted') end
  if not S.plan then return end
  local p = Y.parts(S.plan)
  local open = vim.tbl_filter(function(x) return S.clashes[x.page] end, p.both); local waits = #open > 0
  if waits then
    heading('the same words changed on both')
    for _, x in ipairs(open) do clash(x.page, S.clashes[x.page]) end
    local ok = vim.iter(open):any(function(x) return S.clashes[x.page].ready end)
    row(key('these', function() if ok then H.sync() else vim.notify('Hone: choose for all of one page first') end end, ok, 's'), space(2), { ok and 'syncs with what you chose' or 'choose first; the page waits until you do', 'HoneMuted' })
  end
  local joins = vim.tbl_filter(function(x) return not S.clashes[x.page] end, p.both)
  if #p.gone > 0 then
    heading('deleted on one side')
    for _, x in ipairs(p.gone) do
      local function yes(v) return function() if S.yes[x.page] == v then S.yes[x.page] = nil else S.yes[x.page] = v end; M.draw() end end
      row({ ' − ', 'HoneBold' }, { fit(name(x.page), 18), 'HoneBold' }, space(), { fit(x.does == 'gone_here' and 'here' or 'on the tablet', 13), 'HoneMuted' }, space(),
        key('delete', yes(true), S.yes[x.page] == true), space(), key('bring back', yes('back'), S.yes[x.page] == 'back'))
    end
    gap(); text('Nothing is deleted on the other side until you say so here and sync. It can be brought back afterwards too.', 'HoneMuted')
  end
  if #p.to > 0 then heading('to the tablet'); pages(p.to, 12) end
  if #p.from > 0 then heading('from the tablet'); pages(p.from, 12) end
  if #joins > 0 then heading('changed on both'); pages(joins, 12) end
  if #p.odd > 0 then heading("can't be synced"); for _, x in ipairs(p.odd) do row({ ' ? ', 'HoneRed' }, { fit(name(x.page), 26), 'HoneBold', function() edit(x.page) end, x.page }, space(), { x.why, 'HoneMuted' }) end end
  heading('the same on both'); row({ (' %d'):format(p.same), 'HoneBold' }, { p.same == 1 and ' page' or ' pages', 'HoneMuted' }, #p.left > 0 and { (' · %d left out'):format(#p.left), 'HoneMuted' } or nil)
end

function D.pages()
  if not S.plan then text(H.paired() and 'The pages show once the tablet has been connected.' or 'No tablet yet.'); return end
  text('Return opens a page. A page that is left out stays as it is on both.', 'HoneMuted'); gap()
  local folder
  for _, x in ipairs(S.plan) do
    local f = x.page:match('^(.*/)') or ''
    if f ~= folder then
      folder = f
      if f ~= '' then gap(); row({ fit(f, 40), 'HoneBold' }, space(), key(S.skip(f) and 'take in' or 'leave out', function() H.leave(f, not S.skip(f)) end, S.skip(f))) end
    end
    local s = SAYS[x.does]
    row({ s and ' ' .. s[1] .. ' ' or x.does == 'left' and ' · ' or '   ', 'HoneBold' }, { fit(name(x.page):sub(#f + 1), 36), x.does == 'left' and 'HoneMuted' or 'HoneDrawer', function() edit(x.page) end, x.page }, space(),
      x.does == 'left' and x.by == 'the tablet' and { 'left out there', 'HoneMuted' } or S.skip(f) and { '', 'HoneMuted' } or key(x.does == 'left' and 'take in' or 'leave out', function() H.leave(x.page, x.does ~= 'left') end, x.does == 'left'))
  end
end

local opened = {}
function D.history()
  local h = F.history(S.wiki)
  if #h == 0 then text('Every sync that changes something is kept here, to go back to.'); return end
  text('Undoing puts pages here back as they were; the next sync takes that to the tablet.', 'HoneMuted'); gap()
  for i, x in ipairs(h) do
    row({ opened[x.dir] and '▼ ' or '▶ ', 'HoneBold' }, { fit(os.date('%d %b %H:%M', x.when) .. (x.what == 'undo' and '  undone' or ''), 24), 'HoneBold', function() opened[x.dir] = not opened[x.dir]; M.draw() end, 'sync ' .. i }, { fit(#x.files == 1 and '1 page' or #x.files .. ' pages', 14), 'HoneMuted' },
      key('undo', function() H.undo(x) end))
    if opened[x.dir] then
      for _, f in ipairs(x.files) do
        row(space(3), { fit(name(f.page), 26), 'HoneDrawer', function()
          if not f.was then return edit(f.page) end
          edit(f.page); vim.cmd('diffthis'); vim.cmd('leftabove vsplit ' .. vim.fn.fnameescape(x.dir .. '/' .. f.page)); vim.bo.modifiable = false; vim.bo.readonly = true; vim.cmd('diffthis')
        end, 'compare ' .. f.page }, space(), { fit(f.kind, 16), 'HoneMuted' }, space(), f.kind:find('^renamed') and { '', 'HoneMuted' } or key('undo', function() H.undo(x, f.page) end))
      end
    end
  end
end

function D.themes()
  choice("wear the tablet's colours", { { 'off', false }, { 'on', true } }, H.on('follow_theme'), function(v) H.switch('follow_theme', v) end); gap()
  choice('fit my code colours to them', { { 'off', false }, { 'on', true } }, H.on('fit_code_colours'), function(v) H.switch('fit_code_colours', v) end)
  if S.theme then gap(); row({ 'on the tablet now: ', 'HoneMuted' }, { S.theme.name, 'HoneBold' }, space(2), key('keep it here', function()
    local n = 'Hone/themes/' .. (S.theme.name == 'yours' and 'mine' or S.theme.name) .. '.txt'; F.put(S.wiki, n, S.theme.conf); M.draw()
  end)) end
  heading('in Hone/themes/')
  local list = vim.fn.sort(vim.tbl_keys(Y.themes(S.wiki)))
  if #list == 0 then text('None yet. :Hone import takes one in; it is a text file with a colour a line.', 'HoneMuted') end
  for _, n in ipairs(list) do
    local c = T.of(Y.themes(S.wiki)[n]); local r = { { fit(n, 26), 'HoneBold', function() edit('Hone/themes/' .. n .. '.txt') end, 'theme ' .. n }, space() }
    for _, k in ipairs({ 'page', 'surface', 'ink', 'accent', 'link', 'selection', 'labels' }) do r[#r + 1] = { '███', M.paint(c[k]) } end
    row(unpack(r))
  end
  gap(); text('A sync takes these to the tablet. Choose one there, under settings, theme.', 'HoneMuted')
end

function D.palettes()
  text('Hone/palettes.txt, the same on both after a sync. A line “= name” begins a palette; under it a colour a line, with a name if you like.', 'HoneMuted'); gap()
  row(key('edit', function() edit('Hone/palettes.txt') end, false, 'e')); gap()
  for l in Y.palettes(S.wiki):gmatch('[^\n]+') do
    local n = l:match('^= (.*)'); local c, more = l:match('^(#%x+)%s*(.*)')
    if n then gap(); row({ n, 'HoneBold' }) elseif c then row({ ' ███ ', M.paint(c) }, { c .. '  ', 'HoneMuted' }, { more, 'HoneDrawer' }) end
  end
end

function D.settings()
  row({ 'wiki      ', 'HoneMuted' }, { vim.fn.fnamemodify(S.wiki.dir, ':~'), 'HoneDrawer' }); row({ 'written in ', 'HoneMuted' }, { S.wiki.syntax == 'markdown' and 'Markdown' or "vimwiki's own signs", 'HoneDrawer' })
  row({ 'my colour ', 'HoneMuted' }, { H.options.colour == '' and "the page's ink" or H.options.colour, 'HoneDrawer' })
  if S.at then row({ 'tablet    ', 'HoneMuted' }, { ('%s, %s:%d'):format(S.device or '', S.at.address, S.at.port), 'HoneDrawer' }) end
  gap(); local out = vim.list_extend(vim.list_extend({}, H.options.skip), S.set.skip or {})
  row({ 'left out  ', 'HoneMuted' }, { #out == 0 and 'nothing' or table.concat(out, ', '), 'HoneDrawer' })
  gap(); if H.paired() then row(key('forget the tablet', function() if vim.fn.confirm('Forget the tablet?', '&Yes\n&No', 2) == 1 then H.forget() end end)) else row(key('pair', function() at = 'sync'; H.pair() end, true, 'p')) end
  gap(); text('More in :help hone', 'HoneMuted')
end

---The group that paints colour `c` on the drawer.
function M.paint(c)
  c = c and c:match('^#%x%x%x%x%x%x'); if not c then return 'HoneDrawer' end
  local g = 'Hone_' .. c:sub(2):lower(); vim.api.nvim_set_hl(0, g, { fg = c, bg = vim.api.nvim_get_hl(0, { name = 'HoneDrawer' }).bg }); return g
end

-- ---------- on the screen ----------

function M.shown() return win ~= nil and vim.api.nvim_win_is_valid(win) and vim.api.nvim_win_get_buf(win) == buf end
function M.draw()
  if not M.shown() then return end
  rows = {}; row(); row({ at, 'HoneBold' }); gap(); D[at]()
  local high = math.max(#rows + 1, vim.api.nvim_win_get_height(win), 5 + #NAMES * 3)
  local rail = {}
  rail[2] = { { '   █ ', 'HoneRail' }, { '●', 'HoneRailRed' }, { ' █', 'HoneRail' } }
  rail[3] = { { '   █ ▼ █', 'HoneRail' } }
  rail[5] = { { ('━'):rep(RAIL), 'HoneRail' } }
  for i, n in ipairs(NAMES) do
    local y, go = 4 + i * 3, function() at = n; M.draw(); vim.api.nvim_win_set_cursor(win, { 2, 0 }) end
    local hl = n == at and 'HoneOn' or 'HoneRail'
    rail[y - 1] = { { (' '):rep(RAIL), hl, go } }; rail[y + 1] = { { (' '):rep(RAIL), hl, go } }
    rail[y] = { { fit(('  %s'):format(n), RAIL), hl, go, n } }
  end
  local lines, marks = {}, {}; keys, all = {}, {}
  for y = 1, high do
    local s, col = '', 0
    local function put(p)
      if not p then return end
      marks[#marks + 1] = { y - 1, #s, #s + #p[1], p[2] }
      if p[3] then local k = { y, #s, #s + #p[1], p[3], p[4] }; keys[#keys + 1] = k; if p[4] then all[#all + 1] = k end end
      s = s .. p[1]; col = col + wide(p[1])
    end
    for _, p in ipairs(rail[y] or {}) do put(p) end
    put({ (' '):rep(RAIL - col), 'HoneRail' }); put({ '┃', 'HoneRail' }); put({ '  ', 'HoneDrawer' })
    local r = rows[y] or {}; for i = 1, table.maxn(r) do put(r[i]) end
    put({ (' '):rep(math.max(0, WIDTH - col)), 'HoneDrawer' })
    lines[y] = s
  end
  local v = vim.api.nvim_win_call(win, vim.fn.winsaveview)
  vim.bo[buf].modifiable = true; vim.api.nvim_buf_set_lines(buf, 0, -1, false, lines); vim.bo[buf].modifiable = false
  vim.api.nvim_buf_clear_namespace(buf, ns, 0, -1)
  for _, m in ipairs(marks) do if m[3] > m[2] then vim.api.nvim_buf_set_extmark(buf, ns, m[1], m[2], { end_col = m[3], hl_group = m[4] }) end end
  vim.api.nvim_win_call(win, function() vim.fn.winrestview(v) end)
end

local function press(y, x)
  local best
  for _, k in ipairs(keys) do if k[1] == y and x >= k[2] and x < k[3] then best = k end end
  -- on a row with one thing to do, anywhere on it
  if not best then for _, k in ipairs(keys) do if k[1] == y and k[2] > RAIL + 3 and not best then best = k end end end
  if best then best[4]() end
end
---The key called `n` pressed: for tests, and for keys of your own.
function M.press(n) for _, k in ipairs(all) do if k[5] == n then k[4](); return true end end; error('no key ' .. n .. '; there are: ' .. table.concat(vim.tbl_map(function(k) return k[5] end, all), ', ')) end
function M.lines() return vim.api.nvim_buf_get_lines(buf, 0, -1, false) end
local function jump(by)
  local c = vim.api.nvim_win_get_cursor(win); local n = 0
  local list = vim.tbl_filter(function(k) return k[2] > RAIL end, all); if #list == 0 then return end
  for i, k in ipairs(list) do if k[1] < c[1] or k[1] == c[1] and k[2] <= c[2] then n = i end end
  if by < 0 and n > 0 and (list[n][1] ~= c[1] or list[n][2] ~= c[2]) then n = n + 1 end
  n = (n + by - 1) % #list + 1; vim.api.nvim_win_set_cursor(win, { list[n][1], list[n][2] })
end

function M.close()
  if not M.shown() then return end
  if #vim.api.nvim_list_wins() > 1 then vim.api.nvim_win_close(win, true) else vim.wo[win].winfixbuf = false; vim.cmd('enew') end
  win = nil
end
function M.open(what)
  if not H.ready() then return end
  at = what or at
  if M.shown() then vim.api.nvim_set_current_win(win); return M.draw() end
  T.dress(T.of(S.theme and S.theme.conf))
  if vim.o.columns < WIDTH + 50 then vim.cmd('tab split') else vim.cmd('botright vsplit') end
  win = vim.api.nvim_get_current_win()
  if not (buf and vim.api.nvim_buf_is_valid(buf)) then
    buf = vim.api.nvim_create_buf(false, true); vim.api.nvim_buf_set_name(buf, 'Hone')
    vim.bo[buf].filetype = 'hone'; vim.bo[buf].bufhidden = 'hide'
    local function map(l, f, d) vim.keymap.set('n', l, f, { buffer = buf, nowait = true, silent = true, desc = d }) end
    local function here() local c = vim.api.nvim_win_get_cursor(win); press(c[1], c[2]) end
    map('<CR>', here, 'press the key under the cursor')
    map('<LeftRelease>', function() local m = vim.fn.getmousepos(); if m.winid == win then press(m.line, m.column - 1) end end, 'press')
    map('<Tab>', function() jump(1) end, 'the next key'); map('<S-Tab>', function() jump(-1) end, 'the key before')
    map('q', M.close, 'close')
    for i, n in ipairs(NAMES) do map(tostring(i), function() at = n; M.draw() end, n) end
    -- the letters that stand on the keys
    for l, n in pairs({ s = { 'sync', 'these' }, r = { 'look again' }, u = { 'undo last' }, p = { 'pair' }, a = { 'type its address' }, c = { 'connect' }, e = { 'edit' } }) do
      map(l, function() for _, k in ipairs(all) do if k[2] > RAIL and vim.tbl_contains(n, k[5]) then return k[4]() end end end, n[1])
    end
  end
  vim.api.nvim_win_set_buf(win, buf)
  if vim.o.columns >= WIDTH + 50 then vim.api.nvim_win_set_width(win, WIDTH); vim.wo[win].winfixwidth = true end
  for k, v in pairs({ number = false, relativenumber = false, signcolumn = 'no', foldcolumn = '0', wrap = false, cursorline = false, list = false, spell = false, statuscolumn = '', colorcolumn = '', winhighlight = 'Normal:HoneDrawer,NormalNC:HoneDrawer,EndOfBuffer:HoneOff' }) do vim.wo[win][0][k] = v end
  vim.wo[win][0].winfixbuf = true
  M.draw(); if at == 'sync' and H.paired() and not S.busy then if S.online then H.look() else H.attach(true) end end
end
function M.toggle() if M.shown() then M.close() else M.open() end end
return M
