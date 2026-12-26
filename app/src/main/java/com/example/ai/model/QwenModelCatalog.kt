package com.example.ai.model

data class QwenModelSpec(
    val id: String,
    val displayName: String,
    val repoId: String,
    val fileName: String,
    val parameterCount: String,
    val quantization: String,
    val sizeBytes: Long,
    val sha256: String,
    val ramRequiredMb: Int,
    val summary: String,
    val downloadUrl: String,
    val recommendedTag: String,
    val license: String = "Apache-2.0",
) {
    val sizeLabel: String
        get() {
            val mb = sizeBytes / (1024.0 * 1024.0)
            return if (mb >= 1000.0) {
                "${String.format("%.2f", sizeBytes / (1024.0 * 1024.0 * 1024.0))} GB"
            } else {
                "${mb.toInt()} MB"
            }
        }
}

/**
 * Curated catalog of official Qwen GGUF quantized models hosted on Hugging Face.
 * Download URLs resolve directly to official Qwen repositories (no API key required).
 */
object QwenModelCatalog {
    val entries: List<QwenModelSpec> = listOf(
        QwenModelSpec(
            id = "qwen2.5-0.5b-instruct-q4_k_m",
            displayName = "Qwen2.5 0.5B Instruct",
            repoId = "Qwen/Qwen2.5-0.5B-Instruct-GGUF",
            fileName = "qwen2.5-0.5b-instruct-q4_k_m.gguf",
            parameterCount = "0.5B",
            quantization = "Q4_K_M",
            sizeBytes = 491_400_032L,
            sha256 = "74a4da8c9fdbcd15bd1f6d01d621410d31c6fc00986f5eb687824e7b93d7a9db",
            ramRequiredMb = 1400,
            summary = "Ultra-fast starter model ideal for quick UI observations, short answers, and low-RAM Android phones.",
            downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/qwen2.5-0.5b-instruct-q4_k_m.gguf?download=true",
            recommendedTag = "Fastest Starter",
        ),
        QwenModelSpec(
            id = "qwen2.5-0.5b-instruct-q8_0",
            displayName = "Qwen2.5 0.5B Instruct (HQ)",
            repoId = "Qwen/Qwen2.5-0.5B-Instruct-GGUF",
            fileName = "qwen2.5-0.5b-instruct-q8_0.gguf",
            parameterCount = "0.5B",
            quantization = "Q8_0",
            sizeBytes = 675_710_816L,
            sha256 = "ca59ca7f13d0e15a8cfa77bd17e65d24f6844b554a7b6c12e07a5f89ff76844e",
            ramRequiredMb = 1900,
            summary = "Higher-precision 8-bit quantization for tighter JSON action formatting while staying compact.",
            downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/qwen2.5-0.5b-instruct-q8_0.gguf?download=true",
            recommendedTag = "Best Precision/Size",
        ),
        QwenModelSpec(
            id = "qwen2.5-1.5b-instruct-q4_k_m",
            displayName = "Qwen2.5 1.5B Instruct",
            repoId = "Qwen/Qwen2.5-1.5B-Instruct-GGUF",
            fileName = "qwen2.5-1.5b-instruct-q4_k_m.gguf",
            parameterCount = "1.5B",
            quantization = "Q4_K_M",
            sizeBytes = 1_117_320_736L,
            sha256 = "6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e",
            ramRequiredMb = 2800,
            summary = "Sweet-spot on-device agent model with noticeably stronger multi-step planning and instruction following.",
            downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf?download=true",
            recommendedTag = "Balanced Agent",
        ),
        QwenModelSpec(
            id = "qwen2.5-3b-instruct-q4_k_m",
            displayName = "Qwen2.5 3B Instruct",
            repoId = "Qwen/Qwen2.5-3B-Instruct-GGUF",
            fileName = "qwen2.5-3b-instruct-q4_k_m.gguf",
            parameterCount = "3B",
            quantization = "Q4_K_M",
            sizeBytes = 2_104_932_768L,
            sha256 = "626b4a6678b86442240e33df819e00132d3ba7dddfe1cdc4fbb18e0a9615c62d",
            ramRequiredMb = 4800,
            summary = "Most capable local planner in the catalog. Recommended for phones with 8 GB+ total RAM.",
            downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-3B-Instruct-GGUF/resolve/main/qwen2.5-3b-instruct-q4_k_m.gguf?download=true",
            recommendedTag = "High Capability",
        ),
    )

    fun findById(id: String): QwenModelSpec? = entries.find { it.id == id }
}
