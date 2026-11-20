package com.example.data.remote

import com.example.data.model.CodeFile
import com.example.data.model.IdeProblem
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.security.cert.X509Certificate
import java.util.Date
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class SecurityFinding(
    val severity: String, // "CRITICAL", "HIGH", "MEDIUM", "LOW", "INFO"
    val category: String, // e.g., "CWE-798 / OWASP A07: Hardcoded Credential or Secret"
    val location: String, // e.g., "src/main/App.kt:Ln 14" or "https://example.com"
    val description: String,
    val remediation: String,
    val cweId: String = "",
    val owaspCategory: String = "",
    val evidence: String = "",
    val toolSource: String = ""
)

data class SecurityScanResult(
    val target: String,
    val summary: String,
    val findings: List<SecurityFinding>,
    val riskScore: Int = computeSecurityRiskScore(findings),
    val grade: String = computeSecurityGrade(computeSecurityRiskScore(findings)),
    val telemetry: List<String> = emptyList()
)

data class DirectoryVulnerabilityScanReport(
    val rootDirectory: String,
    val directoriesCrawled: List<String>,
    val filesScanned: Int,
    val linesScanned: Int,
    val problems: List<IdeProblem>,
    val scanResult: SecurityScanResult
)

fun computeSecurityRiskScore(findings: List<SecurityFinding>): Int {
    var penalty = 0
    for (f in findings) {
        penalty += when (f.severity.uppercase()) {
            "CRITICAL" -> 25
            "HIGH" -> 16
            "MEDIUM" -> 8
            "LOW" -> 3
            else -> 1
        }
    }
    return (100 - penalty).coerceIn(0, 100)
}

fun computeSecurityGrade(score: Int): String = when {
    score >= 90 -> "A"
    score >= 80 -> "B"
    score >= 65 -> "C"
    score >= 50 -> "D"
    else -> "F"
}

/**
 * Full Defensive Bug-Hunting & Security Audit Engine for CodePulse Studio.
 * Executes strictly off-main-thread with bounded O(N) scanning and short network timeouts:
 * 1. Deep Workspace SAST & Bug Hunter (19+ OWASP Top 10 / CWE / Android MASVS / Config / Logic rules).
 * 2. Passive Website Attack-Surface Inspector (TLS/Cipher/SANs, Redirect chain, Deep CSP directive parser,
 *    HTTP Headers, OPTIONS methods, Cookie attributes, CORS posture).
 * 3. Client-Side HTML & Same-Origin JS Bundle Static Bug Analyzer (DOM XSS sinks, leaked keys,
 *    source maps, forms missing CSRF tokens, discovered API routes, SRI, mixed content).
 * 4. Public RFC Metadata & Discovery Inspector (security.txt, robots.txt, openid-configuration, sitemap.xml).
 * 5. Passive DNS Security Posture Inspector via DNS-over-HTTPS (SPF, DMARC, CAA, A/AAAA).
 * 6. Structured Markdown Vulnerability & Bug Report Generator.
 */
object SecurityAuditEngine {

    private data class SastRule(
        val id: String,
        val cweId: String,
        val owasp: String,
        val severity: String,
        val category: String,
        val pattern: Regex,
        val description: String,
        val remediation: String
    )

