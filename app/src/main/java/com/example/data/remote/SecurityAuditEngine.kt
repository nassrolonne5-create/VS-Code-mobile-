package com.example.data.remote

import com.example.data.model.CodeFile
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.security.cert.X509Certificate
import java.util.Date
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class SecurityFinding(
    val severity: String, // "HIGH", "MEDIUM", "LOW", "INFO"
    val category: String, // e.g., "CWE-798 Hardcoded Secret", "OWASP A05 Security Misconfiguration"
    val location: String, // e.g., "src/main/App.kt:Ln 14" or "https://example.com"
    val description: String,
    val remediation: String
)

data class SecurityScanResult(
    val target: String,
    val summary: String,
    val findings: List<SecurityFinding>
)

/**
 * Defensive Live Security & Website Posture Assessment Engine for CodePulse Studio.
 * Performs strictly off-main-thread:
 * 1. Static Application Security Testing (SAST) across workspace source files (OWASP Top 10 / MASVS).
 * 2. Non-intrusive Website Security Audits: TLS/SSL certificate validity, HTTP Security Headers,
 *    Set-Cookie flags, CORS policy, passive HTML mixed-content/SRI/exposed-key checks, and security.txt.
 */
object SecurityAuditEngine {

    private data class SastRule(
        val id: String,
        val severity: String,
        val category: String,
        val pattern: Regex,
        val description: String,
        val remediation: String
    )

    // Bounded non-backtracking regexes to guarantee O(N) performance on all files.
    private val sastRules = listOf(
        SastRule(
            id = "CWE-798",
            severity = "HIGH",
            category = "CWE-798 / OWASP A07: Hardcoded Credential or Secret",
            pattern = Regex("""(?i)(api[_-]?key|secret[_-]?key|password|passwd|private[_-]?key|auth[_-]?token|ghp_[A-Za-z0-9]{20,}|sk-[A-Za-z0-9]{20,}|AIza[0-9A-Za-z\-_]{25,})\s*[:=]\s*["'][^"'\s]{8,120}["']"""),
            description = "Potential hardcoded API key, secret, or credential detected in source code.",
            remediation = "Move secrets to environment variables, Android Keystore, or encrypted DataStore/Secrets Manager."
        ),
        SastRule(
            id = "CWE-89",
            severity = "HIGH",
            category = "CWE-89 / OWASP A03: SQL Injection Risk",
            pattern = Regex("""(?i)(SELECT|INSERT|UPDATE|DELETE)\s+[^\n]{1,140}(\+\s*[a-zA-Z_][a-zA-Z0-9_]{0,60}|\$\{[a-zA-Z0-9_.]{1,60}\})"""),
            description = "Dynamic string concatenation or interpolation inside an SQL statement.",
            remediation = "Use parameterized queries / prepared statements (`?` placeholders) or Room `@Query` bind parameters."
        ),
        SastRule(
            id = "CWE-79",
            severity = "MEDIUM",
            category = "CWE-79 / OWASP A03: Cross-Site Scripting (DOM XSS)",
            pattern = Regex("""(\.innerHTML\s*=|document\.write\s*\(|dangerouslySetInnerHTML|\beval\s*\()"""),
            description = "Unsafe DOM sink (`innerHTML`, `document.write`, or `eval`) can execute untrusted scripts.",
            remediation = "Use `textContent` / `innerText` or sanitize untrusted HTML with DOMPurify and enforce a strict CSP."
        ),
        SastRule(
            id = "CWE-78",
            severity = "HIGH",
            category = "CWE-78 / OWASP A03: OS Command Execution",
            pattern = Regex("""(Runtime\.getRuntime\(\)\.exec|ProcessBuilder\s*\(|os\.system\s*\(|subprocess\.Popen\([^\n]{0,120}shell\s*=\s*True|child_process\.exec\s*\()"""),
            description = "Direct OS shell command execution detected; susceptible to command injection if user input is passed.",
            remediation = "Avoid shell invocation (`shell=True`); pass arguments as a validated argument array without shell interpolation."
        ),
        SastRule(
            id = "CWE-319",
            severity = "MEDIUM",
            category = "CWE-319 / OWASP A02: Cleartext HTTP Endpoint",
            pattern = Regex("""http://(?!localhost|127\.0\.0\.1|10\.0\.2\.2)[a-zA-Z0-9.\-]{1,120}"""),
            description = "Cleartext `http://` URL transmits data without TLS encryption, exposing traffic to MITM interception.",
            remediation = "Enforce `https://` (TLS 1.2/1.3) and configure Android Network Security Config with `cleartextTrafficPermitted=\"false\"`."
        ),
        SastRule(
            id = "CWE-327",
            severity = "MEDIUM",
            category = "CWE-327 / OWASP A02: Weak Cryptographic Algorithm",
            pattern = Regex("""(?i)(MessageDigest\.getInstance\(\s*["'](MD5|SHA-1|SHA1)["']\)|Cipher\.getInstance\(\s*["'](DES|RC4|AES/ECB)[^"'\n]{0,40}["']\))"""),
            description = "Use of deprecated or broken cryptographic primitive (MD5, SHA-1, DES, RC4, or AES/ECB).",
            remediation = "Use `SHA-256` / `SHA-512` for hashing, `Argon2id` / `PBKDF2` for passwords, and `AES/GCM/NoPadding` for encryption."
        )
    )

