package com.novacode.ai.session

import com.novacode.ai.i18n.tr

import kotlinx.coroutines.*
import com.novacode.ai.agent.*

internal const val MAX_FILE_PREVIEW_BYTES = 512 * 1024
internal const val MAX_PREVIEW_STACK_DEPTH = 8
private const val FOCUS_CONTEXT_LINES_BEFORE = 64

internal sealed interface PreviewFileReadResult {
    data class Text(
        val text: String,
        val startLineNumber: Int = 1,
        val truncated: Boolean = false,
        val totalBytes: Long?,
        val focusLineUnloaded: Boolean = false,
    ) : PreviewFileReadResult

    data class Binary(val totalBytes: Long?) : PreviewFileReadResult
}

internal class BoundedPreviewSample(
    val result: PreviewFileReadResult,
    val headerBytes: ByteArray,
)

internal sealed interface BoundedTextPreview {
    data class Loaded(
        val name: String,
        val mimeType: String,
        val result: PreviewFileReadResult,
    ) : BoundedTextPreview

    data object Directory : BoundedTextPreview
}

internal fun normalizePreviewFocusRange(focusLine: Int?, focusEndLine: Int?): Pair<Int?, Int?> {
    val start = focusLine?.takeIf { it > 0 } ?: return null to null
    val end = focusEndLine?.takeIf { it > 0 }?.let { maxOf(start, it) }
    return start to end
}

private val previewHashLineRangeRegex = Regex("""#L(\d+)(?:-L?(\d+))?$""")
private val previewColonLineRangeRegex = Regex(""":(\d+)(?:-(\d+)|:\d+)?$""")

internal fun parsePreviewFileTarget(
    rawPath: String,
    focusLine: Int? = null,
    focusEndLine: Int? = null,
): Triple<String, Int?, Int?> {
    val trimmed = rawPath.trim()
    if (trimmed.isEmpty()) return Triple("", null, null)
    val skipLineParsing = trimmed.startsWith("http:", ignoreCase = true) ||
        trimmed.startsWith("https:", ignoreCase = true) ||
        trimmed.startsWith("data:", ignoreCase = true) ||
        trimmed.startsWith("content:", ignoreCase = true) ||
        trimmed.startsWith("codex-", ignoreCase = true)
    if (skipLineParsing) {
        val (normStart, normEnd) = normalizePreviewFocusRange(focusLine, focusEndLine)
        return Triple(trimmed, normStart, normEnd)
    }
    var path = trimmed
    var parsedStart: Int? = null
    var parsedEnd: Int? = null
    val hashMatch = previewHashLineRangeRegex.find(path)
    if (hashMatch != null) {
        val candidate = path.substring(0, hashMatch.range.first)
        if (candidate.isNotBlank()) {
            path = candidate
            parsedStart = hashMatch.groupValues[1].toIntOrNull()
            parsedEnd = hashMatch.groupValues[2].toIntOrNull()
        }
    } else {
        val colonMatch = previewColonLineRangeRegex.find(path)
        if (colonMatch != null) {
            val candidate = path.substring(0, colonMatch.range.first)
            if (candidate.isNotBlank() && !candidate.endsWith("://")) {
                path = candidate
                parsedStart = colonMatch.groupValues[1].toIntOrNull()
                parsedEnd = colonMatch.groupValues[2].toIntOrNull()
            }
        }
    }
    val effectiveStart = focusLine ?: parsedStart
    val effectiveEnd = if (focusLine != null) focusEndLine else parsedEnd
    val (normStart, normEnd) = normalizePreviewFocusRange(effectiveStart, effectiveEnd)
    return Triple(path, normStart, normEnd)
}

