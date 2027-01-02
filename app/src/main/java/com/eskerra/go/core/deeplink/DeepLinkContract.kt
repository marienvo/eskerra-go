package com.eskerra.go.core.deeplink

import com.eskerra.go.core.model.NotePath
import com.eskerra.go.core.vault.VaultVisibility
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest

/** A validated note deep link parsed from `https://eskerra.com/open/#v=<vaultId>&p=<path>`. */
data class ParsedNoteDeepLink(val vaultId: String, val notePath: NotePath)

sealed interface DeepLinkParseResult {
    data class Valid(val link: ParsedNoteDeepLink) : DeepLinkParseResult
    data class Invalid(val reason: String) : DeepLinkParseResult
}

/**
 * Shared Eskerra note deep-link contract (v1).
 *
 * Mirrors `packages/eskerra-core/src/deepLink.ts` in Eskerra Studio:
 * - Canonical URL: `https://eskerra.com/open/#v=<16-hex>&p=<percent-encoded-path>`
 * - Vault ID: first 16 lowercase hex chars of `SHA-256("<canonicalRemote>\n<branch>")`
 * - Repository paths remain case-sensitive; hostnames are lowercased.
 * - Fragment values are percent-decoded strictly once (`+` remains literal `+`).
 */
object DeepLinkContract {

    const val SCHEME = "https"
    const val HOST = "eskerra.com"
    const val CANONICAL_BASE_URL = "https://eskerra.com/open/"
    const val MAX_URI_LENGTH = 2048
    const val MAX_NOTE_PATH_LENGTH = 512

    private val VAULT_ID_REGEX = Regex("^[0-9a-f]{16}$")
    private val SCP_SSH_REGEX = Regex("^(?:[^@/\\s]+@)?([^:/\\s]+):(.+)$")
    private val SCHEME_URL_REGEX = Regex("^([a-zA-Z][a-zA-Z0-9+.-]*)://(.*)$")
    private val ALLOWED_REMOTE_SCHEMES = setOf("https", "http", "ssh")
    private val ALLOWED_EXTENSIONS = setOf("md", "markdown")

    fun normalizeGitRemoteUrl(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty() || containsControlChar(trimmed)) return null

