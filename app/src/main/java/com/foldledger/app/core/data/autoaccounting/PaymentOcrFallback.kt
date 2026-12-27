package com.foldledger.app.core.data.autoaccounting

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.os.Build
import android.view.Display
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

internal data class OcrReading(val lines: List<String> = emptyList(), val reason: String = "")

/**
 * 部分场景的本机 OCR 补救实现：只在用户显式开启后，
 * 对已适配但无障碍文字不可读的微信候选页截取当前屏幕一次，由 ML Kit 中文模型在端侧识别。
 *
 * - 仅在 Android 11+ 使用无障碍服务的 takeScreenshot；调用方负责限定已适配页面与频次。
 * - 截图在内存中转为软件位图，识别完成或失败后立即回收；截图像素不落盘、不上传、不写诊断。
 * - 只返回按坐标排序的文字行，之后必须走与节点文字相同的 `PaymentStandaloneRules` 强回执校验。
 */
internal class PaymentOcrFallback(private val service: AccessibilityService) {
    private var recognizer: TextRecognizer? = null

    fun close() {
        runCatching { recognizer?.close() }
        recognizer = null
    }

    private fun client(): TextRecognizer = recognizer ?: TextRecognition.getClient(
        ChineseTextRecognizerOptions.Builder().build()
    ).also { recognizer = it }

    private fun finish(cont: kotlinx.coroutines.CancellableContinuation<OcrReading>, value: OcrReading) {
        if (cont.isActive) cont.resume(value)
    }

    private fun recognize(bitmap: Bitmap, cont: kotlinx.coroutines.CancellableContinuation<OcrReading>) {
        val image = InputImage.fromBitmap(bitmap, 0)
        try {
            client().process(image)
                .addOnSuccessListener { text ->
                    bitmap.recycle()
                    finish(cont, OcrReading(linesOf(text)))
                }
                .addOnFailureListener {
                    bitmap.recycle()
                    finish(cont, OcrReading(reason = "本机文字识别失败"))
                }
        } catch (_: Throwable) {
            if (!bitmap.isRecycled) bitmap.recycle()
            finish(cont, OcrReading(reason = "本机文字识别组件不可用"))
        }
    }

    suspend fun capture(): OcrReading {
        if (Build.VERSION.SDK_INT < 30) {
            return OcrReading(reason = "需要 Android 11 或更高版本")
        }
        return suspendCancellableCoroutine { cont ->
            try {
                service.takeScreenshot(Display.DEFAULT_DISPLAY, service.mainExecutor,
                    object : AccessibilityService.TakeScreenshotCallback {
                        override fun onSuccess(screenshot: AccessibilityService.ScreenshotResult) {
                            val buffer = screenshot.hardwareBuffer
                            val bitmap = try {
                                Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace)
                                    ?.copy(Bitmap.Config.ARGB_8888, false)
                            } catch (_: Throwable) {
                                null
                            } finally {
                                runCatching { buffer.close() }
                            }
                            if (bitmap == null) {
                                finish(cont, OcrReading(reason = "系统未能提供可读的屏幕图像"))
                                return
                            }
                            recognize(bitmap, cont)
                        }

                        override fun onFailure(errorCode: Int) {
                            // 常见原因：安全页面禁止截屏、系统限频或服务已失去截屏资格。
                            finish(cont, OcrReading(reason = "系统未允许截屏（错误码 $errorCode）"))
                        }
                    })
            } catch (_: Throwable) {
                finish(cont, OcrReading(reason = "当前系统不支持无障碍截屏"))
            }
        }
    }

    companion object {
        /** 纯函数：仅提取文字行并按屏幕坐标排序，不保留位图或边界框供后续上传。 */
        internal fun linesOf(text: Text): List<String> = text.textBlocks
            .flatMap { it.lines }
            .sortedWith(compareBy<Text.Line>({ it.boundingBox?.top ?: Int.MAX_VALUE },
                { it.boundingBox?.left ?: Int.MAX_VALUE }))
            .flatMap { it.text.lines() }
            .map { it.trim() }
            .filter(String::isNotEmpty)
    }
}
