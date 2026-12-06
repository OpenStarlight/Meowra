package cn.starlight.meowra.util

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.CancellationException
import kotlin.math.abs

@Composable
internal fun Modifier.haltPagerMomentum(): Modifier {
    val tracker = remember {
        object : NestedScrollConnection {
            var flinging = false
            var halt = false

            override suspend fun onPreFling(available: Velocity): Velocity {
                flinging = available.y != 0f
                halt = false
                return Velocity.Zero
            }

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y != 0f) {
                    if (source == NestedScrollSource.UserInput) {
                        flinging = false
                        halt = false
                    } else if (source == NestedScrollSource.SideEffect && flinging && halt) {
                        flinging = false
                        throw CancellationException("Vertical pager content fling halted")
                    }
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                val remaining = if (halt) Velocity(0f, available.y) else Velocity.Zero
                flinging = false
                halt = false
                return remaining
            }
        }
    }
    return nestedScroll(tracker).pointerInput(tracker) {
        val slop = viewConfiguration.touchSlop
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (!tracker.flinging) return@awaitEachGesture
            tracker.halt = true

            var halting = false
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) break
                val dx = abs(change.position.x - down.position.x)
                val dy = abs(change.position.y - down.position.y)
                if (halting || dx > slop && dx > dy * 2f) {
                    halting = true
                    change.consume()
                } else if (dy > slop && dy > dx) {
                    tracker.halt = false
                    break
                }
            }
        }
    }
}
