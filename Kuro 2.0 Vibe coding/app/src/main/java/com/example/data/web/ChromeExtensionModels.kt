package com.example.data.web

import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

enum class ChromeExtensionCompatibility {
    FULL,
    PARTIAL,
    LIMITED
}

data class ChromeContentScriptRule(
    val matches: List<String> = emptyList(),
    val excludeMatches: List<String> = emptyList(),
    val includeGlobs: List<String> = emptyList(),
    val excludeGlobs: List<String> = emptyList(),
    val jsFiles: List<String> = emptyList(),
    val cssFiles: List<String> = emptyList(),
    val runAt: String = "document_idle",
    val allFrames: Boolean = false,
    val world: String = "ISOLATED"
)

data class ChromeDnrRule(
    val id: Int = 0,
    val priority: Int = 1,
    val actionType: String = "block",
    val redirectUrl: String = "",
    val urlFilter: String = "",
    val regexFilter: String = "",
    val requestDomains: List<String> = emptyList(),
    val excludedRequestDomains: List<String> = emptyList(),
    val initiatorDomains: List<String> = emptyList(),
    val excludedInitiatorDomains: List<String> = emptyList(),
    val resourceTypes: List<String> = emptyList(),
    val isUrlFilterCaseSensitive: Boolean = false
)

data class InstalledChromeExtension(
    val id: String,
    val name: String,
    val version: String,
    val description: String = "",
    val manifestVersion: Int = 3,
    val enabled: Boolean = true,
    val sourceLabel: String = "Chrome Web Store",
    val installUrl: String = "",
    val installedAtMs: Long = System.currentTimeMillis(),
    val installDirName: String = id,
    val iconRelPath: String = "",
    val popupRelPath: String = "",
    val optionsRelPath: String = "",
    val backgroundScriptPath: String = "",
    val backgroundModule: Boolean = false,
    val backgroundScripts: List<String> = emptyList(),
    val backgroundPagePath: String = "",
    val defaultLocale: String = "",
    val permissions: List<String> = emptyList(),
    val hostPermissions: List<String> = emptyList(),
    val optionalPermissions: List<String> = emptyList(),
    val contentScripts: List<ChromeContentScriptRule> = emptyList(),
    val webAccessibleResources: List<String> = emptyList(),
    val dnrRuleCount: Int = 0,
    val compatibility: ChromeExtensionCompatibility = ChromeExtensionCompatibility.FULL,
    val unsupportedApis: List<String> = emptyList(),
    val compatibilitySummary: String = "",
    val rawManifestJson: String = "{}"
) {
    val hasPopup: Boolean get() = popupRelPath.isNotBlank()
    val hasOptions: Boolean get() = optionsRelPath.isNotBlank()
    val hasBackground: Boolean
        get() = backgroundScriptPath.isNotBlank() ||
            backgroundScripts.isNotEmpty() ||
            backgroundPagePath.isNotBlank()
}

data class ChromeExtensionMessageEvent(
    val extensionId: String,
    val fromContext: String,
    val targetTabOnly: Boolean,
    val messageJson: String,
    val callbackId: String
)

