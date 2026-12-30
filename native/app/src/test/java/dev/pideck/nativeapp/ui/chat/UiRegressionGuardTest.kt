package dev.pideck.nativeapp.ui.chat

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 0.5.80 修过的几处界面回归，直接用源码守卫盯住（没有 Robolectric / ui-test，跑不了 Compose 测试）。
 *
 * 守的都是「以前真的出过问题」的点：
 * - 长计划文本/审批卡把底部输入区撑满整屏，滚不到也点不到「执行计划」；
 * - 发完消息最终回复消失（send 收尾整页拉取被流式判据 skip）；
 * - 停止按钮只画一个方块，读屏没有任何描述。
 */
class UiRegressionGuardTest {

    private fun source(relative: String): String {
        val file = File("src/main/java/dev/pideck/nativeapp/$relative")
        assertTrue("找不到源码：${file.absolutePath}", file.exists())
        return file.readText()
    }

    @Test
    fun `bottom bar caps its height and scrolls the middle`() {
        val screen = source("ui/chat/ChatScreen.kt")
        assertTrue("bottomBar 要有高度上限，否则会撑满整屏", screen.contains("heightIn(max = 360.dp)"))
        assertTrue("bottomBar 中间提示区要能滚动", screen.contains("weight(1f, fill = false)"))
        assertTrue("bottomBar 中间提示区要能滚动", screen.contains("verticalScroll(rememberScrollState())"))
    }

    @Test
    fun `ask card opens in a scrollable sheet`() {
        val ask = source("ui/chat/AskCard.kt")
        assertTrue("审批卡要抽成 ModalBottomSheet 才不会被长文本挤爆", ask.contains("ModalBottomSheet("))
        assertTrue("审批卡外壳函数 AskCardSheet 不见了", ask.contains("fun AskCardSheet("))
        val overlays = source("ui/chat/ChatOverlays.kt")
        assertTrue("ChatOverlays 没有接上 AskCardSheet", overlays.contains("AskCardSheet("))
    }

    @Test
    fun `plan action bar stays outside the scrolling middle and fixed above composer`() {
        val screen = source("ui/chat/ChatScreen.kt")
        assertTrue("计划模式固定操作栏不见了", screen.contains("执行计划"))
        assertTrue("计划模式要有退出入口", screen.contains("viewModel.leavePlanMode()"))
    }

    @Test
    fun `stop button carries a spoken label`() {
        val composer = source("ui/chat/ChatComposerParts.kt")
        assertTrue(
            "停止按钮只画了方块，必须带 contentDescription 才读得出来",
            composer.contains("contentDescription = \"停止当前任务\""),
        )
    }

    @Test
    fun `send completion forces a merge instead of being skipped`() {
        val vm = source("ui/chat/ChatViewModel.kt")
        assertTrue("send 收尾要设强制合并，否则最终回复会被流式判据跳过", vm.contains("forceNextHistoryRefresh = true"))
        assertTrue("首屏只取 1 轮", vm.contains("messagesPage(target, token, sessionId, pageSize = 1)"))
        assertTrue("翻页只取 1 轮", vm.contains("messagesPage(target, token, sessionId, pageSize = 1, before = cursor)"))
    }
}