    private val leakedWebSecretRegex = Regex("""(AIza[0-9A-Za-z\-_]{30,45}|sk-live-[A-Za-z0-9]{16,64}|ghp_[A-Za-z0-9]{25,64}|-----BEGIN (?:RSA |EC )?PRIVATE KEY-----)""")
    private val mixedContentTagRegex = Regex("""(?i)<(?:script|iframe|form|object|embed)\b[^>]{0,220}\b(?:src|action)\s*=\s*["']http://[^"'\s>]{1,160}""")
    private val externalScriptTagRegex = Regex("""(?i)<script\b([^>]{0,260}\bsrc\s*=\s*["']https://[^"'\s>]{1,160}["'][^>]*)>""")

    fun scanWorkspaceFiles(files: List<CodeFile>): SecurityScanResult {
        val findings = mutableListOf<SecurityFinding>()
        val boundedFiles = files.take(60)
        for (file in boundedFiles) {
            if (findings.size >= 60) break
            var lineNum = 0
            for (rawLine in file.content.lineSequence()) {
                lineNum++
                if (lineNum > 1200 || findings.size >= 60) break
                if (rawLine.isBlank()) continue
                val line = if (rawLine.length > 420) rawLine.take(420) else rawLine
                for (rule in sastRules) {
                    if (rule.pattern.containsMatchIn(line)) {
                        findings += SecurityFinding(
                            severity = rule.severity,
                            category = rule.category,
                            location = "${file.path}:Ln $lineNum",
                            description = "${rule.description} (`${line.trim().take(90)}`)",
                            remediation = rule.remediation
                        )
                        if (findings.size >= 60) break
                    }
                }
            }
        }

        val highCount = findings.count { it.severity == "HIGH" }
        val medCount = findings.count { it.severity == "MEDIUM" }
        val summary = if (findings.isEmpty()) {
            "✓ Workspace SAST Audit scanned ${boundedFiles.size} files: 0 vulnerabilities detected."
        } else {
            "⚠ Workspace SAST Audit scanned ${boundedFiles.size} files: ${findings.size} findings ($highCount HIGH, $medCount MEDIUM)."
        }

        return SecurityScanResult(
            target = "workspace (${boundedFiles.size} files)",
            summary = summary,
            findings = findings
        )
    }