object ChromeExtensionJsonCodec {
    fun toJson(ext: InstalledChromeExtension): JSONObject {
        val obj = JSONObject()
        obj.put("id", ext.id)
        obj.put("name", ext.name)
        obj.put("version", ext.version)
        obj.put("description", ext.description)
        obj.put("manifestVersion", ext.manifestVersion)
        obj.put("enabled", ext.enabled)
        obj.put("sourceLabel", ext.sourceLabel)
        obj.put("installUrl", ext.installUrl)
        obj.put("installedAtMs", ext.installedAtMs)
        obj.put("installDirName", ext.installDirName)
        obj.put("iconRelPath", ext.iconRelPath)
        obj.put("popupRelPath", ext.popupRelPath)
        obj.put("optionsRelPath", ext.optionsRelPath)
        obj.put("backgroundScriptPath", ext.backgroundScriptPath)
        obj.put("backgroundModule", ext.backgroundModule)
        obj.put("backgroundScripts", JSONArray(ext.backgroundScripts))
        obj.put("backgroundPagePath", ext.backgroundPagePath)
        obj.put("defaultLocale", ext.defaultLocale)
        obj.put("permissions", JSONArray(ext.permissions))
        obj.put("hostPermissions", JSONArray(ext.hostPermissions))
        obj.put("optionalPermissions", JSONArray(ext.optionalPermissions))
        obj.put("webAccessibleResources", JSONArray(ext.webAccessibleResources))
        obj.put("dnrRuleCount", ext.dnrRuleCount)
        obj.put("compatibility", ext.compatibility.name)
        obj.put("unsupportedApis", JSONArray(ext.unsupportedApis))
        obj.put("compatibilitySummary", ext.compatibilitySummary)
        obj.put("rawManifestJson", ext.rawManifestJson)

        val csArr = JSONArray()
        ext.contentScripts.forEach { cs ->
            csArr.put(JSONObject().apply {
                put("matches", JSONArray(cs.matches))
                put("excludeMatches", JSONArray(cs.excludeMatches))
                put("includeGlobs", JSONArray(cs.includeGlobs))
                put("excludeGlobs", JSONArray(cs.excludeGlobs))
                put("jsFiles", JSONArray(cs.jsFiles))
                put("cssFiles", JSONArray(cs.cssFiles))
                put("runAt", cs.runAt)
                put("allFrames", cs.allFrames)
                put("world", cs.world)
            })
        }
        obj.put("contentScripts", csArr)
        return obj
    }

    fun fromJson(obj: JSONObject): InstalledChromeExtension? {
        val id = obj.optString("id").trim()
        if (id.isBlank()) return null
        val csList = mutableListOf<ChromeContentScriptRule>()
        val csArr = obj.optJSONArray("contentScripts")
        if (csArr != null) {
            for (i in 0 until csArr.length()) {
                val item = csArr.optJSONObject(i) ?: continue
                csList += ChromeContentScriptRule(
                    matches = jsonArrayToStrings(item.optJSONArray("matches")),
                    excludeMatches = jsonArrayToStrings(item.optJSONArray("excludeMatches")),
                    includeGlobs = jsonArrayToStrings(item.optJSONArray("includeGlobs")),
                    excludeGlobs = jsonArrayToStrings(item.optJSONArray("excludeGlobs")),
                    jsFiles = jsonArrayToStrings(item.optJSONArray("jsFiles")),
                    cssFiles = jsonArrayToStrings(item.optJSONArray("cssFiles")),
                    runAt = item.optString("runAt", "document_idle").ifBlank { "document_idle" },
                    allFrames = item.optBoolean("allFrames", false),
                    world = item.optString("world", "ISOLATED").ifBlank { "ISOLATED" }
                )
            }
        }
        val compat = runCatching {
            ChromeExtensionCompatibility.valueOf(obj.optString("compatibility", "FULL"))
        }.getOrDefault(ChromeExtensionCompatibility.PARTIAL)

        return InstalledChromeExtension(
            id = id,
            name = obj.optString("name", id).ifBlank { id },
            version = obj.optString("version", "1.0").ifBlank { "1.0" },
            description = obj.optString("description", ""),
            manifestVersion = obj.optInt("manifestVersion", 3),
            enabled = obj.optBoolean("enabled", true),
            sourceLabel = obj.optString("sourceLabel", "Chrome Web Store"),
            installUrl = obj.optString("installUrl", ""),
            installedAtMs = obj.optLong("installedAtMs", System.currentTimeMillis()),
            installDirName = obj.optString("installDirName", id).ifBlank { id },
            iconRelPath = obj.optString("iconRelPath", ""),
            popupRelPath = obj.optString("popupRelPath", ""),
            optionsRelPath = obj.optString("optionsRelPath", ""),
            backgroundScriptPath = obj.optString("backgroundScriptPath", ""),
            backgroundModule = obj.optBoolean("backgroundModule", false),
            backgroundScripts = jsonArrayToStrings(obj.optJSONArray("backgroundScripts")),
            backgroundPagePath = obj.optString("backgroundPagePath", ""),
            defaultLocale = obj.optString("defaultLocale", ""),
            permissions = jsonArrayToStrings(obj.optJSONArray("permissions")),
            hostPermissions = jsonArrayToStrings(obj.optJSONArray("hostPermissions")),
            optionalPermissions = jsonArrayToStrings(obj.optJSONArray("optionalPermissions")),
            contentScripts = csList,
            webAccessibleResources = jsonArrayToStrings(obj.optJSONArray("webAccessibleResources")),
            dnrRuleCount = obj.optInt("dnrRuleCount", 0),
            compatibility = compat,
            unsupportedApis = jsonArrayToStrings(obj.optJSONArray("unsupportedApis")),
            compatibilitySummary = obj.optString("compatibilitySummary", ""),
            rawManifestJson = obj.optString("rawManifestJson", "{}")
        )
    }