internal fun computePreviewDisplayPath(
    source: String,
    workspaceCwd: String?,
    resourceCwd: String? = workspaceCwd,
): String {
    val trimmed = source.trim()
    if (trimmed.isEmpty() || trimmed.startsWith("data:") || trimmed.startsWith("content:") || trimmed.startsWith("codex-")) {
        return ""
    }
    val resolvedHttp = com.novacode.ai.runtime.MediaSourcePolicy.relativeHttp(trimmed, resourceCwd)
    if (resolvedHttp.startsWith("http:") || resolvedHttp.startsWith("https:")) {
        return resolvedHttp
    }
    val baseCwd = resourceCwd?.takeIf { it.startsWith('/') } ?: workspaceCwd?.takeIf { it.startsWith('/') }
    val guestPath = if (baseCwd != null) {
        runCatching { com.novacode.ai.runtime.MediaSourcePolicy.guestPath(trimmed, baseCwd) }
            .getOrDefault(trimmed)
    } else {
        trimmed
    }
    val workspaceRoot = workspaceCwd
        ?.takeIf { it.startsWith('/') }
        ?.let { runCatching { java.io.File(it).toPath().normalize().toString() }.getOrNull() }
    if (workspaceRoot != null && workspaceRoot != "/") {
        if (guestPath == workspaceRoot) return guestPath.substringAfterLast('/').ifBlank { guestPath }
        val prefix = "$workspaceRoot/"
        if (guestPath.startsWith(prefix)) return guestPath.removePrefix(prefix)
    }
    return guestPath
}

internal fun resolvePreviewMime(captured: MediaResource, title: String): String {
    val byName = com.novacode.ai.runtime.MediaSourcePolicy.mime(title)
    val declared = captured.mimeType.substringBefore(';').trim()
    return when {
        declared.isBlank() || declared.endsWith("/*") || declared == "application/octet-stream" -> byName
        com.novacode.ai.runtime.MediaSourcePolicy.isText(byName) && !declared.startsWith("image/") && !declared.startsWith("audio/") -> byName
        else -> declared
    }
}

internal fun resolveFilePreviewKind(
    title: String,
    source: String? = null,
    mimeType: String? = null,
    languageHint: String = "",
): FilePreviewKind {
    val hint = languageHint.trim().lowercase(java.util.Locale.ROOT)
    if (hint in setOf("md", "markdown", "mdx")) return FilePreviewKind.MARKDOWN
    if (hint in setOf("diff", "patch")) return FilePreviewKind.DIFF
    val cleanMime = mimeType?.substringBefore(';')?.trim()?.lowercase(java.util.Locale.ROOT).orEmpty()
    if (cleanMime in setOf("text/markdown", "text/x-markdown")) return FilePreviewKind.MARKDOWN
    if (cleanMime in setOf("text/x-diff", "text/x-patch", "text/diff")) return FilePreviewKind.DIFF
    val candidates = listOfNotNull(source, title)
    for (candidate in candidates) {
        val ext = candidate.substringBefore('?').substringBefore('#').substringAfterLast('.', "").lowercase(java.util.Locale.ROOT)
        if (ext in setOf("md", "markdown")) return FilePreviewKind.MARKDOWN
        if (ext in setOf("diff", "patch")) return FilePreviewKind.DIFF
    }
    return FilePreviewKind.TEXT
}

private fun isLocalGuestSource(source: String): Boolean =
    !source.startsWith("http:") &&
        !source.startsWith("https:") &&
        !source.startsWith("data:") &&
        !source.startsWith("codex-")

private fun formatPreviewError(error: Exception): String =
    tr("无法读取：${error.message ?: "未知错误"}", "Unable to read: ${error.message ?: "unknown error"}")

private fun trimIncompleteTrailingUtf8(bytes: ByteArray, length: Int, truncated: Boolean): Int {
    if (!truncated || length <= 0) return length
    var cont = 0
    while (cont < 3 && length - 1 - cont >= 0 && (bytes[length - 1 - cont].toInt() and 0xC0) == 0x80) {
        cont++
    }
    val leadIdx = length - 1 - cont
    if (leadIdx < 0) return length
    val lead = bytes[leadIdx].toInt() and 0xFF
    val expectedLen = when {
        (lead and 0x80) == 0 -> 1
        lead in 0xC2..0xDF -> 2
        lead in 0xE0..0xEF -> 3
        lead in 0xF0..0xF4 -> 4
        else -> 0
    }
    return if (expectedLen in 2..4 && cont + 1 < expectedLen) leadIdx else length
}

private fun decodeStrictUtf8OrNull(bytes: ByteArray, length: Int): String? {
    val decoder = Charsets.UTF_8.newDecoder()
        .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
        .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
    return try {
        decoder.decode(java.nio.ByteBuffer.wrap(bytes, 0, length)).toString()
    } catch (_: java.nio.charset.CharacterCodingException) {
        null
    }
}

