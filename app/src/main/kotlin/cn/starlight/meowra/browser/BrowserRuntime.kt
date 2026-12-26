package cn.starlight.meowra.browser

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.ViewConfiguration
import android.view.VelocityTracker
import android.view.View
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebBackForwardList
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.annotation.MainThread
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.graphics.createBitmap
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.webkit.Navigation
import androidx.webkit.NavigationListener
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import cn.starlight.meowra.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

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

internal suspend fun FrameLayout.copyBrowserFrame(): Bitmap? {
    if (!isAttachedToWindow || width == 0 || height == 0) return null
    var owner = context
    while (owner !is Activity && owner is ContextWrapper) owner = owner.baseContext
    val window = (owner as? Activity)?.window ?: return null
    val position = IntArray(2).also(::getLocationInWindow)
    val bounds = android.graphics.Rect(position[0], position[1], position[0] + width, position[1] + height)
    val frame = createBitmap(width, height)
    val result = CompletableDeferred<Int>()
    val abandoned = AtomicBoolean(false)
    try {
        PixelCopy.request(window, bounds, frame, {
            if (abandoned.get()) frame.recycle() else result.complete(it)
        }, Handler(Looper.getMainLooper()))
    } catch (_: IllegalArgumentException) {
        frame.recycle()
        return null
    }
    var succeeded = false
    try {
        succeeded = withTimeoutOrNull(120L.milliseconds) { result.await() } == PixelCopy.SUCCESS
        return frame.takeIf { succeeded }
    } finally {
        if (!succeeded) {
            abandoned.set(true)
            if (result.isCompleted) frame.recycle()
        }
    }
}

internal class BrowserHost(context: Context, private val lifecycle: Lifecycle) : FrameLayout(context) {
    private var current: BrowserPage? = null
    private var previous: BrowserPage? = null
    private var next: BrowserPage? = null
    private var routeActive = false
    private val lifecycleObserver = LifecycleEventObserver { _, _ -> updateRendering() }
    val activePage: WebView? get() = current?.view
    var onSwipe: (Int) -> Boolean = { false }
    var onSwipePreview: (Int, Float) -> Boolean = { _, _ -> false }
    var onSwipeUp: (() -> Unit)? = null
    var onContentTap: (() -> Boolean)? = null
    private class SwipePreview(val outgoing: WebView, val incoming: WebView, val direction: Int, var progress: Float) {
        var committed = false
    }
    private var swipePreview: SwipePreview? = null
    private var previewReturn: ValueAnimator? = null
    private var discardPage: WebView? = null
    private var discardAnimation: ValueAnimator? = null
    private var ignoreTouchUntilUp = false
    private var anchorX = 0f
    private var anchorY = 0f
    private var allowLeft = false
    private var allowRight = false
    private var allowUp = false
    private var multiTouch = false
    private var trackingSwipe = false
    private var velocityTracker: VelocityTracker? = null
    private var tapPage: WebView? = null
    private var tapUrl: String? = null
    private var tapDownTime = -1L
    private var toggledTap: Triple<Long, WebView, String?>? = null
    private val tapDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onSingleTapUp(event: MotionEvent): Boolean {
            val page = tapPage ?: return false
            val downTime = event.downTime
            val url = tapUrl
            if (page !== activePage || downTime != tapDownTime || !isAttachedToWindow ||
                page.parent !== this@BrowserHost || page.url != url
            ) return false
            val hit = page.hitTestResult.type
            if (hit == WebView.HitTestResult.UNKNOWN_TYPE || hit == WebView.HitTestResult.IMAGE_TYPE) {
                val result = Handler(Looper.getMainLooper()) { message ->
                    if (isAttachedToWindow && page === activePage && page.parent === this@BrowserHost &&
                        tapDownTime == downTime && page.url == url && message.data.getString("url").isNullOrEmpty() &&
                        onContentTap?.invoke() == true
                    ) toggledTap = Triple(downTime, page, url)
                    true
                }
                page.requestFocusNodeHref(result.obtainMessage())
            }
            return false
        }

