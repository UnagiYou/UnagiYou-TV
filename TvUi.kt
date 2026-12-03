package com.tensei.ytxtube

import android.view.KeyEvent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding


import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first

/**
 * TV D-pad model that does not depend on Compose focus search. One selected (row, column) per shelf list,
 * keys are caught at the activity before the view tree, the list is scrolled explicitly.
 */
class TvShelfState {
    var row by mutableIntStateOf(0)
    var col by mutableIntStateOf(0)
    var active by mutableStateOf(false)
    var rows: List<List<VideoItem>> = emptyList()
    var onOpen: (VideoItem) -> Unit = {}
    var onMenu: (VideoItem) -> Unit = {}
    var toChips: () -> Boolean = { false }
}

object TvNav {
    private val stack = ArrayList<TvShelfState>()
    @Volatile var blocked = false
    @Volatile var webView: android.webkit.WebView? = null
    @Volatile var webKeys = false
    @Volatile var tabNav = false
    @Volatile var toBar: (() -> Unit)? = null
    var lastKey by mutableIntStateOf(0)
    var info by mutableStateOf("")
    private var centerHandled = false
    private var lastMoveAt = 0L

    fun push(s: TvShelfState) { stack.remove(s); stack.add(s) }
    fun pop(s: TvShelfState) { stack.remove(s) }
    private fun top() = stack.lastOrNull()

    /** Called by the side rail (Left) and the header (Down): start driving the list. */
    fun enter(): Boolean {
        val s = top() ?: return false
        if (s.rows.isEmpty()) return false
        s.active = true
        s.row = s.row.coerceIn(0, s.rows.lastIndex)
        s.col = s.col.coerceIn(0, s.rows[s.row].lastIndex)
        return true
    }

    private fun leave(s: TvShelfState, up: Boolean = false) {
        s.active = false
        if (up && s.toChips()) return
        toBar?.invoke()
    }

    fun handle(e: KeyEvent): Boolean {
        lastKey = e.keyCode
        val s = top()
        info = "kbd key=${KeyEvent.keyCodeToString(e.keyCode).removePrefix("KEYCODE_")} lists=${stack.size} " +
            (if (s != null) "active=${s.active} r=${s.row} c=${s.col} rows=${s.rows.size}" else "none") + if (blocked) " blocked" else ""
        if (blocked || s == null || !s.active || s.rows.isEmpty()) return false
        val down = e.action == KeyEvent.ACTION_DOWN
        if (down && e.repeatCount > 0 && e.keyCode != KeyEvent.KEYCODE_DPAD_CENTER && e.keyCode != KeyEvent.KEYCODE_ENTER) {
            // Held key: move at a steady pace instead of flooding the list with moves.
            val now = e.eventTime
            if (now - lastMoveAt < 110) return true
            lastMoveAt = now
        } else if (down) lastMoveAt = e.eventTime
        when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (down && s.row < s.rows.lastIndex) {
                    s.row++
                    s.col = s.col.coerceAtMost(s.rows[s.row].lastIndex)
                }
                return true
            }
            KeyEvent.KEYCODE_DPAD_UP -> {
                if (down) { if (s.row > 0) { s.row--; s.col = s.col.coerceAtMost(s.rows[s.row].lastIndex) } else leave(s, up = true) }
                return true
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                if (down) { if (s.col > 0) s.col-- else leave(s) }
                return true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (down && s.col < s.rows[s.row].lastIndex) s.col++
                return true
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                val v = s.rows.getOrNull(s.row)?.getOrNull(s.col) ?: return true
                if (down) {
                    if (e.repeatCount == 0) centerHandled = false
                    else if (e.repeatCount == 1 && !centerHandled) { centerHandled = true; s.onMenu(v) }
                } else if (!centerHandled) {
                    s.onOpen(v)
                }
                return true
            }
        }
        return false
    }
}