    fun scanWebsiteResponseSurface(
        targetUrl: String,
        statusCode: Int,
        headers: Map<String, List<String>>,
        htmlSample: String
    ): List<SecurityFinding> {
        val findings = mutableListOf<SecurityFinding>()
        val lowerHeaders = headers
            .filterKeys { !it.isNullOrBlank() }
            .mapKeys { it.key.lowercase() }

        fun firstHeader(name: String): String? = lowerHeaders[name.lowercase()]?.joinToString("; ")
        fun hasHeader(name: String): Boolean = !firstHeader(name).isNullOrBlank()

        if (targetUrl.startsWith("http://", ignoreCase = true)) {
            findings += SecurityFinding(
                severity = "HIGH",
                category = "OWASP A02: Cleartext Transport (No HTTPS/TLS)",
                location = targetUrl,
                description = "Endpoint responded over unencrypted HTTP instead of redirecting to HTTPS.",
                remediation = "Redirect all HTTP traffic to HTTPS (301) and enforce HSTS."
            )
        }

        val hsts = firstHeader("strict-transport-security")
        if (hsts.isNullOrBlank()) {
            findings += SecurityFinding(
                severity = "MEDIUM",
                category = "OWASP A05: Missing HSTS Header",
                location = "$targetUrl [HTTP $statusCode]",
                description = "`Strict-Transport-Security` header is missing, allowing downgrade / SSL-stripping risks.",
                remediation = "Add `Strict-Transport-Security: max-age=63072000; includeSubDomains; preload`."
            )
        }

        val csp = firstHeader("content-security-policy")
        if (csp.isNullOrBlank()) {
            findings += SecurityFinding(
                severity = "MEDIUM",
                category = "OWASP A05: Missing Content-Security-Policy (CSP)",
                location = "$targetUrl [HTTP $statusCode]",
                description = "`Content-Security-Policy` header is absent, increasing XSS injection blast radius.",
                remediation = "Deploy a restrictive CSP such as `default-src 'self'; object-src 'none'; base-uri 'self'`."
            )
        } else if (csp.contains("'unsafe-inline'", ignoreCase = true) || csp.contains("'unsafe-eval'", ignoreCase = true)) {
            findings += SecurityFinding(
                severity = "LOW",
                category = "OWASP A05: Weak CSP Directive (`unsafe-inline` / `unsafe-eval`)",
                location = "$targetUrl [HTTP $statusCode]",
                description = "CSP permits `'unsafe-inline'` or `'unsafe-eval'`, reducing XSS script-injection defense.",
                remediation = "Replace `'unsafe-inline'` with cryptographic nonces or SHA-256 script hashes and remove `'unsafe-eval'`."
            )
        }

        if (!hasHeader("x-frame-options") && !csp.orEmpty().contains("frame-ancestors", ignoreCase = true)) {
            findings += SecurityFinding(
                severity = "LOW",
                category = "OWASP A05: Clickjacking Protection Missing",
                location = "$targetUrl [HTTP $statusCode]",
                description = "Neither `X-Frame-Options` nor CSP `frame-ancestors` was detected.",
                remediation = "Add `X-Frame-Options: DENY` or `CSP: frame-ancestors 'none'`."
            )
        }

        if (!hasHeader("x-content-type-options")) {
            findings += SecurityFinding(
                severity = "LOW",
                category = "OWASP A05: Missing X-Content-Type-Options",
                location = "$targetUrl [HTTP $statusCode]",
                description = "`X-Content-Type-Options: nosniff` header is missing.",
                remediation = "Add `X-Content-Type-Options: nosniff` to prevent MIME-sniffing."
            )
        }

        if (!hasHeader("referrer-policy")) {
            findings += SecurityFinding(
                severity = "INFO",
                category = "OWASP A05: Missing Referrer-Policy",
                location = "$targetUrl [HTTP $statusCode]",
                description = "`Referrer-Policy` header is not explicitly set.",
                remediation = "Set `Referrer-Policy: strict-origin-when-cross-origin` or `no-referrer`."
            )
        }

        if (!hasHeader("permissions-policy")) {
            findings += SecurityFinding(
                severity = "INFO",
                category = "OWASP A05: Missing Permissions-Policy",
                location = "$targetUrl [HTTP $statusCode]",
                description = "`Permissions-Policy` header is not configured to restrict browser APIs (camera, mic, geolocation).",
                remediation = "Set `Permissions-Policy: camera=(), microphone=(), geolocation=()` as needed."
            )
        }

        val acao = firstHeader("access-control-allow-origin")
        val acac = firstHeader("access-control-allow-credentials")
        if (acao?.trim() == "*" && acac.equals("true", ignoreCase = true)) {
            findings += SecurityFinding(
                severity = "HIGH",
                category = "OWASP A01 / CWE-942: Permissive CORS with Credentials",
                location = "$targetUrl [HTTP $statusCode]",
                description = "`Access-Control-Allow-Origin: *` combined with `Access-Control-Allow-Credentials: true` weakens origin isolation.",
                remediation = "Whitelist explicit trusted origins instead of `*` when credentials are allowed."
            )
        } else if (acao?.trim() == "*") {
            findings += SecurityFinding(
                severity = "INFO",
                category = "OWASP A01: Wildcard CORS Policy (`*`)",
                location = "$targetUrl [HTTP $statusCode]",
                description = "Response sets `Access-Control-Allow-Origin: *` (acceptable only for strictly public unauthenticated assets).",
                remediation = "Ensure no user-specific or sensitive JSON responses expose `ACAO: *`."
            )
        }

        val setCookies = lowerHeaders["set-cookie"].orEmpty()
        for (cookie in setCookies.take(10)) {
            val cookieName = cookie.substringBefore("=").trim().ifBlank { "cookie" }
            val lowerCookie = cookie.lowercase()
            if (!lowerCookie.contains("httponly") || !lowerCookie.contains("secure") || !lowerCookie.contains("samesite")) {
                val missing = buildList {
                    if (!lowerCookie.contains("httponly")) add("HttpOnly")
                    if (!lowerCookie.contains("secure")) add("Secure")
                    if (!lowerCookie.contains("samesite")) add("SameSite")
                }
                findings += SecurityFinding(
                    severity = "MEDIUM",
                    category = "CWE-614 / CWE-1004: Insecure Cookie Flags (`$cookieName`)",
                    location = "$targetUrl [Set-Cookie: $cookieName]",
                    description = "Cookie `$cookieName` is missing security attribute(s): ${missing.joinToString(", ")}.",
                    remediation = "Mark session cookies with `Secure; HttpOnly; SameSite=Lax` (or `Strict`)."
                )
            }
        }

        val serverBanner = firstHeader("server") ?: firstHeader("x-powered-by") ?: firstHeader("x-aspnet-version")
        if (!serverBanner.isNullOrBlank()) {
            findings += SecurityFinding(
                severity = "INFO",
                category = "OWASP A05: Server Technology Banner Disclosure",
                location = "$targetUrl [HTTP $statusCode]",
                description = "Server exposes stack header: `$serverBanner`.",
                remediation = "Strip verbose `Server` / `X-Powered-By` headers at the edge proxy or web server."
            )
        }

        // Passive bounded HTML surface checks
        if (htmlSample.isNotBlank()) {
            if (targetUrl.startsWith("https://", ignoreCase = true) && mixedContentTagRegex.containsMatchIn(htmlSample)) {
                findings += SecurityFinding(
                    severity = "MEDIUM",
                    category = "CWE-319 / OWASP A02: Mixed Content Active Resource",
                    location = targetUrl,
                    description = "HTTPS page references active `<script>`, `<iframe>`, or `<form>` over cleartext `http://`.",
                    remediation = "Upgrade all embedded resource and form action URLs to `https://`."
                )
            }
            val missingSriMatch = externalScriptTagRegex.findAll(htmlSample)
                .firstOrNull { !it.groupValues[1].contains("integrity=", ignoreCase = true) }
            if (missingSriMatch != null) {
                findings += SecurityFinding(
                    severity = "LOW",
                    category = "CWE-353 / OWASP A08: External Script Missing Subresource Integrity (SRI)",
                    location = targetUrl,
                    description = "External CDN `<script src=\"https://...\">` loaded without an `integrity=` SRI hash.",
                    remediation = "Add `integrity=\"sha384-...\" crossorigin=\"anonymous\"` to third-party `<script>` tags."
                )
            }
            if (leakedWebSecretRegex.containsMatchIn(htmlSample)) {
                findings += SecurityFinding(
                    severity = "HIGH",
                    category = "CWE-798 / OWASP A07: Potential Exposed Key or Secret in Public HTML",
                    location = targetUrl,
                    description = "A pattern resembling an API key or private credential appeared in the public HTML response.",
                    remediation = "Rotate exposed credentials immediately and move secret API calls to a server-side backend."
                )
            }
        }

        return findings
    }