        override fun onDoubleTap(event: MotionEvent): Boolean {
            // 双击缩放时撤销第一下对工具栏的切换
            val (downTime, page, url) = toggledTap ?: return false
            if (event.downTime == downTime && page === tapPage && page === activePage && isAttachedToWindow &&
                page.parent === this@BrowserHost && page.url == url
            ) onContentTap?.invoke()
            return false
        }
    })
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val flingDistance = maxOf(18 * resources.displayMetrics.density, touchSlop.toFloat())
    private val discardDistance = maxOf(48 * resources.displayMetrics.density, touchSlop.toFloat())
    private val minimumFlingVelocity = maxOf(
        ViewConfiguration.get(context).scaledMinimumFlingVelocity,
        (400 * resources.displayMetrics.density).toInt(),
    )

    fun showPage(page: BrowserPage?, previous: BrowserPage?, next: BrowserPage?) {
        if (page !== current || previous !== this.previous || next !== this.next) {
            clearSwipePreview()
            clearDiscardPreview()
            if (page !== current) resetTap()
            val attached = listOfNotNull(current, this.previous, this.next)
            current = page
            this.previous = previous
            this.next = next
            for (old in attached) {
                if (old === page || old === previous || old === next) continue
                old.setRendering(false)
                removeView(old.view)
            }
            for (visible in listOfNotNull(page, previous, next)) {
                if (visible.view.parent !== this) {
                    (visible.view.parent as? BrowserHost)?.let { oldHost ->
                        oldHost.forgetPage(visible)
                        oldHost.removeView(visible.view)
                    }
                    addView(visible.view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                }
                visible.view.importantForAccessibility = if (visible === page) IMPORTANT_FOR_ACCESSIBILITY_AUTO
                else IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            }
            page?.view?.bringToFront()
        }
        positionAdjacentPages()
        updateRendering()
    }

    fun setRouteActive(active: Boolean) {
        if (routeActive == active) return
        routeActive = active
        updateRendering()
    }

    fun forgetPage(page: BrowserPage) {
        if (current === page) current = null
        if (previous === page) previous = null
        if (next === page) next = null
        clearDiscardPreview()
        if (tapPage === page.view) resetTap()
        if (swipePreview?.let { it.incoming === page.view || it.outgoing === page.view } == true) clearSwipePreview()
    }

    private fun resetTap() {
        tapPage = null
        tapUrl = null
        tapDownTime = -1L
        toggledTap = null
    }

    private fun updateRendering(attached: Boolean = isAttachedToWindow) {
        val resumed = attached && routeActive && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        if (!resumed) {
            clearSwipePreview()
            clearDiscardPreview()
            resetTap()
        }
        current?.setRendering(resumed)
        previous?.let {
            it.setRendering(resumed, resumed && current?.historyIndex == 0 && it.canPreviewHistoryBoundary(atEnd = true))
        }
        next?.let {
            it.setRendering(resumed, resumed && current?.canPreviewHistoryBoundary(atEnd = true) == true &&
                it.canPreviewHistoryBoundary(atEnd = false))
        }
    }

    private fun positionAdjacentPages() {
        if (swipePreview != null || discardPage != null) return
        activePage?.translationX = 0f
        previous?.view?.translationX = -width.toFloat()
        next?.view?.translationX = width.toFloat()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        positionAdjacentPages()
    }

    fun previewSwipe(incoming: WebView, direction: Int, travel: Float): Boolean {
        val outgoing = activePage ?: return false
        if (width == 0 || !incoming.isLaidOut || incoming.parent !== this) return false
        val progress = (travel / width).coerceIn(0f, 1f)
        val preview = swipePreview?.takeIf {
            it.incoming === incoming && it.outgoing === outgoing && it.direction == direction
        } ?: run {
            clearSwipePreview()
            outgoing.bringToFront()
            SwipePreview(outgoing, incoming, direction, progress).also { swipePreview = it }
        }
        positionSwipePreview(preview, progress)
        return true
    }

    fun isPreviewing(page: WebView) = swipePreview?.incoming === page

    fun hasCommittedPreview(direction: Int) = swipePreview?.let { it.committed && it.direction == direction } == true

    fun takeSwipePreview(outgoing: WebView, incoming: WebView, direction: Int): Float {
        val preview = swipePreview
        if (preview == null || (!preview.committed && previewReturn == null) || preview.outgoing !== outgoing ||
            preview.incoming !== incoming || preview.direction != direction
        ) {
            clearSwipePreview()
            return 0f
        }
        swipePreview = null
        stopPreviewReturn()
        return preview.progress
    }

    private fun positionSwipePreview(preview: SwipePreview, progress: Float) {
        preview.progress = progress
        placePagePair(preview.outgoing, preview.incoming, preview.direction, progress)
    }

    fun placePagePair(outgoing: View, incoming: WebView, direction: Int, progress: Float) {
        val distance = direction * width
        val shift = (distance * progress).roundToInt()
        outgoing.translationX = -shift.toFloat()
        incoming.translationX = (distance - shift).toFloat()
    }

    private fun stopPreviewReturn() {
        val animation = previewReturn
        previewReturn = null
        animation?.cancel()
    }

    fun clearSwipePreview(animate: Boolean = false) {
        val preview = swipePreview ?: return
        stopPreviewReturn()
        if (animate && preview.progress > 0f && isAttachedToWindow) {
            val animation = ValueAnimator.ofFloat(preview.progress, 0f).apply {
                duration = 140
                addUpdateListener { positionSwipePreview(preview, it.animatedValue as Float) }
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        if (previewReturn === animation) {
                            previewReturn = null
                            clearSwipePreview()
                        }
                    }
                })
            }
            previewReturn = animation
            animation.start()
        } else {
            swipePreview = null
            positionAdjacentPages()
        }
    }

    private fun clearDiscardPreview() {
        val page = discardPage ?: return
        discardPage = null
        val animation = discardAnimation
        discardAnimation = null
        animation?.cancel()
        page.translationY = 0f
        positionAdjacentPages()
    }

    private fun finishDiscardPreview(commit: Boolean) {
        val page = discardPage ?: return
        if (discardAnimation != null) return
        val animation = ValueAnimator.ofFloat(page.translationY, if (commit) -height.toFloat() else 0f).apply {
            duration = if (commit) 190L else 160L
            addUpdateListener { page.translationY = it.animatedValue as Float }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (discardAnimation !== animation) return
                    discardAnimation = null
                    if (commit && activePage === page && page.url == tapUrl && routeActive) onSwipeUp?.invoke()
                    clearDiscardPreview()
                }
            })
        }
        discardAnimation = animation
        animation.start()
    }

    private fun trackDiscard(event: MotionEvent, dx: Float, dy: Float): Boolean {
        val page = activePage ?: return false
        if (discardPage == null) {
            if (!allowUp || trackingSwipe || onSwipeUp == null || -dy <= touchSlop ||
                -dy <= abs(dx) * 1.5f || page.canScrollVertically(1)
            ) return false
            clearSwipePreview()
            startTrackingSwipe(event)
            discardPage = page
            if (current?.historySize == 1) {
                (next ?: previous)?.takeIf { it.canPreviewHistoryBoundary(atEnd = next == null) }
                    ?.view?.takeIf { it.isLaidOut && it.parent === this }?.translationX = 0f
            }
            page.bringToFront()
        }
        page.translationY = -(maxOf(0f, -dy - touchSlop).coerceAtMost(height.toFloat()))
        if (event.actionMasked == MotionEvent.ACTION_UP) {
            val upwardVelocity = velocityTracker?.run {
                computeCurrentVelocity(1000)
                -yVelocity
            } ?: 0f
            val commit = -dy >= discardDistance && -dy > abs(dx) * 1.5f &&
                (upwardVelocity >= minimumFlingVelocity ||
                    (-dy >= discardDistance * 2f && upwardVelocity > -minimumFlingVelocity))
            finishDiscardPreview(commit)
        }
        return true
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        lifecycle.addObserver(lifecycleObserver)
        updateRendering(attached = true)
    }

    override fun onDetachedFromWindow() {
        lifecycle.removeObserver(lifecycleObserver)
        updateRendering(attached = false)
        velocityTracker?.recycle()
        velocityTracker = null
        super.onDetachedFromWindow()
    }

    private fun startTrackingSwipe(event: MotionEvent) {
        if (trackingSwipe) return
        val cancel = MotionEvent.obtain(event)
        cancel.action = MotionEvent.ACTION_CANCEL
        super.dispatchTouchEvent(cancel)
        tapDetector.onTouchEvent(cancel)
        cancel.recycle()
        parent?.requestDisallowInterceptTouchEvent(true)
        trackingSwipe = true
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (onContentTap == null) return super.dispatchTouchEvent(event)
        val action = event.actionMasked
        if (action == MotionEvent.ACTION_DOWN) ignoreTouchUntilUp = discardAnimation != null
        if (ignoreTouchUntilUp) {
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) ignoreTouchUntilUp = false
            return true
        }
        when (action) {
            MotionEvent.ACTION_DOWN -> {
                val rebound = if (previewReturn != null) swipePreview else null
                tapPage = activePage
                tapUrl = activePage?.url
                tapDownTime = event.downTime
                velocityTracker?.recycle()
                velocityTracker = VelocityTracker.obtain().also { it.addMovement(event) }
                anchorX = event.x
                anchorY = event.y
                multiTouch = false
                trackingSwipe = false
                val gestureInsets = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ViewCompat.getRootWindowInsets(this)?.getInsets(WindowInsetsCompat.Type.systemGestures())
                } else null
                val atSystemEdge = event.x <= (gestureInsets?.left?.toFloat() ?: touchSlop.toFloat()) ||
                    event.x >= width - (gestureInsets?.right?.toFloat() ?: touchSlop.toFloat())
                allowLeft = !atSystemEdge && activePage?.canScrollHorizontally(1) == false
                allowRight = !atSystemEdge && activePage?.canScrollHorizontally(-1) == false
                allowUp = onSwipeUp != null && !atSystemEdge && rebound == null &&
                    event.y < height - (gestureInsets?.bottom?.toFloat() ?: touchSlop.toFloat()) &&
                    activePage?.canScrollVertically(1) == false
                if (rebound != null && !atSystemEdge) {
                    stopPreviewReturn()
                    anchorX += rebound.direction * (rebound.progress * width + touchSlop)
                    startTrackingSwipe(event)
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                multiTouch = true
                if (swipePreview?.committed == false) clearSwipePreview(animate = true)
                finishDiscardPreview(commit = false)
            }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> if (!multiTouch && activePage === tapPage) {
                velocityTracker?.addMovement(event)
                val dx = event.x - anchorX
                val dy = event.y - anchorY
                if (!trackDiscard(event, dx, dy)) trackHorizontalSwipe(event, dx, dy)
            }
        }
        val consumed = trackingSwipe
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            if (swipePreview?.committed == false && previewReturn == null) clearSwipePreview(animate = true)
            if (action == MotionEvent.ACTION_CANCEL) {
                tapDownTime = -1L
                finishDiscardPreview(commit = false)
            }
            trackingSwipe = false
            velocityTracker?.recycle()
            velocityTracker = null
            if (consumed) parent?.requestDisallowInterceptTouchEvent(false)
        }
        val handled = consumed || super.dispatchTouchEvent(event) || action == MotionEvent.ACTION_DOWN
        if (!consumed) tapDetector.onTouchEvent(event)
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_CANCEL) toggledTap = null
        return handled
    }

    private fun trackHorizontalSwipe(event: MotionEvent, dx: Float, dy: Float) {
        val action = event.actionMasked
        val direction = if (dx < 0) -1 else 1
        val travel = (abs(dx) - touchSlop).coerceAtLeast(0f)
        val allowed = (trackingSwipe || abs(dx) > abs(dy) * 1.5f) &&
            (if (direction < 0) allowLeft else allowRight)
        if (allowed && travel > 0f && (action == MotionEvent.ACTION_MOVE || trackingSwipe || swipePreview != null) &&
            onSwipePreview(-direction, travel)
        ) {
            startTrackingSwipe(event)
        } else if (action == MotionEvent.ACTION_MOVE && swipePreview?.committed == false) {
            clearSwipePreview()
        }
        if (action == MotionEvent.ACTION_UP && allowed && travel > 0f && width > 0) {
            val releaseVelocity = velocityTracker?.run {
                computeCurrentVelocity(1000)
                if (abs(xVelocity) > abs(yVelocity) * 1.5f) xVelocity * direction else 0f
            } ?: 0f
            val fling = abs(dx) >= flingDistance && releaseVelocity >= minimumFlingVelocity
            val pastHalf = travel >= width / 2f && releaseVelocity > -minimumFlingVelocity
            if (fling || pastHalf) {
                val preview = swipePreview?.takeIf { it.direction == -direction }
                preview?.committed = true
                if (onSwipe(-direction)) {
                    startTrackingSwipe(event)
                } else {
                    preview?.committed = false
                }
            }
        }
    }
}

