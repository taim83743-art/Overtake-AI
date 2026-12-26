package com.example.ai.model

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.StatFs
import java.io.File

data class DeviceHardwareInfo(
    val totalRamMb: Long,
    val availableRamMb: Long,
    val isLowMemory: Boolean,
    val totalStorageMb: Long,
    val availableStorageMb: Long,
    val cpuCores: Int,
    val primaryAbi: String,
    val supportedAbis: List<String>,
    val androidVersion: String,
    val deviceModel: String,
) {
    val recommendedMaxModelMb: Long
        get() = (totalRamMb * 0.42f).toLong().coerceAtLeast(512L)

    val supportsNativeArm64: Boolean
        get() = supportedAbis.any { it.contains("arm64", ignoreCase = true) }

    val supportsSupportedAbi: Boolean
        get() = supportedAbis.any {
            it == "arm64-v8a" || it == "armeabi-v7a" || it == "x86_64" || it == "x86"
        }

    fun formatRam(): String = "${String.format("%.1f", availableRamMb / 1024f)} / ${String.format("%.1f", totalRamMb / 1024f)} GB"

    fun formatStorage(): String = "${String.format("%.1f", availableStorageMb / 1024f)} / ${String.format("%.1f", totalStorageMb / 1024f)} GB"
}

enum class CompatibilityLevel {
    RECOMMENDED,
    COMPATIBLE,
    LOW_RAM_WARNING,
    INSUFFICIENT_STORAGE,
    UNSUPPORTED_ABI,
}

data class CompatibilityResult(
    val level: CompatibilityLevel,
    val headline: String,
    val reason: String,
    val canDownload: Boolean,
)

object HardwareInspector {
    fun inspect(context: Context): DeviceHardwareInfo {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(memInfo)

        val storageDir: File = context.filesDir
        val statFs = runCatching { StatFs(storageDir.absolutePath) }.getOrNull()
        val availStorageMb = statFs?.let { (it.availableBlocksLong * it.blockSizeLong) / (1024L * 1024L) } ?: 0L
        val totalStorageMb = statFs?.let { (it.blockCountLong * it.blockSizeLong) / (1024L * 1024L) } ?: 0L

        val abis = Build.SUPPORTED_ABIS.toList()
        return DeviceHardwareInfo(
            totalRamMb = memInfo.totalMem / (1024L * 1024L),
            availableRamMb = memInfo.availMem / (1024L * 1024L),
            isLowMemory = memInfo.lowMemory,
            totalStorageMb = totalStorageMb,
            availableStorageMb = availStorageMb,
            cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1),
            primaryAbi = abis.firstOrNull() ?: "unknown",
            supportedAbis = abis,
            androidVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}",
        )
    }

    fun evaluateCompatibility(
        hardware: DeviceHardwareInfo,
        sizeBytes: Long,
        ramRequiredMb: Int,
        alreadyInstalledBytes: Long = 0L,
    ): CompatibilityResult {
        if (!hardware.supportsSupportedAbi) {
            return CompatibilityResult(
                level = CompatibilityLevel.UNSUPPORTED_ABI,
                headline = "Unsupported CPU ABI",
                reason = "This device reports ABI '${hardware.primaryAbi}', which is not supported by the native llama.cpp runtime.",
                canDownload = false,
            )
        }

        val remainingBytesNeeded = (sizeBytes - alreadyInstalledBytes).coerceAtLeast(0L)
        val requiredStorageMb = (remainingBytesNeeded / (1024L * 1024L)) + 256L // 256 MB safety headroom
        if (remainingBytesNeeded > 0L && hardware.availableStorageMb < requiredStorageMb) {
            return CompatibilityResult(
                level = CompatibilityLevel.INSUFFICIENT_STORAGE,
                headline = "Low storage",
                reason = "Needs ~${requiredStorageMb} MB free (including safety buffer), but only ${hardware.availableStorageMb} MB is available.",
                canDownload = false,
            )
        }

        return when {
            hardware.totalRamMb < ramRequiredMb -> CompatibilityResult(
                level = CompatibilityLevel.LOW_RAM_WARNING,
                headline = "Tight RAM (${ramRequiredMb} MB+ suggested)",
                reason = "Total RAM is ${hardware.totalRamMb} MB. Loading this model may cause slowdowns or out-of-memory kills.",
                canDownload = true,
            )
            ramRequiredMb <= 2048 && hardware.totalRamMb >= 3072 -> CompatibilityResult(
                level = CompatibilityLevel.RECOMMENDED,
                headline = "Recommended for this device",
                reason = "Comfortable memory headroom (${hardware.availableRamMb} MB free right now) for responsive local inference.",
                canDownload = true,
            )
            hardware.totalRamMb >= (ramRequiredMb * 1.4).toInt() -> CompatibilityResult(
                level = CompatibilityLevel.RECOMMENDED,
                headline = "Great fit",
                reason = "Your device has ${hardware.totalRamMb} MB RAM and ${hardware.cpuCores} CPU cores.",
                canDownload = true,
            )
            else -> CompatibilityResult(
                level = CompatibilityLevel.COMPATIBLE,
                headline = "Compatible",
                reason = "Runs locally with quantized weights. Close heavy apps before loading for best token speed.",
                canDownload = true,
            )
        }
    }
}
