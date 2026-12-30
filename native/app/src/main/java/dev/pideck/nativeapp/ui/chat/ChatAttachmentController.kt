package dev.pideck.nativeapp.ui.chat

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.pideck.nativeapp.data.ImagePrep
import dev.pideck.nativeapp.data.PendingImage
import dev.pideck.nativeapp.data.PlatformActions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 输入框上的图片附件（选图 / 粘贴 / 删除）。
 *
 * 从 [ChatViewModel] 分出来的一块。图片只活到「发出去」为止：服务端的 `/api/chat`
 * 只从消息 parts 里取图，历史接口不回传图片，所以重拉历史之后这张图就只剩文字了
 * （协议面的既有限制，不是这里的取舍）。界面仍读 `viewModel.images` 等转发属性。
 */
internal class ChatAttachmentController(
    private val scope: CoroutineScope,
    private val platform: PlatformActions,
) {
    var images by mutableStateOf<List<PendingImage>>(emptyList())
        private set

    var imageError by mutableStateOf<String?>(null)
        private set

    /** 正在解码/压缩选中的图片（界面据此置灰发送键，别让人以为没反应）。 */
    var imageBusy by mutableStateOf(false)
        private set

    fun addImages(uris: List<Uri>) {
        if (uris.isEmpty()) return
        imageError = null
        // 解码 + 逐档重压一张原图要几十到几百毫秒，选 4 张就在主线程待几百毫秒到数秒（低端机直接 ANR）。
        // 整段挪到 IO，界面先给「正在处理…」，回来一次性写入。
        imageBusy = true
        scope.launch {
            var added = emptyList<PendingImage>()
            var failure: String? = null
            withContext(Dispatchers.IO) {
                for (uri in uris) {
                    if (images.size + added.size >= ImagePrep.MAX_COUNT) {
                        failure = "一条消息最多带 ${ImagePrep.MAX_COUNT} 张图"
                        break
                    }
                    val prepared = platform.imageFromUri(uri)
                    if (prepared == null) {
                        failure = "这张图片读不出来（或者压完还是太大）"
                        continue
                    }
                    added = added + prepared
                }
            }
            images = images + added
            imageError = failure
            imageBusy = false
        }
    }

    fun pasteImage() {
        imageError = null
        if (images.size >= ImagePrep.MAX_COUNT) {
            imageError = "一条消息最多带 ${ImagePrep.MAX_COUNT} 张图"
            return
        }
        // 解码一张几 MB 的图要几十毫秒，主线程做会卡住输入框（粘贴时最明显）。
        scope.launch {
            val prepared = withContext(Dispatchers.IO) { platform.imageFromClipboard() }
            if (prepared == null) {
                imageError = "剪贴板里没有图片"
                return@launch
            }
            images = images + prepared
        }
    }

    fun removeImage(id: String) {
        images = images.filterNot { it.id == id }
    }

    fun dismissImageError() {
        imageError = null
    }

    /** 发送时取走附件并清空（`send()` 里 `val attached = viewModel.takeImages()`）。 */
    fun takeImages(): List<PendingImage> {
        val attached = images
        images = emptyList()
        return attached
    }
}
