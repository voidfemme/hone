# vimwiki-hone

Keeps a [vimwiki](https://github.com/vimwiki/vimwiki) and the pages of Hone, on a tablet, the same. Write by hand on one, type on the other. Vimwiki itself stays exactly as it is; this only adds a panel.

It needs Neovim 0.10 or newer, `curl`, and Hone on the same network. Wikis in Markdown and in vimwiki's own syntax both work.

## Setting it up

The plugin is this folder. With lazy.nvim:

```lua
{ dir = '~/path/to/hone/vimwiki-hone', opts = {}, main = 'hone' }
```

or without a plugin manager, in `init.lua`:

```lua
vim.opt.rtp:append(vim.fn.expand('~/path/to/hone/vimwiki-hone'))
```

Then once:

1. On the tablet: settings, machine, turn on **sync with a wiki**, press **pair a computer**.
2. In Neovim: `:Hone pair`. If it finds nothing, `:Hone pair 192.168.1.20` with the address the tablet shows.
3. Both show a number. If it is the same, say so on the tablet.

## Using it

`:Hone` opens the panel. It shows what changed here, on the tablet, and on both. **s** syncs. That is all there is to it: no commits, no branches.

- Different words changed on both are joined. Where the same words changed you choose: tablet, computer or both. Only that page waits.
- Nothing is deleted on the other side until you say so in the panel.
- Every sync can be undone, all of it or a page at a time, under **history**.
- Lines nobody changed stay as they are, letter for letter.
- While they are connected Neovim wears the tablet's theme, your code colours fitted to it. `:HoneTheme` turns that off and on.

`;;two words;;` come out in your own handwriting on the tablet. `:help hone` has the rest.

## In the wiki's folder

| | |
|---|---|
| `Hone/` | pages begun on the tablet |
| `Hone/themes/`, `Hone/palettes.txt` | themes and palettes, for the tablet |
| `.hone/ink/` | drawings, as pictures the pages show |
| `.hone/last/`, `.hone/history/` | the pages as they were at the last sync, and what each sync changed |

The secret the tablet knows this computer by is not in there. It is in Neovim's own data folder, readable only by you.