    // Strictly linear, explicitly bounded regexes to guarantee O(N) performance and zero backtracking stalls.
    private val sastRules = listOf(
        SastRule(
            id = "CWE-798-SECRET",
            cweId = "CWE-798",
            owasp = "OWASP A07:2021",
            severity = "CRITICAL",
            category = "CWE-798 / OWASP A07: Hardcoded Credential or Secret",
            pattern = Regex("""(?i)(api[_-]?key|secret[_-]?key|password|passwd|private[_-]?key|auth[_-]?token|client[_-]?secret|ghp_[A-Za-z0-9]{20,64}|github_pat_[A-Za-z0-9_]{20,82}|sk-[A-Za-z0-9\-_]{20,80}|AIza[0-9A-Za-z\-_]{25,45}|AKIA[0-9A-Z]{16}|xox[baprs]-[A-Za-z0-9\-]{10,64})\s*[:=]\s*["'][^"'\s]{8,140}["']"""),
            description = "Hardcoded API key, secret, or credential detected in source code.",
            remediation = "Revoke/rotate the credential and inject secrets via environment variables, Android Keystore, or encrypted DataStore/Secrets Manager."
        ),
        SastRule(
            id = "CWE-798-PEM",
            cweId = "CWE-798",
            owasp = "OWASP A02:2021",
            severity = "CRITICAL",
            category = "CWE-798 / OWASP A02: Embedded Private Key Material",
            pattern = Regex("""-----BEGIN (?:RSA |EC |DSA |OPENSSH )?PRIVATE KEY-----"""),
            description = "PEM-encoded private key material is committed directly inside workspace source.",
            remediation = "Remove private keys from source control immediately, rotate affected certificates, and load keys from a secure vault."
        ),
        SastRule(
            id = "CWE-89-SQLI",
            cweId = "CWE-89",
            owasp = "OWASP A03:2021",
            severity = "HIGH",
            category = "CWE-89 / OWASP A03: SQL Injection Risk (Concatenation / Interpolation)",
            pattern = Regex("""(?i)(?:SELECT|INSERT|UPDATE|DELETE)\s+[^\n]{1,140}(?:\+\s*[a-zA-Z_][a-zA-Z0-9_.]{0,60}|\$\{[a-zA-Z0-9_.]{1,60}\}|\$[a-zA-Z_][a-zA-Z0-9_]{1,40})"""),
            description = "Dynamic string concatenation or interpolation inside an SQL statement.",
            remediation = "Use parameterized queries / prepared statements (`?` placeholders) or Room `@Query` bind parameters."
        ),
        SastRule(
            id = "CWE-89-SQL-FORMAT",
            cweId = "CWE-89",
            owasp = "OWASP A03:2021",
            severity = "HIGH",
            category = "CWE-89 / Advanced SQL: Formatted / Template SQL Construction",
            pattern = Regex("""(?i)(?:String\.format\s*\(\s*["'][^\n]{0,120}(?:SELECT|INSERT|UPDATE|DELETE)|f["'][^\n]{0,120}(?:SELECT|INSERT|UPDATE|DELETE)[^\n]{0,80}\{[^}\n]{1,60}\}|["'][^\n]{0,120}(?:SELECT|INSERT|UPDATE|DELETE)[^\n]{0,80}(?:%s|\{\})["']\s*\.\s*format\s*\(|`[^\n]{0,120}(?:SELECT|INSERT|UPDATE|DELETE)[^\n]{0,80}\$\{[^}\n]{1,60}`)"""),
            description = "SQL query built via `String.format`, Python f-string/`.format()`, or JS template literal interpolation.",
            remediation = "Pass SQL as a constant string literal with bound parameters (`?`, `:param`, or `%s` tuple in DB-API `cursor.execute(sql, (val,))`)."
        ),
        SastRule(
            id = "CWE-89-SQL-EXEC",
            cweId = "CWE-89",
            owasp = "OWASP A03:2021",
            severity = "HIGH",
            category = "CWE-89 / Advanced SQL: Unsafe Raw SQL Execution Sink",
            pattern = Regex("""(?i)(?:\.rawQuery\s*\(\s*[a-zA-Z_][a-zA-Z0-9_]*\s*(?:,|\))|\.execSQL\s*\(\s*(?:["'][^\n]{0,80}(?:\+|\$)|[a-zA-Z_][a-zA-Z0-9_]*\s*\))|createStatement\s*\(\s*\)\s*\.\s*execute(?:Query|Update)?\s*\(|knex\.raw\s*\(|\${'$'}queryRawUnsafe\s*\(|sequelize\.query\s*\()"""),
            description = "Raw SQL execution sink (`rawQuery`, `execSQL`, `createStatement`, `knex.raw`, `${'$'}queryRawUnsafe`) invoked with non-parameterized input.",
            remediation = "Switch from `Statement` / `execSQL` / `${'$'}queryRawUnsafe` to `PreparedStatement`, `compileStatement`, Room `@Query`, or `${'$'}queryRaw` tagged template."
        ),
        SastRule(
            id = "CWE-89-SQL-ORDERBY",
            cweId = "CWE-89",
            owasp = "OWASP A03:2021",
            severity = "HIGH",
            category = "CWE-89 / Advanced SQL: Dynamic ORDER BY / Identifier Interpolation",
            pattern = Regex("""(?i)(?:ORDER\s+BY|GROUP\s+BY|HAVING)\s+[^\n]{0,60}(?:\+\s*[a-zA-Z_][a-zA-Z0-9_.]{0,50}|\$\{?[a-zA-Z_][a-zA-Z0-9_.]{0,50}\}?|\{[a-zA-Z_][a-zA-Z0-9_.]{0,40}\}|%s)"""),
            description = "SQL sorting/grouping clause (`ORDER BY` / `GROUP BY`) interpolates dynamic column or direction names (placeholders cannot bind identifiers).",
            remediation = "Map user sort parameters through a strict compile-time allowlist (`when (sortKey) { \"date\" -> \"created_at\"; else -> \"id\" }`)."
        ),
        SastRule(
            id = "CWE-89-SQL-LIKE-IN",
            cweId = "CWE-89",
            owasp = "OWASP A03:2021",
            severity = "MEDIUM",
            category = "CWE-89 / Advanced SQL: Unparameterized LIKE Wildcard or IN Clause",
            pattern = Regex("""(?i)(?:LIKE\s+["']%?["']?\s*(?:\+|\$\{?|\{)|LIKE\s+["']%?\$\{?[a-zA-Z_][a-zA-Z0-9_.]{0,40}|\bIN\s*\(\s*["']?\s*(?:\+|\$\{?[a-zA-Z_]))"""),
            description = "Dynamic `LIKE` pattern or `IN (...)` list constructed via string concatenation/interpolation without escaping or expanding bound placeholders.",
            remediation = "Escape SQL LIKE wildcards (`%`, `_`), bind `\"%\" + escaped + \"%\"` to a `?` parameter, and generate `(?,?,...)` placeholders for `IN` clauses."
        ),
        SastRule(
            id = "CWE-564-HQL",
            cweId = "CWE-564",
            owasp = "OWASP A03:2021",
            severity = "HIGH",
            category = "CWE-564 / Advanced SQL: Hibernate / JPA / HQL Query Injection",
            pattern = Regex("""(?i)(?:createQuery|createNativeQuery|createSQLQuery)\s*\([^\n]{0,120}(?:\+\s*[a-zA-Z_][a-zA-Z0-9_.]{0,50}|\$\{?[a-zA-Z_])"""),
            description = "JPA/Hibernate `createQuery` or `createNativeQuery` concatenates dynamic input directly into HQL/JPQL/SQL.",
            remediation = "Use JPA named parameters (`WHERE u.name = :name`) and bind values via `.setParameter(\"name\", input)`."
        ),
        SastRule(
            id = "CWE-943-NOSQL",
            cweId = "CWE-943",
            owasp = "OWASP A03:2021",
            severity = "HIGH",
            category = "CWE-943 / Query Logic: Improper Neutralization in Data Query (${'$'}where / Direct Object)",
            pattern = Regex("""(?i)(?:\${'$'}where\s*:|\.(?:find|findOne|deleteOne|updateOne)\s*\(\s*req\.(?:body|query|params)\b)"""),
            description = "Untrusted request object passed directly into database query filter or JavaScript `${'$'}where` operator.",
            remediation = "Extract explicit scalar fields (`val id = input.id.toString()`), reject `${'$'}`-prefixed operator keys, and avoid `${'$'}where`."
        ),
        SastRule(
            id = "CWE-209-SQL-ERROR",
            cweId = "CWE-209",
            owasp = "OWASP A04:2021",
            severity = "MEDIUM",
            category = "CWE-209 / Advanced SQL: Database Error & Schema Detail Exposure",
            pattern = Regex("""(?i)(?:res\.(?:send|json|status\([^)]+\)\.(?:send|json))\s*\([^\n]{0,80}(?:sql|sqlite|postgres|mysql|pg_err|err\.message|SQLException)|catch\s*\([^\n]{0,40}SQL[a-zA-Z]*Exception[^\n]{0,40}\)[^\n]{0,80}(?:println|response|getWriter))"""),
            description = "Raw SQL exception or database error details may be returned directly to clients, leaking table/column schema.",
            remediation = "Log detailed SQL exceptions internally with correlation IDs and return a generic client error message."
        ),
        SastRule(
            id = "CWE-78-CMDI",
            cweId = "CWE-78",
            owasp = "OWASP A03:2021",
            severity = "HIGH",
            category = "CWE-78 / OWASP A03: OS Command Execution",
            pattern = Regex("""(Runtime\.getRuntime\(\)\.exec|ProcessBuilder\s*\(|os\.system\s*\(|subprocess\.(?:Popen|run|call)\([^\n]{0,120}shell\s*=\s*True|child_process\.exec(?:Sync)?\s*\()"""),
            description = "Direct OS shell command execution detected; vulnerable to command injection if untrusted input reaches arguments.",
            remediation = "Avoid shell invocation (`shell=True`); invoke binaries directly with a strict allowlisted argument array."
        ),
        SastRule(
            id = "CWE-79-XSS",
            cweId = "CWE-79",
            owasp = "OWASP A03:2021",
            severity = "MEDIUM",
            category = "CWE-79 / OWASP A03: Cross-Site Scripting (DOM XSS)",
            pattern = Regex("""(\.innerHTML\s*=|\.outerHTML\s*=|document\.write(?:ln)?\s*\(|dangerouslySetInnerHTML|insertAdjacentHTML\s*\(|\beval\s*\(|new\s+Function\s*\(|v-html\s*=)"""),
            description = "Unsafe DOM or script-evaluation sink can execute untrusted scripts in the browser.",
            remediation = "Use `textContent` / `innerText` or sanitize untrusted HTML with DOMPurify and enforce a strict non-unsafe-inline CSP."
        ),
        SastRule(
            id = "CWE-22-PATH",
            cweId = "CWE-22",
            owasp = "OWASP A01:2021",
            severity = "HIGH",
            category = "CWE-22 / OWASP A01: Potential Path Traversal",
            pattern = Regex("""(?i)(?:File|FileInputStream|FileOutputStream|fs\.readFile(?:Sync)?|fs\.writeFile(?:Sync)?|open|sendFile)\s*\([^\n]{0,100}(?:req\.(?:params|query|body)|request\.getParameter|intent\.getStringExtra|\+\s*[a-zA-Z_][a-zA-Z0-9_]{0,40})"""),
            description = "File system path constructed dynamically from external/user parameters without canonical path boundary checks.",
            remediation = "Resolve canonical path (`canonicalFile` / `path.resolve`), verify it starts with the intended base directory, and reject `..` segments."
        ),
        SastRule(
            id = "CWE-918-SSRF",
            cweId = "CWE-918",
            owasp = "OWASP A10:2021",
            severity = "HIGH",
            category = "CWE-918 / OWASP A10: Potential Server-Side Request Forgery (SSRF)",
            pattern = Regex("""(?i)(?:fetch|axios\.(?:get|post)|requests\.(?:get|post)|URL|HttpRequest\.newBuilder)\s*\([^\n]{0,100}(?:req\.(?:params|query|body)|request\.getParameter|userUrl|targetUrl)"""),
            description = "Outbound network request appears to accept a dynamically supplied URL without visible allowlist validation.",
            remediation = "Enforce a strict scheme/host allowlist, block private/link-local IP ranges (`127.0.0.0/8`, `169.254.169.254`, `10.0.0.0/8`), and disable unsafe redirects."
        ),
        SastRule(
            id = "CWE-502-DESER",
            cweId = "CWE-502",
            owasp = "OWASP A08:2021",
            severity = "HIGH",
            category = "CWE-502 / OWASP A08: Insecure Deserialization",
            pattern = Regex("""(ObjectInputStream\s*\(|pickle\.loads?\s*\(|yaml\.load\s*\((?![^\n]{0,80}SafeLoader)|Marshal\.load\s*\(|unserialize\s*\()"""),
            description = "Unsafe object deserialization can allow arbitrary code execution on untrusted input.",
            remediation = "Use safe data-only formats (JSON / Protobuf / `yaml.safe_load`) and never deserialize untrusted binary object graphs."
        ),
        SastRule(
            id = "CWE-611-XXE",
            cweId = "CWE-611",
            owasp = "OWASP A05:2021",
            severity = "MEDIUM",
            category = "CWE-611 / OWASP A05: XML External Entity (XXE) Risk",
            pattern = Regex("""(DocumentBuilderFactory\.newInstance|SAXParserFactory\.newInstance|XMLInputFactory\.newInstance|xml\.etree\.ElementTree\.parse)"""),
            description = "XML parser instantiated; verify external entities and DOCTYPE declarations are explicitly disabled.",
            remediation = "Set `disallow-doctype-decl=true`, disable external general/parameter entities, or prefer `defusedxml` / JSON."
        ),
        SastRule(
            id = "CWE-295-TLS",
            cweId = "CWE-295",
            owasp = "OWASP A07:2021",
            severity = "HIGH",
            category = "CWE-295 / OWASP A07: Disabled TLS Certificate Verification",
            pattern = Regex("""(?i)(ALLOW_ALL_HOSTNAME_VERIFIER|TrustAllCerts|rejectUnauthorized\s*:\s*false|verify\s*=\s*False|handler\.proceed\s*\(\)|checkServerTrusted\s*\([^\n]{0,60}\)\s*\{\s*\})"""),
            description = "TLS certificate or hostname verification is bypassed, exposing HTTPS traffic to MITM interception.",
            remediation = "Remove trust-all overrides, enforce system CA validation, and cancel (`handler.cancel()`) on WebView SSL errors."
        ),
        SastRule(
            id = "CWE-345-JWT",
            cweId = "CWE-345",
            owasp = "OWASP A07:2021",
            severity = "HIGH",
            category = "CWE-345 / OWASP A07: Unverified JWT / Weak Auth Check",
            pattern = Regex("""(?i)(jwt\.decode\s*\([^\n]{0,120}(?:verify\s*[:=]\s*false|verify_signature["']?\s*[:=]\s*false)|algorithms\s*[:=]\s*\[[^\]]{0,40}["']none["'])"""),
            description = "JWT signature verification is disabled or allows the `none` algorithm.",
            remediation = "Always verify JWT signatures using an explicit strong algorithm allowlist (`RS256`/`ES256`/`HS256`) and validate `iss`/`aud`/`exp`."
        ),
        SastRule(
            id = "CWE-319-HTTP",
            cweId = "CWE-319",
            owasp = "OWASP A02:2021",
            severity = "MEDIUM",
            category = "CWE-319 / OWASP A02: Cleartext HTTP Endpoint",
            pattern = Regex("""http://(?!localhost|127\.0\.0\.1|10\.0\.2\.2|schemas\.android\.com|www\.w3\.org)[a-zA-Z0-9.\-]{1,120}"""),
            description = "Cleartext `http://` URL transmits data without TLS encryption, exposing traffic to MITM interception.",
            remediation = "Enforce `https://` (TLS 1.2/1.3) and configure Android Network Security Config with `cleartextTrafficPermitted=\"false\"`."
        ),
        SastRule(
            id = "CWE-327-CRYPTO",
            cweId = "CWE-327",
            owasp = "OWASP A02:2021",
            severity = "MEDIUM",
            category = "CWE-327 / OWASP A02: Weak Cryptographic Algorithm",
            pattern = Regex("""(?i)(MessageDigest\.getInstance\(\s*["'](MD5|SHA-1|SHA1)["']\)|Cipher\.getInstance\(\s*["'](DES|RC4|AES/ECB)[^"'\n]{0,40}["']\)|hashlib\.(?:md5|sha1)\s*\()"""),
            description = "Use of deprecated or broken cryptographic primitive (MD5, SHA-1, DES, RC4, or AES/ECB).",
            remediation = "Use `SHA-256` / `SHA-512` for hashing, `Argon2id` / `PBKDF2` for passwords, and `AES/GCM/NoPadding` for encryption."
        ),
        SastRule(
            id = "CWE-330-RNG",
            cweId = "CWE-330",
            owasp = "OWASP A02:2021",
            severity = "MEDIUM",
            category = "CWE-330 / OWASP A02: Predictable Random Generator in Security Context",
            pattern = Regex("""(?i)(?:token|secret|nonce|otp|session|salt|password|csrf)[^\n]{0,50}(?:java\.util\.Random|Math\.random\s*\(|random\.randint)"""),
            description = "Non-cryptographic PRNG used in a security-sensitive token/session context.",
            remediation = "Use `java.security.SecureRandom`, `crypto.randomBytes`, or Python `secrets.token_urlsafe`."
        ),
        SastRule(
            id = "CWE-601-REDIRECT",
            cweId = "CWE-601",
            owasp = "OWASP A01:2021",
            severity = "MEDIUM",
            category = "CWE-601 / OWASP A01: Potential Open Redirect",
            pattern = Regex("""(?i)(?:res\.redirect|response\.sendRedirect|window\.location(?:\.href)?\s*=)\s*\(?[^\n]{0,80}(?:req\.query|req\.params|request\.getParameter|location\.search|URLSearchParams)"""),
            description = "Redirect destination appears driven directly by untrusted query/input parameters.",
            remediation = "Validate redirect URLs against a strict relative-path or allowlisted-host policy before redirecting."
        ),
        SastRule(
            id = "CWE-942-CORS",
            cweId = "CWE-942",
            owasp = "OWASP A01:2021",
            severity = "MEDIUM",
            category = "CWE-942 / OWASP A01: Overly Permissive CORS Policy in Code",
            pattern = Regex("""(?i)(Access-Control-Allow-Origin["']?\s*[:=,]\s*["']\*["']|cors\s*\(\s*\{[^\n]{0,80}origin\s*:\s*(?:true|["']\*["']))"""),
            description = "Application configures wildcard or reflected CORS origin, risking cross-origin data exposure.",
            remediation = "Restrict `Access-Control-Allow-Origin` to explicit trusted origins and never combine `*` with credentials."
        ),
        SastRule(
            id = "CWE-532-LOG",
            cweId = "CWE-532",
            owasp = "OWASP A09:2021",
            severity = "LOW",
            category = "CWE-532 / OWASP A09: Potential Sensitive Data Written to Logs",
            pattern = Regex("""(?i)(?:Log\.[dvie]|println|console\.log|logger\.(?:info|debug))\s*\([^\n]{0,120}\b(password|passwd|secret|apiKey|authToken|accessToken|bearer)\b"""),
            description = "Sensitive credential/token variable may be emitted to runtime logs.",
            remediation = "Redact or omit credentials, tokens, and PII from all log statements."
        ),
        SastRule(
            id = "MASVS-ANDROID-CONFIG",
            cweId = "CWE-200",
            owasp = "MASVS-STORAGE / PLATFORM",
            severity = "HIGH",
            category = "MASVS / CWE-200: Insecure Android Manifest or WebView Flag",
            pattern = Regex("""(?i)(android:debuggable\s*=\s*["']true["']|android:usesCleartextTraffic\s*=\s*["']true["']|setAllowUniversalAccessFromFileURLs\s*\(\s*true\s*\)|setAllowFileAccessFromFileURLs\s*\(\s*true\s*\)|addJavascriptInterface\s*\()"""),
            description = "Insecure Android application or WebView setting weakens sandbox and transport isolation.",
            remediation = "Disable `debuggable` and `usesCleartextTraffic` in release builds, disable WebView file URL universal access, and strictly restrict JS bridges."
        ),
        SastRule(
            id = "BUG-EMPTY-CATCH",
            cweId = "CWE-390",
            owasp = "Reliability / Bug Audit",
            severity = "LOW",
            category = "CWE-390: Silent Exception Swallowing (Reliability Bug)",
            pattern = Regex("""(?:catch\s*\([^)\n]{1,60}\)\s*\{\s*\}|except(?:\s+[A-Za-z0-9_.]+)?\s*:\s*pass\b)"""),
            description = "Empty catch/except block silently swallows runtime errors, masking security and stability failures.",
            remediation = "Log the failure context, surface actionable error state, or rethrow cancellation/fatal exceptions."
        ),
        SastRule(
            id = "CWE-94-CODE-INJECTION",
            cweId = "CWE-94",
            owasp = "OWASP A03:2021",
            severity = "HIGH",
            category = "CWE-94 / OWASP A03: Dynamic Code Evaluation / Injection",
            pattern = Regex("""(?i)(?:ScriptEngineManager\s*\(\)\.getEngineByName|eval\s*\(|exec\s*\([^\n]{0,80}(?:req\.|input|user)|vm\.runIn(?:New)?Context\s*\(|DexClassLoader\s*\()"""),
            description = "Dynamic runtime code evaluation or external code loading can allow arbitrary code execution if tainted data reaches it.",
            remediation = "Replace dynamic evaluation/class loading with explicit allowlisted dispatch tables, safe expression parsers, or static Kotlin functions."
        ),
        SastRule(
            id = "CWE-732-PERMS",
            cweId = "CWE-732",
            owasp = "OWASP A01:2021",
            severity = "MEDIUM",
            category = "CWE-732 / OWASP A01: Incorrect Permission Assignment",
            pattern = Regex("""(?i)(MODE_WORLD_READABLE|MODE_WORLD_WRITEABLE|chmod\s+0?777\b|0o777\b|PosixFilePermissions\.fromString\(\s*["']rwxrwxrwx["']\))"""),
            description = "Overly permissive file/IPC permissions expose local app files or executables to any process/user.",
            remediation = "Restrict permissions to `Context.MODE_PRIVATE` (Android) or `0600`/`0700` (POSIX) so only the owner can read/write."
        ),
        SastRule(
            id = "CWE-476-NULL-DEREF",
            cweId = "CWE-476",
            owasp = "Reliability / Bug Audit",
            severity = "LOW",
            category = "CWE-476: Unsafe Forced Null Dereference (!!)",
            pattern = Regex("""[A-Za-z0-9_)\]]!!\b"""),
            description = "Forced non-null assertion `!!` throws NullPointerException at runtime if the receiver is null.",
            remediation = "Replace `!!` with safe-call `?.`, Elvis fallback `?: return` / `?: defaultValue`, or explicit `requireNotNull(...)`."
        )
    )

    private val ignoredCrawlDirectories = setOf(
        ".git", ".gradle", ".idea", "build", "node_modules", "dist", "out", "__pycache__", "target", ".dart_tool", "venv", ".venv"
    )

    private val scannableExtensions = setOf(
        "kt", "kts", "java", "py", "js", "jsx", "ts", "tsx", "html", "htm",
        "xml", "sql", "php", "go", "rb", "c", "cpp", "cc", "h", "hpp",
        "cs", "sh", "bash", "yaml", "yml", "json", "gradle", "properties", "env", "conf", "toml"
    )

    private fun isScannableFileName(fileName: String): Boolean {
        val lower = fileName.lowercase()
        if (lower == "dockerfile" || lower == ".env" || lower.startsWith(".env.")) return true
        val ext = lower.substringAfterLast('.', "")
        return ext in scannableExtensions
    }

