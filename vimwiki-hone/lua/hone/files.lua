-- The wiki's folder: its pages, how they were at the last sync, and what each sync changed.
local M = {}
local uv = vim.uv

function M.read(path)
  local f = io.open(path, 'rb'); if not f then return nil end
  local s = f:read('*a'); f:close(); return s
end
function M.write(path, text)
  vim.fn.mkdir(vim.fs.dirname(path), 'p')
  local f, e = io.open(path, 'wb'); if not f then error("can't write " .. path .. ': ' .. tostring(e), 0) end
  local ok, why = f:write(text); f:close()
  if not ok then error("can't write " .. path .. ': ' .. tostring(why), 0) end
end
function M.hash(s) return vim.fn.sha256(s) end

local UTF8 = { '[\1-\127]+', '[\194-\223][\128-\191]', '\224[\160-\191][\128-\191]', '[\225-\236\238\239][\128-\191][\128-\191]', '\237[\128-\159][\128-\191]',
  '\240[\144-\191][\128-\191][\128-\191]', '[\241-\243][\128-\191][\128-\191][\128-\191]', '\244[\128-\143][\128-\191][\128-\191]' }
local function utf8(s) for _, p in ipairs(UTF8) do s = s:gsub(p, ' ') end; return not s:find('[^ ]') end

---A page as it is sent: always with \n. The second is false when it can't be: what isn't text would not come back as it was.
function M.text(raw)
  if raw:find('%z') then return nil, 'not text' end
  if not utf8(raw) then return nil, 'not in UTF-8' end
  if not raw:find('\r') then return raw, false end
  local t, n = raw:gsub('\r\n', '\n')
  if t:find('\r') or select(2, t:gsub('\n', '')) ~= n then return nil, 'line ends of two kinds' end
  return t, true
end

