// ==UserScript==
// @name         Threads - Clean Copied Share Link
// @namespace    https://github.com/chilapho/threads-clean-share-link
// @version      1.0.1
// @description  Resolves Threads /share/ links copied from the share menu, removes the xmt parameter, and copies the clean post URL.
// @author       chilapho
// @license      MIT
// @homepageURL  https://github.com/chilapho/threads-clean-share-link
// @supportURL   https://github.com/chilapho/threads-clean-share-link/issues
// @downloadURL  https://raw.githubusercontent.com/chilapho/threads-clean-share-link/main/threads-clean-share-link.user.js
// @updateURL    https://raw.githubusercontent.com/chilapho/threads-clean-share-link/main/threads-clean-share-link.user.js
// @match        https://www.threads.com/*
// @match        https://threads.com/*
// @match        https://www.threads.net/*
// @match        https://threads.net/*
// @connect      threads.com
// @connect      threads.net
// @grant        GM_xmlhttpRequest
// @grant        GM_setClipboard
// @grant        unsafeWindow
// @run-at       document-start
// ==/UserScript==

(function () {
    'use strict';

    const win = typeof unsafeWindow !== 'undefined' ? unsafeWindow : window;

    // Query parameters to strip from the resolved Threads URL (case-insensitive)
    const PARAMS_TO_REMOVE = new Set(['xmt', 'slof']);

    // Cache resolved share links so duplicate triggers or re-copies are instant
    const resolvedCache = new Map();
    const inFlight = new Map();

    function exposeToPage(fn) {
        return typeof exportFunction === 'function' ? exportFunction(fn, win) : fn;
    }

    function isThreadsHost(hostname) {
        return /^(?:www\.)?threads\.(?:com|net)$/i.test(hostname);
    }

    function parseThreadsUrl(text) {
        if (typeof text !== 'string') return null;
        const trimmed = text.trim();
        if (!/^https?:\/\//i.test(trimmed)) return null;
        try {
            const url = new URL(trimmed);
            return isThreadsHost(url.hostname) ? url : null;
        } catch {
            return null;
        }
    }

    function isShareRedirectUrl(text) {
        const url = parseThreadsUrl(text);
        if (!url) return false;
        return /^\/(?:share|t)\/[^/]+/i.test(url.pathname);
    }

    function stripTrackingParams(rawUrl) {
        const url = parseThreadsUrl(rawUrl);
        if (!url) return null;

        let changed = false;
        for (const key of [...url.searchParams.keys()]) {
            if (PARAMS_TO_REMOVE.has(key.toLowerCase())) {
                url.searchParams.delete(key);
                changed = true;
            }
        }
        return { url: url.href, changed };
    }

    function isValidResolvedUrl(candidateUrl, originalUrl) {
        if (!candidateUrl || candidateUrl === originalUrl) return false;
        const url = parseThreadsUrl(candidateUrl);
        if (!url) return false;
        return !/^\/(?:share|t|login)\b/i.test(url.pathname);
    }

    function getHeader(headersStr, name) {
        if (!headersStr) return null;
        const regex = new RegExp(`^${name}:\\s*(.+)$`, 'im');
        const match = headersStr.match(regex);
        return match ? match[1].trim() : null;
    }

    function extractUrlFromHtml(html) {
        if (!html) return null;
        const patterns = [
            /<link[^>]+rel=["']canonical["'][^>]+href=["']([^"']+)["']/i,
            /<meta[^>]+property=["']og:url["'][^>]+content=["']([^"']+)["']/i,
            /<meta[^>]+http-equiv=["']refresh["'][^>]+content=["'][^"']*url=([^"';\s]+)/i,
        ];
        for (const pattern of patterns) {
            const match = html.match(pattern);
            if (match && match[1]) {
                return match[1].replace(/&amp;/g, '&');
            }
        }
        return null;
    }

    const NAVIGATE_HEADERS = {
        Accept: 'text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8',
        'Sec-Fetch-Dest': 'document',
        'Sec-Fetch-Mode': 'navigate',
        'Sec-Fetch-Site': 'none',
        'Sec-Fetch-User': '?1',
        'Upgrade-Insecure-Requests': '1',
    };

    function gmRequest(details) {
        return new Promise((resolve, reject) => {
            GM_xmlhttpRequest({
                ...details,
                headers: {
                    ...NAVIGATE_HEADERS,
                    ...(details.headers || {}),
                },
                onload: resolve,
                onerror: reject,
                ontimeout: reject,
                timeout: 10000,
            });
        });
    }

    async function resolveShareRedirect(shareUrl) {
        // 1. Try a single-hop manual redirect first (reads Location header without loading the post)
        try {
            const manualRes = await gmRequest({
                method: 'GET',
                url: shareUrl,
                redirect: 'manual',
            });
            const loc = getHeader(manualRes.responseHeaders, 'location');
            if (loc) {
                const resolved = new URL(loc, shareUrl).href;
                if (isValidResolvedUrl(resolved, shareUrl)) {
                    return resolved;
                }
            }
        } catch {
            // Fall through if the browser/manager blocks manual redirects
        }

        // 2. Fallback: HEAD request following redirects (no HTML body downloaded)
        try {
            const headRes = await gmRequest({
                method: 'HEAD',
                url: shareUrl,
                redirect: 'follow',
            });
            if (isValidResolvedUrl(headRes.finalUrl, shareUrl)) {
                return headRes.finalUrl;
            }
        } catch {
            // Fall through to GET
        }

        // 3. Final fallback: GET request following redirects
        const getRes = await gmRequest({
            method: 'GET',
            url: shareUrl,
            redirect: 'follow',
        });
        if (isValidResolvedUrl(getRes.finalUrl, shareUrl)) {
            return getRes.finalUrl;
        }

        const htmlUrl = extractUrlFromHtml(getRes.responseText);
        if (htmlUrl && isValidResolvedUrl(htmlUrl, shareUrl)) {
            return htmlUrl;
        }

        return shareUrl;
    }

    function resolveAndClean(shareUrl) {
        const key = shareUrl.trim();
        if (resolvedCache.has(key)) {
            return Promise.resolve(resolvedCache.get(key));
        }
        if (inFlight.has(key)) {
            return inFlight.get(key);
        }

        const promise = resolveShareRedirect(key)
            .then((resolvedUrl) => {
                const cleaned = stripTrackingParams(resolvedUrl);
                const finalUrl = cleaned ? cleaned.url : resolvedUrl;
                if (finalUrl !== key) {
                    resolvedCache.set(key, finalUrl);
                }
                console.debug('[Threads Clean Share Link]', key, '->', finalUrl);
                return finalUrl;
            })
            .finally(() => {
                inFlight.delete(key);
            });

        inFlight.set(key, promise);
        return promise;
    }

    function writeClipboard(text) {
        GM_setClipboard(text, 'text');
    }

    function handleCopiedTextAsync(text) {
        if (isShareRedirectUrl(text)) {
            resolveAndClean(text)
                .then((cleanUrl) => writeClipboard(cleanUrl))
                .catch((err) => console.warn('[Threads Clean Share Link] Failed to resolve:', err));
            return true;
        }
        const cleaned = stripTrackingParams(text);
        if (cleaned && cleaned.changed) {
            writeClipboard(cleaned.url);
            return true;
        }
        return false;
    }

    // 1. Intercept navigator.clipboard.writeText (modern Clipboard API)
    const clipboardProto = win.Clipboard && win.Clipboard.prototype;
    if (clipboardProto && typeof clipboardProto.writeText === 'function') {
        const origWriteText = clipboardProto.writeText;
        clipboardProto.writeText = exposeToPage(function (text) {
            if (typeof text === 'string') {
                if (isShareRedirectUrl(text)) {
                    return new win.Promise((resolve) => {
                        resolveAndClean(text)
                            .then((cleanUrl) => {
                                writeClipboard(cleanUrl);
                                resolve();
                            })
                            .catch(() => {
                                writeClipboard(text);
                                resolve();
                            });
                    });
                }

                const cleaned = stripTrackingParams(text);
                if (cleaned && cleaned.changed) {
                    return origWriteText.call(this, cleaned.url);
                }
            }
            return origWriteText.call(this, text);
        });
    }

    // 2. Intercept navigator.clipboard.write (ClipboardItem with text/plain only)
    if (clipboardProto && typeof clipboardProto.write === 'function') {
        const origWrite = clipboardProto.write;
        clipboardProto.write = exposeToPage(function (items) {
            if (
                Array.isArray(items) &&
                items.length === 1 &&
                items[0] &&
                Array.isArray(items[0].types) &&
                items[0].types.length === 1 &&
                items[0].types[0] === 'text/plain'
            ) {
                return new win.Promise((resolve, reject) => {
                    items[0]
                        .getType('text/plain')
                        .then((blob) => blob.text())
                        .then((text) => {
                            if (isShareRedirectUrl(text)) {
                                return resolveAndClean(text).then((cleanUrl) => {
                                    writeClipboard(cleanUrl);
                                    resolve();
                                });
                            }
                            const cleaned = stripTrackingParams(text);
                            if (cleaned && cleaned.changed) {
                                writeClipboard(cleaned.url);
                                resolve();
                                return;
                            }
                            return origWrite.call(this, items).then(resolve, reject);
                        })
                        .catch(() => origWrite.call(this, items).then(resolve, reject));
                });
            }
            return origWrite.call(this, items);
        });
    }

    // 3. Intercept DataTransfer.prototype.setData (used inside custom `copy` event handlers)
    const dtProto = win.DataTransfer && win.DataTransfer.prototype;
    if (dtProto && typeof dtProto.setData === 'function') {
        const origSetData = dtProto.setData;
        dtProto.setData = exposeToPage(function (format, data) {
            if (format === 'text/plain' && typeof data === 'string') {
                if (isShareRedirectUrl(data)) {
                    handleCopiedTextAsync(data);
                } else {
                    const cleaned = stripTrackingParams(data);
                    if (cleaned && cleaned.changed) {
                        data = cleaned.url;
                    }
                }
            }
            return origSetData.call(this, format, data);
        });
    }

    // 4. Intercept document.execCommand('copy') (legacy hidden-textarea copy fallback)
    const docProto = win.Document && win.Document.prototype;
    if (docProto && typeof docProto.execCommand === 'function') {
        const origExecCommand = docProto.execCommand;
        docProto.execCommand = exposeToPage(function (commandId, showUI, value) {
            let copiedText = '';
            if (typeof commandId === 'string' && commandId.toLowerCase() === 'copy') {
                try {
                    const sel = win.getSelection && win.getSelection().toString();
                    const active = win.document.activeElement;
                    if (sel) {
                        copiedText = sel;
                    } else if (active && typeof active.value === 'string') {
                        copiedText = active.value;
                    }
                } catch {
                    // Ignore selection read errors
                }
            }

            const result = origExecCommand.call(this, commandId, showUI, value);

            if (copiedText) {
                handleCopiedTextAsync(copiedText);
            }
            return result;
        });
    }
})();
