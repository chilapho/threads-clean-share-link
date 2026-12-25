# Threads - Clean Copied Share Link

A Tampermonkey userscript that resolves shortened Threads share links copied via **Share → Copy link** (`https://www.threads.com/share/...`), strips profile-linking tracking parameters (`xmt` and `slof`), and writes the clean post URL (`https://www.threads.com/@user/post/...`) directly to your clipboard.

## Install

1. Install [Tampermonkey](https://www.tampermonkey.net/).
2. Click the direct install link:
   **[Install `threads-clean-share-link.user.js`](https://raw.githubusercontent.com/chilapho/threads-clean-share-link/main/threads-clean-share-link.user.js)**
3. Confirm installation in Tampermonkey.

## How it works

1. Intercepts clipboard copy methods on `threads.com` and `threads.net` (`navigator.clipboard.writeText`, `navigator.clipboard.write`, `DataTransfer.prototype.setData`, and `document.execCommand('copy')`), while leaving non-link copies (such as copying an image) untouched.
2. Detects `/share/` (and `/t/`) redirect URLs and resolves them via `GM_xmlhttpRequest` (trying a single-hop manual `Location` header read first, with `HEAD` and `GET` fallbacks).
3. Strips `xmt` and `slof` query parameters from the resolved URL.
4. Writes the clean post URL to the clipboard via `GM_setClipboard` and caches resolved links in memory so re-copies are instant.

## License

[MIT](LICENSE)