local cache = {}
---The wiki's pages: path -> { text, hash, crlf } or { why }.
function M.pages(wiki)
  local out, had = {}, cache[wiki.dir] or {}
  local now = {}
  local function walk(rel, deep)
    for name, kind in vim.fs.dir(wiki.dir .. rel) do
      local p = rel .. name
      if kind == 'link' then local s = uv.fs_stat(wiki.dir .. p); kind = s and s.type end
      if name:sub(1, 1) == '.' then -- hidden: not the wiki's
      elseif kind == 'directory' then if deep < 20 then walk(p .. '/', deep + 1) end
      elseif kind == 'file' and p:sub(-#wiki.ext) == wiki.ext and #name > #wiki.ext and not p:find('^Hone/themes/') and p ~= 'Hone/palettes.txt' then
        local s = uv.fs_stat(wiki.dir .. p)
        if s then
          local key = ('%d.%d %d'):format(s.mtime.sec, s.mtime.nsec, s.size); local e = had[p]
          if not (e and e.key == key) then
            local text, x = M.text(M.read(wiki.dir .. p) or '\0')
            e = text and { key = key, text = text, hash = M.hash(text), crlf = x } or { key = key, why = x }
          end
          out[p] = e; now[p] = e
        end
      end
    end
  end
  walk('', 0); cache[wiki.dir] = now
  return out
end

---Where `to` is, from the wiki's top, when page `page` says it; nil outside the wiki.
function M.place(page, to)
  local out = to:sub(1, 1) == '/' and {} or vim.split(vim.fs.dirname(page), '/', { plain = true })
  if out[1] == '.' then table.remove(out, 1) end
  for p in to:gmatch('[^/]+') do
    if p == '..' then if #out == 0 then return nil end; table.remove(out) elseif p ~= '.' then out[#out + 1] = p end
  end
  return #out > 0 and table.concat(out, '/') or nil
end
local PIC = { png = true, jpg = true, jpeg = true, gif = true, webp = true, bmp = true }
---The wiki's own pictures that `text`, page `page`, shows.
function M.pictures(wiki, page, text)
  local out = {}
  local function add(t)
    t = vim.trim(t):gsub('^<(.*)>$', '%1'):gsub('%s+["\'].*$', ''):gsub('^file:', ''):gsub('^local:', '')
    local p = not t:find('^%a[%w+.-]*:') and M.place(page, vim.uri_decode(t))
    if p and p:sub(1, 6) ~= '.hone/' and PIC[(p:match('%.(%w+)$') or ''):lower()] and uv.fs_stat(wiki.dir .. p) then out[#out + 1] = p end
  end
  for t in text:gmatch('!%[[^%]\n]*%]%(([^)\n]+)%)') do add(t) end
  for t in text:gmatch('{{([^}|\n]+)') do add(t) end
  return out
end

-- ---------- how it was at the last sync ----------

local function book(wiki) return wiki.dir .. '.hone/last.json' end
---{ pages = path -> { id, hash, ink }, files = path -> size and time }. The texts are beside it, in .hone/last/.
function M.last(wiki)
  local ok, t = pcall(vim.json.decode, M.read(book(wiki)) or '')
  t = ok and type(t) == 'table' and t or {}
  t.pages = t.pages or {}; t.files = t.files or {}
  return t
end
function M.keep(wiki, last)
  local t = vim.deepcopy(last)
  for _, k in ipairs({ 'pages', 'files' }) do if next(t[k]) == nil then t[k] = vim.empty_dict() end end
  M.write(book(wiki) .. '.new', vim.json.encode(t)); assert(uv.fs_rename(book(wiki) .. '.new', book(wiki)))
  -- a wiki kept in git keeps the drawings, not how things stand between two devices
  if not uv.fs_stat(wiki.dir .. '.hone/.gitignore') then M.write(wiki.dir .. '.hone/.gitignore', 'last.json\nlast/\nhistory/\n') end
end
function M.base(wiki, page) return M.read(wiki.dir .. '.hone/last/' .. page) end
function M.set_base(wiki, page, text)
  local p = wiki.dir .. '.hone/last/' .. page
  if text then M.write(p, text) else os.remove(p) end
end

-- ---------- what each sync changed ----------

local KEEP = 50
---Begins a sync's own page in the history; nothing is written before something changes.
function M.record(wiki, what)
  local at = os.date('%Y-%m-%d %H%M%S'); local dir, n = wiki.dir .. '.hone/history/' .. at, 1
  while uv.fs_stat(dir) do n = n + 1; dir = ('%s.hone/history/%s %d'):format(wiki.dir, at, n) end
  local r = { dir = dir, what = what, when = os.time(), files = {} }
  ---`old`: how the page was before (nil: it wasn't).
  function r.add(page, kind, old)
    if old then M.write(dir .. '/' .. page, old) end
    r.files[#r.files + 1] = { page = page, kind = kind, was = old ~= nil }
    M.write(dir .. '/.sync.json', vim.json.encode({ what = r.what, when = r.when, files = r.files }))
  end
  return r
end
---The syncs there were, the newest first: { dir, what, when, files }.
function M.history(wiki)
  local out = {}; local top = wiki.dir .. '.hone/history/'
  if not uv.fs_stat(top) then return out end
  for n in vim.fs.dir(top) do
    local ok, t = pcall(vim.json.decode, M.read(top .. n .. '/.sync.json') or '')
    if ok and type(t) == 'table' then t.dir = top .. n; out[#out + 1] = t end
  end
  table.sort(out, function(a, b) return a.dir > b.dir end)
  return out
end
function M.tidy(wiki) for i, h in ipairs(M.history(wiki)) do if i > KEEP then vim.fn.delete(h.dir, 'rf') end end end

-- ---------- changing a page here ----------

---The buffer that has file `path` open, if there is one.
function M.buffer(path)
  local real = uv.fs_realpath(path)
  for _, b in ipairs(vim.api.nvim_list_bufs()) do
    if vim.api.nvim_buf_is_loaded(b) and vim.bo[b].buftype == '' then
      local n = vim.api.nvim_buf_get_name(b)
      if n ~= '' and (n == path or real and uv.fs_realpath(n) == real) then return b end
    end
  end
end
---Whether page `page` is still what was looked at: `was` is its text then, nil if there was none.
function M.still(wiki, page, was)
  local b = M.buffer(wiki.dir .. page)
  if b and vim.bo[b].modified then return false end
  local raw = M.read(wiki.dir .. page)
  if not raw or not was then return raw == nil and was == nil end
  return M.text(raw) == was
end
---Puts `text` (nil: nothing) at `page`, and shows it where it is open. Undo there still goes back.
function M.put(wiki, page, text, crlf)
  local path = wiki.dir .. page; local b = M.buffer(path)
  if text then M.write(path, crlf and text:gsub('\n', '\r\n') or text) else os.remove(path) end
  if not b then return end
  if text then
    local auto = vim.bo[b].autoread; vim.bo[b].autoread = true
    vim.cmd('silent! checktime ' .. b); vim.bo[b].autoread = auto
  else vim.bo[b].modified = false; vim.notify(('Hone: %s was deleted. It is in the history.'):format(page)) end
end
return M
