-- What differs between the wiki and the tablet, and making it the same.
local F, N = require('hone.files'), require('hone.net')
local M = {}

-- ---------- what there is to do ----------

local function words(s) local t, n = {}, 0; for w in s:gmatch('%S+') do t[w] = (t[w] or 0) + 1; n = n + 1 end; return t, n end
---How much of two texts is the same words, from 0 to 1.
function M.alike(a, b)
  if a == b then return 1 end
  local x, n = words(a); local y, m = words(b); local same = 0
  for w, k in pairs(x) do same = same + math.min(k, y[w] or 0) end
  return n + m == 0 and 0 or 2 * same / (n + m)
end

---`last`: path -> { id, hash, ink } as it was; `here`: path -> { hash } or { why }; `there`: the tablet's { id, path, hash, left, ink };
---`skip(path)`: left out by you; `text(path)`, `base(path)`: a page's text now and then.
---Gives a list of { page, does, ... }, by page:
---  send, new       changed or made here only            get, born       changed or made on the tablet only
---  join            changed on both                      ink             only its drawings changed
---  move_there      renamed here (`from`)                move_here       renamed on the tablet (`from`)
---  gone_here       thrown away here                     gone_there      thrown away on the tablet
---  same, left (`by`), odd (`why`)
function M.plan(last, here, there, skip, text, base)
  local out, by_path, by_id = {}, {}, {}
  for _, t in ipairs(there) do by_path[t.path] = t; by_id[t.id] = t end
  local then_, now = {}, {}
  for p, v in pairs(last) do then_[p] = v end
  for p, v in pairs(here) do now[p] = v end
  local moved = {}
  -- on the tablet: the same page at another place
  for p, v in pairs(last) do
    local t = v.id and by_id[v.id]
    if t and t.path ~= p and now[p] and not now[t.path] and not then_[t.path] and not skip(p) and not skip(t.path) then
      out[#out + 1] = { page = t.path, does = 'move_here', from = p }; moved[p] = t.path
    end
  end
  for a, b in pairs(moved) do then_[b] = then_[a]; now[b] = now[a]; then_[a] = nil; now[a] = nil end
  -- here: a page that isn't where it was, and a new one that says the same
  local lost = {}
  for p, v in pairs(then_) do if not now[p] and by_path[p] and not by_path[p].left and not skip(p) then lost[#lost + 1] = p end end
  table.sort(lost)
  for _, p in ipairs(lost) do
    local best, score
    for q, v in pairs(now) do
      if not then_[q] and not by_path[q] and v.hash and not skip(q) then
        local s = v.hash == then_[p].hash and 1 or M.alike(base(p) or '', text(q))
        -- of two that say the same, the one with the same name
        if vim.fs.basename(q) == vim.fs.basename(p) then s = s + 0.1 end
        if s >= 0.6 and (not score or s > score or s == score and q < best) then best, score = q, s end
      end
    end
    if best then
      out[#out + 1] = { page = best, does = 'move_there', from = p }
      then_[best] = then_[p]; by_path[best] = by_path[p]; then_[p] = nil; by_path[p] = nil
    end
  end
  local all = {}
  for _, t in ipairs({ then_, now, by_path }) do for p in pairs(t) do all[p] = true end end
  for p in pairs(all) do
    local b, l, r = then_[p], now[p], by_path[p]
    local does, more = nil, {}
    if skip(p) then does = (l or r) and 'left'; more.by = 'you'
    elseif r and r.left then does = 'left'; more.by = 'the tablet'
    elseif l and l.why then does = 'odd'; more.why = l.why
    elseif l and r then
      local mine, theirs = not b or l.hash ~= b.hash, not b or r.hash ~= b.hash
      if l.hash == r.hash then does = (r.ink or '') ~= (b and b.ink or '') and 'ink' or 'same'; more.fresh = mine
      elseif mine and theirs then does = 'join' elseif mine then does = 'send' else does = 'get' end
    elseif l then
      -- thrown away there; but what was changed here since stays
      if not b then does = 'new' elseif l.hash == b.hash then does = 'gone_there' else does = 'new'; more.again = true end
    elseif r then
      if not b then does = 'born' elseif r.hash == b.hash then does = 'gone_here' else does = 'born'; more.again = true end
    end
    if does then out[#out + 1] = vim.tbl_extend('force', { page = p, does = does }, more) end
  end
  table.sort(out, function(a, b) if a.page ~= b.page then return a.page < b.page end; return a.from ~= nil and b.from == nil end)
  return out
end

local TO = { send = true, new = true, move_there = true }
local FROM = { get = true, born = true, ink = true, move_here = true }
---The plan in the panel's parts.
function M.parts(plan)
  local p = { to = {}, from = {}, both = {}, gone = {}, left = {}, odd = {}, same = 0 }
  for _, x in ipairs(plan or {}) do
    if TO[x.does] then table.insert(p.to, x) elseif FROM[x.does] then table.insert(p.from, x)
    elseif x.does == 'join' then table.insert(p.both, x) elseif x.does:find('^gone') then table.insert(p.gone, x)
    elseif x.does == 'left' then table.insert(p.left, x) elseif x.does == 'odd' then table.insert(p.odd, x) else p.same = p.same + 1 end
  end
  p.none = #p.to + #p.from + #p.both + #p.gone == 0
  return p
end

-- ---------- asking ----------

local function ask(S, method, path, o)
  local code, a = N.ask(S.at, method, path, o)
  if code == 503 then N.pause(1500); code, a = N.ask(S.at, method, path, o) end -- someone is writing on that page
  if code == 0 then error(a.error, 0) end
  if code == 401 then S.at.token = nil; error('the tablet has forgotten this computer: pair again', 0) end
  return code, a
end
M.ask = ask
local function must(S, method, path, o)
  local code, a = ask(S, method, path, o)
  if code >= 400 then error(a.error or ('the tablet says ' .. code), 0) end
  return a
end

---How it was at the last sync with this tablet. With another one there was none: what that one had says nothing of this one's.
local function last(S)
  local l = F.last(S.wiki)
  if S.at and S.at.pin and l.pin ~= S.at.pin then l = { pages = {}, files = {}, pin = S.at.pin } end
  return l
end
local function look(S)
  S.there = must(S, 'GET', '/pages', { wait = 900 }).pages or {}
  S.last = last(S)
end
---The plan from what is known of the tablet, and the files as they are now.
function M.think(S)
  if not S.there then return end
  local here = F.pages(S.wiki); S.here = here; S.last = S.last or last(S)
  S.plan = M.plan(S.last.pages, here, S.there, S.skip, function(p) return here[p] and here[p].text or '' end, function(p) return F.base(S.wiki, p) end)
end
---Looks at both, and changes nothing.
function M.look(S) look(S); M.think(S) end

-- ---------- doing it ----------

---Syncs. `S.yes[page]` says that a page thrown away on one side goes on the other too, or ('back') comes back.
---`tell()` is called as it goes on. Gives what was done: { to, from, joined, clash, gone, later }.
function M.run(S, tell)
  local wiki = S.wiki; local done = { to = 0, from = 0, joined = 0, clash = 0, gone = 0, later = {} }
  look(S); M.think(S)
  local last, hist = S.last, F.record(wiki, 'sync')
  S.clashes = S.clashes or {}
  local function later(p, why) done.later[#done.later + 1] = { page = p, why = why } end
  local function had(p) return S.here[p] and S.here[p].text end
  ---Page `p` is `text` on both now.
  local function agreed(p, text, r) local l = last.pages[p] or {}; last.pages[p] = { id = r and r.id or l.id, hash = F.hash(text), ink = l.ink }; F.set_base(wiki, p, text) end
  local function drawings(p, list, ink)
    for at, version in pairs(list or {}) do
      last.drawings = last.drawings or {}
      if last.drawings[at] ~= version or not vim.uv.fs_stat(wiki.dir .. at) then
        vim.fn.mkdir(vim.fs.dirname(wiki.dir .. at), 'p')
        local tmp = wiki.dir .. at .. '.new'
        if ask(S, 'GET', '/drawing?path=' .. N.escape(at), { save = tmp }) == 200 then assert(vim.uv.fs_rename(tmp, wiki.dir .. at)); last.drawings[at] = version else os.remove(tmp); return end
      end
    end
    if last.pages[p] then last.pages[p].ink = ink end
  end
  ---The tablet's text for page `p`, here. False when the page was changed here meanwhile.
  local function take(p, text, kind)
    local old = had(p)
    if old == text then return true end
    if not F.still(wiki, p, old) then later(p, 'you changed it meanwhile'); return false end
    hist.add(p, kind, old); F.put(wiki, p, text, S.here[p] and S.here[p].crlf)
    return true
  end

  -- names first: a page that only moved keeps its ink
  local again = false
  for _, x in ipairs(S.plan) do
    if x.does == 'move_there' then
      if must(S, 'POST', '/move', { body = { from = x.from, to = x.page } }).ok then
        last.pages[x.page] = last.pages[x.from]; F.set_base(wiki, x.page, F.base(wiki, x.from)); done.to = done.to + 1
      end
      last.pages[x.from] = nil; F.set_base(wiki, x.from, nil); again = true
    elseif x.does == 'move_here' and F.still(wiki, x.from, had(x.from)) then
      vim.fn.mkdir(vim.fs.dirname(wiki.dir .. x.page), 'p')
      local b = F.buffer(wiki.dir .. x.from)
      assert(vim.uv.fs_rename(wiki.dir .. x.from, wiki.dir .. x.page))
      if b then vim.api.nvim_buf_set_name(b, wiki.dir .. x.page); vim.api.nvim_buf_call(b, function() vim.cmd('silent! edit') end) end
      last.pages[x.page] = last.pages[x.from]; F.set_base(wiki, x.page, F.base(wiki, x.from))
      last.pages[x.from] = nil; F.set_base(wiki, x.from, nil); again = true; done.from = done.from + 1
      hist.add(x.page, 'renamed, was ' .. x.from, nil)
    end
  end
  if again then F.keep(wiki, last); S.there = must(S, 'GET', '/pages', { wait = 900 }).pages or {}; M.think(S) end
  local on = {}; for _, t in ipairs(S.there) do on[t.path] = t end

  local todo = vim.tbl_filter(function(x) return x.does ~= 'same' and x.does ~= 'left' and x.does ~= 'odd' or x.fresh end, S.plan)
  -- pictures before the pages that show them
  for _, x in ipairs(S.plan) do
    if x.does == 'send' or x.does == 'new' or x.does == 'join' or x.does == 'same' then
      for _, pic in ipairs(F.pictures(wiki, x.page, had(x.page))) do
        local s = vim.uv.fs_stat(wiki.dir .. pic); local key = ('%d.%d %d'):format(s.mtime.sec, s.mtime.nsec, s.size)
        if last.files[pic] ~= key then
          if s.size > 30e6 then later(pic, 'too big a picture') else must(S, 'POST', '/file?path=' .. N.escape(pic), { send = wiki.dir .. pic }) end
          last.files[pic] = key
        end
      end
    end
  end
  local said = 0
  for n, x in ipairs(todo) do
    local p, does, r = x.page, x.does, on[x.page]
    S.step = { n, #todo }; if tell then tell() end
    if #todo > 5 and vim.uv.now() - said > 1500 then said = vim.uv.now(); ask(S, 'POST', '/says', { body = { text = ('Syncing %d of %d.'):format(n, #todo) } }) end
    if does == 'same' then agreed(p, had(p), r)
    elseif does == 'send' or does == 'new' or does == 'join' then
      local mine = had(p); local base = does ~= 'new' and F.base(wiki, p) or nil
      local pick = S.clashes[p]
      local body = { path = p, base = base, text = mine }
      if pick and pick.ready and pick.mine == F.hash(mine) then body.picks = pick.picks; body.here = pick.here end
      local code, a = ask(S, 'POST', '/page', { body = body })
      if code == 409 then
        S.clashes[p] = { here = a.here, parts = a.parts, picks = {}, mine = F.hash(mine) }; done.clash = done.clash + 1
      elseif code >= 400 then later(p, a.error)
      else
        S.clashes[p] = nil
        if a.text == mine then agreed(p, mine, r); if does ~= 'new' then hist.add(p, 'sent', base) else hist.add(p, 'sent, new', nil) end; done.to = done.to + 1
        elseif take(p, a.text, 'joined') then agreed(p, a.text, r); done.joined = done.joined + 1
        else agreed(p, mine, r) end -- the tablet has both; what it added comes the next time
        if does == 'join' then local _, t = ask(S, 'GET', '/page?path=' .. N.escape(p)); drawings(p, t.drawings, r and r.ink) end
      end
    elseif does == 'get' or does == 'born' or does == 'ink' then
      local code, a = ask(S, 'GET', '/page?path=' .. N.escape(p))
      if code >= 400 then later(p, a.error)
      elseif does == 'ink' and a.text ~= had(p) then later(p, 'it is being written on')
      else
        if take(p, a.text, had(p) and 'got' or 'got, new') then agreed(p, a.text, r); drawings(p, a.drawings, r.ink); done.from = done.from + 1 end
      end
    elseif does == 'gone_there' then
      if S.yes[p] == true and F.still(wiki, p, had(p)) then
        hist.add(p, 'deleted', had(p)); F.put(wiki, p, nil); last.pages[p] = nil; F.set_base(wiki, p, nil); done.gone = done.gone + 1
      elseif S.yes[p] == 'back' then
        must(S, 'POST', '/page', { body = { path = p, text = had(p) } }); agreed(p, had(p)); last.pages[p].id = nil; done.to = done.to + 1
      end
    elseif does == 'gone_here' then
      if S.yes[p] == true then
        local code, a = ask(S, 'POST', '/remove', { body = { path = p, hash = r.hash } })
        if code == 200 then hist.add(p, 'deleted on the tablet', F.base(wiki, p)); last.pages[p] = nil; F.set_base(wiki, p, nil); done.gone = done.gone + 1 else later(p, a.error) end
      elseif S.yes[p] == 'back' then
        local a = must(S, 'GET', '/page?path=' .. N.escape(p))
        if take(p, a.text, 'got, new') then agreed(p, a.text, r); drawings(p, a.drawings, r.ink); done.from = done.from + 1 end
      end
    end
    S.yes[p] = nil
    if n % 20 == 0 then F.keep(wiki, last) end
  end
  -- forgotten on both sides
  for p in pairs(last.pages) do if not on[p] and not S.here[p] then last.pages[p] = nil; F.set_base(wiki, p, nil) end end
  F.keep(wiki, last)
  M.kit(S, hist)
  -- the pages made just now have their numbers there
  look(S); on = {}; for _, t in ipairs(S.there) do on[t.path] = t end
  for p, l in pairs(S.last.pages) do if on[p] then l.id = on[p].id end end
  S.last.when = os.time(); S.last.device = S.device; F.keep(wiki, S.last)
  M.think(S); S.step = nil; F.tidy(wiki)
  ask(S, 'POST', '/says', { body = { text = done.clash > 0 and 'Synced, but some pages need you to choose, in Neovim.' or 'Synced at ' .. os.date('%H:%M') .. '.' } })
  return done
end

-- ---------- themes and palettes ----------

local THEMES, PALETTES = 'Hone/themes/', 'Hone/palettes.txt'
---The themes in the wiki's folder: name -> text.
function M.themes(wiki)
  local out = {}
  if vim.uv.fs_stat(wiki.dir .. THEMES) then
    for n, kind in vim.fs.dir(wiki.dir .. THEMES) do local t = kind ~= 'directory' and n:match('^([^.].*)%.txt$'); if t then out[t] = F.text(F.read(wiki.dir .. THEMES .. n) or '') or nil end end
  end
  return out
end
function M.palettes(wiki) return F.text(F.read(wiki.dir .. PALETTES) or '') or '' end
---Brings both sides' together. Palettes go both ways; one that both changed is as it is here.
function M.kit(S, hist)
  local t = M.themes(S.wiki); local mine, old = M.palettes(S.wiki), F.base(S.wiki, PALETTES)
  local a = must(S, 'POST', '/kit', { body = { themes = next(t) and t or vim.empty_dict(), palettes = vim.trim(mine) ~= '' and mine ~= old and mine or nil } })
  S.theme = a.theme or S.theme
  local new = vim.trim(a.palettes or ''); new = new == '' and '' or new .. '\n'
  if new ~= mine and new ~= '' then if hist and mine ~= '' then hist.add(PALETTES, 'got', mine) end; F.put(S.wiki, PALETTES, new) end
  if new ~= '' then F.set_base(S.wiki, PALETTES, new) end
end

-- ---------- going back ----------

---Puts back what sync `h` changed here; `page`: only that one. The next sync takes it to the tablet.
function M.undo(S, h, page)
  local hist, n, not_ = F.record(S.wiki, 'undo'), 0, {}
  for _, f in ipairs(h.files) do
    if (not page and not f.kind:find('^sent') and not f.kind:find('^renamed') and f.kind ~= 'deleted on the tablet') or f.page == page then
      local path = S.wiki.dir .. f.page
      local b = F.buffer(path)
      if b and vim.bo[b].modified then not_[#not_ + 1] = f.page
      else
        local now = F.text(F.read(path) or ''); local _, crlf = F.text(F.read(path) or '')
        local old = f.was and F.read(h.dir .. '/' .. f.page) or nil
        if vim.uv.fs_stat(path) then hist.add(f.page, 'undone', now) else hist.add(f.page, 'undone', nil) end
        F.put(S.wiki, f.page, old, crlf); n = n + 1
      end
    end
  end
  return n, not_
end
return M