    /**
     * Generates a concrete, context-aware defensive replacement snippet or safe one-line patch
     * for detected CWE findings so the IDE Problems panel can show or apply actionable fixes.
     */
    private fun buildActionableQuickFix(rule: SastRule, rawLine: String): String {
        return when (rule.cweId) {
            "CWE-798" -> if (rawLine.contains("private key", ignoreCase = true)) {
                "// Load private key securely from Android Keystore / encrypted Vault instead of source code"
            } else {
                val varName = Regex("""([A-Za-z_][A-Za-z0-9_]*)\s*[:=]""").find(rawLine)?.groupValues?.getOrNull(1) ?: "apiKey"
                val indent = rawLine.takeWhile { it == ' ' || it == '\t' }
                if (rawLine.contains("val ") || rawLine.contains("var ")) {
                    "${indent}val $varName = BuildConfig.${varName.uppercase()} // Store secret in Secrets / BuildConfig"
                } else {
                    "${indent}$varName = System.getenv(\"${varName.uppercase()}\") ?: \"\""
                }
            }
            "CWE-89" -> when (rule.id) {
                "CWE-89-SQL-ORDERBY" ->
                    "// Allowlist identifier: val safeCol = when (sortCol) { \"name\" -> \"name\"; \"date\" -> \"created_at\"; else -> \"id\" }"
                "CWE-89-SQL-LIKE-IN" ->
                    "// Bind wildcard safely: db.rawQuery(\"SELECT * FROM items WHERE name LIKE ? ESCAPE '\\\\'\", arrayOf(\"%\" + escapeLike(term) + \"%\"))"
                "CWE-89-SQL-EXEC" ->
                    "// Use PreparedStatement / SQLiteStatement: val stmt = db.compileStatement(sql); stmt.bindString(1, value)"
                "CWE-89-SQL-FORMAT" ->
                    "// Replace formatted SQL with parameterized bind tuple: cursor.execute(\"SELECT * FROM users WHERE id = %s\", (user_id,))"
                else -> "// Parameterized query: db.rawQuery(\"SELECT * FROM users WHERE name = ?\", arrayOf(userInput))"
            }
            "CWE-564" -> "// Use JPA named parameter: em.createQuery(\"SELECT u FROM User u WHERE u.name = :name\", User::class.java).setParameter(\"name\", input)"
            "CWE-943" -> "// Validate explicit scalar field: db.collection.findOne(mapOf(\"userId\" to input.userId.toString()))"
            "CWE-209" -> "// Log SQL error internally and return generic status: res.status(500).json(mapOf(\"error\" to \"Database operation failed\"))"
            "CWE-78" -> "// Safer invocation without shell: ProcessBuilder(\"binary\", allowlistedArg).start()"
            "CWE-79" -> when {
                rawLine.contains(".innerHTML") -> rawLine.replace(".innerHTML", ".textContent")
                rawLine.contains(".outerHTML") -> rawLine.replace(".outerHTML", ".textContent")
                rawLine.contains("document.write") -> "// Avoid document.write(); use element.textContent = sanitizedText"
                else -> "// Sanitize untrusted markup with DOMPurify.sanitize(...) or bind via textContent"
            }
            "CWE-94" -> "// Replace eval/dynamic execution with a static allowlisted dispatch map"
            "CWE-22" -> "// val safe = File(baseDir, untrustedName).canonicalFile; require(safe.path.startsWith(baseDir.canonicalPath + File.separator))"
            "CWE-918" -> "// Validate URL scheme == \"https\" and host in allowedHosts before making outbound request"
            "CWE-502" -> "// Replace unsafe binary/YAML deserialization with JSONObject / kotlinx.serialization or yaml.safe_load(...)"
            "CWE-611" -> "// factory.setFeature(\"http://apache.org/xml/features/disallow-doctype-decl\", true)"
            "CWE-295" -> when {
                rawLine.contains("handler.proceed()", ignoreCase = true) -> rawLine.replace("handler.proceed()", "handler.cancel()")
                rawLine.contains("verify = False", ignoreCase = true) -> rawLine.replace(Regex("""verify\s*=\s*False""", RegexOption.IGNORE_CASE), "verify = True")
                rawLine.contains("rejectUnauthorized", ignoreCase = true) -> rawLine.replace(Regex("""rejectUnauthorized\s*:\s*false""", RegexOption.IGNORE_CASE), "rejectUnauthorized: true")
                else -> "// Enforce default platform TrustManager & strict hostname verification"
            }
            "CWE-345" -> "// jwt.decode(token, publicKey, algorithms=[\"RS256\"], options={\"verify_signature\": True})"
            "CWE-319" -> rawLine.replace(Regex("""http://""", RegexOption.IGNORE_CASE), "https://")
            "CWE-327" -> when {
                rawLine.contains("MD5", ignoreCase = true) -> rawLine.replace(Regex("""["']MD5["']""", RegexOption.IGNORE_CASE), "\"SHA-256\"")
                rawLine.contains("SHA-1", ignoreCase = true) -> rawLine.replace(Regex("""["']SHA-1["']""", RegexOption.IGNORE_CASE), "\"SHA-256\"")
                rawLine.contains("SHA1", ignoreCase = true) -> rawLine.replace(Regex("""["']SHA1["']""", RegexOption.IGNORE_CASE), "\"SHA-256\"")
                rawLine.contains("AES/ECB", ignoreCase = true) -> rawLine.replace(Regex("""AES/ECB[^"'\n]*""", RegexOption.IGNORE_CASE), "AES/GCM/NoPadding")
                rawLine.contains("hashlib.md5") -> rawLine.replace("hashlib.md5", "hashlib.sha256")
                rawLine.contains("hashlib.sha1") -> rawLine.replace("hashlib.sha1", "hashlib.sha256")
                else -> "// Upgrade to SHA-256/SHA-512 for hashing or AES/GCM/NoPadding for symmetric encryption"
            }
            "CWE-330" -> "// Use SecureRandom() / crypto.randomBytes(32) / secrets.token_urlsafe(32)"
            "CWE-601" -> "// Enforce relative path ('/...') or check destination host against ALLOWED_REDIRECT_HOSTS"
            "CWE-942" -> "// Replace wildcard '*' with explicit origin allowlist: \"https://app.example.com\""
            "CWE-532" -> "// Remove credential variable from log call or mask it: redactSecret(token)"
            "CWE-200" -> when {
                rawLine.contains("android:usesCleartextTraffic=\"true\"", ignoreCase = true) ->
                    rawLine.replace("android:usesCleartextTraffic=\"true\"", "android:usesCleartextTraffic=\"false\"")
                rawLine.contains("android:debuggable=\"true\"", ignoreCase = true) ->
                    rawLine.replace("android:debuggable=\"true\"", "android:debuggable=\"false\"")
                rawLine.contains("setAllowUniversalAccessFromFileURLs(true)") ->
                    rawLine.replace("setAllowUniversalAccessFromFileURLs(true)", "setAllowUniversalAccessFromFileURLs(false)")
                rawLine.contains("setAllowFileAccessFromFileURLs(true)") ->
                    rawLine.replace("setAllowFileAccessFromFileURLs(true)", "setAllowFileAccessFromFileURLs(false)")
                else -> "// Harden Android Manifest / WebView isolation settings"
            }
            "CWE-732" -> when {
                rawLine.contains("MODE_WORLD_READABLE") -> rawLine.replace("MODE_WORLD_READABLE", "MODE_PRIVATE")
                rawLine.contains("MODE_WORLD_WRITEABLE") -> rawLine.replace("MODE_WORLD_WRITEABLE", "MODE_PRIVATE")
                rawLine.contains("0777") -> rawLine.replace("0777", "0600")
                rawLine.contains("777") -> rawLine.replace("777", "600")
                else -> "// Restrict permissions to owner-only (MODE_PRIVATE / 0600)"
            }
            "CWE-390" -> "// Log the caught exception (e.g., Log.w(TAG, \"Operation failed\", e)) and recover cleanly"
            "CWE-476" -> "// Replace forced `!!` with safe call `?.` + Elvis `?: return` or `requireNotNull(...)`"
            else -> rule.remediation
        }
    }

    private fun ruleSeverityToProblemSeverity(severity: String): String = when (severity.uppercase()) {
        "CRITICAL", "HIGH" -> "error"
        "MEDIUM" -> "warning"
        else -> "info"
    }

    /**
     * Builds an ordered list of workspace files by recursively traversing the directory hierarchy
     * (root -> nested folders sorted deterministically), ensuring directories are crawled recursively.
     */
    fun crawlWorkspaceTreeRecursively(
        files: List<CodeFile>,
        activeFileId: String? = null,
        activeBuffer: String = ""
    ): Pair<List<String>, List<CodeFile>> {
        val dirChildren = linkedMapOf<String, MutableSet<String>>()
        val filesByDir = linkedMapOf<String, MutableList<CodeFile>>()

        fun ensureDir(dirPath: String) {
            dirChildren.getOrPut(dirPath) { sortedSetOf() }
            if (dirPath.isNotEmpty()) {
                val parent = dirPath.substringBeforeLast('/', "")
                ensureDir(parent)
                dirChildren[parent]?.add(dirPath)
            }
        }
        ensureDir("")

        for (file in files) {
            val normalizedPath = file.path.replace('\\', '/').trim('/')
            val parentDir = normalizedPath.substringBeforeLast('/', "")
            ensureDir(parentDir)
            val resolvedFile = if (file.id == activeFileId) file.copy(content = activeBuffer) else file
            filesByDir.getOrPut(parentDir) { mutableListOf() }.add(resolvedFile)
        }

        val traversedDirs = mutableListOf<String>()
        val orderedFiles = mutableListOf<CodeFile>()

        fun visit(dirPath: String) {
            val dirName = dirPath.substringAfterLast('/')
            if (dirName.isNotEmpty() && dirName.lowercase() in ignoredCrawlDirectories) return
            traversedDirs += dirPath.ifBlank { "." }
            filesByDir[dirPath]
                ?.sortedBy { it.path.lowercase() }
                ?.forEach { orderedFiles += it }
            dirChildren[dirPath]
                ?.sorted()
                ?.forEach { childDir -> visit(childDir) }
        }

        visit("")
        return traversedDirs to orderedFiles
    }

    /**
     * Recursively crawls a real source code directory on disk (`rootDir`), skipping build/VCS artifacts
     * and symlink cycles, to detect CWE vulnerability patterns and generate Problems panel entries
     * with actionable fix suggestions.
     */
    fun scanSourceDirectoryRecursively(
        rootDir: File,
        workspaceFiles: List<CodeFile> = emptyList(),
        activeFileId: String? = null,
        activeBuffer: String = "",
        maxFiles: Int = 250,
        maxFileBytes: Long = 512_000L
    ): DirectoryVulnerabilityScanReport {
        if (!rootDir.exists() || !rootDir.isDirectory) {
            return scanWorkspaceFilesToProblems(
                files = workspaceFiles,
                activeFileId = activeFileId,
                activeBuffer = activeBuffer,
                rootLabel = rootDir.path
            )
        }

        val crawledDirs = mutableListOf<String>()
        val collectedFiles = mutableListOf<CodeFile>()
        val visitedCanonicalDirs = mutableSetOf<String>()
        val dirStack = ArrayDeque<File>()
        dirStack.addLast(rootDir)

        while (dirStack.isNotEmpty() && collectedFiles.size < maxFiles) {
            val currentDir = dirStack.removeLast()
            val canonical = runCatching { currentDir.canonicalPath }.getOrNull() ?: continue
            if (!visitedCanonicalDirs.add(canonical)) continue

            val relDir = runCatching {
                currentDir.relativeTo(rootDir).invariantSeparatorsPath
            }.getOrDefault("").ifBlank { "." }
            crawledDirs += relDir

            val children = currentDir.listFiles()
                ?.sortedBy { it.name.lowercase() }
                ?: continue

            // Push subdirectories in reverse order so DFS pops in alphabetical order
            val subDirs = children.filter {
                it.isDirectory && it.name.lowercase() !in ignoredCrawlDirectories
            }
            for (i in subDirs.indices.reversed()) {
                dirStack.addLast(subDirs[i])
            }

            for (child in children) {
                if (collectedFiles.size >= maxFiles) break
                if (!child.isFile || !isScannableFileName(child.name)) continue
                if (child.length() > maxFileBytes) continue

                val relPath = runCatching {
                    child.relativeTo(rootDir).invariantSeparatorsPath
                }.getOrDefault(child.name)

                val matchedWorkspaceFile = workspaceFiles.find {
                    it.path.replace('\\', '/').trim('/').equals(relPath, ignoreCase = true)
                }
                val content = if (matchedWorkspaceFile != null && matchedWorkspaceFile.id == activeFileId) {
                    activeBuffer
                } else {
                    runCatching { child.readText(Charsets.UTF_8) }.getOrNull() ?: continue
                }

                collectedFiles += CodeFile(
                    id = matchedWorkspaceFile?.id ?: "disk_${relPath.hashCode().toUInt()}",
                    projectId = matchedWorkspaceFile?.projectId.orEmpty(),
                    path = relPath,
                    name = child.name,
                    content = content,
                    language = matchedWorkspaceFile?.language
                        ?: child.extension.lowercase().ifBlank { "text" }
                )
            }
        }

        return analyzeCodeFilesToVulnerabilityReport(
            orderedFiles = collectedFiles,
            directoriesCrawled = crawledDirs,
            rootLabel = rootDir.path
        )
    }

    /**
     * Recursively traverses workspace source directories in memory and scans for common CWE
     * patterns, returning Problems panel items with actionable fix suggestions.
     */
    fun scanWorkspaceFilesToProblems(
        files: List<CodeFile>,
        activeFileId: String? = null,
        activeBuffer: String = "",
        rootLabel: String = "workspace"
    ): DirectoryVulnerabilityScanReport {
        val (crawledDirs, orderedFiles) = crawlWorkspaceTreeRecursively(
            files = files,
            activeFileId = activeFileId,
            activeBuffer = activeBuffer
        )
        return analyzeCodeFilesToVulnerabilityReport(
            orderedFiles = orderedFiles,
            directoriesCrawled = crawledDirs,
            rootLabel = rootLabel
        )
    }

