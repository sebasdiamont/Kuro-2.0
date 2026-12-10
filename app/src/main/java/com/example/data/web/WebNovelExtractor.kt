package com.example.data.web

import android.content.Context
import android.net.Uri
import com.example.data.model.ExtractedNovelChapter
import com.example.data.model.MangaItem
import com.example.data.model.ReadingDirection
import com.example.data.model.StorageType
import com.example.data.model.WebNovelDraft
import com.example.data.parser.FileParserService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.json.JSONTokener
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

object WebNovelExtractor {

    val NOVEL_PAGE_SCANNER_JS = """
        (function() {
          try {
            var url = window.location.href || '';
            var host = (window.location.hostname || '').toLowerCase();
            var siteName = host.replace(/^www\./, '');
            var title = '';
            var author = '';
            var summary = '';
            var ao3WorkId = '';
            var protectedLocked = false;
            var protectionReason = '';
            var chapters = [];

            function textOf(sel, root) {
              var el = (root || document).querySelector(sel);
              return el ? (el.innerText || el.textContent || '').trim() : '';
            }

            function cleanParasFromEl(el) {
              if (!el) return { html: '', plain: '', words: 0 };
              var clone = el.cloneNode(true);
              var bad = clone.querySelectorAll(
                'script, style, noscript, iframe, button, [role="button"], input, select, textarea, svg, ' +
                '.sr-only, [aria-hidden="true"], .landmark, .hidden, [hidden], ' +
                '.chapter-comment, .comments, .comment-marker, .comment-marker-container, .comment-count, .num-comment, ' +
                '[class*="comment-marker"], [class*="inline-comment"], [data-testid*="comment"], ' +
                '.part-footer, .recommendation, .component-wrapper, ' +
                '.para-comment, .comment-num, .j_para_comment, .cha-bts, .author-words, .lock-tip, ' +
                '.actions, ul.actions, .module h3.heading, .ad, [class*="ad-"], [class*="promo"]'
              );
              for (var b = 0; b < bad.length; b++) { bad[b].remove(); }

              // Strip inline numeric comment badges attached inside paragraphs (e.g. Wattpad comment bubbles)
              var badgeNodes = clone.querySelectorAll('p span, p a, p sup, div span, div a');
              for (var bn = 0; bn < badgeNodes.length; bn++) {
                var badge = badgeNodes[bn];
                var bTxt = (badge.innerText || badge.textContent || '').trim();
                var bCls = ((badge.className || '') + ' ' + (badge.getAttribute('aria-label') || '') + ' ' + (badge.getAttribute('data-testid') || '')).toLowerCase();
                if (/^\d{1,5}$/.test(bTxt) && (/comment|badge|count|num|marker|bubble|reply|replies/.test(bCls) || badge.tagName === 'SUP')) {
                  badge.remove();
                }
              }

              var pNodes = clone.querySelectorAll('p, h2, h3, blockquote');
              var lines = [];
              if (pNodes.length > 0) {
                for (var i = 0; i < pNodes.length; i++) {
                  var t = (pNodes[i].innerText || pNodes[i].textContent || '').replace(/\s+/g, ' ').trim();
                  if (t.length > 0) lines.push(t);
                }
              } else {
                var raw = (clone.innerText || clone.textContent || '').split(/\n+/);
                for (var r = 0; r < raw.length; r++) {
                  var rt = raw[r].replace(/\s+/g, ' ').trim();
                  if (rt.length > 0) lines.push(rt);
                }
              }
              var plain = lines.join('\n\n');
              var words = plain.length > 0 ? plain.split(/\s+/).length : 0;
              var html = lines.map(function(l) {
                return '<p>' + l.replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;') + '</p>';
              }).join('\n');
              return { html: html, plain: plain.slice(0, 260), words: words };
            }

            var bodyText = (document.body ? (document.body.innerText || '') : '');
            if (bodyText.indexOf('Checking your browser') !== -1 || bodyText.indexOf('Just a moment...') !== -1 || document.querySelector('#cf-challenge-running, .cf-browser-verification')) {
              protectedLocked = true;
              protectionReason = 'El sitio activó una verificación Cloudflare/anti-bot. Resuelve la verificación en pantalla antes de capturar.';
            }

            if (host.indexOf('archiveofourown.org') !== -1) {
              siteName = 'AO3';
              var wm = url.match(/\/works\/(\d+)/);
              if (wm) ao3WorkId = wm[1];
              title = textOf('.preface h2.title') || textOf('h2.title') || document.title || '';
              author = textOf('.preface h3.byline a[rel="author"]') || textOf('.byline a') || 'AO3 Author';
              summary = textOf('.summary .userstuff') || '';

              var chNodes = document.querySelectorAll('#chapters .chapter');
              if (chNodes.length > 0) {
                for (var c = 0; c < chNodes.length; c++) {
                  var cNode = chNodes[c];
                  var cTitle = textOf('.title', cNode) || ('Capítulo ' + (c + 1));
                  var uNode = cNode.querySelector('.userstuff.module, .userstuff');
                  var parsed = cleanParasFromEl(uNode);
                  if (parsed.words >= 5) {
                    chapters.push({ num: c + 1, title: cTitle, html: parsed.html, plain: parsed.plain, words: parsed.words });
                  }
                }
              } else {
                var single = document.querySelector('#chapters .userstuff, #workskin .userstuff');
                var parsedSingle = cleanParasFromEl(single);
                if (parsedSingle.words >= 5) {
                  chapters.push({ num: 1, title: title || 'Capítulo 1', html: parsedSingle.html, plain: parsedSingle.plain, words: parsedSingle.words });
                }
              }
            } else if (host.indexOf('wattpad.com') !== -1) {
              siteName = 'Wattpad';
              title = textOf('.story-title h1') || textOf('h1') || document.title || '';
              author = textOf('.author-info__username a') || textOf('a[href*="/user/"]') || 'Wattpad';
              var lockedWp = document.querySelector('.paid-story-badge, .coin-wall, .part-locked, [data-testid="paywall"]');
              if (lockedWp) {
                protectedLocked = true;
                protectionReason = 'Este capítulo de Wattpad es de pago o requiere autorización de cuenta.';
              } else {
                var wpContainer = document.querySelector('.panel-reading pre, .part-content pre, pre, article');
                var parsedWp = cleanParasFromEl(wpContainer);
                if (parsedWp.words >= 10) {
                  var chHeading = textOf('.panel-reading h1, h1, h2') || 'Capítulo 1';
                  chapters.push({ num: 1, title: chHeading, html: parsedWp.html, plain: parsedWp.plain, words: parsedWp.words });
                }
              }
            } else if (host.indexOf('webnovel.com') !== -1) {
              siteName = 'Webnovel';
              title = textOf('.cha-tit h1') || textOf('h1') || document.title || '';
              author = textOf('.ell a[href*="/profile/"]') || 'Webnovel';
              var lockedWn = document.querySelector('.j_locked, .lock-tip, .chapter-lock, .pay-box');
              if (lockedWn) {
                protectedLocked = true;
                protectionReason = 'Capítulo VIP bloqueado en Webnovel. Solo se permite extraer texto visible en capítulos públicos desbloqueados.';
              } else {
                var wnContainer = document.querySelector('.cha-words, .cha-content, article');
                var parsedWn = cleanParasFromEl(wnContainer);
                if (parsedWn.words >= 10) {
                  var wnChTitle = textOf('.cha-tit h3, .cha-tit h1') || 'Capítulo 1';
                  chapters.push({ num: 1, title: wnChTitle, html: parsedWn.html, plain: parsedWn.plain, words: parsedWn.words });
                }
              }
            }

            if (!protectedLocked && chapters.length === 0) {
              title = title || textOf('h1') || document.title || 'Novela Web';
              author = author || textOf('[rel="author"], .author, .byline') || siteName;
              var candidates = document.querySelectorAll('article, main, .chapter-content, .entry-content, .post-content, #chapter-content, .story-text, .content');
              var bestEl = null;
              var bestScore = 0;
              for (var k = 0; k < candidates.length; k++) {
                var tLen = (candidates[k].innerText || '').trim().length;
                if (tLen > bestScore) { bestScore = tLen; bestEl = candidates[k]; }
              }
              if (!bestEl) {
                var divs = document.querySelectorAll('div, section');
                for (var d = 0; d < divs.length; d++) {
                  var pCount = divs[d].querySelectorAll(':scope > p').length;
                  var len = (divs[d].innerText || '').length;
                  if (pCount >= 3 && len > bestScore) { bestScore = len; bestEl = divs[d]; }
                }
              }
              var parsedGen = cleanParasFromEl(bestEl || document.body);
              if (parsedGen.words >= 20) {
                chapters.push({ num: 1, title: textOf('h1, h2') || title || 'Capítulo 1', html: parsedGen.html, plain: parsedGen.plain, words: parsedGen.words });
              }
            }

            return JSON.stringify({
              url: url,
              siteName: siteName,
              title: title.slice(0, 140),
              author: author.slice(0, 90),
              summary: summary.slice(0, 500),
              ao3WorkId: ao3WorkId,
              protectedLocked: protectedLocked,
              protectionReason: protectionReason,
              chapters: chapters
            });
          } catch (err) {
            return JSON.stringify({ url: window.location.href || '', siteName: 'Web', title: document.title || '', author: '', summary: '', ao3WorkId: '', protectedLocked: false, protectionReason: '', chapters: [] });
          }
        })();
    """.trimIndent()

