-- vimwiki-hone: keeps a vimwiki and the pages of Hone, on a tablet, the same.
if vim.g.loaded_hone or vim.fn.has('nvim-0.10') == 0 then return end
vim.g.loaded_hone = 1

vim.api.nvim_create_user_command('Hone', function(o) require('hone').command(o.fargs) end, {
  nargs = '*', desc = "Hone's panel; or sync, pair, show, import, undo, forget",
  complete = function(lead, line) return require('hone').complete(lead, line) end,
})
vim.api.nvim_create_user_command('HoneTheme', function(o) require('hone').theme(o.args) end, {
  nargs = '?', desc = "Wear the tablet's colours, or stop", complete = function() return { 'on', 'off' } end,
})
local group = vim.api.nvim_create_augroup('hone', {})
vim.api.nvim_create_autocmd('FileType', { group = group, pattern = 'vimwiki', callback = function(a) require('hone').page(a.buf) end })
vim.api.nvim_create_autocmd('Syntax', { group = group, pattern = 'vimwiki', callback = function() require('hone').signs() end })