private object BrowserFeatures {
    val navigation = WebViewFeature.isFeatureSupported(WebViewFeature.NAVIGATION_LISTENER)
    val favicons = WebViewFeature.isFeatureSupported(WebViewFeature.DOWNLOAD_FAVICONS_ENABLED)
    val backForwardCache = WebViewFeature.isFeatureSupported(WebViewFeature.BACK_FORWARD_CACHE)
    val cookies = WebViewFeature.isFeatureSupported(WebViewFeature.COOKIE_INTERCEPT)
    val main = Handler(Looper.getMainLooper())
}

internal class BrowserPage(
    context: Context,
    backgroundColor: Int,
    settings: BrowserSettings,
    coverInitialLoad: Boolean = true,
    testMode: Boolean = false,
    private val pixiv: Boolean = false,
    initialUrl: String? = null,
    val recording: BrowserHistoryRecording.Page? = null,
    val savedImage: BrowserHistoryImage? = null,
    onRendererGone: (BrowserPage) -> Unit,
) {
    var initialUrl = initialUrl
        private set
    val pixivOriginal get() = if (pixiv) initialUrl else null
    private var appliedBackgroundColor = backgroundColor
    var historyIndex by mutableIntStateOf(0)
        private set
    var historySize by mutableIntStateOf(1)
        private set
    private val discardedHistory = mutableMapOf<Int, String?>()
    var awaitingResponseSince by mutableStateOf<Long?>(null)
        private set
    var loadFinished by mutableStateOf(false)
        private set
    private var navigation = 0L
    private var mayReveal = false
    private var frameRequest = 0L
    private var frameRequested = false
    private var rendering = true
    private var preRaster = false
    private var arrivalCover: ColorDrawable? = null
    private val closed = AtomicBoolean(false)
    @Volatile private var pageRequest: BrowserPageRequest? = null
    private var historyCapture: Job? = null
    val bypassCache = testMode || settings.disableCache || savedImage != null
    private val refererFix = settings.refererFix || pixiv
    private var loadingWithReferer = false
    private var navigationUrl: String? = null
    private val observesNavigation get() = BrowserFeatures.navigation
    private var awaitingNavigation: Navigation? = null
    private var legacyWaitingUrl: String? = null
    private var loadFailed = false
    val hasVisibleContent get() = !closed.get() && !loadFailed && mayReveal && arrivalCover == null
    val needsPixivRetry: Boolean
        get() = pixivOriginal != null && (loadFailed || awaitingResponseSince != null)

    private val webView = lazy(LazyThreadSafetyMode.NONE) {
        WebView(context).also { view ->
            view.setBackgroundColor(appliedBackgroundColor)
            configureView(view, context, settings, coverInitialLoad, testMode, onRendererGone)
            initialUrl?.let { loadIntoView(view, BrowserPageRequest(it, SystemClock.elapsedRealtime())) }
        }
    }
    val view: WebView by webView
    val hasStarted get() = webView.isInitialized()
    val isClosed get() = closed.get()

    init {
        if (initialUrl == null) webView.value else recording?.resolvedLink(initialUrl)
    }

    @MainThread
    fun preload() {
        if (closed.get() || hasStarted) return
        view.onPause()
        rendering = false
    }

    private fun configureView(
        view: WebView, context: Context, settings: BrowserSettings, coverInitialLoad: Boolean,
        testMode: Boolean, onRendererGone: (BrowserPage) -> Unit,
    ) {
        @SuppressWarnings("all")
        view.settings.apply {
            javaScriptEnabled = savedImage == null
            domStorageEnabled = savedImage == null
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            allowFileAccess = false
            allowContentAccess = false
            cacheMode = if (bypassCache) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
            settings.userAgent.header?.let { userAgentString = it }
            if (BrowserFeatures.favicons) WebSettingsCompat.setDownloadFaviconsEnabled(this, false)
            if (BrowserFeatures.backForwardCache) WebSettingsCompat.setBackForwardCacheEnabled(this, !bypassCache)
            if (BrowserFeatures.cookies) WebSettingsCompat.setCookiesIncludedInShouldInterceptRequest(this, true)
        }
        val userAgent = view.settings.userAgentString
        if (coverInitialLoad) arrivalCover = ColorDrawable(appliedBackgroundColor).also { view.foreground = it }
        if (observesNavigation) {
            // WebView 在主线程发出导航回调，直接处理可避免把旧回调排到新加载之后
            WebViewCompat.addNavigationListener(view, { task ->
                if (Looper.myLooper() == Looper.getMainLooper()) task.run()
                else BrowserFeatures.main.post(task)
            }, object : NavigationListener {
                override fun onNavigationStarted(navigation: Navigation) {
                    if (closed.get()) return
                    if (navigation.isSameDocument) {
                        if (awaitingNavigation == null && !navigation.wasInitiatedByPage()) awaitingResponseSince = null
                        return
                    }
                    if (awaitingNavigation != null || awaitingResponseSince == null || navigation.wasInitiatedByPage()) {
                        awaitingResponseSince = SystemClock.elapsedRealtime()
                    }
                    awaitingNavigation = navigation
                }

                override fun onNavigationCompleted(navigation: Navigation) {
                    if (!closed.get() && awaitingNavigation === navigation) {
                        awaitingNavigation = null
                        awaitingResponseSince = null
                        if (!navigation.didCommit() || navigation.didCommitErrorPage()) loadFinished = true
                    }
                }
            })
        }
        view.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                if (savedImage != null) {
                    val headers = mapOf("Cache-Control" to "no-store")
                    if (!closed.get() && request.isForMainFrame && request.method == "GET" &&
                        request.url.toString().substringBefore('#') == initialUrl?.substringBefore('#')
                    ) {
                        runCatching { savedImage.open() }.getOrNull()?.let { stream ->
                            return WebResourceResponse(savedImage.mime, null, 200, "OK", headers, stream)
                        }
                    }
                    return WebResourceResponse("text/plain", "UTF-8", 404, "Not Found", headers, "".byteInputStream())
                }
                if (!request.isForMainFrame || request.method != "GET") return null
                val load = pageRequest ?: return null
                val address = request.url.toString()
                val response = load.interceptMainGet(
                    context, address, request.requestHeaders, userAgent, bypassCache, refererFix, BrowserFeatures.cookies, recording,
                    onImageRead = {
                        // WebView 可能补上末尾斜杠或去掉片段，保留实际请求的地址用于核对
                        BrowserFeatures.main.post {
                            if (!closed.get() && pageRequest === load &&
                                (navigationUrl == load.url || navigationUrl?.substringBefore('#') == address.substringBefore('#'))
                            ) loadFinished = true
                        }
                    },
                ) { target ->
                    BrowserFeatures.main.post {
                        if (!closed.get() && pageRequest === load) {
                            BrowserWarmup.warmDns(target.url)
                            loadIntoView(view, target)
                        }
                    }
                }
                // 无正文时可能没有完成回调，重定向已经切换到新的请求
                if (response != null && response.statusCode in 204..205) BrowserFeatures.main.post {
                    if (!closed.get() && pageRequest === load) {
                        loadFinished = true
                        finishLegacyWait()
                    }
                }
                return response
            }

            override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                if (closed.get()) return
                historyCapture?.cancel()
                historyCapture = null
                loadFinished = false
                loadFailed = false
                if (!observesNavigation) {
                    legacyWaitingUrl = url
                    if (awaitingResponseSince == null) awaitingResponseSince = SystemClock.elapsedRealtime()
                }
                navigation++
                mayReveal = false
                frameRequested = false
                frameRequest++
                navigationUrl = url
            }

            override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
                updateHistory()
                navigationUrl = url
            }

            override fun onPageCommitVisible(view: WebView, url: String) {
                finishLegacyWait(url)
                updateHistory()
                if (url == view.url || url == navigationUrl) {
                    loadingWithReferer = false
                    mayReveal = true
                    revealWhenDrawn()
                }
            }

            override fun onPageFinished(view: WebView, url: String) {
                finishLegacyWait(url)
                if (!closed.get() && url == view.url) {
                    loadFinished = true
                    if (recording != null && savedImage == null && !loadFailed && pageRequest?.canRecord(url) != false) {
                        val history = view.copyBackForwardList()
                        val index = history.currentIndex.coerceAtLeast(0)
                        if (index !in discardedHistory) {
                            recording.committed(index, url, history.size.coerceAtLeast(1))?.let { entry ->
                                captureHistoryImage(entry, url)
                            }
                        }
                    }
                    if (testMode) view.evaluateJavascript(
                        """
                        (function () {
                            if (!/^(?:application|text)\/(?:json|[^;]+\+json)$/i.test(document.contentType)) return;
                            var formatter = document.querySelector('.json-formatter-container');
                            if (formatter) formatter.style.setProperty('display', 'none', 'important');
                            var text = document.querySelector('pre');
                            if (text) text.style.userSelect = 'text';
                        })()
                        """.trimIndent(), null,
                    )
                    mayReveal = true
                    revealWhenDrawn()
                }
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) {
                    loadFailed = true
                    loadFinished = true
                    finishLegacyWait(request.url.toString())
                    if (testMode && !closed.get()) {
                        Toast.makeText(context, R.string.config_test_load_failed, Toast.LENGTH_SHORT).show()
                    }
                    updateHistory()
                    mayReveal = true
                    revealWhenDrawn()
                }
            }

            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, errorResponse: WebResourceResponse) {
                if (request.isForMainFrame) {
                    loadFailed = true
                    loadFinished = true
                    finishLegacyWait(request.url.toString())
                }
            }

            override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
                handler.cancel()
                if (error.url == navigationUrl || error.url == pixivOriginal) {
                    loadFailed = true
                    loadFinished = true
                }
                finishLegacyWait(error.url)
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                if (!closed.get()) {
                    close(rendererGone = true)
                    onRendererGone(this@BrowserPage)
                }
                return true
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val blocked = savedImage != null || (testMode && request.isForMainFrame && !request.isRedirect) ||
                    request.url.scheme?.lowercase() !in listOf("https", "http", "about", "data", "blob")
                if (!blocked && !closed.get() && refererFix && !loadingWithReferer &&
                    request.isForMainFrame && request.isRedirect && request.method == "GET"
                ) {
                    val target = request.url.toString()
                    if (imageReferer(target) != null) {
                        // 只接管跳到图床的这一跳，沿用原请求的计时，不再请求随机接口
                        val since = awaitingResponseSince ?: SystemClock.elapsedRealtime()
                        val current = navigation
                        return view.post {
                            if (!closed.get() && current == navigation) loadIntoView(view, BrowserPageRequest(target, since))
                        }
                    }
                }
                if (!closed.get() && !observesNavigation && request.isForMainFrame) {
                    if (request.isRedirect && awaitingResponseSince != null) {
                        if (blocked) finishLegacyWait() else legacyWaitingUrl = request.url.toString()
                    } else if (!blocked && !request.isRedirect) {
                        val url = request.url.toString()
                        if (url.substringBefore('#') != view.url?.substringBefore('#')) {
                            legacyWaitingUrl = url
                            awaitingResponseSince = SystemClock.elapsedRealtime()
                        }
                    }
                }
                return blocked
            }
        }
        view.setDownloadListener { url, _, _, _, _ ->
            if (url == navigationUrl) loadFinished = true
            finishLegacyWait(url)
            if (testMode && !closed.get()) Toast.makeText(context, R.string.config_test_load_failed, Toast.LENGTH_SHORT).show()
        }
    }

    private fun captureHistoryImage(entry: BrowserHistoryRecording.Entry, url: String) {
        val target = recording ?: return
        if (historyCapture?.isActive == true) return
        val current = navigation
        historyCapture = CoroutineScope(Dispatchers.Main.immediate).launch {
            // 网页内嵌的图片沿用普通保存逻辑，只读取当前 WebView，绝不补发请求
            val image = view.captureBrowserImage(view.context.cacheDir, false, refererFix, {}, {}) {
                !closed.get() && navigation == current && view.url == url
            } ?: return@launch
            try {
                withContext(Dispatchers.IO) { target.save(entry, image) }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
            } finally {
                image.file.delete()
            }
        }
    }

    fun reloadSavedPage() {
        if (closed.get()) return
        initialUrl?.let { loadIntoView(view, BrowserPageRequest(it, SystemClock.elapsedRealtime())) }
    }

    @MainThread
    fun loadInitial(url: String, awaitingSince: Long = SystemClock.elapsedRealtime()) {
        if (closed.get() || initialUrl != null) return
        initialUrl = url
        recording?.resolvedLink(url)
        loadIntoView(view, BrowserPageRequest(url, awaitingSince))
    }

    private fun loadIntoView(view: WebView, request: BrowserPageRequest) {
        val url = request.url
        val referer = if (refererFix) imageReferer(url) else null
        pageRequest?.cancel()
        pageRequest = request
        loadFailed = false
        loadFinished = false
        awaitingResponseSince = request.startedAt
        awaitingNavigation = null
        if (!observesNavigation) legacyWaitingUrl = url
        navigationUrl = url
        loadingWithReferer = referer != null
        if (bypassCache || referer != null) {
            view.loadUrl(url, mutableMapOf<String, String>().apply {
                if (bypassCache) put("Cache-Control", "no-cache, no-store")
                if (referer != null) put("Referer", referer)
            })
        } else view.loadUrl(url)
    }

    private fun finishLegacyWait(url: String? = null) {
        if (observesNavigation || closed.get() || awaitingResponseSince == null) return
        val waiting = legacyWaitingUrl ?: return
        if (url != null && url != waiting && (url != view.url || waiting != view.originalUrl)) {
            val expected = Uri.parse(waiting)
            val actual = Uri.parse(url)
            if (!expected.isHierarchical || !actual.isHierarchical ||
                !expected.scheme.equals(actual.scheme, ignoreCase = true) ||
                !expected.encodedAuthority.equals(actual.encodedAuthority, ignoreCase = true) ||
                expected.encodedPath.orEmpty().ifEmpty { "/" } != actual.encodedPath.orEmpty().ifEmpty { "/" } ||
                expected.encodedQuery != actual.encodedQuery || expected.encodedFragment != actual.encodedFragment
            ) return
        }
        legacyWaitingUrl = null
        awaitingResponseSince = null
    }

    fun canMoveInHistory(direction: Int): Boolean {
        if (closed.get()) return false
        if (discardedHistory.isEmpty()) return view.canGoBackOrForward(direction)
        val history = view.copyBackForwardList()
        return visibleHistoryEntries(history).any {
            if (direction < 0) it < history.currentIndex else it > history.currentIndex
        }
    }

    fun moveInHistory(direction: Int): Boolean {
        if (closed.get()) return false
        val offset = if (discardedHistory.isEmpty()) direction else {
            val history = view.copyBackForwardList()
            val visible = visibleHistoryEntries(history)
            val target = if (direction < 0) visible.lastOrNull { it < history.currentIndex }
            else visible.firstOrNull { it > history.currentIndex }
            (target ?: return false) - history.currentIndex
        }
        if (!view.canGoBackOrForward(offset)) return false
        view.goBackOrForward(offset)
        updateHistory()
        return true
    }

    fun discardHistoryEntry(): Boolean {
        if (closed.get()) return false
        val history = view.copyBackForwardList()
        val current = history.currentIndex
        val visible = visibleHistoryEntries(history)
        if (current !in visible) return false
        val destination = visible.firstOrNull { it > current } ?: visible.lastOrNull { it < current } ?: return false
        if (!view.canGoBackOrForward(destination - current)) return false
        discardedHistory[current] = history.getItemAtIndex(current)?.url
        recording?.discard(current)
        view.goBackOrForward(destination - current)
        updateHistory()
        return true
    }

    private fun visibleHistoryEntries(history: WebBackForwardList): List<Int> {
        discardedHistory.entries.removeAll { (index, url) ->
            index >= history.size || history.getItemAtIndex(index)?.url != url
        }
        return (0 until history.size).filterNot { it in discardedHistory }
    }

    private fun updateHistory() {
        if (closed.get()) return
        val history = view.copyBackForwardList()
        if (discardedHistory.isEmpty()) {
            historySize = history.size.coerceAtLeast(1)
            historyIndex = history.currentIndex.coerceAtLeast(0)
        } else {
            val visible = visibleHistoryEntries(history)
            historySize = visible.size.coerceAtLeast(1)
            historyIndex = visible.count { it < history.currentIndex }.coerceAtMost(historySize - 1)
        }
    }

    fun canPreviewHistoryBoundary(atEnd: Boolean): Boolean =
        historyIndex == (if (atEnd) historySize - 1 else 0)

    fun updateBackground(color: Int) {
        if (closed.get() || appliedBackgroundColor == color) return
        appliedBackgroundColor = color
        if (webView.isInitialized()) view.setBackgroundColor(color)
        arrivalCover?.color = color
    }

    fun setRendering(resumed: Boolean, preRaster: Boolean = false) {
        if (closed.get()) return
        if (this.preRaster != preRaster) {
            this.preRaster = preRaster
            view.settings.offscreenPreRaster = preRaster
        }
        if (rendering != resumed) {
            rendering = resumed
            if (resumed) view.onResume()
            else {
                view.onPause()
                frameRequested = false
                frameRequest++
            }
        }
        if (resumed) revealWhenDrawn()
    }

    private fun revealWhenDrawn() {
        if (arrivalCover == null || !mayReveal || frameRequested ||
            closed.get() || !rendering || view.visibility != View.VISIBLE
        ) return
        if (!view.isAttachedToWindow) {
            view.post { if (view.isAttachedToWindow) revealWhenDrawn() }
            return
        }
        frameRequested = true
        view.postVisualStateCallback(++frameRequest, object : WebView.VisualStateCallback() {
            override fun onComplete(requestId: Long) {
                if (closed.get() || requestId != frameRequest) return
                if (!view.isAttachedToWindow || view.visibility != View.VISIBLE) {
                    frameRequested = false
                    return
                }
                view.foreground = null
                arrivalCover = null
            }
        })
    }

    fun moveToHistoryBoundary(atEnd: Boolean): Boolean {
        if (closed.get()) return false
        updateHistory()
        return moveToHistoryIndex(if (atEnd) historySize - 1 else 0)
    }

    fun moveToHistoryIndex(index: Int): Boolean {
        if (closed.get()) return false
        val history = view.copyBackForwardList()
        val target = if (discardedHistory.isEmpty()) {
            index.takeIf { it in 0 until history.size.coerceAtLeast(1) }
        } else {
            visibleHistoryEntries(history).getOrNull(index)
        } ?: return false
        val offset = target - history.currentIndex.coerceAtLeast(0)
        if (offset == 0) return true
        if (!view.canGoBackOrForward(offset)) return false
        view.goBackOrForward(offset)
        updateHistory()
        return true
    }

    suspend fun captureImage(
        highQualitySave: Boolean, onDownloadProgress: (Float?) -> Unit, onDownloadFinished: () -> Unit, isSelected: () -> Boolean,
    ): BrowserImage? {
        if (closed.get()) return null
        val request = navigation
        val url = view.url ?: return null
        val host = view.parent as? BrowserHost ?: return null
        val current = {
            hasVisibleContent && navigation == request && view.url == url &&
                view.isAttachedToWindow && host.activePage === view && isSelected()
        }
        if (savedImage != null) return if (current()) savedImage.copyForGallery(view.context.cacheDir, current) else null
        return view.captureBrowserImage(view.context.cacheDir, highQualitySave, refererFix, onDownloadProgress, onDownloadFinished, pixivOriginal, current)
    }

    @MainThread
    fun close(rendererGone: Boolean = false) {
        if (!closed.compareAndSet(false, true)) return
        historyCapture?.cancel()
        loadFinished = true
        pageRequest?.cancel()
        pageRequest = null
        if (!webView.isInitialized()) return
        awaitingResponseSince = null
        awaitingNavigation = null
        legacyWaitingUrl = null
        if (arrivalCover != null) view.foreground = null
        arrivalCover = null
        (view.parent as? BrowserHost)?.forgetPage(this)
        if (!rendererGone) view.stopLoading()
        (view.parent as? ViewGroup)?.removeView(view)
        view.destroy()
    }
}
