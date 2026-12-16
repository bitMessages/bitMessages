# Noto animated emoji

The `*.json` files in this folder are Lottie animations from Google's Noto Emoji Animation set
(https://googlefonts.github.io/noto-emoji-animation/, which states the license, served at
`https://fonts.gstatic.com/s/e/notoemoji/latest/<code>/lottie.json`).

- Artwork: Copyright Google LLC.
- License: Creative Commons Attribution 4.0 International (CC BY 4.0),
  https://creativecommons.org/licenses/by/4.0/
- Changes: none. The files were downloaded on 2026-12-16 and are stored byte for byte; only the file name was
  shortened to `<code>.json`.

Each file name is the emoji's code points in lowercase hex joined by `_`, as Google names them (`2764_fe0f.json`
is ❤️). `AnimatedEmoji.kt` in `shared/ui` looks a file up by that name, then by the name without `fe0f`.

The set holds 124 common emoji. Nine that were asked for have no animation on Google's server and are not here:
🤦 🤷 ☀️ 💰 🙋 🎄 🐶 🎵 💤. Those, and every other emoji, show in the system emoji font.

To add an emoji, download its `lottie.json` from the address above, save it here as `<code>.json` and keep this
notice. Do not add files from any other emoji set without checking its license first (see
`docs/licenses/dependency-audit.md`).