internal fun readBoundedPreviewStream(
    input: java.io.InputStream,
    maxBytes: Int = MAX_FILE_PREVIEW_BYTES,
    focusLine: Int? = null,
    focusEndLine: Int? = null,
    totalBytesHint: Long? = null,
    maxScanBytes: Long? = null,
): BoundedPreviewSample {
    require(maxBytes > 0)
    require(maxScanBytes == null || maxScanBytes > 0L)
    val initialCap = (totalBytesHint?.coerceIn(256L, maxBytes.toLong()) ?: minOf(maxBytes, 8192).toLong()).toInt()
    val prefixOut = java.io.ByteArrayOutputStream(initialCap)
    val buffer = ByteArray(8192)
    var remaining = maxBytes + 1
    var hasNul = false
    while (remaining > 0) {
        if (Thread.currentThread().isInterrupted) throw InterruptedException()
        val n = input.read(buffer, 0, minOf(buffer.size, remaining))
        if (n <= 0) break
        prefixOut.write(buffer, 0, n)
        remaining -= n
        if (!hasNul) {
            for (idx in 0 until n) {
                if (buffer[idx] == 0.toByte()) {
                    hasNul = true
                    break
                }
            }
        }
        if (hasNul && prefixOut.size() >= 4096) break
    }
    val prefixBytes = prefixOut.toByteArray()
    val headerBytes = if (prefixBytes.size <= 4096) prefixBytes else prefixBytes.copyOf(4096)
    if (hasNul) {
        return BoundedPreviewSample(PreviewFileReadResult.Binary(totalBytesHint), headerBytes)
    }
    if (prefixBytes.isEmpty()) {
        return BoundedPreviewSample(
            PreviewFileReadResult.Text("", startLineNumber = 1, truncated = false, totalBytes = 0L),
            headerBytes,
        )
    }
    val reachedEofInPrefix = prefixBytes.size <= maxBytes
    val prefixTruncated = !reachedEofInPrefix || (totalBytesHint != null && totalBytesHint > maxBytes.toLong())
    val resolvedTotalBytes: Long? = when {
        !prefixTruncated -> prefixBytes.size.toLong()
        totalBytesHint != null && totalBytesHint >= prefixBytes.size.toLong() -> totalBytesHint
        else -> null
    }
    val rawLen = if (prefixBytes.size > maxBytes) maxBytes else prefixBytes.size
    val validLen = trimIncompleteTrailingUtf8(prefixBytes, rawLen, truncated = prefixBytes.size > maxBytes)
    val prefixText = decodeStrictUtf8OrNull(prefixBytes, validLen)
        ?: return BoundedPreviewSample(PreviewFileReadResult.Binary(resolvedTotalBytes), headerBytes)

    val normalizedFocus = focusLine?.takeIf { it > 1 }
    if (!prefixTruncated || normalizedFocus == null) {
        return BoundedPreviewSample(
            PreviewFileReadResult.Text(
                text = prefixText,
                startLineNumber = 1,
                truncated = prefixTruncated,
                totalBytes = resolvedTotalBytes,
            ),
            headerBytes,
        )
    }
    val completeLinesInPrefix = prefixText.count { it == '\n' }
    val targetEnd = focusEndLine?.takeIf { it >= normalizedFocus } ?: normalizedFocus
    val windowAlreadyCoversFocus = normalizedFocus <= completeLinesInPrefix &&
        (targetEnd <= completeLinesInPrefix || normalizedFocus <= FOCUS_CONTEXT_LINES_BEFORE + 1)
    if (windowAlreadyCoversFocus || reachedEofInPrefix) {
        return BoundedPreviewSample(
            PreviewFileReadResult.Text(
                text = prefixText,
                startLineNumber = 1,
                truncated = true,
                totalBytes = resolvedTotalBytes,
            ),
            headerBytes,
        )
    }

    val contextStartLine = (normalizedFocus - FOCUS_CONTEXT_LINES_BEFORE).coerceAtLeast(1)
    val beforeBudget = (maxBytes / 4).coerceAtLeast(0)
    val beforeLines = ArrayDeque<Pair<Int, ByteArray>>()
    var beforeBytes = 0
    val pendingLine = java.io.ByteArrayOutputStream(256)
    var pendingTooLarge = false
    val windowOut = java.io.ByteArrayOutputStream(minOf(maxBytes, 65536))
    var windowStartLine = normalizedFocus
    var inWindow = false
    var reachedFocus = false
    var hitLimit = false
    var currentLine = 1
    var bytesScanned = 0L

    fun feedChunk(data: ByteArray, length: Int): Boolean {
        var i = 0
        while (i < length) {
            if (inWindow) {
                val need = maxBytes - windowOut.size()
                if (need <= 0) {
                    hitLimit = true
                    return true
                }
                val available = length - i
                val take = minOf(need, available)
                for (k in i until i + take) {
                    if (data[k] == 0.toByte()) return false
                }
                windowOut.write(data, i, take)
                i += take
                if (available > need) {
                    hitLimit = true
                    return true
                }
                continue
            }
            if (currentLine < contextStartLine) {
                while (i < length && currentLine < contextStartLine) {
                    val b = data[i++]
                    if (b == 0.toByte()) return false
                    if (b == '\n'.code.toByte()) currentLine++
                }
                continue
            }
            val b = data[i]
            if (currentLine >= normalizedFocus) {
                inWindow = true
                reachedFocus = true
                windowStartLine = beforeLines.firstOrNull()?.first ?: normalizedFocus
                for ((_, lineBytes) in beforeLines) {
                    windowOut.write(lineBytes)
                }
                beforeLines.clear()
                beforeBytes = 0
                continue
            }
            if (b == 0.toByte()) return false
            if (beforeBudget > 0) {
                if (!pendingTooLarge) {
                    if (pendingLine.size() < beforeBudget) {
                        pendingLine.write(b.toInt() and 0xFF)
                    } else {
                        pendingTooLarge = true
                        pendingLine.reset()
                        beforeLines.clear()
                        beforeBytes = 0
                    }
                }
                if (b == '\n'.code.toByte()) {
                    if (!pendingTooLarge) {
                        val lineBytes = pendingLine.toByteArray()
                        beforeLines.addLast(currentLine to lineBytes)
                        beforeBytes += lineBytes.size
                        while (beforeLines.size > FOCUS_CONTEXT_LINES_BEFORE || beforeBytes > beforeBudget) {
                            val removed = beforeLines.removeFirst()
                            beforeBytes -= removed.second.size
                        }
                    }
                    pendingLine.reset()
                    pendingTooLarge = false
                    currentLine++
                }
            } else if (b == '\n'.code.toByte()) {
                currentLine++
            }
            i++
        }
        return true
    }

    bytesScanned += prefixBytes.size
    if (!feedChunk(prefixBytes, prefixBytes.size)) {
        return BoundedPreviewSample(PreviewFileReadResult.Binary(resolvedTotalBytes), headerBytes)
    }
    var scanBudgetExhausted = false
    var reachedEof = false
    while (!hitLimit) {
        if (Thread.currentThread().isInterrupted) throw InterruptedException()
        val readLimit = if (maxScanBytes != null && !reachedFocus) {
            val remainingScan = maxScanBytes - bytesScanned
            if (remainingScan <= 0L) {
                scanBudgetExhausted = true
                break
            }
            minOf(buffer.size.toLong(), remainingScan).toInt()
        } else {
            buffer.size
        }
        val read = input.read(buffer, 0, readLimit)
        if (read <= 0) {
            reachedEof = true
            break
        }
        bytesScanned += read
        if (!feedChunk(buffer, read)) {
            return BoundedPreviewSample(PreviewFileReadResult.Binary(resolvedTotalBytes), headerBytes)
        }
    }
    val finalTotalBytes = resolvedTotalBytes ?: if (reachedEof) bytesScanned else null
    if (!reachedFocus) {
        return BoundedPreviewSample(
            PreviewFileReadResult.Text(
                text = prefixText,
                startLineNumber = 1,
                truncated = true,
                totalBytes = finalTotalBytes,
                focusLineUnloaded = scanBudgetExhausted,
            ),
            headerBytes,
        )
    }
    val windowBytes = windowOut.toByteArray()
    val windowValidLen = trimIncompleteTrailingUtf8(windowBytes, windowBytes.size, truncated = hitLimit)
    val windowText = decodeStrictUtf8OrNull(windowBytes, windowValidLen)
        ?: return BoundedPreviewSample(PreviewFileReadResult.Binary(finalTotalBytes), headerBytes)
    return BoundedPreviewSample(
        PreviewFileReadResult.Text(
            text = windowText,
            startLineNumber = windowStartLine,
            truncated = true,
            totalBytes = finalTotalBytes,
        ),
        headerBytes,
    )
}

