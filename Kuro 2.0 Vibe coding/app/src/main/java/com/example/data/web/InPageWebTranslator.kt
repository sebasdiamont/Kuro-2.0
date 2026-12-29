package com.example.data.web

import android.webkit.JavascriptInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class KuroWebTranslatorBridge(
    private val onBatchRequest: (reqId: String, targetLang: String, payloadJson: String) -> Unit
) {
    @JavascriptInterface
    fun requestTranslateBatch(reqId: String, targetLang: String, payloadJson: String) {
        onBatchRequest(reqId, targetLang, payloadJson)
    }
}

object InPageWebTranslator {
    const val JS_BRIDGE_NAME = "KuroTranslatorBridge"

    val TRANSLATOR_RUNTIME_JS = """
        (function() {
          if (window.__kuroTranslator && window.__kuroTranslator.version === 2) {
            return 'ready';
          }

          var SKIP_TAGS = {
            SCRIPT: 1, STYLE: 1, NOSCRIPT: 1, TEXTAREA: 1, INPUT: 1,
            SELECT: 1, OPTION: 1, CODE: 1, PRE: 1, KBD: 1, SAMP: 1,
            SVG: 1, CANVAS: 1, MATH: 1, VIDEO: 1, AUDIO: 1
          };

          var HAS_LETTER_RE = /[A-Za-z\u00C0-\u024F\u0400-\u04FF\u3040-\u30FF\u4E00-\u9FFF\uAC00-\uD7AF]/;

          var state = {
            version: 2,
            enabled: false,
            targetLang: 'es',
            nextId: 1,
            reqCounter: 1,
            nodeToId: typeof WeakMap !== 'undefined' ? new WeakMap() : null,
            entries: {},
            pendingIds: {},
            observer: null,
            scanTimer: null,
            inFlightCount: 0
          };

          function isSkippable(node) {
            if (!node || node.nodeType !== 3) return true;
            var parent = node.parentElement;
            if (!parent) return true;
            if (SKIP_TAGS[parent.tagName]) return true;
            if (parent.closest && parent.closest('[data-kuro-no-tr], [contenteditable="true"], .notranslate, [translate="no"]')) {
              return true;
            }
            var raw = node.nodeValue || '';
            var trimmed = raw.trim();
            if (trimmed.length < 2) return true;
            if (!HAS_LETTER_RE.test(trimmed)) return true;
            return false;
          }

          function registerNode(node) {
            var id = state.nodeToId ? state.nodeToId.get(node) : null;
            if (id && state.entries[id]) return id;
            id = state.nextId++;
            if (state.nodeToId) state.nodeToId.set(node, id);
            var orig = node.nodeValue || '';
            var m = orig.match(/^(\s*)([\s\S]*?)(\s*)$/);
            state.entries[id] = {
              id: id,
              node: node,
              orig: orig,
              lead: m ? m[1] : '',
              core: m ? m[2] : orig.trim(),
              trail: m ? m[3] : '',
              translatedCore: null,
              translatedLang: null
            };
            return id;
          }

          function flushBatches(queue) {
            if (!queue.length || !window.$JS_BRIDGE_NAME) return;
            var idx = 0;
            while (idx < queue.length) {
              var batch = [];
              var charSum = 0;
              while (idx < queue.length && batch.length < 14) {
                var entry = queue[idx];
                if (batch.length > 0 && charSum + entry.core.length > 1100) break;
                batch.push({ id: entry.id, text: entry.core });
                state.pendingIds[entry.id] = true;
                charSum += entry.core.length;
                idx++;
              }
              if (batch.length > 0) {
                var reqId = 'ktr_' + (state.reqCounter++);
                state.inFlightCount++;
                try {
                  window.$JS_BRIDGE_NAME.requestTranslateBatch(reqId, state.targetLang, JSON.stringify(batch));
                } catch (e) {
                  state.inFlightCount = Math.max(0, state.inFlightCount - 1);
                }
              }
            }
          }

          function scanAndTranslate() {
            if (!state.enabled || !document.body) return;
            var walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT, null, false);
            var toRequest = [];
            var node;
            while ((node = walker.nextNode())) {
              if (isSkippable(node)) continue;
              var id = registerNode(node);
              var entry = state.entries[id];
              if (!entry || !entry.core || entry.core.length < 2) continue;

              if (entry.translatedLang === state.targetLang && entry.translatedCore !== null) {
                var cachedVal = entry.lead + entry.translatedCore + entry.trail;
                if (node.nodeValue !== cachedVal) {
                  node.nodeValue = cachedVal;
                }
                continue;
              }

              if (!state.pendingIds[id]) {
                toRequest.push(entry);
              }
            }
            flushBatches(toRequest);
          }

          function scheduleScan(delayMs) {
            if (!state.enabled) return;
            if (state.scanTimer) clearTimeout(state.scanTimer);
            state.scanTimer = setTimeout(function() {
              state.scanTimer = null;
              scanAndTranslate();
            }, delayMs || 420);
          }

          function startObserver() {
            if (state.observer || !document.body || typeof MutationObserver === 'undefined') return;
            state.observer = new MutationObserver(function(mutations) {
              if (!state.enabled) return;
              var hasAdded = false;
              for (var i = 0; i < mutations.length; i++) {
                if (mutations[i].addedNodes && mutations[i].addedNodes.length > 0) {
                  hasAdded = true;
                  break;
                }
              }
              if (hasAdded) scheduleScan(450);
            });
            state.observer.observe(document.body, { childList: true, subtree: true });
          }

          function stopObserver() {
            if (state.scanTimer) {
              clearTimeout(state.scanTimer);
              state.scanTimer = null;
            }
            if (state.observer) {
              state.observer.disconnect();
              state.observer = null;
            }
          }

          function restoreAllOriginal() {
            var keys = Object.keys(state.entries);
            for (var i = 0; i < keys.length; i++) {
              var entry = state.entries[keys[i]];
              if (entry && entry.node && entry.node.nodeValue !== entry.orig) {
                entry.node.nodeValue = entry.orig;
              }
            }
            state.pendingIds = {};
          }

          window.__kuroTranslator = {
            version: 2,
            enable: function(targetLang) {
              var lang = (targetLang || 'es').trim() || 'es';
              if (state.targetLang !== lang) {
                restoreAllOriginal();
                var keys = Object.keys(state.entries);
                for (var i = 0; i < keys.length; i++) {
                  var e = state.entries[keys[i]];
                  if (e) {
                    e.translatedCore = null;
                    e.translatedLang = null;
                  }
                }
              }
              state.targetLang = lang;
              state.enabled = true;
              startObserver();
              scanAndTranslate();
              return 'enabled:' + lang;
            },
            restoreOriginal: function() {
              state.enabled = false;
              state.inFlightCount = 0;
              stopObserver();
              restoreAllOriginal();
              return 'restored';
            },
            applyBatch: function(reqId, targetLang, translationsJson) {
              state.inFlightCount = Math.max(0, state.inFlightCount - 1);
              if (!state.enabled || targetLang !== state.targetLang) return state.inFlightCount;
              try {
                var map = typeof translationsJson === 'string' ? JSON.parse(translationsJson) : translationsJson;
                var ids = Object.keys(map || {});
                for (var i = 0; i < ids.length; i++) {
                  var id = ids[i];
                  delete state.pendingIds[id];
                  var entry = state.entries[id];
                  if (!entry || !entry.node) continue;
                  var translated = map[id];
                  if (typeof translated === 'string' && translated.length > 0) {
                    entry.translatedCore = translated;
                    entry.translatedLang = targetLang;
                    entry.node.nodeValue = entry.lead + translated + entry.trail;
                  }
                }
              } catch (err) {}
              return state.inFlightCount;
            },
            isEnabled: function() {
              return !!state.enabled;
            },
            inFlight: function() {
              return state.inFlightCount || 0;
            }
          };
          return 'installed';
        })();
    """.trimIndent()

    suspend fun translateBatchPayload(
        payloadJson: String,
        targetLang: String
    ): String = withContext(Dispatchers.IO) {
        val items = mutableListOf<Pair<Int, String>>()
        val arr = JSONArray(payloadJson)
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optInt("id", -1)
            val text = obj.optString("text", "")
            if (id >= 0 && text.isNotBlank()) {
                items.add(id to text)
            }
        }
        if (items.isEmpty()) return@withContext "{}"

        val translatedMap = WebTranslatorService.translateTextNodesBatch(
            items = items,
            sourceLang = "auto",
            targetLang = targetLang
        )
        val out = JSONObject()
        translatedMap.forEach { (id, translated) ->
            out.put(id.toString(), translated)
        }
        out.toString()
    }
}
