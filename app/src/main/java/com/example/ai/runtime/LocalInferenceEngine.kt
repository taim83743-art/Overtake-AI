package com.example.ai.runtime

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

sealed interface RuntimeState {
    data object Unloaded : RuntimeState
    data class Loading(val modelId: String, val modelName: String, val progressText: String) : RuntimeState
    data class Ready(val modelId: String, val modelName: String, val contextSize: Int) : RuntimeState
    data class Generating(
        val modelId: String,
        val modelName: String,
        val tokensGenerated: Int,
        val tokensPerSecond: Float,
    ) : RuntimeState
    data class Error(val message: String, val modelId: String? = null) : RuntimeState
}

data class GenerationChunk(
    val token: String,
    val fullText: String,
    val tokensGenerated: Int,
    val tokensPerSecond: Float,
    val isDone: Boolean,
)

/**
 * Modular on-device inference runtime interface so additional Qwen variants
 * or backends (llama.cpp, LiteRT-LM, MediaPipe) can be plugged in cleanly.
 */
interface LocalInferenceEngine {
    val state: StateFlow<RuntimeState>
    val loadedModelId: String?

    suspend fun loadModel(
        modelId: String,
        modelName: String,
        filePath: String,
        ramRequiredMb: Int,
        contextSize: Int,
        threads: Int,
    ): Result<Unit>

    fun generateStream(
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int = 512,
    ): Flow<GenerationChunk>

    fun cancelGeneration()

    suspend fun unload()
}
