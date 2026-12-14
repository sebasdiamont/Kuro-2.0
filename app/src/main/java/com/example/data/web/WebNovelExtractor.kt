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
            var coverUrl = '';
            var ao3WorkId = '';
            var protectedLocked = false;
            var protectionReason = '';
            var chapters = [];

            function absUrl(u) {
              if (!u) return '';
              u = ('' + u).trim();
              if (!u || u.indexOf('javascript:') === 0 || u.indexOf('#') === 0) return '';
              if (u.indexOf('data:image/') === 0) return u;
              try { return new URL(u, url).href; } catch (e) { return ''; }
            }

            function bestImgSrc(imgEl) {
              if (!imgEl) return '';
              var cand = imgEl.getAttribute('data-src') ||
                imgEl.getAttribute('data-original') ||
                imgEl.getAttribute('data-lazy-src') ||
                imgEl.getAttribute('data-cfsrc') ||
                imgEl.getAttribute('src') || '';
              if (!cand) {
                var ss = imgEl.getAttribute('srcset') || '';
                if (ss) cand = ss.split(',')[0].trim().split(/\s+/)[0];
              }
              if (!cand) return '';
              if (/^data:image\/svg/i.test(cand) || /1x1|blank\.gif|spacer|pixel/i.test(cand)) return '';
              var cls = ((imgEl.className || '') + ' ' + (imgEl.getAttribute('alt') || '')).toLowerCase();
              var w = imgEl.naturalWidth || parseInt(imgEl.getAttribute('width') || '0', 10) || 0;
              var h = imgEl.naturalHeight || parseInt(imgEl.getAttribute('height') || '0', 10) || 0;
              if ((w > 0 && w < 44) || (h > 0 && h < 44)) return '';
              if (/avatar|emoji|smilies|emoticon|badge|icon|logo|spinner|loader/.test(cls) && w < 120) return '';
              if (/\/(avatar|avatars|emoji|emojis|badge|badges|icons)\//i.test(cand) && w < 120) return '';
              return absUrl(cand);
            }

            function pickCover(selectors) {
              for (var i = 0; i < selectors.length; i++) {
                var sel = selectors[i];
                if (sel.indexOf('meta[') === 0) {
                  var m = document.querySelector(sel);
                  var mc = m ? (m.getAttribute('content') || '').trim() : '';
                  var u = absUrl(mc);
                  if (u && !/avatar|logo|favicon/i.test(u)) return u;
                } else {
                  var im = document.querySelector(sel);
                  var u2 = bestImgSrc(im);
                  if (u2) return u2;
                }
              }
              return '';
            }

            function textOf(sel, root) {
              var el = (root || document).querySelector(sel);
              return el ? (el.innerText || el.textContent || '').trim() : '';
            }

            function escHtml(s) {
              return s.replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;').replace(/"/g,'&quot;');
            }

            function cleanParasFromEl(el) {
              if (!el) return { html: '', plain: '', words: 0, imgCount: 0 };
              var clone = el.cloneNode(true);
              var totalTextLen = ((clone.innerText || clone.textContent || '').trim()).length || 1;
              var bad = clone.querySelectorAll(
                'script, style, noscript, iframe, form, button, [role="button"], input, select, textarea, svg, ' +
                'nav, header, footer, aside, ' +
                '.sr-only, [aria-hidden="true"], .landmark, .hidden, [hidden], ' +
                '.chapter-comment, .comments, #comments, #disqus_thread, .disqus, .giscus, .utterances, .fb-comments, ' +
                '#respond, .comment-respond, .comment-form, .comment-list, .commentlist, .wp-block-comments, ' +
                '.comment-marker, .comment-marker-container, .comment-count, .num-comment, .reply, .leave-reply, ' +
                '[class*="comment-marker"], [class*="inline-comment"], [class*="comment-box"], [data-testid*="comment"], ' +
                '.part-footer, .recommendation, .recommendations, .related, .related-posts, .component-wrapper, ' +
                '.para-comment, .comment-num, .j_para_comment, .cha-bts, .author-words, .lock-tip, ' +
                '.nav-links, .chapter-nav, .chapternav, .prev-next, .next-prev, .pager, .pagination, .breadcrumb, .breadcrumbs, ' +
                '.toc, .table-of-contents, .share, .sharedaddy, .social-share, [class*="share-"], ' +
                '.cookie, #cookie, .gdpr, .consent, .newsletter, .subscribe, .patreon, .kofi, .ko-fi, .donate, .donation, .support-box, ' +
                '.actions, ul.actions, .module h3.heading, .ad, [class*="ad-"], [class*="promo"]'
              );
              for (var b = 0; b < bad.length; b++) {
                var badEl = bad[b];
                var bLen = ((badEl.innerText || badEl.textContent || '').trim()).length;
                var bTag = (badEl.tagName || '').toUpperCase();
                var isExplicitCommentRoot = badEl.id === 'comments' || badEl.id === 'disqus_thread' || badEl.id === 'respond';
                if (isExplicitCommentRoot || bLen < totalTextLen * 0.48 || (bTag !== 'DIV' && bTag !== 'SECTION')) {
                  badEl.remove();
                }
              }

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

              var blocks = [];
              var plainLines = [];
              var seenImgs = {};
              var imgCount = 0;
              var junkLineRe = /^(?:prev(?:ious)?|next|siguiente|anterior|table of contents|tabla de contenido|leave a reply|deja un comentario|comments?|comentarios?|share this|compartir|donate|patreon|ko-fi|advertisement|publicidad|\d+\s*(?:comments?|comentarios?))$/i;

              function emitText(rawText) {
                var t = (rawText || '').replace(/\s+/g, ' ').trim();
                if (t.length > 0 && !junkLineRe.test(t)) {
                  plainLines.push(t);
                  blocks.push('<p>' + escHtml(t) + '</p>');
                }
              }

              function walkNodes(node) {
                if (!node) return;
                if (node.nodeType === 3) {
                  return;
                }
                if (node.nodeType !== 1) return;
                var tag = (node.tagName || '').toUpperCase();
                if (tag === 'IMG') {
                  var src = bestImgSrc(node);
                  if (src && !seenImgs[src]) {
                    seenImgs[src] = true;
                    imgCount++;
                    var alt = (node.getAttribute('alt') || '').replace(/\s+/g, ' ').trim().slice(0, 120);
                    blocks.push('<p class="epub-img-wrap"><img src="' + escHtml(src) + '" alt="' + escHtml(alt) + '" /></p>');
                  }
                  return;
                }
                if (tag === 'P' || tag === 'H1' || tag === 'H2' || tag === 'H3' || tag === 'H4' || tag === 'BLOCKQUOTE' || tag === 'LI' || tag === 'PRE') {
                  var innerImgs = node.querySelectorAll ? node.querySelectorAll('img') : [];
                  if (innerImgs.length === 0) {
                    emitText(node.innerText || node.textContent || '');
                  } else {
                    var buf = '';
                    for (var c = 0; c < node.childNodes.length; c++) {
                      var ch = node.childNodes[c];
                      if (ch.nodeType === 3) {
                        buf += (ch.nodeValue || '');
                      } else if (ch.nodeType === 1) {
                        var cTag = (ch.tagName || '').toUpperCase();
                        if (cTag === 'IMG') {
                          emitText(buf); buf = '';
                          walkNodes(ch);
                        } else if (ch.querySelector && ch.querySelector('img')) {
                          emitText(buf); buf = '';
                          walkNodes(ch);
                        } else if (cTag === 'BR') {
                          buf += ' ';
                        } else {
                          buf += ' ' + (ch.innerText || ch.textContent || '');
                        }
                      }
                    }
                    emitText(buf);
                  }
                  return;
                }
                var hasChildBlocks = node.querySelector && node.querySelector('p, h1, h2, h3, h4, blockquote, li, pre, img, figure, div');
                if (!hasChildBlocks) {
                  emitText(node.innerText || node.textContent || '');
                } else {
                  for (var i = 0; i < node.childNodes.length; i++) {
                    var child = node.childNodes[i];
                    if (child.nodeType === 1) {
                      walkNodes(child);
                    } else if (child.nodeType === 3) {
                      var txtVal = (child.nodeValue || '').trim();
                      if (txtVal.length > 2) emitText(txtVal);
                    }
                  }
                }
              }

              walkNodes(clone);
              if (blocks.length === 0) {
                var raw = (clone.innerText || clone.textContent || '').split(/\n+/);
                for (var r = 0; r < raw.length; r++) {
                  emitText(raw[r]);
                }
              }

              var plain = plainLines.join('\n\n');
              var words = plain.length > 0 ? plain.split(/\s+/).length : 0;
              return { html: blocks.join('\n'), plain: plain.slice(0, 260), words: words, imgCount: imgCount };
            }

            var bodyText = (document.body ? (document.body.innerText || '') : '');
            if (bodyText.indexOf('Checking your browser') !== -1 || bodyText.indexOf('Just a moment...') !== -1 || document.querySelector('#cf-challenge-running, .cf-browser-verification')) {
              protectedLocked = true;
              protectionReason = 'El sitio activó una verificación Cloudflare/anti-bot. Resuelve la verificación en pantalla antes de capturar.';
            }

            if (host.indexOf('archiveofourown.org') !== -1 || host.indexOf('archive.transformativeworks.org') !== -1 || host === 'ao3.org' || host.endsWith('.ao3.org')) {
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
                  if (parsed.words >= 5 || parsed.imgCount > 0) {
                    chapters.push({ num: c + 1, title: cTitle, html: parsed.html, plain: parsed.plain, words: parsed.words });
                  }
                }
              } else {
                var single = document.querySelector('#chapters .userstuff, #workskin .userstuff');
                var parsedSingle = cleanParasFromEl(single);
                if (parsedSingle.words >= 5 || parsedSingle.imgCount > 0) {
                  chapters.push({ num: 1, title: title || 'Capítulo 1', html: parsedSingle.html, plain: parsedSingle.plain, words: parsedSingle.words });
                }
              }
            } else if (host.indexOf('wattpad.com') !== -1) {
              siteName = 'Wattpad';
              title = textOf('.story-title h1') || textOf('h1') || document.title || '';
              author = textOf('.author-info__username a') || textOf('a[href*="/user/"]') || 'Wattpad';
              coverUrl = pickCover(['.story-cover img', '.cover img', '[data-testid="cover"] img', 'meta[property="og:image"]']);
              var lockedWp = document.querySelector('.paid-story-badge, .coin-wall, .part-locked, [data-testid="paywall"]');
              if (lockedWp) {
                protectedLocked = true;
                protectionReason = 'Este capítulo de Wattpad es de pago o requiere autorización de cuenta.';
              } else {
                var wpContainer = document.querySelector('.panel-reading pre, .part-content pre, pre, article');
                var parsedWp = cleanParasFromEl(wpContainer);
                if (parsedWp.words >= 10 || parsedWp.imgCount > 0) {
                  var chHeading = textOf('.panel-reading h1, h1, h2') || 'Capítulo 1';
                  chapters.push({ num: 1, title: chHeading, html: parsedWp.html, plain: parsedWp.plain, words: parsedWp.words });
                }
              }
            } else if (host.indexOf('webnovel.com') !== -1) {
              siteName = 'Webnovel';
              title = textOf('.cha-tit h1') || textOf('h1') || document.title || '';
              author = textOf('.ell a[href*="/profile/"]') || 'Webnovel';
              coverUrl = pickCover(['.g_thumb img', '.det-hd img', 'meta[property="og:image"]']);
              var wnContainer = document.querySelector('.cha-words, .cha-content, article');
              var parsedWn = cleanParasFromEl(wnContainer);
              if (parsedWn.words >= 10 || parsedWn.imgCount > 0) {
                var wnChTitle = textOf('.cha-tit h3, .cha-tit h1') || 'Capítulo 1';
                chapters.push({ num: 1, title: wnChTitle, html: parsedWn.html, plain: parsedWn.plain, words: parsedWn.words });
              } else {
                try {
                  var wnNext = document.getElementById('__NEXT_DATA__');
                  if (wnNext && wnNext.textContent) {
                    var wnJson = JSON.parse(wnNext.textContent);
                    var chInfo = wnJson && wnJson.props && wnJson.props.pageProps && (wnJson.props.pageProps.chapterInfo || (wnJson.props.pageProps.detail && wnJson.props.pageProps.detail.chapterInfo));
                    if (chInfo && Array.isArray(chInfo.contents) && chInfo.contents.length > 0) {
                      var htmlArr = [];
                      var plainArr = [];
                      for (var wi = 0; wi < chInfo.contents.length; wi++) {
                        var rawC = (chInfo.contents[wi].content || '').replace(/<br\s*\/?>/gi, '\n').replace(/<[^>]+>/g, '').trim();
                        if (rawC) {
                          plainArr.push(rawC);
                          htmlArr.push('<p>' + escHtml(rawC) + '</p>');
                        }
                      }
                      var pJoin = plainArr.join('\n\n');
                      var wCount = pJoin ? pJoin.split(/\s+/).length : 0;
                      if (wCount >= 8) {
                        chapters.push({ num: 1, title: chInfo.chapterName || textOf('.cha-tit h3, .cha-tit h1') || 'Capítulo 1', html: htmlArr.join('\n'), plain: pJoin.slice(0, 260), words: wCount });
                      }
                    }
                  }
                } catch (eWnC) {}
              }
              var lockedWn = document.querySelector('.j_locked, .lock-tip, .chapter-lock, .pay-box');
              if (chapters.length === 0 && lockedWn) {
                protectedLocked = true;
                protectionReason = 'Capítulo VIP bloqueado en Webnovel. Solo se permite extraer texto visible en capítulos públicos desbloqueados.';
              }
            }

            if (!coverUrl && host.indexOf('archiveofourown.org') === -1) {
              coverUrl = pickCover([
                '.novel-cover img', '.book-cover img', '.summary_image img', '.fic-header img.thumbnail',
                '.thumb img', 'meta[property="og:image"]', 'meta[name="twitter:image"]'
              ]);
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
              if (parsedGen.words >= 20 || parsedGen.imgCount > 0) {
                chapters.push({ num: 1, title: textOf('h1, h2') || title || 'Capítulo 1', html: parsedGen.html, plain: parsedGen.plain, words: parsedGen.words });
              }
            }

            return JSON.stringify({
              url: url,
              siteName: siteName,
              title: title.slice(0, 140),
              author: author.slice(0, 90),
              summary: summary.slice(0, 500),
              coverUrl: coverUrl,
              ao3WorkId: ao3WorkId,
              protectedLocked: protectedLocked,
              protectionReason: protectionReason,
              chapters: chapters
            });
          } catch (err) {
            return JSON.stringify({ url: window.location.href || '', siteName: 'Web', title: document.title || '', author: '', summary: '', coverUrl: '', ao3WorkId: '', protectedLocked: false, protectionReason: '', chapters: [] });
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
            val coverUrl = obj.optString("coverUrl", "").trim()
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
                coverUrl = coverUrl,
                ao3WorkId = ao3WorkId,
                isProtectedOrLocked = protectedLocked,
                protectionReason = protectionReason,
                chapters = chapters
            )
        }.getOrNull()
    }

    suspend fun downloadAo3OfficialEpubToFile(
        destDir: File,
        workId: String,
        userAgent: String,
        cookies: String
    ): File = withContext(Dispatchers.IO) {
        destDir.mkdirs()
        val downloadUrl = "https://download.archiveofourown.org/downloads/$workId/work.epub"
        val outFile = File(destDir, "ao3_${workId}_${System.currentTimeMillis()}.epub")
        var currentUrl = downloadUrl
        var redirects = 0
        var successBytes: ByteArray? = null
        while (redirects < 6) {
            val url = URL(currentUrl)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 30_000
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
        FileOutputStream(outFile).use { it.write(epubBytes) }
        outFile
    }

    suspend fun downloadAo3OfficialEpub(
        context: Context,
        workId: String,
        fallbackTitle: String,
        seriesId: String?,
        userAgent: String,
        cookies: String
    ): MangaItem = withContext(Dispatchers.IO) {
        val tempFile = downloadAo3OfficialEpubToFile(
            destDir = context.cacheDir,
            workId = workId,
            userAgent = userAgent,
            cookies = cookies
        )
        try {
            val safeName = fallbackTitle.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(44).ifBlank { "ao3_$workId" }
            val imported = FileParserService.importDocumentFromFile(
                context = context,
                file = tempFile,
                displayFilename = "${safeName}.epub",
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