    fun dnrRulesToJsonString(rules: List<ChromeDnrRule>): String {
        val arr = JSONArray()
        rules.forEach { r ->
            arr.put(JSONObject().apply {
                put("id", r.id)
                put("priority", r.priority)
                put("actionType", r.actionType)
                if (r.redirectUrl.isNotBlank()) put("redirectUrl", r.redirectUrl)
                if (r.urlFilter.isNotBlank()) put("urlFilter", r.urlFilter)
                if (r.regexFilter.isNotBlank()) put("regexFilter", r.regexFilter)
                if (r.requestDomains.isNotEmpty()) put("requestDomains", JSONArray(r.requestDomains))
                if (r.excludedRequestDomains.isNotEmpty()) put("excludedRequestDomains", JSONArray(r.excludedRequestDomains))
                if (r.initiatorDomains.isNotEmpty()) put("initiatorDomains", JSONArray(r.initiatorDomains))
                if (r.excludedInitiatorDomains.isNotEmpty()) put("excludedInitiatorDomains", JSONArray(r.excludedInitiatorDomains))
                if (r.resourceTypes.isNotEmpty()) put("resourceTypes", JSONArray(r.resourceTypes))
                put("isUrlFilterCaseSensitive", r.isUrlFilterCaseSensitive)
            })
        }
        return arr.toString()
    }

    fun dnrRulesFromJsonString(raw: String): List<ChromeDnrRule> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val list = ArrayList<ChromeDnrRule>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                list += ChromeDnrRule(
                    id = o.optInt("id", i + 1),
                    priority = o.optInt("priority", 1),
                    actionType = o.optString("actionType", "block").lowercase(Locale.ROOT),
                    redirectUrl = o.optString("redirectUrl", ""),
                    urlFilter = o.optString("urlFilter", ""),
                    regexFilter = o.optString("regexFilter", ""),
                    requestDomains = jsonArrayToStrings(o.optJSONArray("requestDomains")),
                    excludedRequestDomains = jsonArrayToStrings(o.optJSONArray("excludedRequestDomains")),
                    initiatorDomains = jsonArrayToStrings(o.optJSONArray("initiatorDomains")),
                    excludedInitiatorDomains = jsonArrayToStrings(o.optJSONArray("excludedInitiatorDomains")),
                    resourceTypes = jsonArrayToStrings(o.optJSONArray("resourceTypes")),
                    isUrlFilterCaseSensitive = o.optBoolean("isUrlFilterCaseSensitive", false)
                )
            }
            list
        }.getOrDefault(emptyList())
    }

    fun jsonArrayToStrings(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val v = arr.optString(i).trim()
            if (v.isNotEmpty()) out += v
        }
        return out
    }
}