@Composable
fun TvShelves(
    feed: FeedState,
    videos: List<VideoItem>,
    contentPadding: PaddingValues,
    onOpen: (VideoItem) -> Unit,
    header: LazyListScope.() -> Unit,
    list: LazyListState,
) {
    val c = MaterialTheme.colorScheme
    val menu = LocalVideoMenu.current
    val state = remember { TvShelfState() }
    val rows = remember(videos) {
        if (videos.isEmpty()) emptyList() else listOf(videos.take(4)) + videos.drop(4).chunked(5)
    }
    state.rows = rows
    state.onOpen = onOpen
    state.onMenu = { menu(it) }
    DisposableEffect(state) { TvNav.push(state); onDispose { TvNav.pop(state) } }

    // Index of the first shelf in the lazy list (items the screen header adds come before it).
    var firstRowIndex by remember { mutableIntStateOf(0) }
    LaunchedEffect(rows.isNotEmpty()) {
        if (rows.isNotEmpty()) {
            firstRowIndex = snapshotFlow { list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "tvrow_0" }?.index }
                .filterNotNull().first()
        }
    }
    LaunchedEffect(state.row, state.active, firstRowIndex) {
        if (!state.active) return@LaunchedEffect
        if (state.row == 0) list.scrollToItem(0) else list.scrollToItem(firstRowIndex + state.row)
    }
    LaunchedEffect(state.row) {
        if (state.row >= rows.size - 2 && rows.isNotEmpty()) feed.loadMore()
    }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val total = maxWidth - PaddingValueStart(contentPadding, androidx.compose.ui.unit.LayoutDirection.Ltr) -
            PaddingValueEnd(contentPadding, androidx.compose.ui.unit.LayoutDirection.Ltr)
        val heroW = total * 0.42f
        val midW = total * 0.27f
        val cardW = total * 0.2f
        val chipFocus = remember { androidx.compose.ui.focus.FocusRequester() }
        state.toChips = { runCatching { chipFocus.requestFocus() }.getOrDefault(false) }
        LazyColumn(
            state = list,
            contentPadding = contentPadding,
            modifier = Modifier
                .focusRequester(chipFocus)
                .focusGroup()
                .onPreviewKeyEvent { ev ->
                    // Focus is on a header item (filter chips): Down goes back into the shelves.
                    if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionDown && state.rows.isNotEmpty()) {
                        state.row = 0; state.col = 0; TvNav.enter()
                    } else false
                },
        ) {
            header()
            itemsIndexed(rows, key = { i, _ -> "tvrow_$i" }) { r, row ->
                Column(Modifier.padding(top = 8.dp, bottom = 10.dp)) {
                    Text(
                        if (r == 0) "Recommended" else "More to watch",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = c.onSurface,
                        modifier = Modifier.padding(start = 16.dp, bottom = 8.dp),
                    )
                    val rowState = rememberLazyListState()
                    val selectedHere by remember(r) { androidx.compose.runtime.derivedStateOf { state.active && state.row == r } }
                    LaunchedEffect(selectedHere, state.col) {
                        if (selectedHere) rowState.scrollToItem((state.col - 1).coerceAtLeast(0))
                    }
                    LazyRow(
                        state = rowState,
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        itemsIndexed(row, key = { _, v -> "tv_${r}_${v.id}" }) { ci, v ->
                            TvCard(
                                v,
                                width = if (r == 0 && ci == 0) heroW else if (r == 0) midW else cardW,
                                big = r == 0 && ci == 0,
                                selected = selectedHere && state.col == ci,
                            )
                        }
                    }
                }
            }
            if (feed.loading || feed.hasMore) item(key = "tv_loading") {
                Box(Modifier.fillMaxWidth().padding(28.dp), Alignment.Center) {
                    CircularProgressIndicator(color = c.primary, strokeWidth = 4.dp, modifier = androidx.compose.ui.Modifier.width(32.dp).height(32.dp))
                }
            }
        }
    }
}

@Composable
fun TvCard(video: VideoItem, width: androidx.compose.ui.unit.Dp, big: Boolean, selected: Boolean) {
    val c = MaterialTheme.colorScheme
    val scale = if (selected) 1.05f else 1f
    Column(
        Modifier
            .width(width)
            .graphicsLayer { scaleX = scale; scaleY = scale },
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(12.dp))
                .then(if (selected) Modifier.border(BorderStroke(3.dp, c.primary), RoundedCornerShape(12.dp)) else Modifier),
        ) {
            Thumbnail(video.thumbnail, Modifier.fillMaxWidth().aspectRatio(16f / 9f), radius = 0, videoId = video.id)
            DurationPill(video.durationSec, Modifier.align(Alignment.BottomEnd).padding(8.dp), isLive = video.isLive)
            ResumeBar(video.id, Modifier.align(Alignment.BottomStart))
        }
        Spacer(Modifier.height(8.dp))
        Text(
            rememberOriginalTitle(video.id, video.title),
            fontSize = if (big) 17.sp else 14.sp,
            lineHeight = if (big) 22.sp else 18.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            color = if (selected) c.onSurface else c.onSurface.copy(alpha = 0.85f),
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
        Text(
            metaLine(video.channel, video.views, video.uploaded, video.isLive),
            fontSize = 12.sp,
            lineHeight = 16.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = c.onSurfaceVariant,
        )
    }
}

private fun PaddingValueStart(p: PaddingValues, d: androidx.compose.ui.unit.LayoutDirection) = p.calculateLeftPadding(d)
private fun PaddingValueEnd(p: PaddingValues, d: androidx.compose.ui.unit.LayoutDirection) = p.calculateRightPadding(d)