    private fun analyzeCodeFilesToVulnerabilityReport(
        orderedFiles: List<CodeFile>,
        directoriesCrawled: List<String>,
        rootLabel: String
    ): DirectoryVulnerabilityScanReport {
        val findings = mutableListOf<SecurityFinding>()
        val problems = mutableListOf<IdeProblem>()
        val telemetry = mutableListOf<String>()
        val boundedFiles = orderedFiles.take(160)
        var totalLinesScanned = 0

        for (file in boundedFiles) {
            if (findings.size >= 120) break
            var lineNum = 0
            for (rawLine in file.content.lineSequence()) {
                lineNum++
                totalLinesScanned++
                if (lineNum > 1_500 || findings.size >= 120) break
                if (rawLine.isBlank()) continue
                val line = if (rawLine.length > 420) rawLine.take(420) else rawLine
                for (rule in sastRules) {
                    val match = rule.pattern.find(line)
                    if (match != null) {
                        val snippet = line.trim().take(100)
                        val column = (match.range.first + 1).coerceAtLeast(1)
                        val quickFix = buildActionableQuickFix(rule, rawLine)
                        findings += SecurityFinding(
                            severity = rule.severity,
                            category = rule.category,
                            location = "${file.path}:Ln $lineNum",
                            description = "${rule.description} (`$snippet`)",
                            remediation = rule.remediation,
                            cweId = rule.cweId,
                            owaspCategory = rule.owasp,
                            evidence = snippet,
                            toolSource = "Vulnerability Scanner (${rule.id})"
                        )
                        problems += IdeProblem(
                            id = "vuln_${file.id}_${rule.id}_${lineNum}_$column",
                            fileId = file.id,
                            fileName = file.name,
                            filePath = file.path,
                            line = lineNum,
                            column = column,
                            severity = ruleSeverityToProblemSeverity(rule.severity),
                            message = "[${rule.cweId}] ${rule.description}",
                            code = rule.cweId,
                            cweId = rule.cweId,
                            owaspCategory = rule.owasp,
                            fixSuggestion = rule.remediation,
                            quickFixCode = quickFix,
                            source = "Vulnerability Scanner"
                        )
                        if (findings.size >= 120) break
                    }
                }
            }

            // Config / Dependency hygiene check for build/container manifests
            val lowerName = file.name.lowercase()
            if (findings.size < 120 && (lowerName == "dockerfile" || lowerName == "package.json" || lowerName.endsWith(".gradle.kts") || lowerName.endsWith(".gradle"))) {
                val sample = file.content.take(16_000)
                if (lowerName == "dockerfile" && !sample.contains("USER ", ignoreCase = false)) {
                    val fix = "Add a dedicated non-root user (`USER appuser`) before `ENTRYPOINT`/`CMD`."
                    findings += SecurityFinding(
                        severity = "MEDIUM",
                        category = "CWE-250 / Container Hardening: Dockerfile Missing Non-Root USER",
                        location = file.path,
                        description = "Dockerfile does not declare a non-root `USER` instruction, causing containers to run as root.",
                        remediation = fix,
                        cweId = "CWE-250",
                        owaspCategory = "OWASP A05:2021",
                        evidence = "No USER directive found",
                        toolSource = "Vulnerability Scanner (CWE-250)"
                    )
                    problems += IdeProblem(
                        id = "vuln_${file.id}_CWE-250_1",
                        fileId = file.id,
                        fileName = file.name,
                        filePath = file.path,
                        line = 1,
                        column = 1,
                        severity = "warning",
                        message = "[CWE-250] Dockerfile runs as root without a non-root USER instruction.",
                        code = "CWE-250",
                        cweId = "CWE-250",
                        owaspCategory = "OWASP A05:2021",
                        fixSuggestion = fix,
                        quickFixCode = "RUN useradd -r -u 1001 appuser && USER appuser",
                        source = "Vulnerability Scanner"
                    )
                }
                if (lowerName == "package.json" && Regex(""""[^"]{1,60}"\s*:\s*"(?:\*|latest)"""").containsMatchIn(sample)) {
                    val fix = "Pin explicit semantic versions and maintain a committed lockfile (`package-lock.json` / `pnpm-lock.yaml`)."
                    findings += SecurityFinding(
                        severity = "LOW",
                        category = "CWE-1104 / OWASP A06: Unpinned Wildcard Dependency Version",
                        location = file.path,
                        description = "One or more npm dependencies use `*` or `latest`, risking supply-chain regressions.",
                        remediation = fix,
                        cweId = "CWE-1104",
                        owaspCategory = "OWASP A06:2021",
                        evidence = "Wildcard/latest dependency in package.json",
                        toolSource = "Vulnerability Scanner (CWE-1104)"
                    )
                    problems += IdeProblem(
                        id = "vuln_${file.id}_CWE-1104_1",
                        fileId = file.id,
                        fileName = file.name,
                        filePath = file.path,
                        line = 1,
                        column = 1,
                        severity = "info",
                        message = "[CWE-1104] Unpinned wildcard (`*`/`latest`) dependency in package.json.",
                        code = "CWE-1104",
                        cweId = "CWE-1104",
                        owaspCategory = "OWASP A06:2021",
                        fixSuggestion = fix,
                        quickFixCode = "// Pin exact semver e.g. \"^4.18.2\" instead of \"*\" or \"latest\"",
                        source = "Vulnerability Scanner"
                    )
                }
            }
        }

        val sortedProblems = problems.sortedWith(
            compareBy<IdeProblem> {
                when (it.severity) {
                    "error" -> 0
                    "warning" -> 1
                    else -> 2
                }
            }.thenBy { it.filePath }.thenBy { it.line }
        )

        val critCount = findings.count { it.severity == "CRITICAL" }
        val highCount = findings.count { it.severity == "HIGH" }
        val medCount = findings.count { it.severity == "MEDIUM" }
        val lowCount = findings.count { it.severity == "LOW" }
        val riskScore = computeSecurityRiskScore(findings)
        val grade = computeSecurityGrade(riskScore)

        telemetry += "Directories crawled: ${directoriesCrawled.size} | Files scanned: ${boundedFiles.size} | Lines scanned: $totalLinesScanned | CWE rules: ${sastRules.size + 2}"
        telemetry += "Severity breakdown: $critCount CRITICAL, $highCount HIGH, $medCount MEDIUM, $lowCount LOW | Health Score: $riskScore/100 (Grade $grade)"

        val summary = if (findings.isEmpty()) {
            "✓ Vulnerability Scanner crawled ${directoriesCrawled.size} dirs (${boundedFiles.size} files, $totalLinesScanned lines): 0 CWEs detected (Score $riskScore/100, Grade $grade)."
        } else {
            "⚠ Vulnerability Scanner crawled ${directoriesCrawled.size} dirs (${boundedFiles.size} files): ${findings.size} CWEs ($critCount CRITICAL, $highCount HIGH, $medCount MEDIUM, $lowCount LOW | Grade $grade)."
        }

        val scanResult = SecurityScanResult(
            target = "$rootLabel (${boundedFiles.size} files across ${directoriesCrawled.size} dirs)",
            summary = summary,
            findings = findings,
            riskScore = riskScore,
            grade = grade,
            telemetry = telemetry
        )

        return DirectoryVulnerabilityScanReport(
            rootDirectory = rootLabel,
            directoriesCrawled = directoriesCrawled,
            filesScanned = boundedFiles.size,
            linesScanned = totalLinesScanned,
            problems = sortedProblems,
            scanResult = scanResult
        )
    }

    // Bounded passive web / HTML / JS regexes
    private val leakedWebSecretRegex = Regex("""(AIza[0-9A-Za-z\-_]{30,45}|sk_live_[A-Za-z0-9]{16,64}|sk-live-[A-Za-z0-9]{16,64}|ghp_[A-Za-z0-9]{25,64}|AKIA[0-9A-Z]{16}|-----BEGIN (?:RSA |EC )?PRIVATE KEY-----)""")
    private val mixedContentTagRegex = Regex("""(?i)<(?:script|iframe|form|object|embed)\b[^>]{0,220}\b(?:src|action)\s*=\s*["']http://[^"'\s>]{1,160}""")
    private val externalScriptTagRegex = Regex("""(?i)<script\b([^>]{0,260}\bsrc\s*=\s*["']https://[^"'\s>]{1,160}["'][^>]*)>""")
    private val anyScriptSrcRegex = Regex("""(?i)<script\b[^>]{0,240}\bsrc\s*=\s*["']([^"'\s>]{1,200})["']""")
    private val postFormTagRegex = Regex("""(?i)<form\b([^>]{0,260})>([\s\S]{0,1600}?)</form>""")
    private val targetBlankAnchorRegex = Regex("""(?i)<a\b([^>]{0,220}\btarget\s*=\s*["']_blank["'][^>]*)>""")
    private val metaGeneratorRegex = Regex("""(?i)<meta\b[^>]{0,120}\bname\s*=\s*["']generator["'][^>]{0,120}\bcontent\s*=\s*["']([^"']{1,80})["']""")
    private val jsDomSinkRegex = Regex("""(\.innerHTML\s*=|\.outerHTML\s*=|document\.write(?:ln)?\s*\(|dangerouslySetInnerHTML|insertAdjacentHTML\s*\(|\beval\s*\(|new\s+Function\s*\()""")
    private val jsPostMessageWildcardRegex = Regex("""\.postMessage\s*\([^;\n]{1,180},\s*["']\*["']\s*\)""")
    private val jsClientSqlTemplateRegex = Regex("""(?i)(?:`[^`]{0,140}\b(?:SELECT|INSERT|UPDATE|DELETE)\b[^`]{0,140}\$\{[^}]{1,80}\}[^`]{0,80}`|["'][^"']{0,120}\b(?:SELECT\s+.+\s+FROM|DELETE\s+FROM|UPDATE\s+\w+\s+SET|INSERT\s+INTO)\b[^"']{0,100}["']\s*\+\s*[a-zA-Z_$])""")
    private val jsSourceMapRegex = Regex("""//[#@]\s*sourceMappingURL\s*=\s*([^\s]{1,160})""")
    private val jsApiRouteRegex = Regex("""["'](/(?:api|v[1-4]|graphql|auth|oauth|admin|internal)/[a-zA-Z0-9_\-/{}:.?=&]{1,90})["']""")

    fun scanWorkspaceFiles(files: List<CodeFile>): SecurityScanResult {
        val findings = mutableListOf<SecurityFinding>()
        val telemetry = mutableListOf<String>()
        val boundedFiles = files.take(60)
        var totalLinesScanned = 0

        for (file in boundedFiles) {
            if (findings.size >= 80) break
            var lineNum = 0
            for (rawLine in file.content.lineSequence()) {
                lineNum++
                totalLinesScanned++
                if (lineNum > 1_200 || findings.size >= 80) break
                if (rawLine.isBlank()) continue
                val line = if (rawLine.length > 420) rawLine.take(420) else rawLine
                for (rule in sastRules) {
                    if (rule.pattern.containsMatchIn(line)) {
                        val snippet = line.trim().take(100)
                        findings += SecurityFinding(
                            severity = rule.severity,
                            category = rule.category,
                            location = "${file.path}:Ln $lineNum",
                            description = "${rule.description} (`$snippet`)",
                            remediation = rule.remediation,
                            cweId = rule.cweId,
                            owaspCategory = rule.owasp,
                            evidence = snippet,
                            toolSource = "Workspace SAST (${rule.id})"
                        )
                        if (findings.size >= 80) break
                    }
                }
            }

            // Config / Dependency hygiene check for build/container manifests
            val lowerName = file.name.lowercase()
            if (findings.size < 80 && (lowerName == "dockerfile" || lowerName == "package.json" || lowerName.endsWith(".gradle.kts") || lowerName.endsWith(".gradle"))) {
                val sample = file.content.take(16_000)
                if (lowerName == "dockerfile" && !sample.contains("USER ", ignoreCase = false)) {
                    findings += SecurityFinding(
                        severity = "MEDIUM",
                        category = "CWE-250 / Container Hardening: Dockerfile Missing Non-Root USER",
                        location = file.path,
                        description = "Dockerfile does not declare a non-root `USER` instruction, causing containers to run as root.",
                        remediation = "Add a dedicated non-root user (`USER appuser`) before `ENTRYPOINT`/`CMD`.",
                        cweId = "CWE-250",
                        owaspCategory = "OWASP A05:2021",
                        evidence = "No USER directive found",
                        toolSource = "Config Auditor"
                    )
                }
                if (lowerName == "package.json" && Regex(""""[^"]{1,60}"\s*:\s*"(?:\*|latest)"""").containsMatchIn(sample)) {
                    findings += SecurityFinding(
                        severity = "LOW",
                        category = "CWE-1104 / OWASP A06: Unpinned Wildcard Dependency Version",
                        location = file.path,
                        description = "One or more npm dependencies use `*` or `latest`, risking supply-chain regressions.",
                        remediation = "Pin explicit semantic versions and maintain a committed lockfile (`package-lock.json` / `pnpm-lock.yaml`).",
                        cweId = "CWE-1104",
                        owaspCategory = "OWASP A06:2021",
                        evidence = "Wildcard/latest dependency in package.json",
                        toolSource = "Dependency Auditor"
                    )
                }
            }
        }

        val critCount = findings.count { it.severity == "CRITICAL" }
        val highCount = findings.count { it.severity == "HIGH" }
        val medCount = findings.count { it.severity == "MEDIUM" }
        val lowCount = findings.count { it.severity == "LOW" }
        val riskScore = computeSecurityRiskScore(findings)
        val grade = computeSecurityGrade(riskScore)

        telemetry += "Files audited: ${boundedFiles.size} | Lines scanned: $totalLinesScanned | SAST rules: ${sastRules.size}"
        telemetry += "Severity breakdown: $critCount CRITICAL, $highCount HIGH, $medCount MEDIUM, $lowCount LOW | Health Score: $riskScore/100 (Grade $grade)"

        val summary = if (findings.isEmpty()) {
            "✓ Workspace Deep Bug & SAST Audit scanned ${boundedFiles.size} files ($totalLinesScanned lines): 0 vulnerabilities detected (Score $riskScore/100, Grade $grade)."
        } else {
            "⚠ Workspace Deep Bug & SAST Audit scanned ${boundedFiles.size} files: ${findings.size} findings ($critCount CRITICAL, $highCount HIGH, $medCount MEDIUM, $lowCount LOW | Score $riskScore/100, Grade $grade)."
        }

        return SecurityScanResult(
            target = "workspace (${boundedFiles.size} files)",
            summary = summary,
            findings = findings,
            riskScore = riskScore,
            grade = grade,
            telemetry = telemetry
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
                remediation = "Redirect all HTTP traffic to HTTPS (301) and enforce HSTS.",
                cweId = "CWE-319",
                owaspCategory = "OWASP A02:2021",
                evidence = "Final URL uses http://",
                toolSource = "HTTP Transport Inspector"
            )
        }

        val hsts = firstHeader("strict-transport-security")
        if (hsts.isNullOrBlank()) {
            findings += SecurityFinding(
                severity = "MEDIUM",
                category = "OWASP A05: Missing HSTS Header",
                location = "$targetUrl [HTTP $statusCode]",
                description = "`Strict-Transport-Security` header is missing, allowing downgrade / SSL-stripping risks.",
                remediation = "Add `Strict-Transport-Security: max-age=63072000; includeSubDomains; preload`.",
                cweId = "CWE-523",
                owaspCategory = "OWASP A05:2021",
                evidence = "Strict-Transport-Security absent",
                toolSource = "Header Posture Inspector"
            )
        } else {
            val maxAge = Regex("""max-age\s*=\s*(\d+)""", RegexOption.IGNORE_CASE)
                .find(hsts)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
            if (maxAge in 1L until 15_552_000L) {
                findings += SecurityFinding(
                    severity = "LOW",
                    category = "OWASP A05: Short HSTS max-age ($maxAge s)",
                    location = "$targetUrl [HTTP $statusCode]",
                    description = "HSTS `max-age` is under 180 days (`$hsts`).",
                    remediation = "Increase `max-age` to at least `31536000` (1 year) and consider `includeSubDomains`.",
                    cweId = "CWE-523",
                    owaspCategory = "OWASP A05:2021",
                    evidence = hsts.take(120),
                    toolSource = "Header Posture Inspector"
                )
            }
        }

        // Deep CSP directive-by-directive parser
        val csp = firstHeader("content-security-policy")
        if (csp.isNullOrBlank()) {
            findings += SecurityFinding(
                severity = "MEDIUM",
                category = "OWASP A05: Missing Content-Security-Policy (CSP)",
                location = "$targetUrl [HTTP $statusCode]",
                description = "`Content-Security-Policy` header is absent, increasing XSS injection blast radius.",
                remediation = "Deploy a restrictive CSP such as `default-src 'self'; object-src 'none'; base-uri 'self'; frame-ancestors 'none'`.",
                cweId = "CWE-693",
                owaspCategory = "OWASP A05:2021",
                evidence = "Content-Security-Policy absent",
                toolSource = "CSP Directive Analyzer"
            )
        } else {
            val directives = csp.split(';')
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .associate { entry ->
                    val name = entry.substringBefore(' ').lowercase()
                    val value = entry.substringAfter(' ', "").trim()
                    name to value
                }
            val scriptSrc = directives["script-src"] ?: directives["default-src"].orEmpty()
            if (csp.contains("'unsafe-inline'", ignoreCase = true) || csp.contains("'unsafe-eval'", ignoreCase = true)) {
                findings += SecurityFinding(
                    severity = "MEDIUM",
                    category = "OWASP A05: Weak CSP Directive (`unsafe-inline` / `unsafe-eval`)",
                    location = "$targetUrl [HTTP $statusCode]",
                    description = "CSP permits `'unsafe-inline'` or `'unsafe-eval'`, reducing XSS script-injection defense.",
                    remediation = "Replace `'unsafe-inline'` with cryptographic nonces or SHA-256 script hashes and remove `'unsafe-eval'`.",
                    cweId = "CWE-693",
                    owaspCategory = "OWASP A05:2021",
                    evidence = "CSP: ${csp.take(140)}",
                    toolSource = "CSP Directive Analyzer"
                )
            }
            if (scriptSrc.split(Regex("\\s+")).any { it == "*" || it.equals("data:", ignoreCase = true) || it.equals("http:", ignoreCase = true) }) {
                findings += SecurityFinding(
                    severity = "MEDIUM",
                    category = "OWASP A05: Overly Permissive CSP `script-src` Wildcard/Scheme",
                    location = "$targetUrl [HTTP $statusCode]",
                    description = "CSP `script-src` allows wildcard `*`, `data:`, or `http:` script origins.",
                    remediation = "Restrict `script-src` to `'self'`, explicit trusted CDN origins, and cryptographic nonces.",
                    cweId = "CWE-693",
                    owaspCategory = "OWASP A05:2021",
                    evidence = "script-src: ${scriptSrc.take(120)}",
                    toolSource = "CSP Directive Analyzer"
                )
            }
            if (!directives.containsKey("object-src") && !directives["default-src"].orEmpty().contains("'none'")) {
                findings += SecurityFinding(
                    severity = "LOW",
                    category = "OWASP A05: CSP Missing `object-src 'none'`",
                    location = "$targetUrl [HTTP $statusCode]",
                    description = "CSP does not explicitly restrict plugin/object embeds via `object-src 'none'`.",
                    remediation = "Add `object-src 'none'; base-uri 'self'` to your CSP policy.",
                    cweId = "CWE-693",
                    owaspCategory = "OWASP A05:2021",
                    evidence = "object-src missing",
                    toolSource = "CSP Directive Analyzer"
                )
            }
        }

        if (!hasHeader("x-frame-options") && !csp.orEmpty().contains("frame-ancestors", ignoreCase = true)) {
            findings += SecurityFinding(
                severity = "LOW",
                category = "OWASP A05: Clickjacking Protection Missing",
                location = "$targetUrl [HTTP $statusCode]",
                description = "Neither `X-Frame-Options` nor CSP `frame-ancestors` was detected.",
                remediation = "Add `X-Frame-Options: DENY` or `CSP: frame-ancestors 'none'`.",
                cweId = "CWE-1021",
                owaspCategory = "OWASP A05:2021",
                evidence = "No X-Frame-Options or frame-ancestors",
                toolSource = "Header Posture Inspector"
            )
        }

        if (!hasHeader("x-content-type-options")) {
            findings += SecurityFinding(
                severity = "LOW",
                category = "OWASP A05: Missing X-Content-Type-Options",
                location = "$targetUrl [HTTP $statusCode]",
                description = "`X-Content-Type-Options: nosniff` header is missing.",
                remediation = "Add `X-Content-Type-Options: nosniff` to prevent MIME-sniffing.",
                cweId = "CWE-16",
                owaspCategory = "OWASP A05:2021",
                evidence = "X-Content-Type-Options absent",
                toolSource = "Header Posture Inspector"
            )
        }

        if (!hasHeader("referrer-policy")) {
            findings += SecurityFinding(
                severity = "INFO",
                category = "OWASP A05: Missing Referrer-Policy",
                location = "$targetUrl [HTTP $statusCode]",
                description = "`Referrer-Policy` header is not explicitly set.",
                remediation = "Set `Referrer-Policy: strict-origin-when-cross-origin` or `no-referrer`.",
                cweId = "CWE-200",
                owaspCategory = "OWASP A05:2021",
                toolSource = "Header Posture Inspector"
            )
        }

        if (!hasHeader("permissions-policy")) {
            findings += SecurityFinding(
                severity = "INFO",
                category = "OWASP A05: Missing Permissions-Policy",
                location = "$targetUrl [HTTP $statusCode]",
                description = "`Permissions-Policy` header is not configured to restrict browser APIs (camera, mic, geolocation).",
                remediation = "Set `Permissions-Policy: camera=(), microphone=(), geolocation=()` as needed.",
                cweId = "CWE-693",
                owaspCategory = "OWASP A05:2021",
                toolSource = "Header Posture Inspector"
            )
        }

        if (!hasHeader("cross-origin-opener-policy")) {
            findings += SecurityFinding(
                severity = "INFO",
                category = "OWASP A05: Missing Cross-Origin-Opener-Policy (COOP)",
                location = "$targetUrl [HTTP $statusCode]",
                description = "`Cross-Origin-Opener-Policy` is not set to isolate browsing context groups.",
                remediation = "Set `Cross-Origin-Opener-Policy: same-origin` where cross-window popups are not required.",
                cweId = "CWE-346",
                owaspCategory = "OWASP A05:2021",
                toolSource = "Header Posture Inspector"
            )
        }

        if (!hasHeader("cross-origin-resource-policy")) {
            findings += SecurityFinding(
                severity = "INFO",
                category = "OWASP A05: Missing Cross-Origin-Resource-Policy (CORP)",
                location = "$targetUrl [HTTP $statusCode]",
                description = "`Cross-Origin-Resource-Policy` header is absent, allowing cross-origin speculative/embedder fetches unless constrained.",
                remediation = "Set `Cross-Origin-Resource-Policy: same-site` (or `same-origin`) on sensitive endpoints.",
                cweId = "CWE-346",
                owaspCategory = "OWASP A05:2021",
                evidence = "Cross-Origin-Resource-Policy absent",
                toolSource = "Header Posture Inspector"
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
                remediation = "Whitelist explicit trusted origins instead of `*` when credentials are allowed.",
                cweId = "CWE-942",
                owaspCategory = "OWASP A01:2021",
                evidence = "ACAO: * | ACAC: true",
                toolSource = "CORS Auditor"
            )
        } else if (acao?.trim() == "*") {
            findings += SecurityFinding(
                severity = "INFO",
                category = "OWASP A01: Wildcard CORS Policy (`*`)",
                location = "$targetUrl [HTTP $statusCode]",
                description = "Response sets `Access-Control-Allow-Origin: *` (acceptable only for strictly public unauthenticated assets).",
                remediation = "Ensure no user-specific or sensitive JSON responses expose `ACAO: *`.",
                cweId = "CWE-942",
                owaspCategory = "OWASP A01:2021",
                evidence = "ACAO: *",
                toolSource = "CORS Auditor"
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
                    remediation = "Mark session cookies with `Secure; HttpOnly; SameSite=Lax` (or `Strict`).",
                    cweId = "CWE-614",
                    owaspCategory = "OWASP A07:2021",
                    evidence = "Missing: ${missing.joinToString(", ")}",
                    toolSource = "Cookie Auditor"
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
                remediation = "Strip verbose `Server` / `X-Powered-By` headers at the edge proxy or web server.",
                cweId = "CWE-200",
                owaspCategory = "OWASP A05:2021",
                evidence = serverBanner.take(80),
                toolSource = "Header Posture Inspector"
            )
        }

        // Passive bounded HTML surface & client-side bug checks
        val boundedHtml = if (htmlSample.length > 32_000) htmlSample.take(32_000) else htmlSample
        if (boundedHtml.isNotBlank()) {
            if (targetUrl.startsWith("https://", ignoreCase = true) && mixedContentTagRegex.containsMatchIn(boundedHtml)) {
                findings += SecurityFinding(
                    severity = "MEDIUM",
                    category = "CWE-319 / OWASP A02: Mixed Content Active Resource",
                    location = targetUrl,
                    description = "HTTPS page references active `<script>`, `<iframe>`, or `<form>` over cleartext `http://`.",
                    remediation = "Upgrade all embedded resource and form action URLs to `https://`.",
                    cweId = "CWE-319",
                    owaspCategory = "OWASP A02:2021",
                    toolSource = "HTML Passive Analyzer"
                )
            }
            val missingSriMatch = externalScriptTagRegex.findAll(boundedHtml)
                .firstOrNull { !it.groupValues[1].contains("integrity=", ignoreCase = true) }
            if (missingSriMatch != null) {
                findings += SecurityFinding(
                    severity = "LOW",
                    category = "CWE-353 / OWASP A08: External Script Missing Subresource Integrity (SRI)",
                    location = targetUrl,
                    description = "External CDN `<script src=\"https://...\">` loaded without an `integrity=` SRI hash.",
                    remediation = "Add `integrity=\"sha384-...\" crossorigin=\"anonymous\"` to third-party `<script>` tags.",
                    cweId = "CWE-353",
                    owaspCategory = "OWASP A08:2021",
                    toolSource = "HTML Passive Analyzer"
                )
            }
            val secretMatch = leakedWebSecretRegex.find(boundedHtml)
            if (secretMatch != null) {
                val masked = secretMatch.value.take(8) + "…" + secretMatch.value.takeLast(4)
                findings += SecurityFinding(
                    severity = "HIGH",
                    category = "CWE-798 / OWASP A07: Potential Exposed Key or Secret in Public HTML",
                    location = targetUrl,
                    description = "A pattern resembling an API key or private credential (`$masked`) appeared in the public HTML response.",
                    remediation = "Rotate exposed credentials immediately and move secret API calls to a server-side backend.",
                    cweId = "CWE-798",
                    owaspCategory = "OWASP A07:2021",
                    evidence = masked,
                    toolSource = "HTML Secret Scanner"
                )
            }
            // Check POST forms for missing anti-CSRF token input
            val postFormWithoutCsrf = postFormTagRegex.findAll(boundedHtml)
                .take(8)
                .firstOrNull { match ->
                    val attrs = match.groupValues[1].lowercase()
                    val body = match.groupValues[2].lowercase()
                    attrs.contains("post") &&
                        !body.contains("csrf") &&
                        !body.contains("_token") &&
                        !body.contains("xsrf") &&
                        !body.contains("authenticity_token") &&
                        !body.contains("__requestverificationtoken")
                }
            if (postFormWithoutCsrf != null) {
                findings += SecurityFinding(
                    severity = "MEDIUM",
                    category = "CWE-352 / OWASP A01: POST Form Without Visible Anti-CSRF Token",
                    location = "$targetUrl [<form method=POST>]",
                    description = "An HTML `POST` form was detected without an obvious hidden CSRF token field.",
                    remediation = "Protect state-changing forms with synchronizer CSRF tokens and `SameSite=Lax`/`Strict` session cookies.",
                    cweId = "CWE-352",
                    owaspCategory = "OWASP A01:2021",
                    evidence = postFormWithoutCsrf.groupValues[1].trim().take(100),
                    toolSource = "HTML Form & CSRF Auditor"
                )
            }
            // Check target="_blank" without rel="noopener"
            val unsafeBlankAnchor = targetBlankAnchorRegex.findAll(boundedHtml)
                .take(15)
                .firstOrNull { match ->
                    val attrs = match.groupValues[1].lowercase()
                    !attrs.contains("noopener") && !attrs.contains("noreferrer")
                }
            if (unsafeBlankAnchor != null) {
                findings += SecurityFinding(
                    severity = "LOW",
                    category = "CWE-1022: External `target=\"_blank\"` Link Missing `rel=\"noopener\"`",
                    location = targetUrl,
                    description = "Anchor tag opens a new tab without `rel=\"noopener noreferrer\"`.",
                    remediation = "Add `rel=\"noopener noreferrer\"` to all `target=\"_blank\"` links.",
                    cweId = "CWE-1022",
                    owaspCategory = "OWASP A05:2021",
                    toolSource = "HTML Passive Analyzer"
                )
            }
            // Inline DOM XSS sink hint in HTML script blocks
            val inlineSink = jsDomSinkRegex.find(boundedHtml)
            if (inlineSink != null) {
                findings += SecurityFinding(
                    severity = "LOW",
                    category = "CWE-79: Client-Side DOM Sink Present in Inline HTML Script",
                    location = targetUrl,
                    description = "Inline script uses DOM sink `${inlineSink.value.trim()}`; verify all interpolated values are strictly sanitized.",
                    remediation = "Prefer safe DOM APIs (`textContent`) or sanitize dynamic HTML with DOMPurify.",
                    cweId = "CWE-79",
                    owaspCategory = "OWASP A03:2021",
                    evidence = inlineSink.value.trim(),
                    toolSource = "HTML DOM Sink Analyzer"
                )
            }
            val generator = metaGeneratorRegex.find(boundedHtml)?.groupValues?.getOrNull(1)
            if (!generator.isNullOrBlank()) {
                findings += SecurityFinding(
                    severity = "INFO",
                    category = "OWASP A05: CMS / Framework Meta Generator Disclosed",
                    location = targetUrl,
                    description = "HTML `<meta name=\"generator\">` reveals `$generator`.",
                    remediation = "Remove version-exposing generator tags and keep the underlying framework patched.",
                    cweId = "CWE-200",
                    owaspCategory = "OWASP A05:2021",
                    evidence = generator,
                    toolSource = "HTML Passive Analyzer"
                )
            }
        }

        return findings
    }

    /**
     * Passive static scanner for first-party JS bundles (bounded to 36 KB per bundle).
     */
    fun scanJavaScriptBundlePassive(
        scriptUrl: String,
        jsContent: String
    ): Pair<List<SecurityFinding>, List<String>> {
        val findings = mutableListOf<SecurityFinding>()
        val discoveredRoutes = linkedSetOf<String>()
        val bounded = if (jsContent.length > 36_000) jsContent.take(36_000) else jsContent
        if (bounded.isBlank()) return findings to emptyList()

        val secretMatch = leakedWebSecretRegex.find(bounded)
        if (secretMatch != null) {
            val masked = secretMatch.value.take(8) + "…" + secretMatch.value.takeLast(4)
            findings += SecurityFinding(
                severity = "HIGH",
                category = "CWE-798 / OWASP A07: Potential Exposed Secret in Client JS Bundle",
                location = scriptUrl,
                description = "A credential-like token (`$masked`) was found in a publicly served JavaScript bundle.",
                remediation = "Rotate the secret immediately and proxy authenticated requests through a backend API.",
                cweId = "CWE-798",
                owaspCategory = "OWASP A07:2021",
                evidence = masked,
                toolSource = "JS Bundle Scanner"
            )
        }

        val sourceMapMatch = jsSourceMapRegex.find(bounded)
        if (sourceMapMatch != null) {
            findings += SecurityFinding(
                severity = "LOW",
                category = "CWE-200: Exposed JavaScript Source Map Reference",
                location = scriptUrl,
                description = "Production JS bundle references a source map (`${sourceMapMatch.groupValues[1].take(80)}`), potentially exposing original source code.",
                remediation = "Restrict `.map` files from public CDN serving or upload source maps privately to your error-tracking service.",
                cweId = "CWE-200",
                owaspCategory = "OWASP A05:2021",
                evidence = sourceMapMatch.groupValues[1].take(80),
                toolSource = "JS Bundle Scanner"
            )
        }

        val domSinks = jsDomSinkRegex.findAll(bounded).map { it.value.trim() }.distinct().take(4).toList()
        if (domSinks.isNotEmpty()) {
            findings += SecurityFinding(
                severity = "LOW",
                category = "CWE-79: Client-Side DOM XSS Sinks Detected in JS Bundle",
                location = scriptUrl,
                description = "JS bundle contains dynamic DOM/eval sink(s): ${domSinks.joinToString(", ")}. Audit data flows from URL/hash/storage into these sinks.",
                remediation = "Replace unsafe sinks with safe text APIs or Trusted Types + DOMPurify sanitization.",
                cweId = "CWE-79",
                owaspCategory = "OWASP A03:2021",
                evidence = domSinks.joinToString(", "),
                toolSource = "JS Bundle Scanner"
            )
        }

        val postMessageMatch = jsPostMessageWildcardRegex.find(bounded)
        if (postMessageMatch != null) {
            findings += SecurityFinding(
                severity = "MEDIUM",
                category = "CWE-1385 / CWE-346: Wildcard `postMessage(..., '*')` in Client JS Bundle",
                location = scriptUrl,
                description = "Client script calls `postMessage` with wildcard targetOrigin `*`, exposing cross-window messages to any embedded/opener origin.",
                remediation = "Specify an explicit trusted origin instead of `*` in `postMessage(payload, 'https://trusted.example.com')` and validate `event.origin` on listeners.",
                cweId = "CWE-1385",
                owaspCategory = "OWASP A01:2021",
                evidence = postMessageMatch.value.trim().take(100),
                toolSource = "JS Bundle Scanner"
            )
        }

        val clientSqlMatch = jsClientSqlTemplateRegex.find(bounded)
        if (clientSqlMatch != null) {
            findings += SecurityFinding(
                severity = "HIGH",
                category = "CWE-89 / OWASP A03: Dynamic SQL String / Template Exposed in Client JS Bundle",
                location = scriptUrl,
                description = "Public client JavaScript appears to construct dynamic SQL queries with interpolation/concatenation (`${clientSqlMatch.value.trim().take(70)}`).",
                remediation = "Move SQL execution strictly to the server behind parameterized prepared statements; never accept or interpolate SQL in client JS.",
                cweId = "CWE-89",
                owaspCategory = "OWASP A03:2021",
                evidence = clientSqlMatch.value.trim().take(100),
                toolSource = "JS Bundle Scanner"
            )
        }

        for (routeMatch in jsApiRouteRegex.findAll(bounded).take(15)) {
            discoveredRoutes += routeMatch.groupValues[1]
        }

        return findings to discoveredRoutes.toList()
    }

    /**
     * Passive DNS Security Posture audit via DNS-over-HTTPS (SPF, DMARC, CAA, A/AAAA).
     */
    suspend fun inspectDnsSecurityPosture(rawHostOrUrl: String): SecurityScanResult = withContext(Dispatchers.IO) {
        val host = extractHost(rawHostOrUrl)
        if (host.isBlank()) {
            return@withContext SecurityScanResult(
                target = "dns:$rawHostOrUrl",
                summary = "Invalid domain/host for DNS posture check: $rawHostOrUrl",
                findings = emptyList()
            )
        }

        val findings = mutableListOf<SecurityFinding>()
        val telemetry = mutableListOf<String>()

        val resolvedIps = runCatching {
            InetAddress.getAllByName(host).mapNotNull { it.hostAddress }.distinct().take(6)
        }.getOrDefault(emptyList())
        if (resolvedIps.isNotEmpty()) {
            telemetry += "Resolved IPs ($host): ${resolvedIps.joinToString(", ")}"
        }

        val txtRecords = queryDoHRecords(host, "TXT")
        val dmarcRecords = queryDoHRecords("_dmarc.$host", "TXT")
        val caaRecords = queryDoHRecords(host, "CAA")

        val spfRecord = txtRecords.firstOrNull { it.contains("v=spf1", ignoreCase = true) }
        if (spfRecord == null) {
            findings += SecurityFinding(
                severity = "LOW",
                category = "CWE-290 / Email Security: Missing SPF TXT Record",
                location = "DNS TXT $host",
                description = "No `v=spf1` Sender Policy Framework record was found for `$host`, increasing domain email spoofing risk.",
                remediation = "Publish an SPF TXT record (e.g., `v=spf1 -all` if domain does not send email, or list authorized mail servers).",
                cweId = "CWE-290",
                owaspCategory = "OWASP A05:2021",
                evidence = "No v=spf1 record",
                toolSource = "DNS Posture Inspector"
            )
        } else {
            telemetry += "SPF: ${spfRecord.take(120)}"
            if (spfRecord.contains("+all", ignoreCase = true)) {
                findings += SecurityFinding(
                    severity = "HIGH",
                    category = "CWE-290 / Email Security: Permissive SPF `+all` Policy",
                    location = "DNS TXT $host",
                    description = "SPF record ends with `+all`, authorizing any host on the internet to spoof mail from `$host`.",
                    remediation = "Replace `+all` with `-all` (hardfail) or `~all` (softfail).",
                    cweId = "CWE-290",
                    owaspCategory = "OWASP A05:2021",
                    evidence = spfRecord.take(120),
                    toolSource = "DNS Posture Inspector"
                )
            }
        }

        val dmarcRecord = dmarcRecords.firstOrNull { it.contains("v=dmarc1", ignoreCase = true) }
        if (dmarcRecord == null) {
            findings += SecurityFinding(
                severity = "MEDIUM",
                category = "CWE-290 / Email Security: Missing DMARC Policy (`_dmarc.$host`)",
                location = "DNS TXT _dmarc.$host",
                description = "No DMARC policy record found for `_dmarc.$host`, weakening anti-phishing and spoofing enforcement.",
                remediation = "Publish `_dmarc.$host TXT \"v=DMARC1; p=quarantine; rua=mailto:security@$host\"` and graduate to `p=reject`.",
                cweId = "CWE-290",
                owaspCategory = "OWASP A05:2021",
                evidence = "No v=DMARC1 record",
                toolSource = "DNS Posture Inspector"
            )
        } else {
            telemetry += "DMARC: ${dmarcRecord.take(120)}"
            if (dmarcRecord.contains("p=none", ignoreCase = true)) {
                findings += SecurityFinding(
                    severity = "LOW",
                    category = "CWE-290 / Email Security: DMARC Set to Monitor-Only (`p=none`)",
                    location = "DNS TXT _dmarc.$host",
                    description = "DMARC policy is `p=none`, which monitors but does not reject spoofed emails.",
                    remediation = "Transition DMARC policy from `p=none` to `p=quarantine` or `p=reject` once legitimate senders pass alignment.",
                    cweId = "CWE-290",
                    owaspCategory = "OWASP A05:2021",
                    evidence = dmarcRecord.take(120),
                    toolSource = "DNS Posture Inspector"
                )
            }
        }

        if (caaRecords.isEmpty()) {
            findings += SecurityFinding(
                severity = "INFO",
                category = "CWE-295 / TLS Governance: Missing DNS CAA Record",
                location = "DNS CAA $host",
                description = "No DNS Certification Authority Authorization (CAA) records restrict which CAs may issue TLS certificates for `$host`.",
                remediation = "Add DNS CAA records specifying your authorized Certificate Authority (e.g., `0 issue \"letsencrypt.org\"`).",
                cweId = "CWE-295",
                owaspCategory = "OWASP A02:2021",
                toolSource = "DNS Posture Inspector"
            )
        } else {
            telemetry += "CAA: ${caaRecords.take(3).joinToString(" | ")}"
        }

        val riskScore = computeSecurityRiskScore(findings)
        val grade = computeSecurityGrade(riskScore)
        SecurityScanResult(
            target = "dns:$host",
            summary = "DNS Security Posture for $host: ${findings.size} findings (Score $riskScore/100, Grade $grade).",
            findings = findings,
            riskScore = riskScore,
            grade = grade,
            telemetry = telemetry
        )
    }

    private fun queryDoHRecords(name: String, type: String): List<String> {
        var conn: HttpURLConnection? = null
        return try {
            val encodedName = URLEncoder.encode(name, "UTF-8")
            val url = URL("https://dns.google/resolve?name=$encodedName&type=$type")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 2500
                readTimeout = 2500
                setRequestProperty("Accept", "application/dns-json")
                setRequestProperty("User-Agent", "CodePulse-SecurityAuditor/2.0")
            }
            if (conn.responseCode !in 200..299) return emptyList()
            val body = readBoundedBody(conn.inputStream, 16_000)
            val json = JSONObject(body)
            val answers = json.optJSONArray("Answer") ?: return emptyList()
            buildList {
                for (i in 0 until answers.length().coerceAtMost(12)) {
                    val data = answers.optJSONObject(i)?.optString("data")?.trim().orEmpty()
                    if (data.isNotBlank()) add(data.trim('"'))
                }
            }
        } catch (_: Exception) {
            emptyList()
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    /**
     * Passive public RFC metadata inspector (security.txt, robots.txt, openid-configuration).
     * Strictly read-only standard discovery paths — zero directory brute-forcing.
     */
    private suspend fun inspectPublicMetadata(baseOrigin: String): Pair<List<SecurityFinding>, List<String>> =
        withContext(Dispatchers.IO) {
            val findings = mutableListOf<SecurityFinding>()
            val telemetry = mutableListOf<String>()

            // 1. RFC 9116 /.well-known/security.txt
            val secTxt = fetchSmallText("$baseOrigin/.well-known/security.txt", maxChars = 4_000)
            if (secTxt == null) {
                findings += SecurityFinding(
                    severity = "INFO",
                    category = "RFC 9116: Missing `/.well-known/security.txt`",
                    location = "$baseOrigin/.well-known/security.txt",
                    description = "No `security.txt` vulnerability disclosure contact policy found.",
                    remediation = "Publish `/.well-known/security.txt` with a security contact email and PGP key.",
                    cweId = "CWE-1059",
                    owaspCategory = "Governance",
                    toolSource = "RFC Metadata Inspector"
                )
            } else {
                telemetry += "security.txt present (${secTxt.length} bytes)"
            }

            // 2. /robots.txt passive attack-surface map
            val robots = fetchSmallText("$baseOrigin/robots.txt", maxChars = 8_000)
            if (!robots.isNullOrBlank()) {
                val disallowed = robots.lineSequence()
                    .map { it.trim() }
                    .filter { it.startsWith("Disallow:", ignoreCase = true) }
                    .map { it.substringAfter(':').trim() }
                    .filter { it.isNotBlank() && it != "/" }
                    .distinct()
                    .take(12)
                    .toList()
                if (disallowed.isNotEmpty()) {
                    telemetry += "robots.txt Disallow routes (${disallowed.size}): ${disallowed.joinToString(", ")}"
                    val sensitiveHints = disallowed.filter { path ->
                        val l = path.lowercase()
                        l.contains("admin") || l.contains("backup") || l.contains("internal") ||
                            l.contains("debug") || l.contains("staging") || l.contains("private") ||
                            l.contains(".env") || l.contains("graphql")
                    }
                    if (sensitiveHints.isNotEmpty()) {
                        findings += SecurityFinding(
                            severity = "INFO",
                            category = "OWASP A01 / OSINT: Sensitive-Looking Paths Listed in `robots.txt`",
                            location = "$baseOrigin/robots.txt",
                            description = "`robots.txt` publicly advertises restricted-looking routes: ${sensitiveHints.joinToString(", ")}.",
                            remediation = "Verify these endpoints enforce strict server-side authentication/authorization and do not rely on `robots.txt` for obscurity.",
                            cweId = "CWE-200",
                            owaspCategory = "OWASP A01:2021",
                            evidence = sensitiveHints.joinToString(", "),
                            toolSource = "RFC Metadata Inspector"
                        )
                    }
                }
            }

            // 3. /.well-known/openid-configuration passive OIDC posture check
            val oidcBody = fetchSmallText("$baseOrigin/.well-known/openid-configuration", maxChars = 12_000)
            if (!oidcBody.isNullOrBlank() && oidcBody.trimStart().startsWith("{")) {
                runCatching {
                    val oidc = JSONObject(oidcBody)
                    val issuer = oidc.optString("issuer")
                    if (issuer.isNotBlank()) {
                        telemetry += "OIDC Discovery detected: issuer=$issuer"
                        val responseTypes = oidc.optJSONArray("response_types_supported")?.let { arr ->
                            (0 until arr.length()).mapNotNull { arr.optString(it) }
                        }.orEmpty()
                        if (responseTypes.any { it == "token" || it.contains("id_token token") }) {
                            findings += SecurityFinding(
                                severity = "MEDIUM",
                                category = "OWASP A07 / OAuth 2.1: Legacy Implicit Grant Enabled in OIDC",
                                location = "$baseOrigin/.well-known/openid-configuration",
                                description = "OIDC discovery advertises legacy implicit response types (`${responseTypes.joinToString(", ")}`), which expose tokens in URL fragments.",
                                remediation = "Migrate clients to Authorization Code Flow with PKCE (`response_type=code`) and disable legacy implicit flow.",
                                cweId = "CWE-522",
                                owaspCategory = "OWASP A07:2021",
                                evidence = responseTypes.joinToString(", "),
                                toolSource = "OIDC Posture Inspector"
                            )
                        }
                    }
                }
            }

            // 4. /.well-known/assetlinks.json passive Android App Links verification check
            val assetLinks = fetchSmallText("$baseOrigin/.well-known/assetlinks.json", maxChars = 4_000)
            if (!assetLinks.isNullOrBlank() && assetLinks.trimStart().startsWith("[")) {
                telemetry += "assetlinks.json present (${assetLinks.length} bytes)"
            }

            // 5. /sitemap.xml passive public endpoint inventory count
            val sitemap = fetchSmallText("$baseOrigin/sitemap.xml", maxChars = 4_000)
            if (!sitemap.isNullOrBlank() && sitemap.contains("<loc>", ignoreCase = true)) {
                val locCount = Regex("""(?i)<loc>""").findAll(sitemap).count()
                telemetry += "sitemap.xml detected ($locCount <loc> URLs sampled)"
            }

            findings to telemetry
        }

    suspend fun inspectWebsiteSecurity(
        rawTargetUrl: String,
        includeJsScan: Boolean = true,
        includeMetadataScan: Boolean = true,
        includeDnsScan: Boolean = true
    ): SecurityScanResult = withContext(Dispatchers.IO) {
        val normalizedUrl = normalizeHttpUrl(rawTargetUrl)
        val findings = mutableListOf<SecurityFinding>()
        val telemetry = mutableListOf<String>()
        var connection: HttpURLConnection? = null

        try {
            val url = URL(normalizedUrl)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 4000
                readTimeout = 4500
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "CodePulse-SecurityAuditor/2.0 (Defensive Bug-Hunt Audit)")
                setRequestProperty("Accept", "text/html,application/json;q=0.9,*/*;q=0.8")
            }
            val status = connection.responseCode
            val finalUrl = connection.url?.toString() ?: normalizedUrl
            telemetry += "HTTP Status: $status | Final URL: $finalUrl"

            // Inspect TLS protocol, cipher suite & X.509 certificate details
            if (connection is HttpsURLConnection) {
                runCatching {
                    val cipher = connection.cipherSuite.orEmpty()
                    if (cipher.isNotBlank()) {
                        telemetry += "TLS Cipher Suite: $cipher"
                        if (cipher.contains("RC4", true) || cipher.contains("3DES", true) ||
                            cipher.contains("DES_", true) || cipher.contains("NULL", true) ||
                            cipher.contains("EXPORT", true)
                        ) {
                            findings += SecurityFinding(
                                severity = "HIGH",
                                category = "CWE-327 / OWASP A02: Weak Negotiated TLS Cipher Suite",
                                location = finalUrl,
                                description = "Server negotiated deprecated/weak TLS cipher suite: `$cipher`.",
                                remediation = "Restrict TLS to TLS 1.2/1.3 with AEAD suites (`TLS_AES_256_GCM_SHA384`, `TLS_ECDHE_ECDSA_WITH_AES_128_GCM_SHA256`).",
                                cweId = "CWE-327",
                                owaspCategory = "OWASP A02:2021",
                                evidence = cipher,
                                toolSource = "TLS Inspector"
                            )
                        }
                    }
                    val certs = connection.serverCertificates
                    val leaf = certs.firstOrNull() as? X509Certificate
                    if (leaf != null) {
                        val now = Date()
                        val msRemaining = leaf.notAfter.time - now.time
                        val daysRemaining = msRemaining / (1000L * 60L * 60L * 24L)
                        val sanCount = runCatching { leaf.subjectAlternativeNames?.size ?: 0 }.getOrDefault(0)
                        telemetry += "TLS Cert: Issuer=${leaf.issuerX500Principal.name.take(70)} | Days Left=$daysRemaining | SANs=$sanCount"
                        if (msRemaining <= 0L) {
                            findings += SecurityFinding(
                                severity = "CRITICAL",
                                category = "OWASP A02: Expired TLS Certificate",
                                location = finalUrl,
                                description = "Server TLS certificate expired on ${leaf.notAfter} (Issuer: ${leaf.issuerX500Principal.name}).",
                                remediation = "Renew and deploy a valid TLS certificate immediately.",
                                cweId = "CWE-298",
                                owaspCategory = "OWASP A02:2021",
                                evidence = "Expired: ${leaf.notAfter}",
                                toolSource = "TLS Inspector"
                            )
                        } else if (daysRemaining < 21L) {
                            findings += SecurityFinding(
                                severity = "MEDIUM",
                                category = "OWASP A02: TLS Certificate Expiring Soon ($daysRemaining days)",
                                location = finalUrl,
                                description = "Server TLS certificate expires on ${leaf.notAfter}.",
                                remediation = "Ensure automated ACME/certbot renewal is active before expiration.",
                                cweId = "CWE-298",
                                owaspCategory = "OWASP A02:2021",
                                evidence = "Expires: ${leaf.notAfter}",
                                toolSource = "TLS Inspector"
                            )
                        }
                    }
                }
            }

            // Read bounded max 48 KB HTML body safely
            val htmlSample = runCatching {
                val stream = if (status in 200..399) connection.inputStream else connection.errorStream
                if (stream != null) readBoundedBody(stream, 48_000) else ""
            }.getOrDefault("")

            val headersMap = connection.headerFields.filterKeys { it != null }
            findings += scanWebsiteResponseSurface(
                targetUrl = finalUrl,
                statusCode = status,
                headers = headersMap,
                htmlSample = htmlSample
            )

            val baseOrigin = extractOrigin(finalUrl)
            val host = extractHost(finalUrl)

            // Run passive sub-probes in parallel for speed (<4s total wall time)
            coroutineScope {
                val optionsJob = async {
                    inspectOptionsAllowHeader(finalUrl)
                }
                val metadataJob = async {
                    if (includeMetadataScan && baseOrigin != null) {
                        inspectPublicMetadata(baseOrigin)
                    } else {
                        emptyList<SecurityFinding>() to emptyList<String>()
                    }
                }
                val jsJob = async {
                    if (includeJsScan && htmlSample.isNotBlank()) {
                        inspectSameOriginJsBundles(finalUrl, htmlSample)
                    } else {
                        emptyList<SecurityFinding>() to emptyList<String>()
                    }
                }
                val dnsJob = async {
                    if (includeDnsScan && host.isNotBlank()) {
                        inspectDnsSecurityPosture(host)
                    } else {
                        null
                    }
                }

                optionsJob.await()?.let { findings += it }
                val (metaFindings, metaTelemetry) = metadataJob.await()
                findings += metaFindings
                telemetry += metaTelemetry

                val (jsFindings, jsTelemetry) = jsJob.await()
                findings += jsFindings
                telemetry += jsTelemetry

                dnsJob.await()?.let { dnsRes ->
                    findings += dnsRes.findings
                    telemetry += dnsRes.telemetry
                }
            }

            val critCount = findings.count { it.severity == "CRITICAL" }
            val highCount = findings.count { it.severity == "HIGH" }
            val medCount = findings.count { it.severity == "MEDIUM" }
            val lowCount = findings.count { it.severity == "LOW" }
            val riskScore = computeSecurityRiskScore(findings)
            val grade = computeSecurityGrade(riskScore)

            SecurityScanResult(
                target = "$finalUrl (HTTP $status)",
                summary = "Deep Passive Bug-Hunt Audit on $finalUrl (HTTP $status): ${findings.size} findings ($critCount CRITICAL, $highCount HIGH, $medCount MEDIUM, $lowCount LOW | Score $riskScore/100, Grade $grade).",
                findings = findings,
                riskScore = riskScore,
                grade = grade,
                telemetry = telemetry
            )
        } catch (err: Exception) {
            SecurityScanResult(
                target = normalizedUrl,
                summary = "Website audit for $normalizedUrl could not complete: ${err.localizedMessage ?: "Connection error"}",
                findings = findings,
                telemetry = telemetry
            )
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    private fun inspectOptionsAllowHeader(targetUrl: String): SecurityFinding? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "OPTIONS"
                connectTimeout = 2500
                readTimeout = 2500
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "CodePulse-SecurityAuditor/2.0")
            }
            val allow = conn.getHeaderField("Allow").orEmpty()
            if (allow.isNotBlank()) {
                val methods = allow.split(',').map { it.trim().uppercase() }
                val risky = methods.filter { it in setOf("TRACE", "TRACK", "DEBUG") }
                if (risky.isNotEmpty()) {
                    SecurityFinding(
                        severity = "MEDIUM",
                        category = "CWE-693 / OWASP A05: Dangerous HTTP Method Advertised (${risky.joinToString(", ")})",
                        location = "$targetUrl [OPTIONS Allow]",
                        description = "Server `Allow` header advertises diagnostic method(s): `$allow`.",
                        remediation = "Disable `TRACE`/`TRACK`/`DEBUG` HTTP methods at the web server or reverse proxy.",
                        cweId = "CWE-693",
                        owaspCategory = "OWASP A05:2021",
                        evidence = "Allow: $allow",
                        toolSource = "HTTP Methods Inspector"
                    )
                } else null
            } else null
        } catch (_: Exception) {
            null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private suspend fun inspectSameOriginJsBundles(
        pageUrl: String,
        htmlSample: String
    ): Pair<List<SecurityFinding>, List<String>> = withContext(Dispatchers.IO) {
        val findings = mutableListOf<SecurityFinding>()
        val telemetry = mutableListOf<String>()
        val pageUri = runCatching { URI(pageUrl) }.getOrNull() ?: return@withContext (findings to telemetry)
        val pageHost = pageUri.host?.lowercase().orEmpty()

        val sameOriginScripts = anyScriptSrcRegex.findAll(htmlSample.take(32_000))
            .mapNotNull { match ->
                val rawSrc = match.groupValues[1].trim()
                if (rawSrc.isBlank() || rawSrc.startsWith("data:", true) || rawSrc.startsWith("javascript:", true)) {
                    null
                } else {
                    runCatching { pageUri.resolve(rawSrc).toString() }.getOrNull()
                }
            }
            .filter { resolved ->
                val h = runCatching { URI(resolved).host?.lowercase().orEmpty() }.getOrDefault("")
                h.isNotBlank() && h == pageHost
            }
            .distinct()
            .take(5)
            .toList()

        if (sameOriginScripts.isEmpty()) return@withContext (findings to telemetry)

        val allRoutes = linkedSetOf<String>()
        var inspectedCount = 0
        for (scriptUrl in sameOriginScripts) {
            val jsBody = fetchSmallText(scriptUrl, maxChars = 36_000) ?: continue
            inspectedCount++
            val (scriptFindings, routes) = scanJavaScriptBundlePassive(scriptUrl, jsBody)
            findings += scriptFindings
            allRoutes += routes
        }

        if (inspectedCount > 0) {
            telemetry += "Client JS bundles statically audited: $inspectedCount"
        }
        if (allRoutes.isNotEmpty()) {
            telemetry += "Client-referenced API routes discovered (${allRoutes.size}): ${allRoutes.take(12).joinToString(", ")}"
        }
        findings to telemetry
    }

    private fun fetchSmallText(targetUrl: String, maxChars: Int): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 2500
                readTimeout = 2500
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "CodePulse-SecurityAuditor/2.0 (Defensive Audit)")
            }
            if (conn.responseCode !in 200..299) return null
            readBoundedBody(conn.inputStream, maxChars)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun readBoundedBody(stream: java.io.InputStream, maxChars: Int): String {
        return stream.use { s ->
            BufferedReader(InputStreamReader(s, Charsets.UTF_8)).use { reader ->
                val sb = StringBuilder()
                val buf = CharArray(4096)
                while (sb.length < maxChars) {
                    val toRead = (maxChars - sb.length).coerceAtMost(buf.size)
                    val read = reader.read(buf, 0, toRead)
                    if (read <= 0) break
                    sb.append(buf, 0, read)
                }
                sb.toString()
            }
        }
    }

    private fun normalizeHttpUrl(raw: String): String {
        val trimmed = raw.trim()
        return if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }

    private fun extractOrigin(rawUrl: String): String? = runCatching {
        val parsed = URL(rawUrl)
        val portSuffix = if (parsed.port != -1 && parsed.port != parsed.defaultPort) ":${parsed.port}" else ""
        "${parsed.protocol}://${parsed.host}$portSuffix"
    }.getOrNull()

    private fun extractHost(raw: String): String {
        val trimmed = raw.trim()
        return runCatching {
            val normalized = if (trimmed.contains("://")) trimmed else "https://$trimmed"
            URL(normalized).host.lowercase().trim()
        }.getOrDefault("")
    }

    private fun buildWebsiteQuickFixSnippet(f: SecurityFinding): String {
        val cat = f.category.lowercase()
        return when {
            cat.contains("hsts") ->
                "Strict-Transport-Security: max-age=63072000; includeSubDomains; preload"
            cat.contains("missing content-security-policy") ->
                "Content-Security-Policy: default-src 'self'; object-src 'none'; base-uri 'self'; frame-ancestors 'none'"
            cat.contains("weak csp") || cat.contains("wildcard/scheme") || cat.contains("object-src") ->
                "Content-Security-Policy: default-src 'self'; script-src 'self' 'nonce-{RANDOM}'; object-src 'none'; base-uri 'self'"
            cat.contains("clickjacking") ->
                "X-Frame-Options: DENY\nContent-Security-Policy: frame-ancestors 'none'"
            cat.contains("x-content-type-options") ->
                "X-Content-Type-Options: nosniff"
            cat.contains("referrer-policy") ->
                "Referrer-Policy: strict-origin-when-cross-origin"
            cat.contains("permissions-policy") ->
                "Permissions-Policy: camera=(), microphone=(), geolocation=()"
            cat.contains("opener-policy") ->
                "Cross-Origin-Opener-Policy: same-origin"
            cat.contains("resource-policy") ->
                "Cross-Origin-Resource-Policy: same-site"
            cat.contains("cors") ->
                "Access-Control-Allow-Origin: https://app.example.com\nVary: Origin"
            cat.contains("cookie") ->
                "Set-Cookie: session=...; Path=/; Secure; HttpOnly; SameSite=Lax"
            cat.contains("csrf") ->
                "<input type=\"hidden\" name=\"csrf_token\" value=\"{{ csrf_token }}\" />"
            cat.contains("sri") || cat.contains("subresource integrity") ->
                "<script src=\"https://cdn.example.com/lib.js\" integrity=\"sha384-...\" crossorigin=\"anonymous\"></script>"
            cat.contains("postmessage") ->
                "targetWindow.postMessage(payload, \"https://trusted-origin.example.com\");"
            cat.contains("cwe-89") || cat.contains("sql") ->
                "// Keep SQL server-side only with parameterized prepared statements (never build SQL in client JS)"
            cat.contains("spf") ->
                "TXT @ \"v=spf1 include:_spf.mailprovider.example -all\""
            cat.contains("dmarc") ->
                "TXT _dmarc \"v=DMARC1; p=quarantine; rua=mailto:security@example.com\""
            cat.contains("caa") ->
                "CAA @ 0 issue \"letsencrypt.org\""
            else -> "// ${f.remediation}"
        }
    }

    fun securityScanResultToProblems(scanResult: SecurityScanResult): List<IdeProblem> {
        if (scanResult.target.startsWith("workspace", ignoreCase = true)) {
            return emptyList()
        }
        val host = extractHost(scanResult.target).ifBlank {
            scanResult.target.substringBefore(' ').ifBlank { "website" }
        }
        val stablePrefix = "web_${host.replace(Regex("[^a-zA-Z0-9._-]"), "_")}"
        return scanResult.findings.mapIndexed { idx, f ->
            val mappedSeverity = when (f.severity.uppercase()) {
                "CRITICAL", "HIGH" -> "error"
                "MEDIUM" -> "warning"
                else -> "info"
            }
            val codeTag = f.cweId.ifBlank { f.owaspCategory.ifBlank { "WEB-SEC" } }
            val locationPath = f.location.ifBlank { scanResult.target }
            IdeProblem(
                id = "${stablePrefix}_${codeTag}_$idx",
                fileId = stablePrefix,
                fileName = host,
                filePath = locationPath,
                line = 1,
                column = 1,
                severity = mappedSeverity,
                message = "[$codeTag] ${f.category}: ${f.description}",
                code = codeTag,
                cweId = f.cweId,
                owaspCategory = f.owaspCategory,
                fixSuggestion = f.remediation,
                quickFixCode = buildWebsiteQuickFixSnippet(f),
                source = "Website Pentest (${f.toolSource.ifBlank { "Passive Scanner" }})"
            )
        }
    }

    suspend fun scanWebsiteToProblems(
        rawTargetUrl: String,
        includeJsScan: Boolean = true,
        includeMetadataScan: Boolean = true,
        includeDnsScan: Boolean = true
    ): Pair<SecurityScanResult, List<IdeProblem>> {
        val scanResult = inspectWebsiteSecurity(
            rawTargetUrl = rawTargetUrl,
            includeJsScan = includeJsScan,
            includeMetadataScan = includeMetadataScan,
            includeDnsScan = includeDnsScan
        )
        return scanResult to securityScanResultToProblems(scanResult)
    }

    suspend fun runTargetsScan(
        targets: List<String>,
        workspaceFiles: List<CodeFile>,
        websiteOnly: Boolean = false
    ): List<SecurityScanResult> {
        val rawTargets = targets.map { it.trim() }.filter { it.isNotBlank() }
        val cleanTargets = if (rawTargets.isEmpty()) {
            if (websiteOnly) {
                return listOf(
                    SecurityScanResult(
                        target = "website-target-required",
                        summary = "Website-only Live Pentesting requires an external website URL or domain (e.g. https://example.com). Local app/workspace scanning is disabled in Pentest Mode.",
                        findings = emptyList(),
                        telemetry = listOf("Blocked empty pentest target (websiteOnly=true)")
                    )
                )
            } else {
                listOf("workspace")
            }
        } else {
            rawTargets
        }

        val results = mutableListOf<SecurityScanResult>()
        for (target in cleanTargets.take(4)) {
            val lower = target.lowercase()
            val isLocalAppOrWorkspaceTarget = lower == "workspace" ||
                lower == "local" ||
                lower == "code" ||
                lower == "sast" ||
                lower == "deps:workspace" ||
                lower == "app" ||
                lower == "self" ||
                lower.startsWith("sast:")

            when {
                websiteOnly && (isLocalAppOrWorkspaceTarget ||
                    (!lower.startsWith("http://") &&
                        !lower.startsWith("https://") &&
                        !lower.startsWith("deep:") &&
                        !lower.startsWith("js:") &&
                        !lower.startsWith("dns:") &&
                        !lower.startsWith("meta:") &&
                        (!target.contains('.') || isLikelyWorkspaceCodeFile(lower)))) -> {
                    results += SecurityScanResult(
                        target = target,
                        summary = "Skipped '$target': Live Pentesting applies strictly to external websites/domains (https://...), NOT the CodePulse app or local workspace files.",
                        findings = emptyList(),
                        telemetry = listOf("Website-only policy blocked non-website target '$target'")
                    )
                }
                lower == "workspace" || lower == "local" || lower == "code" || lower == "sast" || lower == "deps:workspace" -> {
                    results += withContext(Dispatchers.Default) {
                        scanWorkspaceFiles(workspaceFiles)
                    }
                }
                lower.startsWith("sast:") -> {
                    val fileQuery = target.substringAfter(':').trim()
                    results += withContext(Dispatchers.Default) {
                        val matched = workspaceFiles.filter {
                            it.path.equals(fileQuery, ignoreCase = true) ||
                                it.name.equals(fileQuery, ignoreCase = true) ||
                                it.path.contains(fileQuery, ignoreCase = true)
                        }
                        scanWorkspaceFiles(matched.ifEmpty { workspaceFiles })
                    }
                }
                lower.startsWith("dns:") -> {
                    results += inspectDnsSecurityPosture(target.substringAfter(':').trim())
                }
                lower.startsWith("js:") -> {
                    results += inspectWebsiteSecurity(
                        rawTargetUrl = target.substringAfter(':').trim(),
                        includeJsScan = true,
                        includeMetadataScan = false,
                        includeDnsScan = false
                    )
                }
                lower.startsWith("meta:") -> {
                    results += inspectWebsiteSecurity(
                        rawTargetUrl = target.substringAfter(':').trim(),
                        includeJsScan = false,
                        includeMetadataScan = true,
                        includeDnsScan = false
                    )
                }
                lower.startsWith("deep:") -> {
                    results += inspectWebsiteSecurity(
                        rawTargetUrl = target.substringAfter(':').trim(),
                        includeJsScan = true,
                        includeMetadataScan = true,
                        includeDnsScan = true
                    )
                }
                lower.startsWith("http://") ||
                    lower.startsWith("https://") ||
                    (target.contains('.') && !isLikelyWorkspaceCodeFile(lower)) -> {
                    results += inspectWebsiteSecurity(target)
                }
                else -> {
                    results += withContext(Dispatchers.Default) {
                        val matchedFile = workspaceFiles.filter {
                            it.path.equals(target, ignoreCase = true) || it.name.equals(target, ignoreCase = true)
                        }
                        scanWorkspaceFiles(matchedFile.ifEmpty { workspaceFiles })
                    }
                }
            }
        }
        return results
    }

    private fun isLikelyWorkspaceCodeFile(lower: String): Boolean {
        val codeExts = listOf(
            ".kt", ".kts", ".java", ".py", ".js", ".jsx", ".ts", ".tsx",
            ".html", ".css", ".json", ".xml", ".md", ".sql", ".yaml", ".yml", ".gradle"
        )
        return codeExts.any { lower.endsWith(it) }
    }

    fun buildMarkdownSecurityReport(results: List<SecurityScanResult>): String = buildString {
        val allFindings = results.flatMap { it.findings }
        val overallScore = computeSecurityRiskScore(allFindings)
        val overallGrade = computeSecurityGrade(overallScore)
        val crit = allFindings.count { it.severity == "CRITICAL" }
        val high = allFindings.count { it.severity == "HIGH" }
        val med = allFindings.count { it.severity == "MEDIUM" }
        val low = allFindings.count { it.severity == "LOW" }
        val info = allFindings.count { it.severity == "INFO" }

        appendLine("# 🛡️ CodePulse Studio — Full Bug Hunt & Security Audit Report")
        appendLine()
        appendLine("## Executive Summary")
        appendLine("- **Overall Security Health Score:** **$overallScore / 100 (Grade $overallGrade)**")
        appendLine("- **Targets Audited:** ${results.joinToString(", ") { "`${it.target}`" }}")
        appendLine("- **Total Findings:** ${allFindings.size} (`$crit` CRITICAL · `$high` HIGH · `$med` MEDIUM · `$low` LOW · `$info` INFO)")
        appendLine()

        for (res in results) {
            appendLine("---")
            appendLine("## Target: `${res.target}` (Score ${res.riskScore}/100 · Grade ${res.grade})")
            appendLine(res.summary)
            if (res.telemetry.isNotEmpty()) {
                appendLine()
                appendLine("### Attack Surface & Recon Telemetry")
                res.telemetry.forEach { line -> appendLine("- $line") }
            }
            appendLine()
            if (res.findings.isEmpty()) {
                appendLine("### Findings")
                appendLine("- ✅ No vulnerabilities or posture weaknesses detected for this target.")
            } else {
                appendLine("### Vulnerability & Bug Matrix")
                appendLine("| # | Severity | CWE / OWASP | Category | Location |")
                appendLine("|---|----------|-------------|----------|----------|")
                res.findings.forEachIndexed { idx, f ->
                    val ref = listOf(f.cweId, f.owaspCategory).filter { it.isNotBlank() }.joinToString(" / ").ifBlank { "-" }
                    appendLine("| BUG-${idx + 1} | **${f.severity}** | $ref | ${f.category.replace("|", "\\|")} | `${f.location.replace("|", "\\|")}` |")
                }
                appendLine()
                appendLine("### Detailed Findings & Defensive Remediations")
                res.findings.forEachIndexed { idx, f ->
                    appendLine("#### BUG-${idx + 1}: [${f.severity}] ${f.category}")
                    appendLine("- **Location:** `${f.location}`")
                    if (f.cweId.isNotBlank() || f.owaspCategory.isNotBlank()) {
                        appendLine("- **Classification:** ${listOf(f.cweId, f.owaspCategory).filter { it.isNotBlank() }.joinToString(" · ")}")
                    }
                    if (f.toolSource.isNotBlank()) {
                        appendLine("- **Tool Source:** ${f.toolSource}")
                    }
                    if (f.evidence.isNotBlank()) {
                        appendLine("- **Evidence:** `${f.evidence}`")
                    }
                    appendLine("- **Technical Analysis:** ${f.description}")
                    appendLine("- **Defensive Remediation:** ${f.remediation}")
                    appendLine()
                }
            }
        }
    }

    fun formatScanResultsForPrompt(results: List<SecurityScanResult>): String = buildString {
        appendLine("<security_scan_results>")
        for (res in results) {
            appendLine("## Target: ${res.target} [Health Score: ${res.riskScore}/100 | Grade: ${res.grade}]")
            appendLine("Summary: ${res.summary}")
            if (res.telemetry.isNotEmpty()) {
                appendLine("Telemetry & Attack Surface:")
                res.telemetry.forEach { t -> appendLine("  - $t") }
            }
            if (res.findings.isEmpty()) {
                appendLine("- No automated security weaknesses detected.")
            } else {
                res.findings.take(45).forEachIndexed { idx, f ->
                    val meta = listOf(f.cweId, f.owaspCategory, f.toolSource).filter { it.isNotBlank() }.joinToString(" | ")
                    appendLine("${idx + 1}. [${f.severity}] ${f.category} @ ${f.location}" + if (meta.isNotBlank()) " ($meta)" else "")
                    if (f.evidence.isNotBlank()) appendLine("   Evidence: ${f.evidence}")
                    appendLine("   Issue: ${f.description}")
                    appendLine("   Remediation: ${f.remediation}")
                }
            }
            appendLine()
        }
        appendLine("</security_scan_results>")
        appendLine("BUG-HUNTING REPORT INSTRUCTIONS:")
        val hasWorkspaceTarget = results.any { it.target.startsWith("workspace", ignoreCase = true) }
        if (hasWorkspaceTarget) {
            appendLine("1. If workspace files were flagged, call <agent_read_files> on those files first to verify true positives.")
        } else {
            appendLine("1. Base your report strictly on the live website telemetry, headers, CSP, cookies, CORS, JS bundle findings, RFC metadata, and DNS results above (do NOT scan or report on the CodePulse IDE app itself).")
        }
        appendLine("2. Deliver a COMPLETE structured Website Bug Hunt & Security Audit Report with: Executive Summary & Health Grade, Severity Matrix, Attack Surface Telemetry, and for EVERY confirmed issue: Bug ID, Severity, CWE/OWASP ID, Exact Endpoint/Header/Telemetry Evidence, Root-Cause Technical Analysis, Impact, and Concrete Defensive Hardening Config/Code Fix.")
        appendLine("3. Keep all guidance strictly defensive and non-intrusive (no destructive exploit payloads).")
    }
}
