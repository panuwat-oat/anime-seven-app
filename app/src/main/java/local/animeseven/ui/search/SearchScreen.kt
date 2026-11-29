package local.animeseven.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import local.animeseven.container
import local.animeseven.ui.components.InlineError
import local.animeseven.ui.components.PosterCard
import local.animeseven.ui.components.SectionHeader
import local.animeseven.ui.components.SkeletonPosterCard
import local.animeseven.ui.components.TopBar
import local.animeseven.ui.theme.accent
import local.animeseven.ui.theme.surface2
import local.animeseven.ui.theme.text
import local.animeseven.ui.theme.text2
import local.animeseven.ui.theme.text3

@Composable
fun SearchScreen(onOpenSeries: (Int) -> Unit) {
    val c = LocalContext.current.container
    val vm: SearchViewModel = viewModel { SearchViewModel(c) }
    val state by vm.state.collectAsStateWithLifecycle()
    val idle by vm.idleCards.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current

    Column(Modifier.fillMaxSize()) {
        TopBar("ค้นหา")
        Row(
            Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp).fillMaxWidth().height(52.dp)
                .clip(RoundedCornerShape(26.dp)).background(surface2).padding(start = 16.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(Icons.Outlined.Search, null, Modifier.size(18.dp), tint = text2)
            Box(Modifier.weight(1f)) {
                if (vm.query.isEmpty()) Text("ค้นหาเรื่องที่อยากดู", color = text3, fontSize = 15.sp)
                BasicTextField(
                    value = vm.query,
                    onValueChange = { vm.query = it },
                    singleLine = true,
                    textStyle = TextStyle(color = text, fontSize = 15.sp),
                    cursorBrush = SolidColor(accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (vm.query.isNotEmpty()) {
                IconButton({ vm.query = "" }, Modifier.size(48.dp)) {
                    Icon(Icons.Outlined.Close, "ล้างคำค้น", Modifier.size(18.dp), tint = text2)
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SearchFilter.entries.forEach { f ->
                val on = f == vm.filter
                Box(Modifier.height(48.dp).clickable { vm.filter = f }, contentAlignment = Alignment.Center) {
                    Box(
                        Modifier.height(34.dp).clip(RoundedCornerShape(17.dp))
                            .background(if (on) text else surface2).padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(f.label, color = if (on) Color.Black else text2, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                    }
                }
            }
        }

        val s = state
        val shown = when (s) {
            is SearchState.Done -> s.cards
            is SearchState.Idle -> (idle as? IdleCards.Ready)?.cards.orEmpty()
            else -> emptyList()
        }.filter { vm.filter.accepts(it) }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(104.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when {
                s is SearchState.Loading || (s is SearchState.Idle && idle is IdleCards.Loading) ->
                    items(6) { SkeletonPosterCard() }
                s is SearchState.Failed -> item(span = { GridItemSpan(maxLineSpan) }) {
                    InlineError(s.message, vm::retry)
                }
                s is SearchState.Idle && idle is IdleCards.Failed -> item(span = { GridItemSpan(maxLineSpan) }) {
                    InlineError((idle as IdleCards.Failed).message, vm::retryIdle)
                }
                shown.isEmpty() -> item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        "ไม่เจอเรื่องนี้ ลองคำอื่น",
                        color = text2, fontSize = 14.sp, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = 48.dp),
                    )
                }
                else -> {
                    if (s is SearchState.Idle) item(span = { GridItemSpan(maxLineSpan) }) { SectionHeader("อัปเดตล่าสุดในเว็บ", Modifier.padding(horizontal = 0.dp)) }
                    items(shown, key = { it.id }) { card -> PosterCard(card, onClick = { onOpenSeries(card.id) }) }
                }
            }
        }
    }
}
