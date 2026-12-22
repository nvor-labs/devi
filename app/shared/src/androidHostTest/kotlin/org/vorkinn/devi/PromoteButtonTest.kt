package org.vorkinn.devi

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlinx.coroutines.CompletableDeferred
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vorkinn.devi.releases.Promotion
import org.vorkinn.devi.releases.StartResult

private const val STRAIGHT_TO_PRODUCTION = "It goes straight to production, and nothing asks again after this."
private const val AFTER_APPROVAL = "GitHub asks for approval before it deploys to production."

@Config(qualifiers = "w400dp-h800dp")
@RunWith(RobolectricTestRunner::class)
class PromoteButtonTest {

    @get:Rule val compose = createComposeRule()

    private val sent = mutableListOf<Pair<String, String>>()
    private val answer = CompletableDeferred<StartResult>()

    private val newest = version("v1.43.0", age = 2.hours)
    private val older = version("v1.42.0", age = 3.days)
    private var project by mutableStateOf(project(production = "v1.42.0"))

    private fun show(promotion: Promotion = promotion(newest, older)) {
        project = project.copy(promotion = promotion)
        compose.setContent {
            val scope = rememberCoroutineScope()
            val starts = remember {
                Starts(
                    scope,
                    release = { _, _, _ -> error("Not a release") },
                    promote = { repo, tag ->
                        sent += repo to tag
                        answer.await()
                    },
                )
            }
            project.promotion?.let { PromoteButton(project, it, START, starts) }
        }
    }

    private val inDialog = hasAnyAncestor(isDialog())

    private fun button(label: String) = compose.onNode(hasText(label) and hasClickAction() and !inDialog)

    private fun dialogButton(label: String) =
        compose.onNode(hasText(label) and hasClickAction() and !isSelectable() and inDialog)

    private fun option(tag: String) = compose.onNode(hasText(tag) and isSelectable() and inDialog)

    private fun dialogText(text: String) = compose.onNode(hasText(text) and inDialog)

    @Test
    fun `says that there's nothing to promote yet`() {
        show(promotion())

        button("Promote").assertIsNotEnabled()
        compose.onNodeWithText("There's nothing to promote yet").assertIsDisplayed()
    }

    @Test
    fun `offers the releases with their ages, the newest picked and production's labelled`() {
        show()

        button("Promote").performClick()

        dialogText("nvor-labs/countdown-server").assertIsDisplayed()
        option("v1.43.0").assertIsSelected().assert(hasText("2 h ago"))
        option("v1.42.0").assertIsNotSelected().assert(hasText("3 d ago · In production"))
    }

    @Test
    fun `sends nothing until it's confirmed`() {
        show()

        button("Promote").performClick()
        assertEquals(emptyList(), sent)

        dialogButton("Promote v1.43.0").performClick()
        compose.waitForIdle()

        compose.onNode(isDialog()).assertDoesNotExist()
        assertEquals(listOf("nvor-labs/countdown-server" to "v1.43.0"), sent)
    }

    @Test
    fun `promotes the release that was picked`() {
        show()

        button("Promote").performClick()
        option("v1.42.0").performClick()
        dialogButton("Promote v1.42.0").performClick()
        compose.waitForIdle()

        assertEquals(listOf("nvor-labs/countdown-server" to "v1.42.0"), sent)
    }

    @Test
    fun `cancelling sends nothing`() {
        show()

        button("Promote").performClick()
        dialogButton("Cancel").performClick()

        compose.onNode(isDialog()).assertDoesNotExist()
        assertEquals(emptyList(), sent)
    }

    @Test
    fun `keeps offering what there was when the user was asked`() {
        show()
        button("Promote").performClick()

        project = project.copy(promotion = promotion(version("v1.44.0"), newest, older))
        compose.waitForIdle()

        option("v1.44.0").assertDoesNotExist()
        dialogButton("Promote v1.43.0").assertIsDisplayed()
    }

    @Test
    fun `says that GitHub asks for approval`() {
        show(promotion(newest, needsApproval = true))

        button("Promote").performClick()

        dialogText(AFTER_APPROVAL).assertIsDisplayed()
        dialogText(STRAIGHT_TO_PRODUCTION).assertDoesNotExist()
    }

    @Test
    fun `says that nothing asks again without an approval`() {
        show(promotion(newest, needsApproval = false))

        button("Promote").performClick()

        dialogText(STRAIGHT_TO_PRODUCTION).assertIsDisplayed()
        dialogText(AFTER_APPROVAL).assertDoesNotExist()
    }

    @Test
    fun `warns of a promotion which hasn't finished`() {
        show(promotion(newest, underWay = "Promote v1.42.0"))

        button("Promote").performClick()

        dialogText("Promote v1.42.0 hasn't finished yet. This one waits until it has.").assertIsDisplayed()
    }

    @Test
    fun `scrolls to releases there's no room for`() {
        show(promotion(*Array(30) { version("v1.${43 - it}.0") }))

        button("Promote").performClick()
        dialogText(AFTER_APPROVAL).assertIsDisplayed()
        option("v1.14.0").performScrollTo().performClick()

        dialogButton("Promote v1.14.0").assertIsDisplayed()
    }

    @Test
    fun `can't be asked twice while GitHub is being asked`() {
        show()

        confirmPromotion()

        button("Starting…").assertIsNotEnabled()
    }

    @Test
    fun `shows why it was refused and can be tried again`() {
        show()
        confirmPromotion()

        answer.complete(StartResult.Refused("v1.43.0 has been removed"))

        compose.onNodeWithText("v1.43.0 has been removed").assertIsDisplayed()
        button("Promote").assertIsEnabled()
    }

    @Test
    fun `says that it has started until its run shows`() {
        show()
        confirmPromotion()

        answer.complete(StartResult.Started)

        compose.onNodeWithText("Started promoting v1.43.0").assertIsDisplayed()
        button("Promote").assertIsEnabled()

        project = project.copy(runs = listOf(workflowRun("Promote")))
        compose.onNodeWithText("Started promoting v1.43.0").assertDoesNotExist()
    }

    private fun confirmPromotion() {
        button("Promote").performClick()
        dialogButton("Promote v1.43.0").performClick()
        compose.waitForIdle()
    }
}
