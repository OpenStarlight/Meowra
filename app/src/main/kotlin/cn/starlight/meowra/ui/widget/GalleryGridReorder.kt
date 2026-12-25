package cn.starlight.meowra.ui.widget

import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.grid.LazyGridItemInfo
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Composable
internal fun <T> rememberGalleryGridReorder(
    gridState: LazyGridState,
    items: List<T>,
    key: (T) -> String,
    canMove: (String, String) -> Boolean = { _, _ -> true },
    onReorder: suspend (List<String>) -> Boolean,
): GalleryGridReorder {
    val orderedIds = remember(items, key) {
        object : AbstractList<String>() {
            override val size get() = items.size
            override fun get(index: Int) = key(items[index])
        }
    }
    val source = rememberUpdatedState<List<String>>(orderedIds)
    val move = rememberUpdatedState(canMove)
    val commit = rememberUpdatedState(onReorder)
    val scope = rememberCoroutineScope()
    val reorder = remember(gridState) { GalleryGridReorder(gridState, source, move, commit, scope) }
    SideEffect { reorder.clearCommittedOrder() }
    val edge = with(LocalDensity.current) { 48.dp.toPx() }
    LaunchedEffect(reorder, reorder.draggedId, edge) {
        if (reorder.draggedId == null) return@LaunchedEffect
        gridState.scroll(MutatePriority.UserInput) {
            var lastFrame = withFrameNanos { it }
            while (reorder.draggedId != null) {
                val frame = withFrameNanos { it }
                val seconds = ((frame - lastFrame) / 1_000_000_000f).coerceIn(0f, 0.05f)
                val distance = reorder.edgeScrollDelta(edge) * seconds
                reorder.moveUnderPointer(distance)
                if (distance != 0f && scrollBy(distance) != 0f) reorder.moveUnderPointer(distance)
                lastFrame = frame
            }
        }
    }
    return reorder
}

@Composable
internal fun Modifier.galleryGridReorder(
    reorder: GalleryGridReorder,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    onLongPress: (String) -> Unit,
    canDragImmediately: (String) -> Boolean,
): Modifier {
    val direction = LocalLayoutDirection.current
    val left = rememberUpdatedState(with(LocalDensity.current) {
        contentPadding.calculateLeftPadding(direction).roundToPx()
    })
    val select = rememberUpdatedState(onLongPress)
    val immediate = rememberUpdatedState(canDragImmediately)
    if (!enabled) return this
    return pointerInput(reorder) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val origin = reorder.gridPosition(down.position, left.value)
            val id = reorder.itemAt(origin) ?: return@awaitEachGesture
            val dragImmediately = immediate.value(id)
            var last = origin
            val moved = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                var started = false
                while (!started) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id }
                    if (change == null || change.isConsumed || !change.pressed || event.changes.count { it.pressed } > 1) {
                        return@withTimeoutOrNull false
                    }
                    last = reorder.gridPosition(change.position, left.value)
                    if ((last - origin).getDistance() > viewConfiguration.touchSlop) {
                        started = dragImmediately && reorder.start(id, origin)
                        if (started) change.consume()
                        break
                    }
                }
                started
            }
            if (moved == false) return@awaitEachGesture
            if (moved == null) select.value(id)

            var complete = false
            try {
                if (moved == true) reorder.dragTo(last)
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (change.isConsumed || event.changes.count { it.pressed } > 1) break
                    val position = reorder.gridPosition(change.position, left.value)
                    if (!change.pressed) {
                        if (reorder.draggedId == id) {
                            change.consume()
                            if (change.position != change.previousPosition) reorder.dragTo(position)
                        }
                        complete = change.position.x >= 0f && change.position.x < size.width &&
                            change.position.y >= 0f && change.position.y < size.height
                        break
                    }
                    if (reorder.draggedId == id ||
                        (position - last).getDistance() > viewConfiguration.touchSlop && reorder.start(id, origin)
                    ) {
                        change.consume()
                        reorder.dragTo(position)
                    }
                }
            } finally {
                if (reorder.draggedId == id) reorder.finish(complete)
            }
        }
    }
}

