package dev.mono.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.media3.test.utils.robolectric.ShadowMediaCodecConfig
import dev.mono.PlaybackRule
import dev.mono.app
import dev.mono.seed
import dev.mono.songRow
import dev.mono.step
import dev.mono.waitFor
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val PERSIAN = "شب‌های روشن"
private const val SONGS = 520L

/** The real activity over a real library, driven by touch. */
@RunWith(RobolectricTestRunner::class)
class ScreensTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    private val playback = PlaybackRule {
        // Newest first is the default order, so A1 is at the top.
        val songs =
            (1..SONGS).map {
                songRow(SONGS + 1 - it, title = "${'A' + ((it - 1) / 20).toInt()}$it")
            }
        seed(
            songs + songRow(SONGS + 1, title = PERSIAN, artist = "Latin"),
            playlists = mapOf("Night" to listOf(id(3), id(1), id(2)), "Rain" to listOf(id(1))),
        )
        start()
    }

    @get:Rule
    val rules: RuleChain =
        RuleChain.outerRule(ShadowMediaCodecConfig.forAllSupportedMimeTypes())
            .around(playback)
            .around(compose)

    private val client
        get() = app.container.player

    /** The song titled with its letter and [number]. */
    private fun id(number: Long) = SONGS + 1 - number

    /** The clock is driven by hand, because a blinking cursor never lets the screen go idle. */
    private fun frame() {
        compose.mainClock.autoAdvance = false
        step()
        compose.mainClock.advanceTimeBy(50)
    }

    private fun settle() = repeat(25) { frame() }

    private fun all(matcher: SemanticsMatcher) = compose.onAllNodes(matcher)

    private fun shows(matcher: SemanticsMatcher) = all(matcher).fetchSemanticsNodes().isNotEmpty()

    private fun shows(text: String) = shows(hasText(text))

    private fun await(what: String, condition: () -> Boolean) {
        waitFor(what, ::frame, condition)
        settle()
    }

    private fun click(matcher: SemanticsMatcher) {
        await(matcher.description) { shows(matcher) }
        all(matcher).onFirst().performClick()
        settle()
    }

    private fun tap(text: String) = click(hasClickAction() and hasText(text))

    private fun icon(label: String) = click(hasContentDescription(label))

    private fun hold(text: String) {
        val row = hasClickAction() and hasText(text)
        await(text) { shows(row) }
        all(row).onFirst().performTouchInput { longClick() }
        settle()
    }

    private fun bounds(matcher: SemanticsMatcher) =
        all(matcher).onFirst().fetchSemanticsNode().boundsInRoot

    private fun row(text: String) = bounds(hasClickAction() and hasText(text))

    private val root
        get() = all(isRoot()).onFirst()

    private fun play(vararg numbers: Long) {
        client.play(numbers.map(::id))
        await("playback") { client.state.value.playing }
    }

    private fun openPlayer() =
        click(
            SemanticsMatcher("the mini player") {
                it.config.getOrNull(SemanticsActions.OnClick)?.label == "Open player"
            }
        )

    private fun openQueue() {
        openPlayer()
        all(hasScrollToIndexAction()).onFirst().performScrollToIndex(1)
        settle()
    }

    /** Presses the handle of a row, waits as a slow finger would, and pulls it [rows] down. */
    private fun drag(text: String, rows: Float) {
        val row = row(text)
        root.performTouchInput { down(Offset(row.right - 60f, row.center.y)) }
        settle()
        root.performTouchInput {
            moveBy(Offset(0f, 40f))
            repeat(10) { moveBy(Offset(0f, row.height * rows / 10)) }
        }
        settle()
    }

    private fun release() {
        root.performTouchInput { up() }
        settle()
    }

    private fun playlist(name: String) =
        runBlocking { app.container.playlists.all.filterNotNull().first() }
            .find { it.name == name }
            ?.songIds

    @Test
    fun draggingAHandleReordersTheQueue() {
        play(1, 2, 3, 4, 5)
        openQueue()
        hold("A2")
        drag("A2", rows = 2.2f)
        release()
        await("the new order") { client.state.value.queue == listOf(1L, 3, 4, 2, 5).map(::id) }
        assertTrue("the slow press changed the selection", shows("1 selected"))
        assertEquals(id(1), client.state.value.activeId)
    }

    @Test
    fun aSongThatLeavesTheQueueEndsItsDrag() {
        play(1, 2, 3, 4, 5)
        openQueue()
        hold("A2")
        drag("A2", rows = 1f)
        client.remove(setOf(id(2)))
        await("the song to go") { !shows("A2") }
        release()
        assertEquals(listOf(1L, 3, 4, 5).map(::id), client.state.value.queue)
    }

    @Test
    fun draggingAHandleReordersAPlaylist() {
        icon("Group by: Songs")
        tap("Playlists")
        tap("Night")
        hold("A3")
        drag("A3", rows = 1.2f)
        release()
        await("the new order") { playlist("Night") == listOf(1L, 3, 2).map(::id) }
    }

    @Test
    fun onePressAddsThePlayingSongToAPlaylist() {
        play(2)
        openPlayer()
        icon("Add to playlist")
        tap("Rain")
        await("the added song") { playlist("Rain") == listOf(1L, 2).map(::id) }

        icon("Add to playlist")
        all(hasClickAction() and hasText("Rain")).onFirst().assertIsNotEnabled()
        all(hasClickAction() and hasText("Night")).onFirst().assertIsNotEnabled()
    }

    @Test
    fun selectedSongsGoToAPlaylist() {
        hold("A5")
        icon("Add to playlist")
        tap("Rain")
        await("the added song") { playlist("Rain") == listOf(1L, 5).map(::id) }
        assertFalse("still selecting", shows("1 selected"))
    }

    /** Typing is left out: Robolectric never settles with a focused field in any dialog. */
    @Test
    fun aNewPlaylistAsksForItsName() {
        hold("A5")
        icon("Add to playlist")
        tap("New playlist")
        await("the name field") { shows(hasSetTextAction()) }
        assertTrue(shows("Playlist name"))
    }

    @Test
    fun theFirstPlaylistIsNamedRightAway() {
        app.container.playlists.run {
            delete(1)
            delete(2)
        }
        await("no playlists") { playlist("Night") == null && playlist("Rain") == null }
        hold("A5")
        icon("Add to playlist")
        assertTrue(shows("Playlist name"))
    }

    @Test
    fun choosingASortReordersTheList() {
        await("the newest first") { shows("A1") }
        icon("Sort by: Recently added ↓")
        tap("Title")
        await("the new order") { shows(hasContentDescription("Sort by: Title ↑")) }
        icon("Sort by: Title ↑")
        tap("Switch to descending")
        await("the last title") { shows("Z$SONGS") }
    }

    @Test
    fun undoPutsRemovedSongsBack() {
        app.container.playlists.remove(1, setOf(id(3), id(2)))
        await("the notice") { shows("Undo") }
        assertEquals(listOf(id(1)), playlist("Night"))
        tap("Undo")
        await("the old order") { playlist("Night") == listOf(3L, 1, 2).map(::id) }
    }

    @Test
    fun theEdgeHandleCrossesALongList() {
        await("the songs") { shows("A1") }
        root.performTouchInput { swipe(Offset(500f, 1_500f), Offset(500f, 1_200f), 100) }
        repeat(3) { frame() }
        val width = root.fetchSemanticsNode().size.width
        root.performTouchInput {
            down(Offset(width - 30f, 250f))
            repeat(20) { moveBy(Offset(0f, 100f)) }
        }
        settle()
        release()
        await("the end of the list") { shows("Z$SONGS") }
    }

    @Test
    fun theListStaysPutWhileThePlayerIsOpen() {
        await("the songs") { shows("A1") }
        play(1, 2, 3)
        all(hasScrollToIndexAction()).onFirst().performScrollToIndex(20)
        settle()
        val before = row("B21")
        openPlayer()
        icon("Collapse player")
        assertEquals(before, row("B21"))
    }

    @Test
    fun anEmptiedQueueClosesThePlayerForGood() {
        play(1, 2)
        openPlayer()
        client.remove(setOf(id(1), id(2)))
        await("the library") { !shows(hasContentDescription("Collapse player")) }
        client.playNext(listOf(id(3)))
        await("the new queue") { client.state.value.queue.isNotEmpty() }
        assertFalse(shows(hasContentDescription("Collapse player")))
    }

    @Test
    fun forgettingAFolderAsksFirst() {
        icon("More")
        tap("Settings")
        icon("Forget folder")
        tap("Cancel")
        assertTrue(shows(hasContentDescription("Forget folder")))
    }

    @Test
    fun hidingEverySongSaysWhy() {
        await("the songs") { shows("A1") }
        app.container.settings.setMinimumSeconds(120)
        await("the reason") { shows("Every song is shorter than the length set in Settings.") }
    }

    @Test
    @Config(qualifiers = "fa-w393dp-h851dp-420dpi")
    fun aPersianPhoneShowsTheSameLayout() {
        await("the songs") { shows(PERSIAN) }
        val group = bounds(hasContentDescription("Group by: Songs"))
        assertTrue(group.right < bounds(hasContentDescription("Search")).left)
    }

    @Test
    fun persianNamesReadRightToLeftFromTheLeftEdge() {
        await("the songs") { shows(PERSIAN) }
        val layouts = mutableListOf<TextLayoutResult>()
        compose
            .onAllNodes(hasText(PERSIAN), useUnmergedTree = true)
            .onFirst()
            .fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult]
            .action!!(layouts)
        val title = layouts.single()
        assertEquals(ResolvedTextDirection.Rtl, title.getParagraphDirection(0))
        assertEquals(0f, title.getLineLeft(0), 1f)
    }
}
