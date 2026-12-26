package com.example.ai.runtime

import android.content.Context
import android.net.Uri
import android.util.Log
import com.example.ai.model.HardwareInspector
import com.example.ai.model.ModelDownloadManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.nehuatl.llamacpp.LlamaHelper
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/**
 * Genuine on-device llama.cpp inference engine backed by io.github.ljcamargo:llamacpp-kotlin.
 * Lazily initializes native bindings on Dispatchers.IO so unsupported CPUs/ABIs never crash startup,
 * cleanly terminates token streams on LLMEvent.Done, and releases native memory safely.
 */
class LlamaCppEngine(
    private val context: Context,
) : LocalInferenceEngine {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val llmEvents = MutableSharedFlow<LlamaHelper.LLMEvent>(
        extraBufferCapacity = 256,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    @Volatile
    private var llamaHelper: LlamaHelper? = null

    private val _state = MutableStateFlow<RuntimeState>(RuntimeState.Unloaded)
    override val state: StateFlow<RuntimeState> = _state.asStateFlow()

    @Volatile
    private var _loadedModelId: String? = null
    override val loadedModelId: String?
        get() = _loadedModelId

    @Volatile
    private var loadedModelName: String = ""

    @Volatile
    private var loadedContextSize: Int = 2048

    private val isCancelled = AtomicBoolean(false)

    private fun getOrCreateHelper(): Result<LlamaHelper> {
        llamaHelper?.let { return Result.success(it) }
        return synchronized(this) {
            llamaHelper?.let { return@synchronized Result.success(it) }
            try {
                val created = LlamaHelper(context.contentResolver, scope, llmEvents)
                llamaHelper = created
                Result.success(created)
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to initialize native llama.cpp runtime", t)
                Result.failure(
                    IllegalStateException(
                        "Native llama.cpp runtime could not initialize on this device (${t.javaClass.simpleName}: ${t.localizedMessage ?: "ABI or library error"})."
                    )
                )
            }
        }
    }

    override suspend fun loadModel(
        modelId: String,
        modelName: String,
        filePath: String,
        ramRequiredMb: Int,
        contextSize: Int,
        threads: Int,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val modelFile = File(filePath)
        if (!modelFile.exists()) {
            val msg = "Model file missing at $filePath."
            _state.value = RuntimeState.Error(msg, modelId)
            return@withContext Result.failure(IllegalStateException(msg))
        }
        if (!ModelDownloadManager.isValidGgufHeader(modelFile)) {
            val msg = "Unsupported or corrupted model format (expected GGUF header)."
            _state.value = RuntimeState.Error(msg, modelId)
            return@withContext Result.failure(IllegalStateException(msg))
        }

        val hw = HardwareInspector.inspect(context)
        if (!hw.supportsSupportedAbi) {
            val msg = "Device ABI '${hw.primaryAbi}' is not supported by native llama.cpp binaries."
            _state.value = RuntimeState.Error(msg, modelId)
            return@withContext Result.failure(IllegalStateException(msg))
        }

        val modelSizeMb = modelFile.length() / (1024L * 1024L)
        val minFreeMb = (modelSizeMb + 280L).coerceAtLeast(512L)
        if (hw.availableRamMb in 1 until minFreeMb) {
            val msg = "Insufficient free RAM (${hw.availableRamMb} MB free, ~${minFreeMb} MB needed). Close background apps or pick a smaller Qwen model."
            _state.value = RuntimeState.Error(msg, modelId)
            return@withContext Result.failure(IllegalStateException(msg))
        }

        val helper = getOrCreateHelper().getOrElse { err ->
            val msg = err.localizedMessage ?: "Failed to initialize llama.cpp."
            _state.value = RuntimeState.Error(msg, modelId)
            return@withContext Result.failure(err)
        }

        if (_loadedModelId != null) {
            unload()
        }

        _state.value = RuntimeState.Loading(modelId, modelName, "Mapping GGUF weights into native memory…")

        val modelUri = Uri.fromFile(modelFile)
        val result = try {
            suspendCancellableCoroutine<Result<Unit>> { continuation ->
                try {
                    helper.load(
                        path = modelUri.toString(),
                        contextLength = contextSize.coerceIn(512, 4096),
                        loaded = {
                            if (continuation.isActive) {
                                continuation.resume(Result.success(Unit))
                            }
                        },
                        failed = { reason ->
                            if (continuation.isActive) {
                                continuation.resume(
                                    Result.failure(
                                        IllegalStateException(reason.ifBlank { "Native llama.cpp failed to load model." })
                                    )
                                )
                            }
                        },
                    )
                } catch (t: Throwable) {
                    Log.e(TAG, "Native load() threw", t)
                    if (continuation.isActive) {
                        continuation.resume(Result.failure(t))
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.e(TAG, "Unexpected error while loading model", t)
            Result.failure(t)
        }

        if (result.isSuccess) {
            _loadedModelId = modelId
            loadedModelName = modelName
            loadedContextSize = contextSize
            _state.value = RuntimeState.Ready(modelId, modelName, contextSize)
        } else {
            val errMsg = result.exceptionOrNull()?.localizedMessage ?: "Failed to load local Qwen model."
            _loadedModelId = null
            _state.value = RuntimeState.Error(errMsg, modelId)
        }
        result
    }

    override fun generateStream(
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int,
    ): Flow<GenerationChunk> = flow {
        val modelId = _loadedModelId
            ?: throw IllegalStateException("No local Qwen model is loaded. Download and load a model in the Models tab first.")
        val helper = llamaHelper
            ?: throw IllegalStateException("Native inference runtime is not initialized.")

        isCancelled.set(false)
        val prompt = buildQwenChatMlPrompt(systemPrompt, userPrompt)
        val fullBuilder = StringBuilder()
        var tokens = 0
        val startNs = System.nanoTime()

        _state.value = RuntimeState.Generating(modelId, loadedModelName, 0, 0f)

        // Launch predict slightly after subscriber attaches so no initial token is missed
        val predictJob = scope.launch {
            try {
                helper.predict(prompt = prompt)
            } catch (t: Throwable) {
                Log.e(TAG, "predict() failed", t)
                llmEvents.tryEmit(LlamaHelper.LLMEvent.Error(t.localizedMessage ?: "Inference failed."))
            }
        }

        try {
            llmEvents
                .transformWhile { event ->
                    if (isCancelled.get()) {
                        throw CancellationException("Generation cancelled by user.")
                    }
                    when (event) {
                        is LlamaHelper.LLMEvent.Ongoing -> {
                            val piece = event.word
                            fullBuilder.append(piece)
                            tokens++
                            val elapsedSec = ((System.nanoTime() - startNs) / 1_000_000_000f).coerceAtLeast(0.05f)
                            val tps = tokens / elapsedSec
                            _state.value = RuntimeState.Generating(modelId, loadedModelName, tokens, tps)
                            emit(
                                GenerationChunk(
                                    token = piece,
                                    fullText = fullBuilder.toString(),
                                    tokensGenerated = tokens,
                                    tokensPerSecond = tps,
                                    isDone = false,
                                )
                            )
                            true // continue collecting
                        }
                        is LlamaHelper.LLMEvent.Done -> {
                            val elapsedSec = ((System.nanoTime() - startNs) / 1_000_000_000f).coerceAtLeast(0.05f)
                            val tps = tokens / elapsedSec
                            emit(
                                GenerationChunk(
                                    token = "",
                                    fullText = fullBuilder.toString().trim(),
                                    tokensGenerated = tokens,
                                    tokensPerSecond = tps,
                                    isDone = true,
                                )
                            )
                            _state.value = RuntimeState.Ready(modelId, loadedModelName, loadedContextSize)
                            false // STOP collecting SharedFlow cleanly!
                        }
                        is LlamaHelper.LLMEvent.Error -> {
                            val errMsg = event.message
                            _state.value = RuntimeState.Error(errMsg, modelId)
                            throw IllegalStateException(errMsg)
                        }
                        else -> true
                    }
                }
                .collect { chunk ->
                    emit(chunk)
                }
        } catch (ce: CancellationException) {
            runCatching { helper.stopPrediction() }
            if (_loadedModelId != null) {
                _state.value = RuntimeState.Ready(modelId, loadedModelName, loadedContextSize)
            }
            throw ce
        } catch (t: Throwable) {
            _state.value = RuntimeState.Error(t.localizedMessage ?: "Inference error.", modelId)
            throw t
        } finally {
            predictJob.cancel()
        }
    }.flowOn(Dispatchers.IO)

    override fun cancelGeneration() {
        isCancelled.set(true)
        runCatching { llamaHelper?.stopPrediction() }
        val modelId = _loadedModelId
        if (modelId != null) {
            _state.value = RuntimeState.Ready(modelId, loadedModelName, loadedContextSize)
        }
    }

    override suspend fun unload() = withContext(Dispatchers.IO) {
        isCancelled.set(true)
        runCatching { llamaHelper?.stopPrediction() }
        runCatching { llamaHelper?.release() }
        _loadedModelId = null
        loadedModelName = ""
        _state.value = RuntimeState.Unloaded
    }

    companion object {
        private const val TAG = "LlamaCppEngine"

        fun buildQwenChatMlPrompt(systemPrompt: String, userPrompt: String): String {
            return buildString {
                append("<|im_start|>system\n")
                append(systemPrompt.trim())
                append("<|im_end|>\n")
                append("<|im_start|>user\n")
                append(userPrompt.trim())
                append("<|im_end|>\n")
                append("<|im_start|>assistant\n")
            }
        }
    }
}