        val schemeMatch = SCHEME_URL_REGEX.matchEntire(trimmed)
        return if (schemeMatch != null) {
            normalizeSchemeRemote(
                scheme = schemeMatch.groupValues[1].lowercase(),
                rest = schemeMatch.groupValues[2]
            )
        } else {
            normalizeScpRemote(trimmed)
        }
    }

    fun normalizeGitBranch(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty() || containsControlChar(trimmed)) return null
        val stripped = trimmed.removePrefix("refs/heads/")
        if (stripped.isEmpty() || stripped.startsWith("/") || stripped.endsWith("/")) return null
        return stripped
    }

    fun canonicalVaultKey(remoteUri: String?, branch: String?): String? {
        val normalizedRemote = normalizeGitRemoteUrl(remoteUri) ?: return null
        val normalizedBranch = normalizeGitBranch(branch) ?: return null
        return "$normalizedRemote\n$normalizedBranch"
    }

    fun computeVaultLinkId(remoteUri: String?, branch: String?): String? {
        val key = canonicalVaultKey(remoteUri, branch) ?: return null
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8))
        val hex = StringBuilder(16)
        for (i in 0 until 8) {
            val byte = digest[i].toInt() and 0xFF
            hex.append(HEX_CHARS[byte ushr 4])
            hex.append(HEX_CHARS[byte and 0x0F])
        }
        return hex.toString()
    }

    fun buildNoteDeepLink(remoteUri: String, branch: String, relativePath: String): String? {
        val vaultId = computeVaultLinkId(remoteUri, branch) ?: return null
        val notePath = validateNotePath(relativePath) ?: return null
        val encodedPath = percentEncodePath(notePath.value)
        val url = "${CANONICAL_BASE_URL}#v=$vaultId&p=$encodedPath"
        return url.takeIf { it.length <= MAX_URI_LENGTH }
    }

    fun parseNoteDeepLink(rawUri: String?): DeepLinkParseResult {
        val trimmed = rawUri?.trim().orEmpty()
        if (trimmed.isEmpty()) return DeepLinkParseResult.Invalid("Link is empty.")
        if (trimmed.length > MAX_URI_LENGTH) {
            return DeepLinkParseResult.Invalid("Link exceeds maximum length.")
        }
        if (containsControlChar(trimmed)) {
            return DeepLinkParseResult.Invalid("Link contains invalid control characters.")
        }

        val hashIndex = trimmed.indexOf('#')
        if (hashIndex < 0) {
            return DeepLinkParseResult.Invalid("Link must include a canonical fragment.")
        }
        val beforeHash = trimmed.substring(0, hashIndex)
        val fragment = trimmed.substring(hashIndex + 1)
        if (fragment.isEmpty()) {
            return DeepLinkParseResult.Invalid("Link fragment is empty.")
        }

        if (!isValidOriginAndPath(beforeHash)) {
            return DeepLinkParseResult.Invalid("Link does not match https://eskerra.com/open/.")
        }

        val params = parseFragmentParams(fragment)
            ?: return DeepLinkParseResult.Invalid("Link fragment is malformed.")
        val rawVaultId = params["v"]
            ?: return DeepLinkParseResult.Invalid("Missing vault identifier.")
        val rawEncodedPath = params["p"]
            ?: return DeepLinkParseResult.Invalid("Missing note path.")

        if (!VAULT_ID_REGEX.matches(rawVaultId)) {
            return DeepLinkParseResult.Invalid("Invalid vault identifier.")
        }

        val decodedPath = percentDecodeOnceStrict(rawEncodedPath)
            ?: return DeepLinkParseResult.Invalid("Note path has invalid percent-encoding.")
        val notePath = validateNotePath(decodedPath)
            ?: return DeepLinkParseResult.Invalid("Note path is not a valid vault markdown path.")

        return DeepLinkParseResult.Valid(ParsedNoteDeepLink(rawVaultId, notePath))
    }

    private fun normalizeSchemeRemote(scheme: String, rest: String): String? {
        if (scheme !in ALLOWED_REMOTE_SCHEMES) return null
        val slashIndex = rest.indexOf('/')
        if (slashIndex <= 0) return null
        val authority = rest.substring(0, slashIndex)
        val rawPath = rest.substring(slashIndex + 1).substringBefore('?').substringBefore('#')
        val hostPort = authority.substringAfterLast('@')
        if (hostPort.isEmpty()) return null

        val (host, port) = splitHostAndPort(hostPort) ?: return null
        val normalizedHost = host.lowercase()
        val normalizedPort = port?.takeUnless { isDefaultPort(scheme, it) }
        val normalizedPath = normalizeRepoPath(rawPath) ?: return null
        return if (normalizedPort != null) {
            "$normalizedHost:$normalizedPort/$normalizedPath"
        } else {
            "$normalizedHost/$normalizedPath"
        }
    }

    private fun normalizeScpRemote(trimmed: String): String? {
        val match = SCP_SSH_REGEX.matchEntire(trimmed) ?: return null
        val host = match.groupValues[1].lowercase()
        if (host.isEmpty()) return null
        val normalizedPath = normalizeRepoPath(match.groupValues[2]) ?: return null
        return "$host/$normalizedPath"
    }

    private fun splitHostAndPort(hostPort: String): Pair<String, Int?>? {
        if (hostPort.startsWith("[")) {
            val endBracket = hostPort.indexOf(']')
            if (endBracket <= 1) return null
            val host = hostPort.substring(0, endBracket + 1)
            val tail = hostPort.substring(endBracket + 1)
            if (tail.isEmpty()) return host to null
            if (!tail.startsWith(":")) return null
            val port = tail.substring(1).toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
            return host to port
        }
        val colonIndex = hostPort.indexOf(':')
        if (colonIndex < 0) return hostPort to null
        if (hostPort.indexOf(':', colonIndex + 1) >= 0) return null
        val host = hostPort.substring(0, colonIndex)
        if (host.isEmpty()) return null
        val port = hostPort.substring(colonIndex + 1).toIntOrNull()
            ?.takeIf { it in 1..65535 } ?: return null
        return host to port
    }

    private fun isDefaultPort(scheme: String, port: Int): Boolean = when (scheme) {
        "https" -> port == 443
        "http" -> port == 80
        "ssh" -> port == 22
        else -> false
    }

    private fun normalizeRepoPath(rawPath: String): String? {
        var path = rawPath.replace('\\', '/').trim('/')
        if (path.endsWith(".git", ignoreCase = true)) {
            path = path.dropLast(4).trimEnd('/')
        }
        if (path.isEmpty()) return null
        val segments = path.split('/')
        if (segments.any { it.isEmpty() || it == "." || it == ".." }) return null
        return path
    }

    private fun isValidOriginAndPath(beforeHash: String): Boolean {
        if ('?' in beforeHash) return false
        val schemeMatch = SCHEME_URL_REGEX.matchEntire(beforeHash) ?: return false
        if (!schemeMatch.groupValues[1].equals(SCHEME, ignoreCase = true)) return false
        val rest = schemeMatch.groupValues[2]
        val slashIndex = rest.indexOf('/')
        if (slashIndex <= 0) return false
        val authority = rest.substring(0, slashIndex)
        if ('@' in authority) return false
        val (host, port) = splitHostAndPort(authority) ?: return false
        if (!host.equals(HOST, ignoreCase = true)) return false
        if (port != null && port != 443) return false
        val path = rest.substring(slashIndex)
        return path == "/open" || path == "/open/"
    }

    private fun parseFragmentParams(fragment: String): Map<String, String>? {
        val result = LinkedHashMap<String, String>()
        for (pair in fragment.split('&')) {
            if (pair.isEmpty()) return null
            val eqIndex = pair.indexOf('=')
            if (eqIndex <= 0) return null
            val key = pair.substring(0, eqIndex)
            val value = pair.substring(eqIndex + 1)
            if (key != "v" && key != "p") return null
            if (result.containsKey(key)) return null
            result[key] = value
        }
        return result
    }

    private fun validateNotePath(rawPath: String): NotePath? {
        if (rawPath.isEmpty() || rawPath.length > MAX_NOTE_PATH_LENGTH) return null
        if (containsControlChar(rawPath) || '\\' in rawPath || rawPath.startsWith('/')) return null
        val notePath = NotePath.fromRelativePath(rawPath).getOrNull() ?: return null
        val segments = notePath.value.split('/')
        if (segments.any { it.isEmpty() || it == "." || it == ".." }) return null
        if (segments.dropLast(1).any(VaultVisibility::isExcludedDirectorySegment)) return null
        val fileName = segments.last()
        if (!VaultVisibility.isEligibleMarkdownFileName(fileName)) return null
        val ext = fileName.substringAfterLast('.', missingDelimiterValue = "").lowercase()
        if (ext !in ALLOWED_EXTENSIONS) return null
        return notePath
    }

    private fun percentEncodePath(value: String): String {
        val bytes = value.toByteArray(Charsets.UTF_8)
        val out = StringBuilder(bytes.size)
        for (b in bytes) {
            val code = b.toInt() and 0xFF
            if (isUriComponentUnreserved(code)) {
                out.append(code.toChar())
            } else {
                out.append('%')
                out.append(HEX_UPPER[code ushr 4])
                out.append(HEX_UPPER[code and 0x0F])
            }
        }
        return out.toString()
    }

    private fun percentDecodeOnceStrict(encoded: String): String? {
        val bytes = ByteArrayOutputStream(encoded.length)
        var i = 0
        while (i < encoded.length) {
            val ch = encoded[i]
            if (ch == '%') {
                if (i + 2 >= encoded.length) return null
                val hi = hexValue(encoded[i + 1])
                val lo = hexValue(encoded[i + 2])
                if (hi < 0 || lo < 0) return null
                bytes.write((hi shl 4) or lo)
                i += 3
            } else {
                if (ch.code > 0x7F) {
                    val utf8 = ch.toString().toByteArray(Charsets.UTF_8)
                    bytes.write(utf8)
                } else {
                    bytes.write(ch.code)
                }
                i += 1
            }
        }
        return try {
            val decoder = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            decoder.decode(ByteBuffer.wrap(bytes.toByteArray())).toString()
        } catch (_: CharacterCodingException) {
            null
        }
    }

    private fun isUriComponentUnreserved(code: Int): Boolean = (code in 'A'.code..'Z'.code) ||
        (code in 'a'.code..'z'.code) ||
        (code in '0'.code..'9'.code) ||
        code == '-'.code ||
        code == '_'.code ||
        code == '.'.code ||
        code == '!'.code ||
        code == '~'.code ||
        code == '*'.code ||
        code == '\''.code ||
        code == '('.code ||
        code == ')'.code

    private fun hexValue(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> c - 'a' + 10
        in 'A'..'F' -> c - 'A' + 10
        else -> -1
    }

    private fun containsControlChar(value: String): Boolean =
        value.any { it.code < 0x20 || it.code == 0x7F }

    private val HEX_CHARS = "0123456789abcdef".toCharArray()
    private val HEX_UPPER = "0123456789ABCDEF".toCharArray()
}
