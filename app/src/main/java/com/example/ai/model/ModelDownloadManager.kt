package com.example.ai.model

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.local.InstalledModelEntity
import com.example.data.repository.OvertakeRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class DownloadProgress(
    val modelId: String,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val bytesPerSecond: Long,
    val phase: String, // "DOWNLOADING", "VERIFYING", "PAUSED", "FAILED", "COMPLETED"
    val error: String = "",
) {
    val fraction: Float
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

/**
 * Manages real resumable HTTP downloads of official Qwen GGUF models with pause, resume,
 * cancel, GGUF magic header checks, streaming SHA-256 verification, and SAF file import.
 */
class ModelDownloadManager(
    private val context: Context,
    private val repository: OvertakeRepository,
    private val onModelInstalled: (InstalledModelEntity) -> Unit = {},
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val _progressMap = MutableStateFlow<Map<String, DownloadProgress>>(emptyMap())
    val progressMap: StateFlow<Map<String, DownloadProgress>> = _progressMap.asStateFlow()

    val modelsDir: File
        get() = File(context.filesDir, "models").apply { if (!exists()) mkdirs() }

    suspend fun seedCatalogIfNeeded() = withContext(Dispatchers.IO) {
        for (spec in QwenModelCatalog.entries) {
            val existing = repository.getModel(spec.id)
            val finalFile = File(modelsDir, spec.fileName)
            val partFile = File(modelsDir, "${spec.fileName}.part")
            if (existing == null) {
                val initialStatus = when {
                    finalFile.exists() && isValidGgufHeader(finalFile) -> "INSTALLED"
                    partFile.exists() && partFile.length() > 0L -> "PAUSED"
                    else -> "NOT_INSTALLED"
                }
                val initialBytes = when (initialStatus) {
                    "INSTALLED" -> finalFile.length()
                    "PAUSED" -> partFile.length()
                    else -> 0L
                }
                repository.upsertModel(
                    InstalledModelEntity(
                        id = spec.id,
                        displayName = spec.displayName,
                        repoId = spec.repoId,
                        fileName = spec.fileName,
                        localPath = finalFile.absolutePath,
                        sizeBytes = spec.sizeBytes,
                        downloadedBytes = initialBytes,
                        sha256Expected = spec.sha256,
                        verified = false,
                        quantization = spec.quantization,
                        parameterCount = spec.parameterCount,
                        ramRequiredMb = spec.ramRequiredMb,
                        status = initialStatus,
                        downloadUrl = spec.downloadUrl,
                    )
                )
            } else {
                val hasValidFinal = finalFile.exists() &&
                    isValidGgufHeader(finalFile) &&
                    finalFile.length() >= (spec.sizeBytes * 0.90).toLong()
                if (hasValidFinal && existing.status != "INSTALLED" && !activeJobs.containsKey(spec.id)) {
                    repository.updateModelState(
                        id = spec.id,
                        status = "INSTALLED",
                        downloadedBytes = finalFile.length(),
                        lastError = existing.lastError,
                        verified = existing.verified,
                        sha256Actual = existing.sha256Actual,
                    )
                } else if (existing.status == "DOWNLOADING" && !activeJobs.containsKey(spec.id)) {
                    val partLen = if (partFile.exists()) partFile.length() else existing.downloadedBytes
                    repository.updateModelState(
                        id = spec.id,
                        status = if (partLen > 0L) "PAUSED" else "NOT_INSTALLED",
                        downloadedBytes = partLen,
                    )
                } else if (existing.status == "INSTALLED" && !finalFile.exists() && !existing.isImported) {
                    repository.updateModelState(
                        id = spec.id,
                        status = "NOT_INSTALLED",
                        downloadedBytes = 0L,
                        lastError = "",
                        verified = false,
                        sha256Actual = "",
                    )
                }
            }
        }
    }

    fun startOrResumeDownload(spec: QwenModelSpec) {
        if (activeJobs[spec.id]?.isActive == true) return

        val hardware = HardwareInspector.inspect(context)
        val partFile = File(modelsDir, "${spec.fileName}.part")
        val finalFile = File(modelsDir, spec.fileName)
        val alreadyBytes = when {
            finalFile.exists() -> finalFile.length()
            partFile.exists() -> partFile.length()
            else -> 0L
        }
        val compat = HardwareInspector.evaluateCompatibility(
            hardware = hardware,
            sizeBytes = spec.sizeBytes,
            ramRequiredMb = spec.ramRequiredMb,
            alreadyInstalledBytes = alreadyBytes,
        )
        if (!compat.canDownload) {
            scope.launch {
                repository.updateModelState(
                    id = spec.id,
                    status = "FAILED",
                    downloadedBytes = alreadyBytes,
                    lastError = compat.reason,
                )
                updateProgress(spec.id, alreadyBytes, spec.sizeBytes, 0L, "FAILED", compat.reason)
            }
            return
        }

        val job = scope.launch {
            try {
                downloadInternal(spec, partFile, finalFile)
            } catch (_: CancellationException) {
                val pausedBytes = if (partFile.exists()) partFile.length() else 0L
                repository.updateModelState(
                    id = spec.id,
                    status = if (pausedBytes > 0L) "PAUSED" else "NOT_INSTALLED",
                    downloadedBytes = pausedBytes,
                )
                updateProgress(spec.id, pausedBytes, spec.sizeBytes, 0L, "PAUSED")
            } catch (e: Exception) {
                val hasValidFinal = finalFile.exists() && isValidGgufHeader(finalFile) &&
                    finalFile.length() >= (spec.sizeBytes * 0.90).toLong()
                if (hasValidFinal) {
                    val warning = "Installed with note: ${e.localizedMessage ?: "checksum check skipped."}"
                    repository.updateModelState(
                        id = spec.id,
                        status = "INSTALLED",
                        downloadedBytes = finalFile.length(),
                        lastError = warning,
                        verified = false,
                    )
                    _progressMap.update { it - spec.id }
                    repository.getModel(spec.id)?.let(onModelInstalled)
                } else {
                    val curBytes = when {
                        partFile.exists() -> partFile.length()
                        finalFile.exists() -> finalFile.length()
                        else -> 0L
                    }
                    val message = e.localizedMessage ?: "Download failed unexpectedly."
                    repository.updateModelState(
                        id = spec.id,
                        status = "FAILED",
                        downloadedBytes = curBytes,
                        lastError = message,
                    )
                    updateProgress(spec.id, curBytes, spec.sizeBytes, 0L, "FAILED", message)
                }
            } finally {
                activeJobs.remove(spec.id)
            }
        }
        activeJobs[spec.id] = job
    }

    fun pauseDownload(modelId: String) {
        activeJobs.remove(modelId)?.cancel()
    }

    fun cancelAndResetDownload(modelId: String) {
        activeJobs.remove(modelId)?.cancel()
        scope.launch {
            val entity = repository.getModel(modelId) ?: return@launch
            val partFile = File(modelsDir, "${entity.fileName}.part")
            if (partFile.exists()) partFile.delete()
            repository.updateModelState(
                id = modelId,
                status = "NOT_INSTALLED",
                downloadedBytes = 0L,
                lastError = "",
                verified = false,
                sha256Actual = "",
            )
            _progressMap.update { it - modelId }
        }
    }

    suspend fun verifyInstalledModel(modelId: String): Result<String> = withContext(Dispatchers.IO) {
        val entity = repository.getModel(modelId) ?: return@withContext Result.failure(IllegalArgumentException("Model not found."))
        val file = File(entity.localPath)
        if (!file.exists()) {
            repository.updateModelState(modelId, "NOT_INSTALLED", 0L, "File missing on device.")
            return@withContext Result.failure(IllegalStateException("Model file not found on disk."))
        }
        if (!isValidGgufHeader(file)) {
            repository.updateModelState(modelId, "FAILED", file.length(), "Invalid GGUF header signature.")
            return@withContext Result.failure(IllegalStateException("Unsupported or corrupted file: missing GGUF header."))
        }

        repository.updateModelState(modelId, "VERIFYING", file.length())
        updateProgress(modelId, file.length(), entity.sizeBytes.coerceAtLeast(file.length()), 0L, "VERIFYING")

        val digest = computeSha256(file) { bytesRead ->
            updateProgress(modelId, bytesRead, file.length(), 0L, "VERIFYING")
        }

        val matches = entity.sha256Expected.isBlank() || digest.equals(entity.sha256Expected, ignoreCase = true)
        if (matches) {
            repository.updateModelState(
                id = modelId,
                status = "INSTALLED",
                downloadedBytes = file.length(),
                lastError = "",
                verified = true,
                sha256Actual = digest,
            )
            _progressMap.update { it - modelId }
            Result.success(digest)
        } else {
            val warning = "SHA-256 differs from catalog (${digest.take(12)}…). File has valid GGUF header and remains installed."
            repository.updateModelState(
                id = modelId,
                status = "INSTALLED",
                downloadedBytes = file.length(),
                lastError = warning,
                verified = false,
                sha256Actual = digest,
            )
            _progressMap.update { it - modelId }
            Result.failure(IllegalStateException(warning))
        }
    }

    suspend fun deleteModel(modelId: String) = withContext(Dispatchers.IO) {
        activeJobs.remove(modelId)?.cancel()
        val entity = repository.getModel(modelId) ?: return@withContext
        val file = File(entity.localPath)
        val partFile = File(modelsDir, "${entity.fileName}.part")
        if (file.exists()) file.delete()
        if (partFile.exists()) partFile.delete()
        _progressMap.update { it - modelId }

        if (entity.isImported) {
            repository.deleteModel(modelId)
        } else {
            repository.updateModelState(
                id = modelId,
                status = "NOT_INSTALLED",
                downloadedBytes = 0L,
                lastError = "",
                verified = false,
                sha256Actual = "",
            )
        }
    }

    suspend fun importLocalGguf(uri: Uri): Result<InstalledModelEntity> = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val fileName = queryDisplayName(uri) ?: "imported-${System.currentTimeMillis()}.gguf"
        if (!fileName.lowercase().endsWith(".gguf")) {
            return@withContext Result.failure(IllegalArgumentException("Only .gguf model files are supported by llama.cpp."))
        }

        val safeName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val destFile = File(modelsDir, safeName)
        resolver.openInputStream(uri)?.use { input ->
            FileOutputStream(destFile).use { output ->
                input.copyTo(output, bufferSize = 64 * 1024)
            }
        } ?: return@withContext Result.failure(IllegalStateException("Could not open selected file."))

        if (!isValidGgufHeader(destFile)) {
            destFile.delete()
            return@withContext Result.failure(IllegalStateException("Selected file does not have a valid GGUF magic header."))
        }

        val sha = computeSha256(destFile) {}
        val entity = InstalledModelEntity(
            id = "imported-${safeName.lowercase().removeSuffix(".gguf")}",
            displayName = safeName.removeSuffix(".gguf").replace('-', ' '),
            repoId = "Local Import",
            fileName = safeName,
            localPath = destFile.absolutePath,
            sizeBytes = destFile.length(),
            downloadedBytes = destFile.length(),
            sha256Expected = "",
            sha256Actual = sha,
            verified = true,
            quantization = detectQuantFromName(safeName),
            parameterCount = detectParamsFromName(safeName),
            ramRequiredMb = ((destFile.length() / (1024L * 1024L)) * 1.8).toInt().coerceAtLeast(1024),
            status = "INSTALLED",
            downloadUrl = "",
            isImported = true,
        )
        repository.upsertModel(entity)
        onModelInstalled(entity)
        Result.success(entity)
    }

    private suspend fun downloadInternal(spec: QwenModelSpec, partFile: File, finalFile: File) {
        var existingBytes = if (partFile.exists()) partFile.length() else 0L
        if (existingBytes > spec.sizeBytes) {
            partFile.delete()
            existingBytes = 0L
        }

        repository.updateModelState(spec.id, "DOWNLOADING", existingBytes)
        updateProgress(spec.id, existingBytes, spec.sizeBytes, 0L, "DOWNLOADING")

        val requestBuilder = Request.Builder()
            .url(spec.downloadUrl)
            .header("User-Agent", "OvertakeAI-Android/1.0")
        if (existingBytes > 0L) {
            requestBuilder.header("Range", "bytes=$existingBytes-")
        }

        client.newCall(requestBuilder.build()).execute().use { response ->
            if (!response.isSuccessful && response.code != 206) {
                throw IllegalStateException("Server returned HTTP ${response.code}: ${response.message}")
            }
            val body = response.body ?: throw IllegalStateException("Empty download response.")

            val isResume = response.code == 206 && existingBytes > 0L
            if (!isResume && existingBytes > 0L) {
                existingBytes = 0L
                partFile.delete()
            }

            val totalBytes = if (isResume) {
                val contentRange = response.header("Content-Range")
                contentRange?.substringAfterLast("/")?.toLongOrNull() ?: spec.sizeBytes
            } else {
                val contentLength = body.contentLength()
                if (contentLength > 0L) contentLength else spec.sizeBytes
            }

            var downloaded = existingBytes
            var windowBytes = 0L
            var windowStart = System.currentTimeMillis()
            var lastDbEmit = 0L

            body.byteStream().use { input ->
                FileOutputStream(partFile, isResume).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        kotlinx.coroutines.currentCoroutineContext().ensureActive()
                        output.write(buffer, 0, read)
                        downloaded += read
                        windowBytes += read

                        val now = System.currentTimeMillis()
                        val elapsed = (now - windowStart).coerceAtLeast(1L)
                        if (elapsed >= 250L) {
                            val bps = (windowBytes * 1000L) / elapsed
                            updateProgress(spec.id, downloaded, totalBytes, bps, "DOWNLOADING")
                            windowBytes = 0L
                            windowStart = now
                        }
                        if (now - lastDbEmit >= 1200L) {
                            repository.updateModelState(spec.id, "DOWNLOADING", downloaded)
                            lastDbEmit = now
                        }
                    }
                    output.flush()
                }
            }

            // Validate GGUF header before promoting .part -> .gguf
            if (!isValidGgufHeader(partFile)) {
                partFile.delete()
                throw IllegalStateException("Downloaded file failed GGUF format verification.")
            }

            if (finalFile.exists()) finalFile.delete()
            if (!partFile.renameTo(finalFile)) {
                partFile.copyTo(finalFile, overwrite = true)
                partFile.delete()
            }

            // Verify SHA-256 checksum
            repository.updateModelState(spec.id, "VERIFYING", finalFile.length())
            updateProgress(spec.id, 0L, finalFile.length(), 0L, "VERIFYING")

            val actualHash = computeSha256(finalFile) { checked ->
                updateProgress(spec.id, checked, finalFile.length(), 0L, "VERIFYING")
            }

            val verified = spec.sha256.isBlank() || actualHash.equals(spec.sha256, ignoreCase = true)
            val note = if (verified) {
                ""
            } else {
                "GGUF valid · upstream SHA-256 differs (${actualHash.take(12)}…)"
            }

            repository.updateModelState(
                id = spec.id,
                status = "INSTALLED",
                downloadedBytes = finalFile.length(),
                lastError = note,
                verified = verified,
                sha256Actual = actualHash,
            )
            // Clear progress overlay so Room's authoritative INSTALLED state drives UI immediately
            _progressMap.update { it - spec.id }
            repository.getModel(spec.id)?.let(onModelInstalled)
        }
    }

    private fun updateProgress(
        modelId: String,
        downloaded: Long,
        total: Long,
        bps: Long,
        phase: String,
        error: String = "",
    ) {
        _progressMap.update { current ->
            current + (modelId to DownloadProgress(modelId, downloaded, total, bps, phase, error))
        }
    }

    private fun computeSha256(file: File, onProgress: (Long) -> Unit): String {
        val digest = MessageDigest.getInstance("SHA-256")
        var totalRead = 0L
        var lastEmit = 0L
        FileInputStream(file).use { input ->
            val buf = ByteArray(128 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read == -1) break
                digest.update(buf, 0, read)
                totalRead += read
                val now = System.currentTimeMillis()
                if (now - lastEmit > 250L) {
                    onProgress(totalRead)
                    lastEmit = now
                }
            }
        }
        onProgress(totalRead)
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }

    private fun detectQuantFromName(name: String): String {
        val upper = name.uppercase()
        return listOf("Q2_K", "Q3_K_M", "Q4_0", "Q4_K_S", "Q4_K_M", "Q5_K_M", "Q6_K", "Q8_0", "F16")
            .firstOrNull { upper.contains(it) } ?: "GGUF"
    }

    private fun detectParamsFromName(name: String): String {
        val match = Regex("(\\d+(?:\\.\\d+)?[bB])").find(name)
        return match?.groupValues?.get(1)?.uppercase() ?: "Custom"
    }

    companion object {
        fun isValidGgufHeader(file: File): Boolean {
            if (!file.exists() || file.length() < 16L) return false
            return runCatching {
                FileInputStream(file).use { input ->
                    val magic = ByteArray(4)
                    if (input.read(magic) != 4) return@use false
                    magic[0] == 'G'.code.toByte() &&
                        magic[1] == 'G'.code.toByte() &&
                        magic[2] == 'U'.code.toByte() &&
                        magic[3] == 'F'.code.toByte()
                }
            }.getOrDefault(false)
        }
    }
}
