package tv.prism.audio.signal

import org.junit.Assert.assertEquals
import org.junit.Test

class RouteSwitchCoordinatorTest {

    private data class ScheduledTask(val runAtMs: Long, val task: () -> Unit, var cancelled: Boolean = false)

    private class FakeScheduler {
        var nowMs = 0L
        private val queue = mutableListOf<ScheduledTask>()

        fun schedule(delayMs: Long, task: () -> Unit): RouteSwitchCoordinator.Cancellable {
            val item = ScheduledTask(nowMs + delayMs, task)
            queue += item
            return RouteSwitchCoordinator.Cancellable { item.cancelled = true }
        }

        fun advanceBy(ms: Long) {
            val target = nowMs + ms
            while (true) {
                val next = queue.filter { !it.cancelled && it.runAtMs <= target }
                    .minByOrNull { it.runAtMs } ?: break
                queue.remove(next)
                nowMs = next.runAtMs
                next.task()
            }
            nowMs = target
        }
    }

    @Test
    fun `rapid bursts coalesce into a single settled route switch after debounce`() {
        val scheduler = FakeScheduler()
        val settled = mutableListOf<String>()
        val coordinator = RouteSwitchCoordinator(
            debounceMs = 450L,
            schedule = scheduler::schedule,
            onRouteSettled = { settled += it }
        )

        coordinator.onRouteObserved("speaker")
        scheduler.advanceBy(150L)
        coordinator.onRouteObserved("hdmi")
        scheduler.advanceBy(200L)
        coordinator.onRouteObserved("earc")

        assertEquals(emptyList<String>(), settled)
        scheduler.advanceBy(449L)
        assertEquals(emptyList<String>(), settled)
        scheduler.advanceBy(1L)
        assertEquals(listOf("earc"), settled)
        assertEquals("earc", coordinator.settledKey)
    }

    @Test
    fun `transient null glitches and bounce-back to active route do not retrigger`() {
        val scheduler = FakeScheduler()
        val settled = mutableListOf<String>()
        val coordinator = RouteSwitchCoordinator(
            debounceMs = 450L,
            schedule = scheduler::schedule,
            onRouteSettled = { settled += it }
        )

        coordinator.onRouteObserved("earc")
        scheduler.advanceBy(450L)
        assertEquals(listOf("earc"), settled)

        coordinator.onRouteObserved(null)
        coordinator.onRouteObserved("")
        coordinator.onRouteObserved("hdmi")
        scheduler.advanceBy(100L)
        coordinator.onRouteObserved("earc")
        scheduler.advanceBy(1000L)

        assertEquals(listOf("earc"), settled)
    }

    @Test
    fun `cancel prevents pending switch from executing`() {
        val scheduler = FakeScheduler()
        val settled = mutableListOf<String>()
        val coordinator = RouteSwitchCoordinator(
            debounceMs = 450L,
            schedule = scheduler::schedule,
            onRouteSettled = { settled += it }
        )

        coordinator.onRouteObserved("usb")
        scheduler.advanceBy(200L)
        coordinator.cancel()
        scheduler.advanceBy(500L)

        assertEquals(emptyList<String>(), settled)
    }
}