internal class GalleryGridReorder(
    private val gridState: LazyGridState,
    private val source: State<List<String>>,
    private val canMove: State<(String, String) -> Boolean>,
    private val commit: State<suspend (List<String>) -> Boolean>,
    private val scope: CoroutineScope,
) {
    private var originalOrder: List<String>? = null
    var reorderedIds by mutableStateOf<List<String>?>(null)
        private set
    private val order: List<String> get() = reorderedIds ?: source.value
    private var draggedIndex = -1
    var draggedId by mutableStateOf<String?>(null)
        private set
    private var saving by mutableStateOf(false)
    private var pointer by mutableStateOf(Offset.Zero)
    private var grabOffset = Offset.Zero
    private var draggedSize = Offset.Zero
    private var returningItem by mutableStateOf<ReturningItem?>(null)
    private var returnProgress by mutableFloatStateOf(0f)

    private data class ReturningItem(val id: String, val from: Offset, val outside: Offset?)

    fun itemModifier(itemScope: LazyGridItemScope, id: String): Modifier {
        val returning = returningItem?.takeIf { it.id == id }
        return if (id == draggedId || returning != null) {
            Modifier.zIndex(1f).graphicsLayer {
                val item = gridState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == id }
                if (item != null) {
                    val position = if (returning == null) {
                        pointer - grabOffset
                    } else {
                        val destination = returning.outside ?: item.position
                        if (returning.outside != null) alpha = 1f - returnProgress
                        returning.from + (destination - returning.from) * returnProgress
                    }
                    val offset = position - item.position
                    translationX = offset.x
                    translationY = offset.y
                }
            }
        } else {
            with(itemScope) { Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null) }
        }
    }

    fun gridPosition(position: Offset, left: Int): Offset =
        position - Offset(left.toFloat(), gridState.layoutInfo.beforeContentPadding.toFloat())

    fun itemAt(position: Offset): String? {
        val item = gridState.layoutInfo.visibleItemsInfo.firstOrNull { it.contains(position) } ?: return null
        return order.getOrNull(item.index)?.takeIf { it == item.key }
    }

    fun start(id: String, origin: Offset): Boolean {
        if (saving || returningItem != null || reorderedIds != null || draggedId != null) return false
        val item = gridState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == id } ?: return false
        if (source.value.getOrNull(item.index) != id) return false
        originalOrder = source.value
        draggedIndex = item.index
        pointer = origin
        grabOffset = origin - item.position
        draggedSize = Offset(item.size.width.toFloat(), item.size.height.toFloat())
        draggedId = id
        return true
    }

    fun dragTo(position: Offset) {
        pointer = position
        moveUnderPointer()
    }

    fun moveUnderPointer(scrollDistance: Float = 0f) {
        val id = draggedId ?: return
        if (originalOrder != source.value) return
        val layout = gridState.layoutInfo
        val items = layout.visibleItemsInfo
        val ids = order
        val from = draggedIndex
        if (ids.getOrNull(from) != id || items.any { it.key == id && it.index != from }) return
        val center = pointer - grabOffset + draggedSize / 2f
        val target = if (scrollDistance == 0f) {
            items.firstOrNull { it.contains(center) }
        } else {
            val y = if (scrollDistance < 0f) minOf(center.y, pointer.y) else maxOf(center.y, pointer.y)
            val edgeCenter = Offset(center.x, y.coerceIn(layout.viewportStartOffset.toFloat(), layout.viewportEndOffset - 1f))
            items.firstOrNull { it.contains(edgeCenter) }
                ?: items.asSequence().filter {
                    it.offset.y < layout.viewportEndOffset && it.offset.y + it.size.height > layout.viewportStartOffset
                }.minByOrNull {
                    (edgeCenter - it.position - Offset(it.size.width / 2f, it.size.height / 2f)).getDistanceSquared()
                }
        } ?: return
        val targetId = target.key as? String ?: return
        val to = target.index
        if (scrollDistance > 0f && to < from || scrollDistance < 0f && to > from) return
        if (targetId != id && ids.getOrNull(to) == targetId && canMove.value(id, targetId)) {
            reorderedIds = ids.toMutableList().apply { add(to, removeAt(from)) }
            draggedIndex = to
        }
    }

    fun edgeScrollDelta(edge: Float): Float {
        val id = draggedId ?: return 0f
        val layout = gridState.layoutInfo
        if (originalOrder != source.value) return 0f
        val index = draggedIndex
        // 拖拽坐标已减去顶部内边距，靠近顶栏就开始滚动
        val above = (edge - pointer.y) / edge
        val below = (pointer.y - layout.viewportEndOffset + edge) / edge
        return when {
            above > 0f && order.getOrNull(index - 1)?.let { canMove.value(id, it) } == true -> -above.coerceAtMost(1f) * edge * 14
            below > 0f && order.getOrNull(index + 1)?.let { canMove.value(id, it) } == true -> below.coerceAtMost(1f) * edge * 14
            else -> 0f
        }
    }

    fun finish(complete: Boolean) {
        val id = draggedId ?: return
        val releasedAt = pointer - grabOffset
        val ids = order
        val from = draggedIndex
        val center = releasedAt + draggedSize / 2f
        val to = if (complete && ids.getOrNull(from) == id && originalOrder == source.value) {
            gridState.layoutInfo.visibleItemsInfo.firstOrNull { it.contains(center) }?.index?.takeIf { index ->
                ids.getOrNull(index)?.let { it == id || canMove.value(id, it) } == true
            }
        } else null
        val result = when {
            to == null -> null
            to == from -> ids
            else -> ids.toMutableList().apply { add(to, removeAt(from)) }
        }
        draggedId = null
        if (result == null || result == originalOrder) {
            returnToSlot(id, releasedAt)
            return
        }
        reorderedIds = result
        saving = true
        scope.launch {
            try {
                if (!commit.value(result)) {
                    reorderedIds = null
                    originalOrder = null
                }
            } finally {
                saving = false
                clearCommittedOrder()
            }
        }
    }

    private fun returnToSlot(id: String, releasedAt: Offset) {
        val layout = gridState.layoutInfo
        val originalIndex = source.value.indexOf(id)
        val outside = if (reorderedIds != null && originalIndex >= 0 &&
            layout.visibleItemsInfo.none { it.index == originalIndex }
        ) {
            val y = if (originalIndex < gridState.firstVisibleItemIndex) {
                layout.viewportStartOffset - draggedSize.y
            } else {
                layout.viewportEndOffset.toFloat()
            }
            Offset(releasedAt.x, y)
        } else null
        returnProgress = 0f
        returningItem = ReturningItem(id, releasedAt, outside)
        if (outside == null) {
            reorderedIds = null
            originalOrder = null
        }
        scope.launch {
            try {
                animate(0f, 1f, animationSpec = tween(220, easing = LinearOutSlowInEasing)) { value, _ ->
                    returnProgress = value
                }
            } finally {
                reorderedIds = null
                originalOrder = null
                returningItem = null
            }
        }
    }

    fun clearCommittedOrder() {
        if (draggedId == null && returningItem == null && !saving && originalOrder != source.value) {
            reorderedIds = null
            originalOrder = null
        }
    }
}

private val LazyGridItemInfo.position: Offset get() = Offset(offset.x.toFloat(), offset.y.toFloat())

private fun LazyGridItemInfo.contains(point: Offset): Boolean =
    point.x >= offset.x && point.x < offset.x + size.width &&
        point.y >= offset.y && point.y < offset.y + size.height
