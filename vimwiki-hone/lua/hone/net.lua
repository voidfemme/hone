-- Questions to the tablet, asked with curl, and finding it on the network.
local M = {}

---Runs `f` so that it can wait (M.wait) without holding Neovim up. `done(err)` comes last.
function M.go(f, done)
  local co = coroutine.create(f)
  local function step(...)
    local ok, x = coroutine.resume(co, ...)
    if not ok then
      if done then done(x) else vim.notify('Hone: ' .. tostring(x), vim.log.levels.ERROR) end
    elseif coroutine.status(co) == 'dead' then
      if done then done(nil, x) end
    else
      x(vim.schedule_wrap(step))
    end
  end
  step()
end
---Waits for `start(go_on)`; only inside M.go.
function M.wait(start) return coroutine.yield(start) end
function M.pause(ms) M.wait(function(on) vim.defer_fn(on, ms) end) end

local running = {}
---Stops every question still being asked.
function M.quit() for p in pairs(running) do pcall(p.kill, p, 15) end end

local function quoted(s) return '"' .. s:gsub('[\\"]', '\\%0'):gsub('\n', '\\n') .. '"' end
function M.escape(s) return (s:gsub('[^%w%-._~]', function(c) return ('%%%02X'):format(c:byte()) end)) end

local WHY = {
  [5] = 'its address is not one', [6] = 'its address is not one', [7] = 'nobody answers there', [28] = 'nobody answers there',
  [35] = 'it answers in another way', [52] = 'Hone stopped in the middle of an answer', [56] = 'Hone stopped in the middle of an answer', [90] = 'this is not the tablet you paired with',
}

