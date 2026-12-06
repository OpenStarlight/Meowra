package cn.starlight.meowra.browser

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.ViewConfiguration
import android.view.VelocityTracker
import android.view.View
import android.view.ViewGroup
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import cn.starlight.meowra.R
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.core.graphics.createBitmap
import kotlin.time.Duration.Companion.milliseconds

internal val BrowserDownloadScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

internal data class BrowserSettings(
    val swapButtons: Boolean = false,
    val disableCache: Boolean = false,
    val userAgent: BrowserUserAgent = BrowserUserAgent.System,
)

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

internal class BrowserHost(context: Context) : FrameLayout(context) {
    var activePage: WebView? = null
        private set
    private var previousPage: WebView? = null
    private var nextPage: WebView? = null
    var onSwipe: (Int) -> Boolean = { false }
    var onSwipePreview: (Int, Float) -> Boolean = { _, _ -> false }
    var onContentTap: () -> Boolean = { false }
    private class SwipePreview(val outgoing: WebView, val incoming: WebView, val direction: Int, var progress: Float) {
        var committed = false
    }
    private var swipePreview: SwipePreview? = null
    private var previewReturn: ValueAnimator? = null
    private var anchorX = 0f
    private var anchorY = 0f
    private var allowLeft = false
    private var allowRight = false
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
                        onContentTap()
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
            ) onContentTap()
            return false
        }
    })
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val flingDistance = maxOf(18 * resources.displayMetrics.density, touchSlop.toFloat())
    private val minimumFlingVelocity = maxOf(
        ViewConfiguration.get(context).scaledMinimumFlingVelocity,
        (400 * resources.displayMetrics.density).toInt(),
    )

    fun showPage(page: BrowserPage, previous: BrowserPage?, next: BrowserPage?) {
        val changed = page.view !== activePage
        if (changed) clearSwipePreview()
        activePage = page.view
        previousPage = previous?.view
        nextPage = next?.view
        for (warm in listOfNotNull(page, previous, next)) {
            if (warm.view.parent !== this) {
                addView(warm.view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            }
        }
        if (changed) page.view.bringToFront()
        positionAdjacentPages()
        for (i in 0 until childCount) {
            val child = getChildAt(i) as? WebView ?: continue
            val warmed = child === activePage || child === previousPage || child === nextPage
            if (child.settings.offscreenPreRaster != warmed) child.settings.offscreenPreRaster = warmed
            val visibility = if (warmed) VISIBLE else INVISIBLE
            if (child.visibility != visibility) {
                child.visibility = visibility
                if (warmed) child.onResume() else child.onPause()
            }
            child.importantForAccessibility = if (child === activePage) IMPORTANT_FOR_ACCESSIBILITY_AUTO
            else IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        page.revealWhenDrawn()
        previous?.revealWhenDrawn()
        next?.revealWhenDrawn()
    }

    private fun positionAdjacentPages() {
        if (swipePreview != null) return
        activePage?.translationX = 0f
        previousPage?.translationX = -width.toFloat()
        nextPage?.translationX = width.toFloat()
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

    override fun onDetachedFromWindow() {
        clearSwipePreview()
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
        val action = event.actionMasked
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
                val gestureInsets = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) rootWindowInsets?.systemGestureInsets else null
                val atSystemEdge = event.x <= (gestureInsets?.left?.toFloat() ?: touchSlop.toFloat()) ||
                    event.x >= width - (gestureInsets?.right?.toFloat() ?: touchSlop.toFloat())
                allowLeft = !atSystemEdge && activePage?.canScrollHorizontally(1) == false
                allowRight = !atSystemEdge && activePage?.canScrollHorizontally(-1) == false
                if (rebound != null && !atSystemEdge) {
                    stopPreviewReturn()
                    anchorX += rebound.direction * (rebound.progress * width + touchSlop)
                    startTrackingSwipe(event)
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                multiTouch = true
                if (swipePreview?.committed == false) clearSwipePreview(animate = true)
            }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> if (!multiTouch && activePage === tapPage) {
                velocityTracker?.addMovement(event)
                val dx = event.x - anchorX
                val dy = event.y - anchorY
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
        val consumed = trackingSwipe
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            if (swipePreview?.committed == false && previewReturn == null) clearSwipePreview(animate = true)
            if (action == MotionEvent.ACTION_CANCEL) tapDownTime = -1L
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
}

internal class BrowserPage(
    context: Context,
    source: String,
    backgroundColor: Int,
    settings: BrowserSettings,
    coverInitialLoad: Boolean = true,
    testMode: Boolean = false,
) {
    val view = WebView(context).apply { setBackgroundColor(backgroundColor) }
    private var appliedBackgroundColor = backgroundColor
    var historyIndex by mutableIntStateOf(0)
        private set
    var historySize by mutableIntStateOf(1)
        private set
    private var navigation = 0L
    private var mayReveal = false
    private var frameRequested = false
    private var arrivalCover: ColorDrawable? = null
    private var arrivalFade: ValueAnimator? = null
    private val cacheDir = context.cacheDir
    private val closed = AtomicBoolean(false)
    private var navigationUrl = source

    init {
        @SuppressWarnings("all")
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            allowFileAccess = false
            allowContentAccess = false
            cacheMode = if (testMode || settings.disableCache) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
            settings.userAgent.header?.let { userAgentString = it }
        }
        if (coverInitialLoad) arrivalCover = ColorDrawable(backgroundColor).also { view.foreground = it }
        view.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                navigation++
                mayReveal = false
                frameRequested = false
                navigationUrl = url
            }

            override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
                updateHistory()
                navigationUrl = url
            }

            override fun onPageCommitVisible(view: WebView, url: String) {
                updateHistory()
                if (url == view.url || url == navigationUrl) {
                    mayReveal = true
                    revealWhenDrawn()
                }
            }

            override fun onPageFinished(view: WebView, url: String) {
                if (url == view.url) {
                    if (testMode && !closed.get()) view.evaluateJavascript(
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
                    if (testMode && !closed.get()) {
                        Toast.makeText(context, R.string.config_test_load_failed, Toast.LENGTH_SHORT).show()
                    }
                    updateHistory()
                    mayReveal = true
                    revealWhenDrawn()
                }
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                (testMode && request.isForMainFrame && !request.isRedirect) ||
                request.url.scheme?.lowercase() !in listOf("https", "http", "about", "data", "blob")
        }
        if (testMode) view.setDownloadListener { _, _, _, _, _ ->
            if (!closed.get()) Toast.makeText(context, R.string.config_test_load_failed, Toast.LENGTH_SHORT).show()
        }
        if (testMode || settings.disableCache) view.loadUrl(source, mutableMapOf("Cache-Control" to "no-cache, no-store"))
        else view.loadUrl(source)
    }

    fun moveInHistory(direction: Int): Boolean {
        if (!view.canGoBackOrForward(direction)) return false
        view.goBackOrForward(direction)
        updateHistory()
        return true
    }

    private fun updateHistory() {
        if (closed.get()) return
        val history = view.copyBackForwardList()
        historySize = history.size.coerceAtLeast(1)
        historyIndex = history.currentIndex.coerceAtLeast(0)
    }

    fun canPreviewHistoryBoundary(atEnd: Boolean): Boolean =
        historyIndex == (if (atEnd) historySize - 1 else 0)

    fun updateBackground(color: Int) {
        if (appliedBackgroundColor == color) return
        appliedBackgroundColor = color
        view.setBackgroundColor(color)
        arrivalCover?.let {
            val alpha = it.alpha
            it.color = color
            it.alpha = alpha
        }
    }

    private fun clearArrivalCover() {
        val animation = arrivalFade
        arrivalFade = null
        animation?.cancel()
        if (arrivalCover != null) view.foreground = null
        arrivalCover = null
    }

    fun revealWhenDrawn() {
        if (arrivalCover == null || !mayReveal || frameRequested || closed.get() || view.visibility != View.VISIBLE) return
        if (!view.isAttachedToWindow) {
            view.post { if (view.isAttachedToWindow) revealWhenDrawn() }
            return
        }
        frameRequested = true
        view.postVisualStateCallback(navigation, object : WebView.VisualStateCallback() {
            override fun onComplete(requestId: Long) {
                if (closed.get() || requestId != navigation) return
                if (!view.isAttachedToWindow || view.visibility != View.VISIBLE) {
                    frameRequested = false
                    return
                }
                val cover = arrivalCover ?: return
                val animation = ValueAnimator.ofInt(255, 0).apply {
                    duration = 100
                    addUpdateListener { cover.alpha = it.animatedValue as Int }
                    addListener(object : AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: Animator) {
                            if (arrivalFade === animation) clearArrivalCover()
                        }
                    })
                }
                arrivalFade = animation
                animation.start()
            }
        })
    }

    fun moveToHistoryBoundary(atEnd: Boolean): Boolean {
        updateHistory()
        val offset = (if (atEnd) historySize - 1 else 0) - historyIndex
        return offset == 0 || moveInHistory(offset)
    }

    suspend fun captureImage(isSelected: () -> Boolean): BrowserImage? {
        val request = navigation
        val url = view.url ?: return null
        val host = view.parent as? BrowserHost ?: return null
        return view.captureBrowserImage(cacheDir) {
            !closed.get() && mayReveal && arrivalCover == null && navigation == request && view.url == url &&
                view.isAttachedToWindow && host.activePage === view && isSelected()
        }
    }

    fun close() {
        closed.set(true)
        clearArrivalCover()
        view.stopLoading()
        (view.parent as? ViewGroup)?.removeView(view)
        view.destroy()
    }
}
