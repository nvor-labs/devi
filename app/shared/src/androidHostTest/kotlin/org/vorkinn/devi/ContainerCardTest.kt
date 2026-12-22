package org.vorkinn.devi

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.vorkinn.devi.containers.Container
import org.vorkinn.devi.containers.ContainerHealth
import org.vorkinn.devi.containers.ContainerStatus
import org.vorkinn.devi.devices.DeviceEnvironment

private val GREEN = Color(0xFF2DA44E)
private val AMBER = Color(0xFFD4A72C)
private val RED = Color(0xFFCF222E)
private val GREY = Color(0xFF8C959F)

// Native graphics draw for real, which the colours depend on.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h2000dp") // Tall enough for a list to lay all its cards out.
@RunWith(RobolectricTestRunner::class)
class ContainerCardTest {

    @get:Rule val compose = createComposeRule()
    @get:Rule val britishTime = BritishTime()

    @Test
    fun `shows a healthy container's project and uptime`() {
        show(container("caddy"))

        card("caddy").assert(hasText("home-stack · up 2 h 0 min")).assert(hasText("Running")).assert(hasText("Healthy"))
        assertDot("OK", GREEN)
    }

    @Test
    fun `says nothing of the health of a container without a healthcheck, nor of a project it isn't in`() {
        show(container("caddy", project = null, health = null))

        card("caddy").assert(hasText("up 2 h 0 min")).assert(!hasText("ealth", substring = true))
        assertDot("OK", GREEN)
    }

    @Test
    fun `flags an unhealthy container`() {
        show(container("caddy", health = ContainerHealth.UNHEALTHY))

        assertEquals(RED, badgeColor("Unhealthy"))
        assertDot("Needs a look", RED)
    }

    @Test
    fun `is amber while the healthcheck hasn't passed yet`() {
        show(container("caddy", health = ContainerHealth.STARTING))

        card("caddy").assert(hasText("Starting"))
        assertDot("Starting", AMBER)
    }

    @Test
    fun `flags a container which failed, with its exit code and when it stopped`() {
        show(stopped(exitCode = 137))

        card("caddy").assert(hasText("home-stack · stopped 1 h ago"))
        assertEquals(RED, badgeColor("Exited (137)"))
        assertDot("Needs a look", RED)
    }

    @Test
    fun `doesn't flag a container which was done, nor its health from when it ran`() {
        show(stopped(exitCode = 0).copy(health = ContainerHealth.UNHEALTHY))

        card("caddy").assert(hasText("Exited (0)")).assert(!hasText("Unhealthy"))
        assertDot("Not running", GREY)
    }

    @Test
    fun `flags a container which keeps failing`() {
        show(stopped(exitCode = 7).copy(status = ContainerStatus.RESTARTING))

        assertEquals(RED, badgeColor("Restarting (7)"))
        assertDot("Needs a look", RED)
    }

    @Test
    fun `shows a container which never started`() {
        show(container("caddy", status = ContainerStatus.CREATED, health = null).copy(startedAt = null))

        card("caddy").assert(hasText("home-stack")).assert(hasText("Created"))
        assertDot("Not running", GREY)
    }

    @Test
    fun `says when a container was last seen once that is five minutes ago`() {
        show(container("caddy", age = 4.minutes))
        card("caddy").assert(!hasText("Last seen", substring = true))

        compose.mainClock.advanceTimeBy(70.seconds.inWholeMilliseconds)

        card("caddy").assert(hasText("Last seen 15:00")).assert(hasContentDescription("Out of date"))
    }

    @Test
    fun `has a red edge on the left when it needs a look`() {
        show(container("caddy", health = ContainerHealth.UNHEALTHY))

        assertEquals(RED, leftEdge())
    }

    @Test
    fun `has no red edge on the left while it is healthy`() {
        show(container("caddy"))

        assertNotEquals(RED, leftEdge())
    }

    @Test
    fun `reaches from one edge of the screen to the other`() {
        show(container("caddy"))

        val row = card("caddy").getBoundsInRoot()

        assertEquals(0.dp, row.left)
        assertEquals(compose.onRoot().getBoundsInRoot().right, row.right)
    }

    private fun stopped(exitCode: Int) =
        container("caddy", status = ContainerStatus.EXITED, exitCode = exitCode, finishedAt = START - 1.hours)

    private fun show(container: Container) {
        val clock = compose.mainClock.testClock()
        compose.setContent {
            ContainerList(
                listOf(container),
                DeviceEnvironment.PRODUCTION,
                onEnvironmentChange = {},
                NO_RESTARTS,
                clock = clock,
            )
        }
    }

    private fun card(name: String) = compose.onNodeWithText(name)

    private fun assertDot(description: String, color: Color) {
        card("caddy").assert(hasContentDescription(description))

        val pixels = compose.onNodeWithContentDescription(description, useUnmergedTree = true).captureRedrawn()
        assertEquals(color, pixels[pixels.width / 2, pixels.height / 2])
    }

    /** The colour behind the badge's text, in the middle of its top edge. */
    private fun badgeColor(text: String): Color {
        val pixels = compose.onNodeWithText(text, useUnmergedTree = true).captureRedrawn()
        return pixels[pixels.width / 2, 1]
    }

    /** The colour just inside the left edge of the container's row, halfway down it. */
    private fun leftEdge(): Color {
        val pixels = card("caddy").captureRedrawn()
        return pixels[1, pixels.height / 2]
    }
}