    fun parseScannedNovelJson(raw: String?, fallbackUrl: String, fallbackTitle: String): WebNovelDraft? {
        if (raw.isNullOrBlank() || raw == "null") return null
        return runCatching {
            val unwrapped = when (val tok = JSONTokener(raw).nextValue()) {
                is String -> tok
                is JSONObject -> tok.toString()
                else -> raw
            }
            val obj = JSONObject(unwrapped)
            val url = obj.optString("url", fallbackUrl).ifBlank { fallbackUrl }
            val siteName = obj.optString("siteName", "Web")
            val title = obj.optString("title", fallbackTitle).ifBlank { fallbackTitle.ifBlank { "Novela Web" } }
            val author = obj.optString("author", siteName).ifBlank { siteName }
            val summary = obj.optString("summary", "")
            val ao3WorkId = obj.optString("ao3WorkId", "").takeIf { it.isNotBlank() }
            val protectedLocked = obj.optBoolean("protectedLocked", false)
            val protectionReason = obj.optString("protectionReason", "").takeIf { it.isNotBlank() }

            val arr = obj.optJSONArray("chapters")
            val chapters = buildList {
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val item = arr.optJSONObject(i) ?: continue
                        val html = item.optString("html", "")
                        if (html.isBlank()) continue
                        add(
                            ExtractedNovelChapter(
                                id = "nch_${System.currentTimeMillis()}_$i",
                                chapterNumber = item.optInt("num", i + 1),
                                title = item.optString("title", "Capítulo ${i + 1}").ifBlank { "Capítulo ${i + 1}" },
                                htmlBody = html,
                                plainPreview = item.optString("plain", ""),
                                wordCount = item.optInt("words", 0),
                                selected = true
                            )
                        )
                    }
                }
            }

