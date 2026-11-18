package com.example.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder

data class WebSearchResultItem(
    val title: String,
    val url: String,
    val snippet: String,
    val source: String
)

data class WebQueryExecutionResult(
    val query: String,
    val isDirectUrl: Boolean,
    val items: List<WebSearchResultItem>,
    val pageContent: String = "",
    val error: String? = null
)

object WebSearchEngine {

    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    fun isHttpUrl(input: String): Boolean {
        val trimmed = input.trim()
        return trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
    }

    suspend fun executeQueries(
        queries: List<String>,
        maxQueries: Int = 3
    ): List<WebQueryExecutionResult> = withContext(Dispatchers.IO) {
        val distinct = queries.map { it.trim() }.filter { it.isNotBlank() }.distinct().take(maxQueries)
        coroutineScope {
            distinct.map { query ->
                async {
                    executeSingleQuery(query)
                }
            }.awaitAll()
        }
    }

    suspend fun executeSingleQuery(rawQuery: String): WebQueryExecutionResult = withContext(Dispatchers.IO) {
        val query = rawQuery.trim()
        if (isHttpUrl(query)) {
            return@withContext fetchUrlAsResult(query)
        }

        val combinedItems = mutableListOf<WebSearchResultItem>()
        val seenUrls = mutableSetOf<String>()

        fun addItems(list: List<WebSearchResultItem>) {
            for (item in list) {
                val normUrl = item.url.trim().lowercase().trimEnd('/')
                if (normUrl.isNotEmpty() && seenUrls.add(normUrl)) {
                    combinedItems += item
                }
            }
        }

        coroutineScope {
            val ddgDeferred = async { runCatching { searchDuckDuckGoHtml(query) }.getOrDefault(emptyList()) }
            val wikiDeferred = async { runCatching { searchWikipediaApi(query) }.getOrDefault(emptyList()) }
            val hnDeferred = async { runCatching { searchHackerNewsAlgolia(query) }.getOrDefault(emptyList()) }

            addItems(ddgDeferred.await())
            addItems(wikiDeferred.await())
            if (combinedItems.size < 5) {
                addItems(hnDeferred.await())
            }
        }

        // If we found at least one web result, also fetch a concise live excerpt from the top URL for deeper context
        val topLeadContent = combinedItems.firstOrNull()?.url?.takeIf { isHttpUrl(it) }?.let { topUrl ->
            runCatching {
                fetchRawWebPageText(topUrl, maxChars = 2_800).second
            }.getOrDefault("")
        }.orEmpty()

        if (combinedItems.isEmpty()) {
            WebQueryExecutionResult(
                query = query,
                isDirectUrl = false,
                items = emptyList(),
                error = "No live search results found for '$query'."
            )
        } else {
            WebQueryExecutionResult(
                query = query,
                isDirectUrl = false,
                items = combinedItems.take(7),
                pageContent = topLeadContent
            )
        }
    }

    private fun fetchUrlAsResult(urlStr: String): WebQueryExecutionResult {
        return runCatching {
            val (title, cleanText) = fetchRawWebPageText(urlStr, maxChars = 8_000)
            val snippet = cleanText.take(360)
            WebQueryExecutionResult(
                query = urlStr,
                isDirectUrl = true,
                items = listOf(
                    WebSearchResultItem(
                        title = title.ifBlank { urlStr },
                        url = urlStr,
                        snippet = snippet,
                        source = "Direct URL"
                    )
                ),
                pageContent = cleanText
            )
        }.getOrElse { err ->
            WebQueryExecutionResult(
                query = urlStr,
                isDirectUrl = true,
                items = emptyList(),
                error = "Failed to fetch URL ($urlStr): ${err.localizedMessage ?: err::class.java.simpleName}"
            )
        }
    }