internal fun readBoundedPreviewText(
    file: java.io.File,
    maxBytes: Int = MAX_FILE_PREVIEW_BYTES,
    focusLine: Int? = null,
    focusEndLine: Int? = null,
    totalBytesHint: Long? = null,
): PreviewFileReadResult {
    val fileLength = file.length().coerceAtLeast(0L)
    val totalBytes = if (totalBytesHint != null && totalBytesHint > fileLength) totalBytesHint else fileLength
    return file.inputStream().use { input ->
        readBoundedPreviewStream(
            input = input,
            maxBytes = maxBytes,
            focusLine = focusLine,
            focusEndLine = focusEndLine,
            totalBytesHint = totalBytes,
        ).result
    }
}

private val overlayHunkFocusRegex = Regex("""^@@ -(\d+)(?:,\d+)? \+(\d+)(?:,\d+)? @@""")

private fun firstDiffOverlayFocusLine(rawDiff: String?): Int? {
    if (rawDiff.isNullOrBlank()) return null
    for (line in rawDiff.lineSequence()) {
        val match = overlayHunkFocusRegex.find(line) ?: continue
        val newStart = match.groupValues[2].toIntOrNull()
        if (newStart != null && newStart > 0) return newStart
        val oldStart = match.groupValues[1].toIntOrNull()
        if (oldStart != null && oldStart > 0) return oldStart
    }
    return null
}