object ChromeExtensionMatchMatcher {

    fun matchesContentScript(rule: ChromeContentScriptRule, pageUrl: String): Boolean {
        val uri = runCatching { Uri.parse(pageUrl) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.ROOT).orEmpty()
        if (scheme != "http" && scheme != "https" && scheme != "file") return false

        val matched = rule.matches.any { pattern -> matchesPattern(pattern, uri, pageUrl) }
        if (!matched) return false

        if (rule.excludeMatches.any { pattern -> matchesPattern(pattern, uri, pageUrl) }) {
            return false
        }
        if (rule.includeGlobs.isNotEmpty()) {
            val globOk = rule.includeGlobs.any { glob -> matchesGlob(glob, pageUrl) }
            if (!globOk) return false
        }
        if (rule.excludeGlobs.any { glob -> matchesGlob(glob, pageUrl) }) {
            return false
        }
        return true
    }

    fun matchesPattern(rawPattern: String, pageUri: Uri, rawUrl: String): Boolean {
        val pattern = rawPattern.trim()
        if (pattern.isEmpty()) return false
        if (pattern == "<all_urls>") {
            val s = pageUri.scheme?.lowercase(Locale.ROOT).orEmpty()
            return s == "http" || s == "https" || s == "file" || s == "ftp"
        }
        val schemeSep = pattern.indexOf("://")
        if (schemeSep <= 0) return false

        val patScheme = pattern.substring(0, schemeSep).lowercase(Locale.ROOT)
        val urlScheme = pageUri.scheme?.lowercase(Locale.ROOT).orEmpty()
        when (patScheme) {
            "*" -> if (urlScheme != "http" && urlScheme != "https") return false
            else -> if (urlScheme != patScheme) return false
        }

        val rest = pattern.substring(schemeSep + 3)
        val slashIdx = rest.indexOf('/')
        if (slashIdx < 0) return false

        val patHost = rest.substring(0, slashIdx).lowercase(Locale.ROOT)
        val patPath = rest.substring(slashIdx) // includes leading '/'
        val urlHost = pageUri.host?.lowercase(Locale.ROOT).orEmpty()

        val hostMatches = when {
            patHost == "*" -> urlHost.isNotEmpty() || urlScheme == "file"
            patHost.startsWith("*.") -> {
                val base = patHost.removePrefix("*.")
                urlHost == base || urlHost.endsWith(".$base")
            }
            patHost.isEmpty() -> urlScheme == "file"
            else -> urlHost == patHost
        }
        if (!hostMatches) return false

        if (patPath == "/*" || patPath == "*") return true

        val fullPath = buildString {
            append(pageUri.encodedPath?.takeIf { it.isNotEmpty() } ?: "/")
            val q = pageUri.encodedQuery
            if (!q.isNullOrEmpty()) {
                append('?').append(q)
            }
        }
        val targetForPath = fullPath.ifBlank { "/" }
        return wildcardMatch(patPath, targetForPath, caseSensitive = true) ||
            wildcardMatch(patPath, rawUrl.substringAfter("://", "").substringAfter('/', "/"), caseSensitive = true)
    }

    fun matchesGlob(glob: String, url: String): Boolean = wildcardMatch(glob, url, caseSensitive = false)

    private fun wildcardMatch(pattern: String, text: String, caseSensitive: Boolean): Boolean {
        val sb = StringBuilder("^")
        for (ch in pattern) {
            when (ch) {
                '*' -> sb.append(".*")
                '?' -> sb.append('.')
                '\\', '.', '+', '(', ')', '[', ']', '{', '}', '^', '$', '|' -> sb.append('\\').append(ch)
                else -> sb.append(ch)
            }
        }
        sb.append('$')
        val options = if (caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE)
        return runCatching { Regex(sb.toString(), options).containsMatchIn(text) }.getOrDefault(false)
    }