    internal fun searchDuckDuckGoHtml(query: String): List<WebSearchResultItem> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "https://html.duckduckgo.com/html/?q=$encoded"
        val html = httpGetString(url, timeoutMs = 10_000)
        return parseDuckDuckGoHtmlResults(html)
    }

    internal fun parseDuckDuckGoHtmlResults(html: String): List<WebSearchResultItem> {
        if (html.isBlank()) return emptyList()
        val results = mutableListOf<WebSearchResultItem>()
        val blockRegex = Regex(
            """<a[^>]*class="[^"]*result__a[^"]*"[^>]*href="([^"]+)"[^>]*>([\s\S]*?)</a>[\s\S]*?(?:<a[^>]*class="[^"]*result__snippet[^"]*"[^>]*>|<div[^>]*class="[^"]*result__snippet[^"]*"[^>]*>)([\s\S]*?)(?:</a>|</div>)""",
            RegexOption.IGNORE_CASE
        )
        for (match in blockRegex.findAll(html)) {
            val rawHref = decodeHtmlEntities(match.groupValues[1].trim())
            val unwrappedUrl = unwrapDuckDuckGoRedirectUrl(rawHref)
            if (!unwrappedUrl.startsWith("http", ignoreCase = true)) continue
            if (unwrappedUrl.contains("duckduckgo.com/y.js", ignoreCase = true)) continue

            val title = stripHtmlTags(match.groupValues[2]).trim()
            val snippet = stripHtmlTags(match.groupValues[3]).trim()
            if (title.isNotBlank()) {
                results += WebSearchResultItem(
                    title = title,
                    url = unwrappedUrl,
                    snippet = snippet,
                    source = "Web Search"
                )
            }
            if (results.size >= 6) break
        }
        return results
    }

    internal fun unwrapDuckDuckGoRedirectUrl(rawHref: String): String {
        val href = rawHref.trim()
        val uddgMatch = Regex("""[?&]uddg=([^&]+)""").find(href)
        if (uddgMatch != null) {
            return runCatching {
                URLDecoder.decode(uddgMatch.groupValues[1], "UTF-8")
            }.getOrDefault(href)
        }
        return when {
            href.startsWith("//") -> "https:$href"
            else -> href
        }
    }

    private fun searchWikipediaApi(query: String): List<WebSearchResultItem> {
        val hasArabic = query.any { it in '\u0600'..'\u06FF' }
        val langHost = if (hasArabic) "ar.wikipedia.org" else "en.wikipedia.org"
        val encoded = URLEncoder.encode(query, "UTF-8")
        val apiUrl =
            "https://$langHost/w/api.php?action=query&list=search&srsearch=$encoded&utf8=&format=json&srlimit=3"
        val rawJson = httpGetString(apiUrl, timeoutMs = 8_000)
        if (rawJson.isBlank()) return emptyList()

        val root = JSONObject(rawJson)
        val searchArr = root.optJSONObject("query")?.optJSONArray("search") ?: JSONArray()
        val items = mutableListOf<WebSearchResultItem>()
        for (i in 0 until searchArr.length()) {
            val obj = searchArr.optJSONObject(i) ?: continue
            val title = obj.optString("title").trim()
            val snippet = stripHtmlTags(obj.optString("snippet")).trim()
            if (title.isNotBlank()) {
                val pageSlug = URLEncoder.encode(title.replace(' ', '_'), "UTF-8")
                items += WebSearchResultItem(
                    title = "$title — Wikipedia",
                    url = "https://$langHost/wiki/$pageSlug",
                    snippet = snippet,
                    source = "Wikipedia ($langHost)"
                )
            }
        }
        return items
    }

    private fun searchHackerNewsAlgolia(query: String): List<WebSearchResultItem> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val apiUrl = "https://hn.algolia.com/api/v1/search?query=$encoded&hitsPerPage=3"
        val rawJson = httpGetString(apiUrl, timeoutMs = 8_000)
        if (rawJson.isBlank()) return emptyList()

        val root = JSONObject(rawJson)
        val hits = root.optJSONArray("hits") ?: JSONArray()
        val items = mutableListOf<WebSearchResultItem>()
        for (i in 0 until hits.length()) {
            val hit = hits.optJSONObject(i) ?: continue
            val title = hit.optString("title").ifBlank { hit.optString("story_title") }.trim()
            val objectId = hit.optString("objectID").trim()
            val url = hit.optString("url").takeIf { it.startsWith("http") }
                ?: "https://news.ycombinator.com/item?id=$objectId"
            val commentText = stripHtmlTags(hit.optString("story_text").ifBlank { hit.optString("comment_text") })
                .take(260)
            val points = hit.optInt("points", 0)
            val createdAt = hit.optString("created_at").take(10)
            if (title.isNotBlank()) {
                items += WebSearchResultItem(
                    title = title,
                    url = url,
                    snippet = buildString {
                        if (createdAt.isNotBlank()) append("[$createdAt] ")
                        if (points > 0) append("($points pts) ")
                        append(commentText.ifBlank { "Discussion & link on Hacker News" })
                    }.trim(),
                    source = "Tech / News"
                )
            }
        }
        return items
    }

    internal fun fetchRawWebPageText(urlStr: String, maxChars: Int = 6_000): Pair<String, String> {
        val html = httpGetString(urlStr, timeoutMs = 10_000)
        val titleMatch = Regex("""<title[^>]*>([\s\S]*?)</title>""", RegexOption.IGNORE_CASE).find(html)
        val title = titleMatch?.groupValues?.getOrNull(1)?.let { stripHtmlTags(it).trim() }.orEmpty()
        val cleanBody = extractReadableTextFromHtml(html, maxChars = maxChars)
        return title to cleanBody
    }

    internal fun extractReadableTextFromHtml(rawHtml: String, maxChars: Int = 6_000): String {
        if (rawHtml.isBlank()) return ""
        val withoutScripts = rawHtml
            .replace(Regex("""<script[^>]*>[\s\S]*?</script>""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""<style[^>]*>[\s\S]*?</style>""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""<noscript[^>]*>[\s\S]*?</noscript>""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""<svg[^>]*>[\s\S]*?</svg>""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""<!--[\s\S]*?-->"""), " ")
            .replace(Regex("""</(p|div|h1|h2|h3|h4|li|tr|br|section|article)>""", RegexOption.IGNORE_CASE), "\n")
        val stripped = stripHtmlTags(withoutScripts)
        val lines = stripped.lineSequence()
            .map { it.replace(Regex("""\s+"""), " ").trim() }
            .filter { it.length >= 2 }
            .toList()
        return lines.joinToString("\n").take(maxChars).trim()
    }

    internal fun stripHtmlTags(input: String): String {
        if (input.isBlank()) return ""
        val noTags = input.replace(Regex("""<[^>]+>"""), " ")
        return decodeHtmlEntities(noTags).replace(Regex("""\s+"""), " ").trim()
    }

    internal fun decodeHtmlEntities(input: String): String {
        return input
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&#x27;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
    }

    private fun httpGetString(urlStr: String, timeoutMs: Int = 10_000): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = true
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "text/html,application/json,application/xhtml+xml,*/*;q=0.8")
            setRequestProperty("Accept-Language", "en-US,en;q=0.9,ar;q=0.8")
        }
        return try {
            val status = conn.responseCode
            val stream = if (status in 200..299) conn.inputStream else conn.errorStream
            if (stream == null) return ""
            BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { reader ->
                val sb = StringBuilder()
                val buf = CharArray(4096)
                var read: Int
                while (reader.read(buf).also { read = it } != -1 && sb.length < 180_000) {
                    sb.append(buf, 0, read)
                }
                sb.toString()
            }
        } finally {
            conn.disconnect()
        }
    }
}