    suspend fun inspectWebsiteSecurity(rawTargetUrl: String): SecurityScanResult = withContext(Dispatchers.IO) {
        val trimmed = rawTargetUrl.trim()
        val normalizedUrl = if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }

        val findings = mutableListOf<SecurityFinding>()
        var connection: HttpURLConnection? = null
        try {
            val url = URL(normalizedUrl)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5000
                readTimeout = 6000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "CodePulse-SecurityAuditor/1.0 (Defensive Website Audit)")
                setRequestProperty("Accept", "text/html,application/json;q=0.9,*/*;q=0.8")
            }
            val status = connection.responseCode
            val finalUrl = connection.url?.toString() ?: normalizedUrl

            // Inspect TLS certificate expiration if HTTPS
            if (connection is HttpsURLConnection) {
                runCatching {
                    val certs = connection.serverCertificates
                    val leaf = certs.firstOrNull() as? X509Certificate
                    if (leaf != null) {
                        val now = Date()
                        val msRemaining = leaf.notAfter.time - now.time
                        val daysRemaining = msRemaining / (1000L * 60L * 60L * 24L)
                        if (msRemaining <= 0L) {
                            findings += SecurityFinding(
                                severity = "HIGH",
                                category = "OWASP A02: Expired TLS Certificate",
                                location = finalUrl,
                                description = "Server TLS certificate expired on ${leaf.notAfter} (Issuer: ${leaf.issuerX500Principal.name}).",
                                remediation = "Renew and deploy a valid TLS certificate immediately."
                            )
                        } else if (daysRemaining < 21L) {
                            findings += SecurityFinding(
                                severity = "MEDIUM",
                                category = "OWASP A02: TLS Certificate Expiring Soon ($daysRemaining days)",
                                location = finalUrl,
                                description = "Server TLS certificate expires on ${leaf.notAfter}.",
                                remediation = "Ensure automated ACME/certbot renewal is active before expiration."
                            )
                        }
                    }
                }
            }

            // Read bounded max 48 KB HTML body safely
            val htmlSample = runCatching {
                val stream = if (status in 200..399) connection.inputStream else connection.errorStream
                stream?.use { s ->
                    BufferedReader(InputStreamReader(s, Charsets.UTF_8)).use { reader ->
                        val sb = StringBuilder()
                        val buf = CharArray(4096)
                        while (sb.length < 48_000) {
                            val read = reader.read(buf)
                            if (read <= 0) break
                            sb.append(buf, 0, read)
                        }
                        sb.toString()
                    }
                }.orEmpty()
            }.getOrDefault("")

            val headersMap = connection.headerFields.filterKeys { it != null }
            findings += scanWebsiteResponseSurface(
                targetUrl = finalUrl,
                statusCode = status,
                headers = headersMap,
                htmlSample = htmlSample
            )

            // Quick non-intrusive check for /.well-known/security.txt (RFC 9116)
            val baseOrigin = runCatching {
                val parsedFinal = URL(finalUrl)
                val portSuffix = if (parsedFinal.port != -1 && parsedFinal.port != parsedFinal.defaultPort) ":${parsedFinal.port}" else ""
                "${parsedFinal.protocol}://${parsedFinal.host}$portSuffix"
            }.getOrNull()
            if (baseOrigin != null) {
                var secConn: HttpURLConnection? = null
                val hasSecurityTxt = runCatching {
                    secConn = (URL("$baseOrigin/.well-known/security.txt").openConnection() as HttpURLConnection).apply {
                        requestMethod = "HEAD"
                        connectTimeout = 2500
                        readTimeout = 2500
                        instanceFollowRedirects = false
                    }
                    secConn!!.responseCode in 200..299
                }.getOrDefault(false)
                runCatching { secConn?.disconnect() }
                if (!hasSecurityTxt) {
                    findings += SecurityFinding(
                        severity = "INFO",
                        category = "RFC 9116: Missing `/.well-known/security.txt`",
                        location = "$baseOrigin/.well-known/security.txt",
                        description = "No `security.txt` vulnerability disclosure contact policy found.",
                        remediation = "Publish `/.well-known/security.txt` with a security contact email and PGP key."
                    )
                }
            }

            val highCount = findings.count { it.severity == "HIGH" }
            val medCount = findings.count { it.severity == "MEDIUM" }
            SecurityScanResult(
                target = "$finalUrl (HTTP $status)",
                summary = "Website Live Audit on $finalUrl (HTTP $status): ${findings.size} findings ($highCount HIGH, $medCount MEDIUM).",
                findings = findings
            )
        } catch (err: Exception) {
            SecurityScanResult(
                target = normalizedUrl,
                summary = "Website audit for $normalizedUrl could not complete: ${err.localizedMessage ?: "Connection error"}",
                findings = findings
            )
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    suspend fun runTargetsScan(
        targets: List<String>,
        workspaceFiles: List<CodeFile>
    ): List<SecurityScanResult> {
        val cleanTargets = targets.map { it.trim() }.filter { it.isNotBlank() }.ifEmpty { listOf("workspace") }
        val results = mutableListOf<SecurityScanResult>()
        for (target in cleanTargets.take(3)) {
            if (target.equals("workspace", ignoreCase = true) ||
                target.equals("local", ignoreCase = true) ||
                target.equals("code", ignoreCase = true)
            ) {
                results += withContext(Dispatchers.Default) {
                    scanWorkspaceFiles(workspaceFiles)
                }
            } else if (target.startsWith("http://", ignoreCase = true) ||
                target.startsWith("https://", ignoreCase = true) ||
                (target.contains('.') && !target.endsWith(".kt") && !target.endsWith(".py") && !target.endsWith(".js") && !target.endsWith(".ts") && !target.endsWith(".html") && !target.endsWith(".css") && !target.endsWith(".json") && !target.endsWith(".md"))
            ) {
                results += inspectWebsiteSecurity(target)
            } else {
                results += withContext(Dispatchers.Default) {
                    val matchedFile = workspaceFiles.filter {
                        it.path.equals(target, ignoreCase = true) || it.name.equals(target, ignoreCase = true)
                    }
                    scanWorkspaceFiles(matchedFile.ifEmpty { workspaceFiles })
                }
            }
        }
        return results
    }

    fun formatScanResultsForPrompt(results: List<SecurityScanResult>): String = buildString {
        appendLine("<security_scan_results>")
        for (res in results) {
            appendLine("## Target: ${res.target}")
            appendLine("Summary: ${res.summary}")
            if (res.findings.isEmpty()) {
                appendLine("- No security weaknesses detected.")
            } else {
                res.findings.take(35).forEachIndexed { idx, f ->
                    appendLine("${idx + 1}. [${f.severity}] ${f.category} @ ${f.location}")
                    appendLine("   Issue: ${f.description}")
                    appendLine("   Remediation: ${f.remediation}")
                }
            }
            appendLine()
        }
        appendLine("</security_scan_results>")
        appendLine("Analyze the live security audit results above, explain each vulnerability/posture finding clearly, and provide defensive remediation patches.")
    }
}