            WebNovelDraft(
                pageUrl = url,
                siteName = siteName,
                title = title,
                author = author,
                summary = summary,
                ao3WorkId = ao3WorkId,
                isProtectedOrLocked = protectedLocked,
                protectionReason = protectionReason,
                chapters = chapters
            )
        }.getOrNull()
    }

    suspend fun downloadAo3OfficialEpub(
        context: Context,
        workId: String,
        fallbackTitle: String,
        seriesId: String?,
        userAgent: String,
        cookies: String
    ): MangaItem = withContext(Dispatchers.IO) {
        val downloadUrl = "https://download.archiveofourown.org/downloads/$workId/work.epub"
        val tempFile = File(context.cacheDir, "ao3_${workId}_${System.currentTimeMillis()}.epub")
        try {
            var currentUrl = downloadUrl
            var redirects = 0
            var successBytes: ByteArray? = null
            while (redirects < 5) {
                val url = URL(currentUrl)
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 12_000
                    readTimeout = 20_000
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", userAgent.ifBlank { "Mozilla/5.0 (Android) KuroLibrary/2.5" })
                    if (cookies.isNotBlank()) setRequestProperty("Cookie", cookies)
                    setRequestProperty("Accept", "application/epub+zip,*/*")
                }
                try {
                    val code = conn.responseCode
                    if (code in 300..399) {
                        val loc = conn.getHeaderField("Location") ?: break
                        currentUrl = URL(url, loc).toString()
                        redirects++
                        continue
                    }
                    if (code !in 200..299) {
                        throw IllegalStateException("AO3 respondió HTTP $code al descargar el EPUB oficial.")
                    }
                    val bytes = conn.inputStream.use { it.readBytes() }
                    if (bytes.size < 200 || bytes[0] != 0x50.toByte() || bytes[1] != 0x4B.toByte()) {
                        throw IllegalStateException("La respuesta de AO3 no es un archivo EPUB válido (puede requerir sesión para obras restringidas).")
                    }
                    successBytes = bytes
                    break
                } finally {
                    conn.disconnect()
                }
            }

            val epubBytes = successBytes
                ?: throw IllegalStateException("No se pudo descargar el EPUB oficial desde AO3.")
            FileOutputStream(tempFile).use { it.write(epubBytes) }

            val safeName = fallbackTitle.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(44).ifBlank { "ao3_$workId" }
            val imported = FileParserService.importDocumentFromUri(
                context = context,
                uri = Uri.fromFile(tempFile),
                strategy = StorageType.INTERNAL,
                defaultDirection = ReadingDirection.LTR
            )
            imported.copy(
                title = if (imported.title.isBlank() || imported.title.startsWith("ao3_")) fallbackTitle else imported.title,
                originalFilename = "${safeName}.epub",
                seriesId = seriesId,
                genre = "Novela",
                tags = (imported.tags + listOf("AO3", "Novela")).distinct()
            )
        } finally {
            runCatching { tempFile.delete() }
        }
    }
}