    fun matchesDnrRule(
        rule: ChromeDnrRule,
        reqUrl: String,
        reqHost: String,
        pageHost: String,
        resourceType: String
    ): Boolean {
        if (rule.resourceTypes.isNotEmpty()) {
            if (!rule.resourceTypes.any { it.equals(resourceType, ignoreCase = true) }) {
                return false
            }
        }
        if (rule.requestDomains.isNotEmpty()) {
            if (!domainListMatches(reqHost, rule.requestDomains)) return false
        }
        if (rule.excludedRequestDomains.isNotEmpty()) {
            if (domainListMatches(reqHost, rule.excludedRequestDomains)) return false
        }
        if (rule.initiatorDomains.isNotEmpty()) {
            if (!domainListMatches(pageHost, rule.initiatorDomains)) return false
        }
        if (rule.excludedInitiatorDomains.isNotEmpty()) {
            if (domainListMatches(pageHost, rule.excludedInitiatorDomains)) return false
        }
        if (rule.regexFilter.isNotBlank()) {
            val opts = if (rule.isUrlFilterCaseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE)
            val ok = runCatching {
                Regex(rule.regexFilter, opts).containsMatchIn(reqUrl)
            }.getOrDefault(false)
            if (!ok) return false
        }
        if (rule.urlFilter.isNotBlank()) {
            if (!matchesDnrUrlFilter(rule.urlFilter, reqUrl, rule.isUrlFilterCaseSensitive)) {
                return false
            }
        }
        return true
    }

    private fun domainListMatches(host: String, domains: List<String>): Boolean {
        if (host.isBlank()) return false
        val low = host.lowercase(Locale.ROOT)
        return domains.any { d ->
            val dl = d.lowercase(Locale.ROOT)
            low == dl || low.endsWith(".$dl")
        }
    }

    /**
     * Evaluates Chromium declarativeNetRequest urlFilter syntax:
     * - "||" matches domain boundary after scheme + optional subdomains
     * - leading "|" anchors start of URL; trailing "|" anchors end of URL
     * - "*" matches zero or more chars; "^" matches separator char or end of string
     */
    private fun matchesDnrUrlFilter(filter: String, reqUrl: String, caseSensitive: Boolean): Boolean {
        if (filter == "*" || filter.isEmpty()) return true
        var work = filter
        val sb = StringBuilder()

        when {
            work.startsWith("||") -> {
                work = work.substring(2)
                sb.append("^https?://([^/]+\\.)?")
            }
            work.startsWith("|") -> {
                work = work.substring(1)
                sb.append("^")
            }
        }

        val anchorEnd = work.endsWith("|") && !work.endsWith("^|")
        if (anchorEnd) {
            work = work.substring(0, work.length - 1)
        } else if (work.endsWith("|")) {
            work = work.substring(0, work.length - 1)
            // Keep end anchor after converting trailing chars
            val tailAnchored = convertDnrFilterBody(work) + "$"
            val opts = if (caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE)
            return runCatching { Regex(sb.toString() + tailAnchored, opts).containsMatchIn(reqUrl) }.getOrDefault(false)
        }

        sb.append(convertDnrFilterBody(work))
        if (anchorEnd) sb.append('$')

        val opts = if (caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE)
        return runCatching { Regex(sb.toString(), opts).containsMatchIn(reqUrl) }.getOrDefault(false)
    }

    private fun convertDnrFilterBody(body: String): String {
        val out = StringBuilder(body.length * 2)
        for (ch in body) {
            when (ch) {
                '*' -> out.append(".*")
                '^' -> out.append("(?:[^A-Za-z0-9_.%-]|$)")
                '\\', '.', '+', '?', '(', ')', '[', ']', '{', '}', '$', '|' -> out.append('\\').append(ch)
                else -> out.append(ch)
            }
        }
        return out.toString()
    }
}
