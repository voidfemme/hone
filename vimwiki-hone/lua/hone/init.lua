-- vimwiki-hone: what it knows, and what its commands do. See :help hone
local F, N, Y, T = require('hone.files'), require('hone.net'), require('hone.sync'), require('hone.theme')
local M = {}

M.options = {
  wiki = 1,                -- which of g:vimwiki_list; or { path = '~/notes/', ext = '.md', syntax = 'markdown' }
  colour = '',             -- of words from vim, on the tablet: one of the theme's (ink, accent, labels, link, doodle) or #rrggbb
  follow_theme = true,     -- Neovim wears the tablet's theme while they are connected
  fit_code_colours = true, -- ... and your code colours are fitted to it
  attach = true,           -- connects by itself when a page of the wiki is opened, once paired
  skip = {},               -- pages and folders that stay out: 'private/', 'accounts.md'
}
---@type table what goes on: at (the tablet), wiki, there, plan, online, busy, step, clashes, yes, pairing, said, theme
local S = { yes = {}, clashes = {}, news = 0, wanted = 0 }
M.state = S

local function say(s, bad) S.said = s; S.bad = bad; vim.notify('Hone: ' .. s, bad and vim.log.levels.WARN or vim.log.levels.INFO); M.show() end
---The panel again, if it is open.
function M.show() local P = package.loaded['hone.panel']; if P then P.draw() end end

-- ---------- which wiki ----------

local function of(key, n)
  local ok, v = pcall(vim.fn['vimwiki#vars#get_wikilocal'], key, n - 1)
  if ok and type(v) == 'string' and v ~= '' then return v end
  ok, v = pcall(vim.fn['vimwiki#vars#get_global'], key)
  if ok and type(v) == 'string' and v ~= '' then return v end
  v = (vim.g.vimwiki_list or {})[n]
  return v and v[key]
end
function M.wiki()
  if S.wiki then return S.wiki end
  local w = M.options.wiki; local n = type(w) == 'number' and w or 1; local own = type(w) == 'table' and w or {}
  local get = function(k, other) return own[k] or type(w) == 'number' and of(k, n) or other end
  local dir = vim.fs.normalize(vim.fn.expand(get('path', '~/vimwiki/')))
  if not vim.uv.fs_stat(dir) then return nil, 'there is no wiki at ' .. dir end
  local syntax = get('syntax', 'default')
  if syntax ~= 'default' and syntax ~= 'markdown' then return nil, ("a wiki written in vimwiki's %s syntax can't be synced: Markdown and vimwiki's own can"):format(syntax) end
  local ext = get('ext', syntax == 'markdown' and '.md' or '.wiki')
  S.wiki = { dir = dir .. '/', ext = ext:sub(1, 1) == '.' and ext or '.' .. ext, syntax = syntax == 'markdown' and 'markdown' or 'wiki', signs = get('listsyms', ' .oOX'), dropped = get('listsym_rejected', '-') }
  return S.wiki
