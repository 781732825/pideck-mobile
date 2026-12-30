package dev.pideck.nativeapp.data

/**
 * 用户填的地址是 http 明文时，给一句提示（不阻止连接）。
 *
 * 背景：局域网 `http://192.168.x.x:8765` 仍是主要用法，所以客户端不禁止明文；
 * 但地址既可能是内网也可能是公网隧道，公网走明文等于把令牌摊在路上，
 * 在配对弹窗与设置页各提示一次即可。纯函数，直接单测。
 */
fun cleartextHintFor(baseUrl: String?): String? {
    val url = baseUrl?.trim().orEmpty()
    if (!url.startsWith("http://", ignoreCase = true)) return null
    return "这个地址是 http 明文传输。只建议在可信局域网里用；走公网请改成 https 地址。"
}
