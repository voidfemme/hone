-- The plugin against Hone's own end, without a tablet. Run by ./gradlew :hone-core:testDebugUnitTest --tests '*PluginTest'
local here = vim.fs.dirname(vim.fs.dirname(vim.fs.normalize(debug.getinfo(1, 'S').source:sub(2))))
vim.opt.rtp:prepend(here); vim.cmd('runtime plugin/hone.lua'); vim.o.swapfile = false; vim.o.columns = 160; vim.o.lines = 50
local tmp = vim.env.HONE_TMP; local wiki = tmp .. '/wiki/'; vim.fn.mkdir(wiki, 'p')
local said = {}; vim.notify = function(s) said[#said + 1] = s end
local F, N, Y, T = require('hone.files'), require('hone.net'), require('hone.sync'), require('hone.theme')

local failed, count = 0, 0
local function eq(a, b, what) if not vim.deep_equal(a, b) then error(('%s\n  should be %s\n  but is    %s'):format(what or '', vim.inspect(a), vim.inspect(b)), 2) end end
local function yes(x, what) if not x then error((what or 'not so') .. '\n  said: ' .. table.concat(said, ' | '), 2) end end
local function test(name, f)
  if vim.env.HONE_ONLY and not name:find(vim.env.HONE_ONLY, 1, true) then return end
  said = {}; count = count + 1; local ok, e = xpcall(f, function(x) return tostring(x) .. '\n' .. debug.traceback() end)
  print((ok and 'ok   ' or 'BAD  ') .. name .. (ok and '' or '\n' .. e)); if not ok then failed = failed + 1 end
end
local function till(what, f, ms) if not vim.wait(ms or 15000, f, 10) then error('waited too long for ' .. what .. '\n  said: ' .. table.concat(said, ' | '), 2) end end
local function put(p, s) F.write(wiki .. p, s) end
local function get(p) return F.read(wiki .. p) end

-- ---------- without a tablet ----------

test('a page is sent only if it can come back as it was', function()
  eq({ 'a\nb\n', true }, { F.text('a\r\nb\r\n') }); eq({ 'é\n', false }, { F.text('é\n') })
  eq({ nil, 'not in UTF-8' }, { F.text('\233t\233') }); eq({ nil, 'not text' }, { F.text('a\0b') }); eq({ nil, 'line ends of two kinds' }, { F.text('a\r\nb\n') })
end)

test('the plan', function()
  local texts = { here = {}, base = {} }
  local function plan(last, here, there, skip)
    local l, h, t = {}, {}, {}
    for p, s in pairs(last) do l[p] = { id = 'i' .. (s.id or p), hash = s[1], ink = '' }; texts.base[p] = s[1] end
    for p, s in pairs(here) do h[p] = { hash = s }; texts.here[p] = s end
    for p, s in pairs(there) do t[#t + 1] = { id = 'i' .. (s.id or p), path = p, hash = s[1], left = s.left, ink = s.ink or '' } end
    local out = {}
    for _, x in ipairs(Y.plan(l, h, t, skip or function() return false end, function(p) return texts.here[p] end, function(p) return texts.base[p] end)) do out[#out + 1] = x.page .. ' ' .. x.does .. (x.from and ' ' .. x.from or '') .. (x.again and ' again' or '') end
    return table.concat(out, ', ')
  end
  local o = { 'one two' }
  eq('a same', plan({ a = o }, { a = 'one two' }, { a = o })); eq('a send', plan({ a = o }, { a = 'x' }, { a = o })); eq('a get', plan({ a = o }, { a = 'one two' }, { a = { 'y' } }))
  eq('a join', plan({ a = o }, { a = 'x' }, { a = { 'y' } })); eq('a same', plan({ a = o }, { a = 'x' }, { a = { 'x' } })); eq('a ink', plan({ a = o }, { a = 'one two' }, { a = { 'one two', ink = 'k' } }))
  eq('a new', plan({}, { a = 'x' }, {})); eq('a born', plan({}, {}, { a = o })); eq('a join', plan({}, { a = 'x' }, { a = o }), 'the same name on both, never synced')
  eq('a gone_here', plan({ a = o }, {}, { a = o })); eq('a gone_there', plan({ a = o }, { a = 'one two' }, {}))
  eq('a born again', plan({ a = o }, {}, { a = { 'y' } }), 'deleted here, changed there: it stays'); eq('a new again', plan({ a = o }, { a = 'x' }, {}), 'and the other way'); eq('', plan({ a = o }, {}, {}))
  eq('b move_there a, b same', plan({ a = o }, { b = 'one two' }, { a = o })); eq('b move_there a, b send', plan({ a = { 'one two three four' } }, { b = 'one two three five' }, { a = { 'one two three four' } }), 'renamed and changed')
  eq('a gone_here, b new', plan({ a = o }, { b = 'all else' }, { a = o })); eq('b move_here a, b same', plan({ a = o }, { a = 'one two' }, { b = { 'one two', id = 'a' } })); eq('b move_here a, b send', plan({ a = o }, { a = 'x' }, { b = { 'one two', id = 'a' } }))
  eq('a left, b left', plan({ a = o }, { a = 'x' }, { a = { 'y', left = true }, b = { 'z' } }, function(p) return p == 'b' end))
end)

test('pictures a page shows', function()
  for _, p in ipairs({ 'img/a.png', 'sub/b c.jpg', 'x.png' }) do put(p, 'p') end
  local w = { dir = wiki }
  eq({ 'img/a.png', 'sub/b c.jpg', 'x.png' }, F.pictures(w, 'sub/p.md', '![](../img/a.png) ![b](b%20c.jpg "t")\n![](http://a.org/x.png) ![](gone.png) ![](../../out.png) ![](/x.png)'))
  eq({ 'img/a.png' }, F.pictures(w, 'p.wiki', '{{file:img/a.png|a}} {{{code}}}')); vim.fn.delete(wiki, 'rf'); vim.fn.mkdir(wiki, 'p')
end)

test('a tablet that says so on the network is found', function()
  local function n(s) local o = ''; for l in s:gmatch('[^.]+') do o = o .. string.char(#l) .. l end; return o .. '\0' end
  local function rr(name, kind, data) return name .. '\0' .. string.char(kind) .. '\0\1\0\0\0\120' .. string.char(math.floor(#data / 256), #data % 256) .. data end
  local inst = '\11Hone on Tab\192\12' -- its end is the question's name
  local answer = '\0\0\132\0\0\1\0\1\0\0\0\3' .. n('_hone._tcp.local') .. '\0\12\0\1' .. rr('\192\12', 12, inst) .. rr(inst, 33, '\0\0\0\0\189\242' .. n('tab.local')) .. rr(inst, 16, '\8pin=abc=') .. rr(n('tab.local'), 1, '\127\0\0\9')
  local want = { { name = 'Hone on Tab', address = '127.0.0.9', port = 48626, pin = 'abc=' } }
  eq(want, N.read(answer, '1.2.3.4')); for i = 1, #answer do N.read(answer:sub(1, i)) end
  local udp = vim.uv.new_udp(); local ok = pcall(function() assert(udp:bind('127.0.0.1', 5353)) end)
  if ok then
    udp:recv_start(function(_, d, from) if d == N.query() then udp:send(answer, from.ip, from.port, function() end) end end)
    vim.g.hone_mdns = '127.0.0.1'; local all; N.go(function() all = N.find() end); till('the answer', function() return all end); eq(want, all); udp:close(); vim.g.hone_mdns = nil
  end
end)

test('colours are put on and taken off', function()
  for _, cs in ipairs({ 'default', 'habamax', 'retrobox' }) do
    vim.cmd.colorscheme(cs); vim.api.nvim_set_hl(0, 'MyOwn', { fg = '#123456', italic = true })
    local function now() return { vim.api.nvim_get_hl(0, {}), vim.o.background, vim.g.colors_name or '' } end
    local was = now()
    for _, fit in ipairs({ true, false }) do T.wear(T.of('mode = dark\npage = #101820ff\nink = #f0f0f0ff'), fit); eq(0x101820, vim.api.nvim_get_hl(0, { name = 'Normal' }).bg); T.wear(T.of(), fit) end
    T.take_off(); local is = now()
    for k, v in pairs(is[1]) do if was[1][k] == nil and next(v) then error('left behind: ' .. k) end end
    for k, v in pairs(was[1]) do eq(v, is[1][k] or {}, k) end
    eq({ was[2], was[3] }, { is[2], is[3] })
  end
  vim.cmd.colorscheme('default')
end)

-- ---------- with one ----------

local job, answers = nil, {}
local function tablet(...)
  local n = #answers; vim.fn.chansend(job, table.concat({ ... }, '\t') .. '\n'); till('the tablet', function() return #answers > n end)
  local a = answers[#answers].is; if type(a) == 'table' and a.error then error(a.error, 2) end; return a
end
local rest = ''
job = vim.fn.jobstart(vim.list_extend(vim.split(vim.env.HONE_TABLET, '\n'), { tmp .. '/tablet' }), { on_stdout = function(_, d)
  d[1] = rest .. d[1]; rest = table.remove(d)
  for _, l in ipairs(d) do local ok, x = pcall(vim.json.decode, l, { luanil = { object = true } }); if ok then answers[#answers + 1] = x end end
end, on_stderr = function(_, d) local s = table.concat(d, '\n'); if s ~= '' then io.write('tablet: ', s) end end })
till('the tablet', function() return #answers > 0 end, 30000)
local port = answers[1].port

local hone = require('hone'); hone.setup({ wiki = { path = wiki, ext = '.md', syntax = 'markdown' }, colour = 'labels' })
local S, P = hone.state, require('hone.panel')
local function idle() till('quiet', function() return not S.busy and not S.connecting and not S.pairing end) end
local function sync() idle(); local e, d, over; hone.sync(function(a, b) e, d, over = a, b, true end); till('the sync', function() return over end, 60000); if e then error(e, 2) end; return d end
local function shows(s) return table.concat(P.lines(), '\n'):find(s, 1, true) ~= nil end
local function sees(s) if not shows(s) then error('no "' .. s .. '" in\n' .. table.concat(P.lines(), '\n'), 2) end end
local INDEX = '# My wiki\n\n- [ ] water   the plants\n- [X] sleep\n\nSee [[Garden]] and [bread](recipes/Bread).\nA second line,\nand a third.\n\n```\ncode  stays\n```\n'

test('pairing', function()
  put('index.md', INDEX); put('Garden.md', 'Beans in a row.\r\nPeas.\r\n'); put('recipes/Bread.md', 'Flour\n\n![](../img/loaf.png)\n'); put('img/loaf.png', 'not really a picture'); put('odd.md', '\233'); put('.hidden/x.md', 'no'); put('notes.txt', 'no')
  hone.command({}); yes(P.shown()); vim.cmd('wincmd p'); sees(('No tablet yet'))
  hone.pair('127.0.0.1:' .. port); till('a no', function() return not S.pairing end); sees(('Open the wiki page')); tablet('pairing')
  hone.pair('127.0.0.1:' .. port); till('digits', function() return S.pairing and S.pairing.digits end)
  eq(tablet('digits'), S.pairing.digits); sees((S.pairing.digits:sub(1, 3) .. ' ' .. S.pairing.digits:sub(4))); tablet('no'); till('the no', function() return not S.pairing end); yes(not hone.paired())
  tablet('pairing'); hone.pair('127.0.0.1:' .. port); till('digits', function() return S.pairing and S.pairing.digits end); tablet('yes')
  till('paired', function() return hone.paired() and S.online and not S.connecting end); eq('Test tablet', S.device)
  local f = vim.fn.glob(vim.fn.stdpath('data') .. '/hone/*.json'); eq(tonumber('600', 8), vim.uv.fs_stat(f).mode % 512, 'only yours'); yes(F.read(f):find(S.at.token, 1, true))
end)

test('before anything is sent it says what would be', function()
  idle(); eq({}, tablet('pages')); sees(('to the tablet')); sees(('Garden')); sees(('not in UTF-8')); yes(vim.uv.fs_stat(wiki .. '.hone') == nil, 'nothing was written')
end)

test('the whole wiki goes over and no file changes', function()
  local was = { get('index.md'), get('Garden.md'), get('recipes/Bread.md') }
  local d = sync(); eq({ 3, 0, 0 }, { d.to, d.from, d.joined }); eq({ 'Garden.md', 'index.md', 'recipes/Bread.md' }, tablet('pages'))
  eq(was, { get('index.md'), get('Garden.md'), get('recipes/Bread.md') }); eq(INDEX, tablet('text', 'index.md')); eq('Beans in a row.\nPeas.\n', tablet('text', 'Garden.md')); eq(was[3], tablet('text', 'recipes/Bread.md'))
  eq(INDEX, get('.hone/last/index.md')); d = sync(); eq({ 0, 0, 0, 0 }, { d.to, d.from, d.joined, #F.history(S.wiki) - 1 }, 'the second time there is nothing to do')
end)

test('an edit on either side goes to the other', function()
  vim.cmd.edit(wiki .. 'Garden.md'); local b = vim.api.nvim_get_current_buf()
  tablet('word', 'Garden.md', 'Beans', 'Tomatoes'); local d = sync(); eq(1, d.from); eq('Tomatoes in a row.\r\nPeas.\r\n', get('Garden.md'), 'its line ends stay')
  eq('Tomatoes in a row.', vim.api.nvim_buf_get_lines(b, 0, 1, false)[1], 'the open page shows it'); yes(not vim.bo[b].modified)
  vim.api.nvim_buf_set_lines(b, 1, 2, false, { 'Sweet peas.' }); d = sync(); eq(1, d.to, 'typed and not saved yet'); eq('Tomatoes in a row.\nSweet peas.\n', tablet('text', 'Garden.md'))
  tablet('new', 'Thoughts', 'on the bus'); d = sync(); eq('on the bus\n', get('Hone/Thoughts.md')); eq(1, d.from)
end)

test('different words changed on both are joined', function()
  put('index.md', (INDEX:gsub('sleep', 'sleep well'))); tablet('word', 'index.md', 'third.', 'fourth.')
  local d = sync(); eq({ 0, 1 }, { d.to, d.joined }); local want = INDEX:gsub('sleep', 'sleep well'):gsub('third', 'fourth'); eq(want, get('index.md')); eq(want, tablet('text', 'index.md'))
end)

test('the same word changed on both waits for you', function()
  local was = get('Hone/Thoughts.md'); put('Hone/Thoughts.md', 'on the train\n'); tablet('word', 'Hone/Thoughts.md', 'bus', 'boat'); put('Garden.md', 'Only leeks.\r\n')
  local d = sync(); eq({ 1, 1 }, { d.clash, d.to }, 'the others go through'); eq('on the train\n', get('Hone/Thoughts.md')); eq('on the boat\n', tablet('text', 'Hone/Thoughts.md'))
  sees(('boat')); sees(('train')); P.press('Hone/Thoughts 1: both'); P.press('these'); idle(); eq('on the boat train\n', get('Hone/Thoughts.md')); eq('on the boat train\n', tablet('text', 'Hone/Thoughts.md')); eq({}, S.clashes)
  put('Hone/Thoughts.md', 'on the hill\n'); tablet('word', 'Hone/Thoughts.md', 'boat', 'sea'); tablet('word', 'Hone/Thoughts.md', 'train', 'shore'); sync(); P.press('Hone/Thoughts 1: computer'); P.press('these'); idle(); eq('on the hill\n', tablet('text', 'Hone/Thoughts.md'))
end)

test('a sync can be undone, all of it or one page', function()
  tablet('word', 'Hone/Thoughts.md', 'hill', 'roof'); tablet('write', 'Garden.md', 'And garlic.'); sync(); eq('on the roof\n', get('Hone/Thoughts.md'))
  hone.command({ 'undo' }); eq('on the hill\n', get('Hone/Thoughts.md')); eq('Only leeks.\r\n', get('Garden.md'))
  local d = sync(); eq(2, d.to); eq('on the hill\n', tablet('text', 'Hone/Thoughts.md'))
  tablet('word', 'Hone/Thoughts.md', 'hill', 'wall'); tablet('write', 'Garden.md', 'And mint.'); sync()
  P.open('history'); vim.cmd('wincmd p'); P.press('sync 1'); sees(('Garden')); hone.undo(F.history(S.wiki)[1], 'Hone/Thoughts.md'); eq('on the hill\n', get('Hone/Thoughts.md')); yes(get('Garden.md'):find('mint')); sync(); P.press('sync')
end)

test('a rename keeps the page and its ink', function()
  tablet('new', 'Plan', 'written by hand'); sync(); eq(3, tablet('ink', 'Hone/Plan.md')); put('links.md', 'See [[Hone/Plan]].\n'); sync()
  vim.uv.fs_rename(wiki .. 'Hone/Plan.md', wiki .. 'Schemes.md'); put('Schemes.md', 'written by hand today\n'); put('links.md', 'See [[Schemes]].\n'); local n = tablet('removed'); sync()
  eq(3, tablet('ink', 'Schemes.md')); eq('written by hand today\n', tablet('text', 'Schemes.md')); eq(n, tablet('removed')); eq('See [[Schemes]].\n', tablet('text', 'links.md'))
  vim.cmd.edit(wiki .. 'Schemes.md'); tablet('title', 'Schemes.md', 'Plots'); sync(); eq(nil, get('Schemes.md')); eq('written by hand today\n', get('Plots.md')); eq('See [[Plots]].\n', get('links.md')); eq('Plots.md', vim.fs.basename(vim.api.nvim_buf_get_name(0)))
end)

test('nothing is deleted without your yes', function()
  local top = tablet('removed'); os.remove(wiki .. 'Plots.md'); sync(); eq(top, tablet('removed')); P.open('sync'); vim.cmd('wincmd p'); idle(); sees(('deleted on one side'))
  P.press('bring back'); sync(); eq('written by hand today\n', get('Plots.md'))
  os.remove(wiki .. 'Plots.md'); hone.look(); idle(); P.press('delete'); sync(); eq(top + 1, tablet('removed')); eq(nil, get('Plots.md'))
  tablet('delete', 'links.md'); sync(); yes(get('links.md'), 'still here'); P.press('bring back'); sync(); eq('See [[Plots]].\n', tablet('text', 'links.md'))
  tablet('delete', 'links.md'); hone.look(); idle(); P.press('delete'); sync(); eq(nil, get('links.md')); hone.undo(); yes(get('links.md'), 'and back from the history'); os.remove(wiki .. 'links.md')
  tablet('delete', 'Hone/Thoughts.md'); put('Hone/Thoughts.md', 'changed since\n'); sync(); eq('changed since\n', tablet('text', 'Hone/Thoughts.md'), 'what was edited stays')
end)

test('pages and folders can be left out', function()
  put('private/diary.md', 'mine\n'); hone.look(); idle(); P.open('pages'); vim.cmd('wincmd p'); hone.leave('private/', true); sync(); yes(not vim.tbl_contains(tablet('pages'), 'private/diary.md'))
  hone.leave('private/', false); sync(); yes(vim.tbl_contains(tablet('pages'), 'private/diary.md'))
  tablet('leave', 'private/diary.md', 'out'); put('private/diary.md', 'mine alone\n'); sync(); eq('mine alone\n', get('private/diary.md')); tablet('leave', 'private/diary.md', 'in'); sync(); eq('mine alone\n', tablet('text', 'private/diary.md'))
end)

test('drawings are pictures here', function()
  tablet('draw', 'Garden.md'); sync(); local at = get('Garden.md'):match('%((%.hone/ink/[^)]+)%)'); yes(at, get('Garden.md')); yes(get(at)); local was = get('Garden.md')
  os.remove(wiki .. at); tablet('redraw', 'Garden.md'); hone.look(); idle(); local d = sync(); eq(1, d.from, 'only the drawing changed'); yes(get(at)); eq(was, get('Garden.md'))
end)

test('themes and palettes', function()
  put('../dusk.txt', 'seed = #334455\npage = #101820\n'); put('../p.txt', '= garden\n#f5c518 yellow\n'); hone.command({ 'import', tmp .. '/dusk.txt' }); hone.command({ 'import', tmp .. '/p.txt' })
  sync(); eq({ 'dusk' }, tablet('themes')); yes(tablet('kept'):find('yellow')); for _, n in ipairs({ 'themes', 'palettes', 'settings', 'pages', 'history', 'sync' }) do P.open(n); vim.cmd('wincmd p'); sees((n)) end
  tablet('palettes', '= garden;#f5c518 yellow;= sea;#1e4fa3 deep'); sync(); yes(get('Hone/palettes.txt'):find('deep')); put('Hone/palettes.txt', '= garden\n#ffffff snow\n'); sync(); yes(get('Hone/palettes.txt'):find('snow')); yes(get('Hone/palettes.txt'):find('deep'))
  eq(0xf3f0e7, vim.api.nvim_get_hl(0, { name = 'Normal' }).bg, 'worn'); tablet('theme', 'Night', 'mode = dark;page = #101820ff'); till('the other theme', function() return vim.api.nvim_get_hl(0, { name = 'Normal' }).bg == 0x101820 end)
  hone.theme('off'); yes(vim.api.nvim_get_hl(0, { name = 'Normal' }).bg ~= 0x101820); hone.theme(''); eq(0x101820, vim.api.nvim_get_hl(0, { name = 'Normal' }).bg)
end)

test('sync now, asked for on the tablet; and a page shown there', function()
  tablet('word', 'index.md', 'plants', 'ferns'); tablet('now'); till('the sync', function() return get('index.md'):find('ferns') end); idle()
  P.close(); vim.cmd.edit(wiki .. 'index.md'); hone.command({ 'show' }); till('it', function() return tablet('shown') == 'index.md' end); eq('Hone', hone.status())
end)

test('what you type while it syncs is not lost', function()
  vim.cmd.edit(wiki .. 'index.md'); tablet('word', 'index.md', 'ferns', 'moss'); idle(); local over; hone.sync(function() over = true end)
  vim.api.nvim_buf_set_lines(0, 0, 1, false, { '# My own wiki' }); till('the sync', function() return over end); eq('# My own wiki', vim.api.nvim_buf_get_lines(0, 0, 1, false)[1])
  sync(); yes(get('index.md'):find('^# My own wiki')); yes(get('index.md'):find('moss')); eq(get('index.md'), tablet('text', 'index.md'))
end)

test('forgotten, and gone', function()
  tablet('forget'); idle(); hone.look(); till('the news', function() return not hone.paired() end); yes(vim.api.nvim_get_hl(0, { name = 'Normal' }).bg ~= 0x101820, 'your own colours are back')
end)

test('another tablet is not taken for the first', function()
  local function files() local t = {}; for p, e in pairs(F.pages(S.wiki)) do t[p] = e.hash or e.why end; return t end
  local l = F.last(S.wiki); l.pin = 'sha256//another'; for _, p in pairs(l.pages) do p.hash = 'x'; p.id = 'doc-000001' end; F.keep(S.wiki, l); local was = files()
  tablet('pairing'); hone.pair('127.0.0.1:' .. port); till('digits', function() return S.pairing and S.pairing.digits end); tablet('yes'); till('paired', function() return hone.paired() and S.online end); idle()
  for _, x in ipairs(S.plan) do yes(x.does == 'same' or x.does == 'ink' or x.does == 'odd', x.page .. ' ' .. x.does) end; sync(); eq(was, files())
end)

S.stop = true; N.quit(); vim.fn.jobstop(job); print(('%d of %d'):format(count - failed, count)); io.stdout:flush(); os.exit(failed == 0 and 0 or 1)