internal class FilePreviewCoordinator(
    private val currentPreview: () -> FilePreview?,
    private val setPreview: (FilePreview?) -> Unit,
    private val currentSessionId: () -> String?,
    private val launch: (suspend () -> Unit) -> Unit,
    private val inspectMedia: suspend (environment: String, resource: MediaResource) -> MediaResource,
    private val readTextPreview: suspend (
        environment: String,
        ownerSessionId: String,
        resource: MediaResource,
        maxBytes: Int,
        focusLine: Int?,
        focusEndLine: Int?,
    ) -> BoundedTextPreview,
    private val onOpenDirectory: (String) -> Unit,
    private val maxPreviewBytes: Int = MAX_FILE_PREVIEW_BYTES,
) {
    private data class StackEntry(
        val preview: FilePreview,
        val retry: (() -> Unit)?,
    )

    private var generation = 0
    private val stack = ArrayDeque<StackEntry>()
    private var currentRetry: (() -> Unit)? = null

    internal val stackSize: Int get() = stack.size

    private fun runAsync(block: suspend () -> Unit) = launch(block)

    fun resetStackOnly() {
        generation++
        stack.clear()
        currentRetry = null
    }

    fun clear() {
        resetStackOnly()
        setPreview(null)
    }

    private fun pushCurrentIfPresent(pushCurrent: Boolean) {
        if (!pushCurrent) return
        val existing = currentPreview() ?: return
        while (stack.size >= MAX_PREVIEW_STACK_DEPTH) {
            stack.removeFirst()
        }
        stack.addLast(StackEntry(existing, currentRetry))
    }

    fun previewAsync(
        sessionId: String,
        title: String,
        cwd: String,
        displayPath: String = "",
        kind: FilePreviewKind = resolveFilePreviewKind(title),
        focusLine: Int? = null,
        focusEndLine: Int? = null,
        sourceResource: MediaResource? = null,
        snapshot: ((String) -> MediaResource)? = null,
        display: (String) -> String = { it },
        pushCurrent: Boolean = true,
        retryAction: (() -> Unit)? = null,
        read: suspend () -> String,
    ) {
        val (normFocus, normEnd) = normalizePreviewFocusRange(focusLine, focusEndLine)
        pushCurrentIfPresent(pushCurrent)
        val token = ++generation
        val retry = retryAction ?: {
            previewAsync(
                sessionId = sessionId,
                title = title,
                cwd = cwd,
                displayPath = displayPath,
                kind = kind,
                focusLine = normFocus,
                focusEndLine = normEnd,
                sourceResource = sourceResource,
                snapshot = snapshot,
                display = display,
                pushCurrent = false,
                read = read,
            )
        }
        currentRetry = retry
        setPreview(
            FilePreview(
                path = title,
                text = "",
                loading = true,
                sessionId = sessionId,
                cwd = cwd,
                sourceResource = sourceResource,
                displayPath = displayPath,
                kind = kind,
                focusLine = normFocus,
                focusEndLine = normEnd,
            ),
        )
        runAsync {
            var original = sourceResource
            var text = ""
            var error: String? = null
            try {
                val raw = read()
                text = display(raw)
                original = snapshot?.invoke(raw) ?: sourceResource
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = formatPreviewError(e)
            }
            if (currentSessionId() == sessionId && token == generation) {
                setPreview(
                    FilePreview(
                        path = title,
                        text = text,
                        loading = false,
                        sessionId = sessionId,
                        cwd = cwd,
                        sourceResource = original,
                        displayPath = displayPath,
                        kind = kind,
                        focusLine = normFocus,
                        focusEndLine = normEnd,
                        error = error,
                    ),
                )
            }
        }
    }

    fun previewResource(
        sessionId: String,
        environment: String,
        workspaceCwd: String,
        captured: MediaResource,
        focusLine: Int? = null,
        focusEndLine: Int? = null,
        pushCurrent: Boolean = true,
        diffOverlay: String? = null,
    ) {
        if (captured.mimeType == "inode/directory") {
            val guestPath = runCatching {
                com.novacode.ai.runtime.MediaSourcePolicy.guestPath(captured.source, captured.cwd ?: workspaceCwd)
            }.getOrDefault(captured.source)
            onOpenDirectory(guestPath)
            return
        }
        val title = captured.name.ifBlank { com.novacode.ai.runtime.MediaSourcePolicy.name(captured.source) }
        val mime = resolvePreviewMime(captured, title)
        val displayPath = computePreviewDisplayPath(captured.source, workspaceCwd, captured.cwd ?: workspaceCwd)
        val (normFocus, normEnd) = normalizePreviewFocusRange(focusLine, focusEndLine)
        val cleanDiffOverlay = diffOverlay?.takeIf { it.isNotBlank() }
        val retry = {
            previewResource(
                sessionId = sessionId,
                environment = environment,
                workspaceCwd = workspaceCwd,
                captured = captured,
                focusLine = normFocus,
                focusEndLine = normEnd,
                pushCurrent = false,
                diffOverlay = cleanDiffOverlay,
            )
        }
        if (cleanDiffOverlay == null && !com.novacode.ai.runtime.MediaSourcePolicy.isText(mime)) {
            if (isLocalGuestSource(captured.source)) {
                pushCurrentIfPresent(pushCurrent)
                val token = ++generation
                currentRetry = retry
                setPreview(
                    FilePreview(
                        path = title,
                        text = "",
                        loading = true,
                        sessionId = sessionId,
                        cwd = captured.cwd ?: workspaceCwd,
                        sourceResource = captured,
                        displayPath = displayPath,
                        kind = FilePreviewKind.MEDIA,
                        focusLine = normFocus,
                        focusEndLine = normEnd,
                    ),
                )
                runAsync {
                    val inspected = try {
                        inspectMedia(environment, captured)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        captured
                    }
                    if (currentSessionId() != sessionId || token != generation) return@runAsync
                    if (inspected.mimeType == "inode/directory") {
                        val guestPath = runCatching {
                            com.novacode.ai.runtime.MediaSourcePolicy.guestPath(captured.source, captured.cwd ?: workspaceCwd)
                        }.getOrDefault(captured.source)
                        onOpenDirectory(guestPath)
                        return@runAsync
                    }
                    if (com.novacode.ai.runtime.MediaSourcePolicy.isText(inspected.mimeType)) {
                        previewTextResource(
                            sessionId = sessionId,
                            environment = environment,
                            workspaceCwd = workspaceCwd,
                            title = title,
                            captured = inspected,
                            focusLine = normFocus,
                            focusEndLine = normEnd,
                            pushCurrent = false,
                            retryAction = retry,
                            diffOverlay = cleanDiffOverlay,
                        )
                        return@runAsync
                    }
                    setPreview(
                        FilePreview(
                            path = title,
                            text = "",
                            loading = false,
                            media = inspected,
                            sessionId = sessionId,
                            cwd = captured.cwd ?: workspaceCwd,
                            sourceResource = inspected,
                            displayPath = displayPath,
                            kind = FilePreviewKind.MEDIA,
                            totalBytes = inspected.sizeBytes,
                        ),
                    )
                }
                return
            }
            pushCurrentIfPresent(pushCurrent)
            generation++
            currentRetry = retry
            setPreview(
                FilePreview(
                    path = title,
                    text = "",
                    loading = false,
                    media = captured,
                    sessionId = sessionId,
                    cwd = captured.cwd ?: workspaceCwd,
                    sourceResource = captured,
                    displayPath = displayPath,
                    kind = FilePreviewKind.MEDIA,
                    totalBytes = captured.sizeBytes,
                ),
            )
            return
        }
        previewTextResource(
            sessionId = sessionId,
            environment = environment,
            workspaceCwd = workspaceCwd,
            title = title,
            captured = captured,
            focusLine = normFocus,
            focusEndLine = normEnd,
            pushCurrent = pushCurrent,
            retryAction = retry,
            diffOverlay = cleanDiffOverlay,
        )
    }

    fun previewTextResource(
        sessionId: String,
        environment: String,
        workspaceCwd: String,
        title: String,
        captured: MediaResource,
        focusLine: Int? = null,
        focusEndLine: Int? = null,
        pushCurrent: Boolean = true,
        retryAction: (() -> Unit)? = null,
        diffOverlay: String? = null,
    ) {
        val documentCwd = runCatching {
            com.novacode.ai.runtime.MediaSourcePolicy.documentDirectory(captured.source, captured.cwd ?: workspaceCwd)
        }.getOrElse { captured.cwd ?: workspaceCwd }
        val displayPath = computePreviewDisplayPath(captured.source, workspaceCwd, captured.cwd ?: workspaceCwd)
        val mime = resolvePreviewMime(captured, title)
        val initialKind = resolveFilePreviewKind(title = title, source = captured.source, mimeType = mime)
        val (normFocus, normEnd) = normalizePreviewFocusRange(focusLine, focusEndLine)
        val cleanDiffOverlay = diffOverlay?.takeIf { it.isNotBlank() }
        val readFocusLine = normFocus ?: firstDiffOverlayFocusLine(cleanDiffOverlay)
        pushCurrentIfPresent(pushCurrent)
        val token = ++generation
        currentRetry = retryAction ?: {
            previewTextResource(
                sessionId = sessionId,
                environment = environment,
                workspaceCwd = workspaceCwd,
                title = title,
                captured = captured,
                focusLine = normFocus,
                focusEndLine = normEnd,
                pushCurrent = false,
                diffOverlay = cleanDiffOverlay,
            )
        }
        setPreview(
            FilePreview(
                path = title,
                text = "",
                loading = true,
                sessionId = sessionId,
                cwd = documentCwd,
                sourceResource = captured,
                displayPath = displayPath,
                kind = initialKind,
                focusLine = normFocus,
                focusEndLine = normEnd,
                diffOverlay = cleanDiffOverlay,
            ),
        )
        runAsync {
            try {
                if (captured.mimeType == "inode/directory") {
                    val guestPath = runCatching {
                        com.novacode.ai.runtime.MediaSourcePolicy.guestPath(captured.source, captured.cwd ?: workspaceCwd)
                    }.getOrDefault(captured.source)
                    onOpenDirectory(guestPath)
                    return@runAsync
                }
                val previewData = readTextPreview(
                    environment,
                    sessionId,
                    captured,
                    maxPreviewBytes,
                    readFocusLine,
                    normEnd,
                )
                if (currentSessionId() != sessionId || token != generation) return@runAsync
                when (previewData) {
                    BoundedTextPreview.Directory -> {
                        val guestPath = runCatching {
                            com.novacode.ai.runtime.MediaSourcePolicy.guestPath(captured.source, captured.cwd ?: workspaceCwd)
                        }.getOrDefault(captured.source)
                        onOpenDirectory(guestPath)
                    }
                    is BoundedTextPreview.Loaded -> {
                        when (val readResult = previewData.result) {
                            is PreviewFileReadResult.Binary -> {
                                val resolvedMime = previewData.mimeType.substringBefore(';').trim()
                                val fallbackMime = when {
                                    resolvedMime.isNotBlank() && !com.novacode.ai.runtime.MediaSourcePolicy.isText(resolvedMime) -> resolvedMime
                                    captured.mimeType.isNotBlank() && !com.novacode.ai.runtime.MediaSourcePolicy.isText(captured.mimeType) -> captured.mimeType
                                    else -> "application/octet-stream"
                                }
                                val mediaResource = captured.copy(
                                    name = captured.name.ifBlank { previewData.name.ifBlank { title } },
                                    mimeType = fallbackMime,
                                    sizeBytes = readResult.totalBytes,
                                )
                                setPreview(
                                    FilePreview(
                                        path = title,
                                        text = "",
                                        loading = false,
                                        media = mediaResource,
                                        sessionId = sessionId,
                                        cwd = documentCwd,
                                        sourceResource = mediaResource,
                                        displayPath = displayPath,
                                        kind = FilePreviewKind.MEDIA,
                                        totalBytes = readResult.totalBytes,
                                        diffOverlay = cleanDiffOverlay,
                                    ),
                                )
                            }
                            is PreviewFileReadResult.Text -> {
                                val finalKind = resolveFilePreviewKind(
                                    title = title,
                                    source = captured.source,
                                    mimeType = previewData.mimeType.ifBlank { mime },
                                )
                                val effectiveFocusLine = if (readResult.focusLineUnloaded) null else normFocus
                                val effectiveFocusEndLine = if (readResult.focusLineUnloaded) null else normEnd
                                setPreview(
                                    FilePreview(
                                        path = title,
                                        text = readResult.text,
                                        loading = false,
                                        sessionId = sessionId,
                                        cwd = documentCwd,
                                        sourceResource = captured,
                                        displayPath = displayPath,
                                        kind = finalKind,
                                        focusLine = effectiveFocusLine,
                                        focusEndLine = effectiveFocusEndLine,
                                        startLineNumber = readResult.startLineNumber,
                                        error = null,
                                        truncated = readResult.truncated,
                                        totalBytes = readResult.totalBytes,
                                        diffOverlay = cleanDiffOverlay,
                                        focusLineUnloaded = readResult.focusLineUnloaded,
                                    ),
                                )
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (currentSessionId() == sessionId && token == generation) {
                    setPreview(
                        FilePreview(
                            path = title,
                            text = "",
                            loading = false,
                            sessionId = sessionId,
                            cwd = documentCwd,
                            sourceResource = captured,
                            displayPath = displayPath,
                            kind = initialKind,
                            focusLine = normFocus,
                            focusEndLine = normEnd,
                            error = formatPreviewError(e),
                            diffOverlay = cleanDiffOverlay,
                        ),
                    )
                }
            }
        }
    }

    fun previewDiffContent(
        sessionId: String?,
        cwd: String?,
        title: String,
        displayPath: String,
        rawDiff: String,
        sourceResource: MediaResource? = null,
        pushCurrent: Boolean = true,
    ) {
        pushCurrentIfPresent(pushCurrent)
        generation++
        val resolvedCwd = sourceResource?.cwd ?: cwd
        val preview = FilePreview(
            path = title,
            text = rawDiff,
            loading = false,
            sessionId = sessionId,
            cwd = resolvedCwd,
            sourceResource = sourceResource,
            displayPath = displayPath,
            kind = FilePreviewKind.DIFF,
        )
        currentRetry = {
            previewDiffContent(sessionId, cwd, title, displayPath, rawDiff, sourceResource, pushCurrent = false)
        }
        setPreview(preview)
    }

    fun previewTextContent(
        sessionId: String?,
        cwd: String?,
        title: String,
        subtitle: String,
        text: String,
        languageHint: String = "",
        pushCurrent: Boolean = true,
    ) {
        pushCurrentIfPresent(pushCurrent)
        generation++
        val kind = when (languageHint.trim().lowercase(java.util.Locale.ROOT)) {
            "md", "markdown", "mdx" -> FilePreviewKind.MARKDOWN
            "diff", "patch" -> FilePreviewKind.DIFF
            else -> FilePreviewKind.TEXT
        }
        val preview = FilePreview(
            path = title,
            text = text,
            loading = false,
            sessionId = sessionId,
            cwd = cwd,
            displayPath = subtitle,
            kind = kind,
            languageHint = languageHint,
        )
        currentRetry = {
            previewTextContent(sessionId, cwd, title, subtitle, text, languageHint, pushCurrent = false)
        }
        setPreview(preview)
    }

    fun retryPreview() {
        if (currentPreview() == null) return
        currentRetry?.invoke()
    }

    fun closePreview() {
        generation++
        val previous = stack.removeLastOrNull()
        if (previous == null) {
            currentRetry = null
            setPreview(null)
            return
        }
        currentRetry = previous.retry
        if (previous.preview.loading && previous.retry != null) {
            previous.retry.invoke()
        } else {
            setPreview(previous.preview)
        }
    }
}