end
function M.is_page(buf)
  local w = M.wiki(); if not w then return false end
  local real, dir = vim.uv.fs_realpath(vim.api.nvim_buf_get_name(buf)) or vim.api.nvim_buf_get_name(buf), vim.uv.fs_realpath(w.dir) .. '/'
  return real:sub(1, #dir) == dir and real:sub(#dir + 1) or real:sub(1, #w.dir) == w.dir and real:sub(#w.dir + 1) or false
end

-- ---------- what is remembered: which tablet, its secret, your switches ----------

local function book() return ('%s/hone/%s.json'):format(vim.fn.stdpath('data'), vim.fn.sha256(vim.uv.fs_realpath(S.wiki.dir) or S.wiki.dir):sub(1, 16)) end
local function remember()
  local b = book(); vim.fn.mkdir(vim.fs.dirname(b), 'p')
  -- for your eyes only: who has the secret can read and change the pages
  local fd = assert(vim.uv.fs_open(b .. '.new', 'w', 384))
  vim.uv.fs_write(fd, vim.json.encode({ at = S.at, device = S.device, set = S.set })); vim.uv.fs_close(fd)
  assert(vim.uv.fs_rename(b .. '.new', b))
end
M.remember = remember
local function recall()
  if S.set then return end
  local ok, t = pcall(vim.json.decode, F.read(book()) or '', { luanil = { object = true } })
  t = ok and type(t) == 'table' and t or {}
  S.at, S.device, S.set = t.at, t.device, vim.tbl_extend('force', vim.empty_dict(), t.set or {})
  S.last = F.last(S.wiki)
end
---A switch: as you set it in the panel, or else in setup().
function M.on(name) recall(); local v = S.set[name]; if v == nil then v = M.options[name] end; return v end
function M.switch(name, v) recall(); S.set[name] = v; remember(); if name == 'follow_theme' or name == 'fit_code_colours' then M.colours() end; M.show() end

function S.skip(page)
  for _, l in ipairs({ M.options.skip, S.set and S.set.skip or {} }) do
    for _, p in ipairs(l) do if page == p or p:sub(-1) == '/' and page:sub(1, #p) == p then return true end end
  end
  return false
end
---Leaves a page or a folder (ending in /) out of the syncing, or takes it in again.
function M.leave(p, out)
  recall(); local l = vim.tbl_filter(function(x) return x ~= p end, S.set.skip or {})
  if out then l[#l + 1] = p end
  S.set.skip = l; remember(); Y.think(S); M.show()
end

local function ready()
  local w, why = M.wiki(); if not w then say(why, true); return false end
  recall(); return true
end
M.ready = ready
function M.paired() return S.at ~= nil and S.at.token ~= nil end

-- ---------- colours ----------

function M.colours()
  local t = T.of(S.theme and S.theme.conf)
  if S.online and S.theme and M.on('follow_theme') then T.wear(t, M.on('fit_code_colours')) else T.take_off() end
  T.dress(t)
end
function M.theme(arg)
  if not ready() then return end
  local on = arg == 'on' or arg ~= 'off' and not M.on('follow_theme')
  M.switch('follow_theme', on)
  if on and not S.online then say("the tablet's colours come when it is connected") end
end

-- ---------- connected ----------

local function hello()
  local w = S.wiki
  local body = { wiki = { syntax = w.syntax, ext = w.ext, signs = w.signs, dropped = w.dropped, colour = M.options.colour } }
  local function ask() return N.ask(S.at, 'POST', '/hello', { body = body, wait = 10 }) end
  local code, a = ask()
  if code == 0 and a.exit then -- it may have another address today: the one with the same key
    for _, t in ipairs(N.find()) do
      if t.pin and S.at.pin:sub(-#t.pin) == t.pin and (t.address ~= S.at.address or t.port ~= S.at.port) then
        S.at.address, S.at.port = t.address, t.port; code, a = ask(); if code == 200 then remember(); break end
      end
    end
  end
  if code == 401 then S.at.token = nil; remember(); error('the tablet has forgotten this computer: pair again', 0) end
  if code ~= 200 then error(a.error or 'no answer', 0) end
  if a.version ~= 1 then error("Hone on the tablet and this plugin don't fit together: bring both up to date", 0) end
  S.device = a.device; S.theme = a.theme; S.news = a.news; S.wanted = a.wanted
end
local function offline(why) if S.online then S.online = false; M.colours() end; S.why = why; M.show() end

---Keeps listening: for another theme, for changes, and for "sync now" on the tablet.
local function listen()
  if S.listening then return end
  S.listening = true
  N.go(function()
    local misses = 0
    while S.online and not S.stop do
      local code, a = N.ask(S.at, 'GET', ('/wait?news=%d&for=25'):format(S.news), { wait = 35 })
      if S.stop then break end
      if code == 200 then
        misses = 0
        if not vim.deep_equal(a.theme, S.theme) then S.theme = a.theme; M.colours() end
        if a.news ~= S.news then S.news = a.news; S.changed = true; M.show() end
        if a.wanted ~= S.wanted then
          S.wanted = a.wanted
          -- pages change under your hands: not while you are typing
          if vim.api.nvim_get_mode().mode:find('^[iR]') then vim.api.nvim_create_autocmd('InsertLeave', { once = true, callback = function() vim.schedule(M.sync) end }) else M.sync() end
        end
      elseif code == 401 then S.at.token = nil; remember(); offline('it has forgotten this computer'); break
      else
        misses = misses + 1; if misses == 2 then offline(a.error) end
        N.pause(misses < 2 and 1500 or 1)
      end
    end
  end, function(e) S.listening = false; if e and not S.stop then offline(e) end; if not S.stop and M.paired() and not S.online then M.again() end end)
end
local wait = 5
---Tries again after a while, longer each time.
function M.again()
  if S.trying or S.stop then return end
  S.trying = true
  vim.defer_fn(function() S.trying = false; if not S.online and not S.stop and M.paired() then M.attach(true) end end, wait * 1000)
  wait = math.min(wait * 2, 300)
end

---Connects. `quiet`: says nothing when there is no tablet.
function M.attach(quiet, after)
  if not ready() or S.online or S.connecting then if after and S.online then after() end; return end
  if not M.paired() then if not quiet then say('no tablet is paired yet: :Hone pair') end; return end
  S.connecting = true; M.show()
  N.go(function() hello(); S.online = true; S.why = nil; S.connecting = false; wait = 5; M.colours(); M.show(); if not S.busy then S.busy = 'looking'; M.show(); Y.look(S) end end, function(e)
    S.connecting = false; if S.busy == 'looking' then S.busy = nil end
    if e then
      if not S.online then offline(e); if not quiet then say(e, true) end; if M.paired() then M.again() end else S.said = e; S.bad = true end
    end
    M.show(); if S.online then listen(); if after then after() end end
  end)
end

---Looks at what there is to do, and does nothing.
function M.look()
  if not ready() or S.busy then return end
  if not S.online then return M.attach(true) end
  S.busy = 'looking'; M.show()
  N.go(function() Y.look(S) end, function(e) S.busy = nil; S.changed = false; if e then say(e, true); if not M.paired() then remember(); offline(e) end end; M.show() end)
end

-- ---------- sync ----------

local function many(n, one, more) return n == 1 and one or ('%d %s'):format(n, more) end
---What a sync did, in words.
function M.told(d)
  local t = {}
  if d.to > 0 then t[#t + 1] = many(d.to, 'one page', 'pages') .. ' to the tablet' end
  if d.from > 0 then t[#t + 1] = many(d.from, 'one page', 'pages') .. ' from it' end
  if d.joined > 0 then t[#t + 1] = many(d.joined, 'one page', 'pages') .. ' joined' end
  if d.gone > 0 then t[#t + 1] = many(d.gone, 'one page', 'pages') .. ' deleted' end
  local s = #t > 0 and 'synced: ' .. table.concat(t, ', ') or 'both were the same already'
  if d.clash > 0 then s = s .. '. ' .. (d.clash == 1 and 'One page needs' or d.clash .. ' pages need') .. ' you to choose' end
  if #d.later > 0 then s = s .. ('. Not now: %s (%s)'):format(d.later[1].page, d.later[1].why) .. (#d.later > 1 and (' and %d more'):format(#d.later - 1) or '') end
  return s
end
function M.sync(after)
  if not ready() then return end
  if S.busy then return end
  if not S.online then return M.attach(false, function() M.sync(after) end) end
  -- what you typed counts too
  for _, b in ipairs(vim.api.nvim_list_bufs()) do
    if vim.api.nvim_buf_is_loaded(b) and vim.bo[b].modified and vim.bo[b].buftype == '' and M.is_page(b) then vim.api.nvim_buf_call(b, function() vim.cmd('silent! update') end) end
  end
  S.busy = 'syncing'; S.said = nil; M.show()
  local d
  N.go(function() d = Y.run(S, M.show) end, function(e)
    S.busy, S.step = nil, nil
    if e then
      if S.last then pcall(F.keep, S.wiki, S.last) end
      say('the sync stopped: ' .. e .. '. What was done is kept; sync again for the rest', true)
      if not M.paired() then remember(); offline(e) end
    else
      S.changed = false; S.done = d; say(M.told(d), d.clash > 0 or #d.later > 0)
      local gone = #Y.parts(S.plan).gone
      if gone > 0 then S.said = S.said .. '. ' .. (gone == 1 and 'One page was' or gone .. ' pages were') .. ' deleted on one side: see :Hone'; M.show() end
    end
    M.colours(); if after then after(e, d) end
  end)
end

---Undoes the last sync here, or sync `h`, or only `page` of it.
function M.undo(h, page)
  if not ready() or S.busy then return end
  h = h or vim.tbl_filter(function(x) return x.what == 'sync' end, F.history(S.wiki))[1]
  if not h then return say('there is no sync to undo') end
  local n, not_ = Y.undo(S, h, page)
  if S.there then Y.think(S) end
  say((n == 0 and 'that sync changed nothing here' or n == 1 and 'one page is as it was' or n .. ' pages are as they were') .. (n > 0 and '. The next sync takes that to the tablet' or '') .. (#not_ > 0 and '. Not ' .. table.concat(not_, ', ') .. ': it has changes that are not saved' or ''))
end

-- ---------- pairing ----------

---Pairs with the tablet at `where` ('192.168.1.20' or with ':48626'), or one it finds.
function M.pair(where, after)
  if not ready() or S.pairing then return end
  S.pairing = { what = 'looking for the tablet' }; M.show()
  local paired
  N.go(function()
    local at
    if where and where ~= '' then
      local a, p = where:match('^%s*([%w%.%-]+):?(%d*)%s*$'); if not a then error('that is no address: ' .. where, 0) end
      at = { address = a, port = tonumber(p) or 48626 }
    else
      local all = N.find()
      if #all == 0 then error("found no tablet. In Hone: settings, machine, sync with a wiki, pair a computer. Then :Hone pair with the address it shows", 0) end
      at = #all == 1 and all[1] or N.wait(function(on) vim.ui.select(all, { prompt = 'Which tablet?', format_item = function(t) return ('%s (%s)'):format(t.name, t.address) end }, on) end)
      if not at then error('not paired', 0) end
      at = { address = at.address, port = at.port }
    end
    local function ask(path, body, wait)
      local code, a = N.ask(at, 'POST', path, { body = body, wait = wait or 15 })
      if code ~= 200 then error(a.error or ('the tablet says ' .. code), 0) end
      return a
    end
    local mine = vim.uv.random(16):gsub('.', function(c) return ('%02x'):format(c:byte()) end)
    local a = ask('/pair/start', { name = vim.uv.os_gethostname(), promise = vim.fn.sha256(mine) })
    -- from here on only who has that key is spoken to; the number says whether it is your tablet
    at.pin = a.pin
    ask('/pair/open', { number = mine })
    local h = vim.fn.sha256(('%s|%s|%s'):format(a.pin, mine, a.number))
    S.pairing = { digits = ('%06d'):format(tonumber(h:sub(1, 8), 16) % 1000000), device = a.device }; M.show()
    if not require('hone.panel').shown() then vim.notify(('Hone: does %s show %s? Answer there.'):format(a.device, S.pairing.digits)) end
    local t0 = vim.uv.now()
    while true do
      if S.pairing.off then error('pairing was called off', 0) end
      if vim.uv.now() - t0 > 180000 then error('nobody answered on the tablet', 0) end
      local r = ask('/pair/finish', { number = mine }, 35)
      if r.token then at.token = r.token; break end
    end
    S.at = at; S.device = a.device; S.last, S.there, S.plan, S.clashes, S.yes = nil, nil, nil, {}, {}; remember(); paired = true
  end, function(e)
    S.pairing = nil
    if e then say(e, true) end
    if paired then S.online = false; say('paired with ' .. S.device); M.attach(false, after) end
  end)
end
function M.forget()
  if not ready() or not S.at then return end
  offline(); S.at, S.there, S.plan, S.device = nil, nil, nil, nil; remember()
  say('the tablet is forgotten here. Forget this computer there too, under settings, machine')
end

---Shows the page you are in on the tablet.
function M.open()
  local p = ready() and M.is_page(vim.api.nvim_get_current_buf()); if not p then return say('this is not a page of the wiki') end
  M.attach(false, function()
    N.go(function() local code, a = N.ask(S.at, 'POST', '/open', { body = { path = p } }); if code ~= 200 then error(code == 404 and 'the tablet has no such page yet: sync first' or a.error, 0) end end, function(e) if e then say(e, true) end end)
  end)
end

---A theme or a palette from a file elsewhere, into the wiki's folder: the next sync takes it to the tablet.
function M.import(path)
  if not ready() then return end
  path = vim.fs.normalize(path or ''); local text = F.text(F.read(path) or '\0')
  if not text then return say('no text to read at ' .. path, true) end
  if text:find('^%s*= ') or text:find('\n= ') then
    local old = Y.palettes(S.wiki); F.put(S.wiki, 'Hone/palettes.txt', (old ~= '' and vim.trim(old) .. '\n' or '') .. vim.trim(text) .. '\n'); say('palettes added to Hone/palettes.txt')
  elseif text:find('page%s*[=:]%s*#') or text:find('seed%s*[=:]%s*#') then
    local n = vim.fs.basename(path):gsub('%.%w+$', ''); F.put(S.wiki, 'Hone/themes/' .. n .. '.txt', text); say(('theme %s is in Hone/themes/. After a sync, choose it on the tablet under settings, theme'):format(n))
  else say('that is no theme and no palette', true) end
end

-- ---------- in the editor ----------

---A page of vimwiki's was opened.
function M.page(buf)
  M.signs()
  if S.stop or not M.options.attach or not M.wiki() or not M.is_page(buf) then return end
  recall(); if M.paired() and not S.online then M.attach(true) end
end
---;;words;; are written in your own hand on the tablet: shown leaning, the signs hidden as vimwiki hides its own.
function M.signs()
  pcall(vim.cmd, 'syntax clear HoneHand')
  vim.cmd([[syntax region HoneHand matchgroup=HoneHandSign start=/;;\S\@=/ end=/\S\@<=;;/ oneline concealends containedin=VimwikiBold,VimwikiItalic]])
  vim.cmd([[highlight default HoneHand cterm=italic gui=italic]])
  vim.cmd([[highlight default link HoneHandSign Comment]])
end

local COMMANDS = {
  sync = function() M.sync() end, pair = function(a) require('hone.panel').open('sync'); M.pair(a) end, show = M.open, import = M.import,
  undo = function() M.undo() end, forget = M.forget, connect = function() M.attach() end,
}
function M.command(a)
  if not a[1] then return require('hone.panel').toggle() end
  local f = COMMANDS[a[1]]
  if not f then return say(('there is no :Hone %s'):format(a[1]), true) end
  f(a[2] and table.concat(a, ' ', 2))
end
function M.complete(lead, line)
  if line:find('^%s*Hone%s+import%s') then return vim.fn.getcompletion(lead, 'file') end
  return vim.tbl_filter(function(c) return c:sub(1, #lead) == lead end, vim.fn.sort(vim.tbl_keys(COMMANDS)))
end
---For a status line: "", "Hone" or "Hone: 3 to sync".
function M.status()
  if not S.online then return '' end
  if S.busy == 'syncing' then return S.step and ('Hone: %d/%d'):format(S.step[1], S.step[2]) or 'Hone: syncing' end
  local p = Y.parts(S.plan); local n = #p.to + #p.from + #p.both + #p.gone
  return n > 0 and ('Hone: %d to sync'):format(n) or S.changed and 'Hone: changed on the tablet' or 'Hone'
end

function M.setup(o)
  M.options = vim.tbl_extend('force', M.options, o or {}); S.wiki = nil; S.set = nil
end

local group = vim.api.nvim_create_augroup('hone_state', {})
vim.api.nvim_create_autocmd('VimLeavePre', { group = group, callback = function() S.stop = true; N.quit() end })
vim.api.nvim_create_autocmd('ColorScheme', { group = group, callback = function()
  if not T.busy() and (T.other() or S.theme or package.loaded['hone.panel']) then vim.schedule(M.colours) end
end })
vim.api.nvim_create_autocmd({ 'BufWritePost', 'FocusGained' }, { group = group, callback = function(a)
  if S.there and not S.busy and (a.event == 'FocusGained' or M.is_page(a.buf)) then vim.schedule(function() if not S.busy then Y.think(S); M.show() end end) end
end })
return M
