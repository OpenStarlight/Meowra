package cn.starlight.meowra.browser

import cn.starlight.meowra.R

internal data class BrowserSettings(
    val swapButtons: Boolean = false,
    val disableCache: Boolean = false,
    val userAgent: BrowserUserAgent = BrowserUserAgent.System,
    val loadingIndicator: BrowserLoadingIndicator = BrowserLoadingIndicator.Timeout,
    val refererFix: Boolean = false,
    val operationGestures: Boolean = false,
    val historyMode: BrowserHistoryMode = BrowserHistoryMode.Auto,
    val historyCount: Int = 5,
    val historyLimitMb: Int = 512,
) {
    companion object {
        val historyLimits = listOf(64, 128, 256, 512, 1024, 2048, 4096, 0)
    }
}

internal enum class BrowserHistoryMode(val label: Int) {
    Off(R.string.browser_history_off),
    Auto(R.string.browser_history_auto),
    Links(R.string.browser_history_links),
    Images(R.string.browser_history_images),
}

internal enum class BrowserLoadingIndicator(val label: Int) {
    Off(R.string.browser_loading_indicator_off),
    Timeout(R.string.browser_loading_indicator_timeout),
    Always(R.string.browser_loading_indicator_always),
}

internal enum class BrowserUserAgent(val label: Int, val header: String?) {
    System(R.string.browser_user_agent_system, null),
    Desktop(
        R.string.browser_user_agent_desktop,
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/145.0.0.0 Safari/537.36",
    ),
    IPhone(
        R.string.browser_user_agent_iphone,
        "Mozilla/5.0 (iPhone; CPU iPhone OS 18_6 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.6 Mobile/15E148 Safari/604.1",
    ),
    IPad(
        R.string.browser_user_agent_ipad,
        "Mozilla/5.0 (iPad; CPU OS 18_6 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.6 Mobile/15E148 Safari/604.1",
    ),
}