---Asks the tablet `at` ({ address, port, pin, token }). `o`: body (a table), send (a file), save (a file), wait (seconds).
---Gives the answer's number (0: none) and what it says: a table, with `error` when it isn't what was asked for.
function M.ask(at, method, path, o)
  o = o or {}
  local rm
  -- the secret goes in on curl's own input, where no other program can read it
  local conf = {
    'url = ' .. quoted(('https://%s:%d%s'):format(at.address, at.port, path)), 'request = ' .. quoted(method),
    'silent', 'insecure', 'noproxy = "*"', 'connect-timeout = 4', 'max-time = ' .. (o.wait or 120), 'write-out = "\\n%{http_code}"',
  }
  -- "insecure" only leaves out the authorities: whose key it is gets checked here
  if at.pin then conf[#conf + 1] = 'pinnedpubkey = ' .. quoted(at.pin) end
  if at.token then conf[#conf + 1] = 'header = ' .. quoted('Authorization: Bearer ' .. at.token) end
  local send = o.send
  if o.body then
    rm = vim.fn.tempname(); send = rm
    local f = assert(io.open(rm, 'wb')); f:write(vim.json.encode(o.body)); f:close()
    conf[#conf + 1] = 'header = "Content-Type: application/json"'
  end
  if send then conf[#conf + 1] = 'data-binary = ' .. quoted('@' .. send); conf[#conf + 1] = 'header = "Expect:"' elseif method == 'POST' then conf[#conf + 1] = 'data = ""' end
  if o.save then conf[#conf + 1] = 'output = ' .. quoted(o.save) end
  local p
  local r = M.wait(function(on)
    local ok, x = pcall(vim.system, { vim.g.hone_curl or 'curl', '-q', '--config', '-' }, { stdin = table.concat(conf, '\n') .. '\n' }, on)
    if ok then p = x; running[p] = true; if o.started then o.started(p) end else on({ code = -1 }) end
  end)
  if p then running[p] = nil end
  if rm then os.remove(rm) end
  if r.code == -1 then return 0, { error = 'curl is missing' } end
  if r.code ~= 0 then return 0, { error = WHY[r.code] or ('curl stopped with ' .. r.code), exit = r.code } end
  local text, code = r.stdout:match('^(.*)\n(%d+)$')
  code = tonumber(code) or 0
  if o.save then return code, {} end
  local ok, body = pcall(vim.json.decode, text, { luanil = { object = true, array = true } })
  return code, ok and type(body) == 'table' and body or { error = 'it answers in another way' }
end

-- ---------- finding it ----------

local SERVICE = '_hone._tcp.local'
local function name(s) local out = {}; for l in s:gmatch('[^.]+') do out[#out + 1] = string.char(#l) .. l end; return table.concat(out) .. '\0' end
---The question "who has Hone?" as multicast DNS asks it, wanting the answer sent straight back.
function M.query() return '\0\0\0\0\0\1\0\0\0\0\0\0' .. name(SERVICE) .. '\0\12\128\1' end

---What a multicast DNS answer says of tablets: { name, address, port, pin }.
function M.read(s, from)
  local function u16(i) return (s:byte(i) or 0) * 256 + (s:byte(i + 1) or 0) end
  local function label(i, deep)
    local out, after = {}, nil
    for _ = 1, 40 do
      local n = s:byte(i); if not n then return nil end
      if n == 0 then return table.concat(out, '.'), after or i + 1 end
      if n >= 192 then after = after or i + 2; i = (n - 192) * 256 + (s:byte(i + 1) or 0) + 1 else out[#out + 1] = s:sub(i + 1, i + n); i = i + n + 1 end
    end
  end
  if #s < 12 then return {} end
  local i = 13
  for _ = 1, u16(5) do local _, j = label(i); if not j then return {} end; i = j + 4 end
  local srv, txt, a = {}, {}, {}
  for _ = 1, u16(7) + u16(9) + u16(11) do
    local n, j = label(i); if not j then break end
    local kind, len = u16(j), u16(j + 8); local d = j + 10
    if kind == 33 then srv[#srv + 1] = { name = n, port = u16(d + 4), host = label(d + 6) }
    elseif kind == 16 then
      local k = d; while k < d + len do local m = s:byte(k) or 0; local key, v = s:sub(k + 1, k + m):match('^([^=]+)=(.*)$'); if key then txt[n] = txt[n] or {}; txt[n][key] = v end; k = k + m + 1 end
    elseif kind == 1 and len == 4 then a[n] = table.concat({ s:byte(d, d + 3) }, '.') end
    i = d + len
  end
  local out = {}
  for _, v in ipairs(srv) do
    if v.name:lower():sub(-#SERVICE) == SERVICE then
      out[#out + 1] = { name = v.name:sub(1, -#SERVICE - 2), address = a[v.host] or from, port = v.port, pin = (txt[v.name] or {}).pin }
    end
  end
  return out
end

local function avahi(text, add)
  for l in text:gmatch('[^\n]+') do
    local f = vim.split(l, ';', { plain = true })
    if f[1] == '=' and f[3] == 'IPv4' then
      add({ name = f[4]:gsub('\\(%d%d%d)', function(n) return string.char(tonumber(n)) end), address = f[8], port = tonumber(f[9]), pin = (f[10] or ''):match('pin=([^"]*)') })
    end
  end
end

---Every tablet with Hone's syncing on, on this network. Waits at most three seconds.
function M.find()
  local found, seen = {}, {}
  local function add(t) local k = t.address .. ':' .. t.port; if not seen[k] then seen[k] = true; found[#found + 1] = t end end
  local udp = vim.uv.new_udp('udp4')
  udp:bind('0.0.0.0', 0)
  udp:recv_start(function(_, data, from) if data then for _, t in ipairs(M.read(data, from and from.ip)) do add(t) end end end)
  local q = M.query()
  local function send() pcall(udp.send, udp, q, vim.g.hone_mdns or '224.0.0.251', 5353, function() end) end
  send(); vim.defer_fn(function() if not udp:is_closing() then send() end end, 700)
  -- a firewall may keep the answers from Neovim; the system's own finder gets them
  local waiting = 0
  if vim.fn.executable('avahi-browse') == 1 then
    waiting = 1
    vim.system({ 'avahi-browse', '-rpt', '_hone._tcp' }, { timeout = 2800, text = true }, function(r) avahi(r.stdout or '', add); waiting = 0 end)
  end
  local t0 = vim.uv.now()
  while vim.uv.now() - t0 < 3000 do
    M.pause(100)
    if #found > 0 and (waiting == 0 or vim.uv.now() - t0 > 1200) then break end
  end
  udp:close()
  return found
end
return M
