package local.animeseven.ui.components

import local.animeseven.tv.requestWhenReady
import local.animeseven.tv.isTv
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import local.animeseven.ui.theme.Motion
import local.animeseven.ui.theme.pressClickable
import local.animeseven.ui.theme.pressScale
import local.animeseven.ui.theme.rememberReducedMotion
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import local.animeseven.ui.theme.NewText
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import local.animeseven.data.SeriesCard
import local.animeseven.data.ThumbSpec
import local.animeseven.ui.theme.accent
import local.animeseven.ui.theme.err
import local.animeseven.ui.theme.errSoft
import local.animeseven.ui.theme.line
import local.animeseven.ui.theme.lineStrong
import local.animeseven.ui.theme.surface2
import local.animeseven.ui.theme.surface3
import local.animeseven.ui.theme.text
import local.animeseven.ui.theme.text2
import local.animeseven.ui.theme.text3

/** Pill chip (mockup `.chip`): 32dp high, 12.5sp. Clickable chips get a 48dp touch target. */
@Composable
fun AppChip(
    label: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    container: Color = surface2,
    content: Color = text2,
    border: Color? = line,
    onClick: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(16.dp)
    val body: @Composable () -> Unit = {
        Row(
            Modifier
                .height(32.dp)
                .clip(shape)
                .background(container)
                .then(if (border != null) Modifier.border(1.dp, border, shape) else Modifier)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (icon != null) Icon(icon, null, Modifier.size(14.dp), tint = content)
            Text(label, color = content, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        }
    }
    if (onClick != null) {
        Box(modifier.pressClickable(onClick = onClick).minimumInteractiveComponentSize()) { body() }
    } else {
        Box(modifier) { body() }
    }
}

enum class ButtonStyle { Primary, Secondary, Ghost }

/** 48dp pill button (mockup `.btn`). */
@Composable
fun AppButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    style: ButtonStyle = ButtonStyle.Primary,
    enabled: Boolean = true,
) {
    val m = modifier.height(48.dp)
    val pad = PaddingValues(horizontal = 22.dp)
    val inner: @Composable () -> Unit = {
        if (icon != null) {
            Icon(icon, null, Modifier.size(18.dp))
            Box(Modifier.size(8.dp))
        }
        Text(label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    when (style) {
        ButtonStyle.Ghost -> OutlinedButton(
            onClick, m, enabled = enabled, shape = CircleShape, contentPadding = pad,
            border = BorderStroke(1.dp, lineStrong),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = text2),
        ) { inner() }
        else -> Button(
            onClick, m, enabled = enabled, shape = CircleShape, contentPadding = pad,
            colors = ButtonDefaults.buttonColors(
                containerColor = if (style == ButtonStyle.Primary) accent else surface3,
                contentColor = if (style == ButtonStyle.Primary) Color.White else text,
                disabledContainerColor = if (style == ButtonStyle.Primary) accent.copy(alpha = 0.5f) else surface3.copy(alpha = 0.5f),
                disabledContentColor = Color.White.copy(alpha = 0.6f),
            ),
        ) { inner() }
    }
}

/** 48dp round icon button with a fill (mockup `.btn.sec` icon-only / `.ib`). */
@Composable
fun RoundIconButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    container: Color = surface3,
    tint: Color = text,
) {
    IconButton(
        onClick = onClick,
        modifier = modifier.size(48.dp),
        colors = IconButtonDefaults.iconButtonColors(containerColor = container, contentColor = tint),
    ) { Icon(icon, description, Modifier.size(22.dp)) }
}

@Composable
fun AppProgressBar(progress: Float, modifier: Modifier = Modifier, height: Dp = 4.dp) {
    val shape = RoundedCornerShape(2.dp)
    Box(modifier.fillMaxWidth().height(height).clip(shape).background(Color.White.copy(alpha = 0.18f))) {
        Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).fillMaxSize().clip(shape).background(accent))
    }
}

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, trailing: String? = null) {
    Row(
        modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(title, color = text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        if (trailing != null) Text(trailing, color = text3, fontSize = 13.sp)
    }
}

/** Screen title row (mockup `.top`). Handles the status-bar inset itself. */
@Composable
fun TopBar(title: String, modifier: Modifier = Modifier, trailing: @Composable () -> Unit = {}) {
    Row(
        modifier.fillMaxWidth().statusBarsPadding().padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 8.dp)
            .height(40.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, color = text, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        trailing()
    }
}

/** Flat page title of a bottom-bar tab (17sp bold) with optional trailing icon buttons. Handles the status-bar inset. */
@Composable
fun PageHeader(title: String, modifier: Modifier = Modifier, trailing: @Composable () -> Unit = {}) {
    Row(
        modifier.fillMaxWidth().statusBarsPadding().height(52.dp).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, color = text, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        trailing()
    }
}

/** Poster image from the web, dark surface while loading / when missing. */
@Composable
fun Poster(
    url: String?,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(8.dp),
    alignment: Alignment = Alignment.Center,
) {
    Box(modifier.clip(shape).background(surface2)) {
        if (!url.isNullOrEmpty()) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = alignment,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
fun SkeletonBox(modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(6.dp)) {
    // light band sweeping left to right every 1.2 s (static when animations are off)
    val reduced = rememberReducedMotion()
    val sweep = if (reduced) null else rememberInfiniteTransition(label = "shimmer").animateFloat(
        0f, 1f, infiniteRepeatable(tween(1200, easing = LinearEasing), RepeatMode.Restart), label = "shimmerX",
    )
    Box(
        modifier.clip(shape).background(surface2).drawBehind {
            val x = sweep?.value ?: return@drawBehind
            val w = size.width
            val start = -w + 2f * w * x
            drawRect(Brush.horizontalGradient(listOf(Color.Transparent, surface3, Color.Transparent), startX = start, endX = start + w))
        },
    )
}

@Composable
fun Tag(label: String) {
    Text(
        label,
        color = text2,
        fontSize = 11.5.sp,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(surface3).padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

/** List row: poster 64x90, title, status, progress, optional trailing (mockup `.item`). */
@Composable
fun SeriesItemRow(
    title: String,
    status: String,
    progress: Float,
    posterUrl: String?,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: () -> Unit,
    trailing: @Composable () -> Unit = {},
) {
    val src = remember { MutableInteractionSource() }
    Row(
        modifier.fillMaxWidth()
            .pressScale(src)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) surface2 else Color.Transparent)
            .clickable(interactionSource = src, indication = LocalIndication.current, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Poster(posterUrl, Modifier.size(width = 64.dp, height = 90.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(status, color = text3, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp))
            AppProgressBar(progress)
        }
        trailing()
    }
}

/** Grid card: 2:3 poster with พากย์/ซับ badge, 2-line title, subtitle (mockup `.card`). */
@Composable
fun PosterCard(card: SeriesCard, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(modifier.pressClickable(role = null, shape = RoundedCornerShape(12.dp), onClick = onClick)) {
        Box {
            Poster(card.posterUrl, Modifier.fillMaxWidth().aspectRatio(2f / 3f), shape = RoundedCornerShape(12.dp))
            val badge = when {
                card.dub -> "พากย์" to accent
                card.sub -> "ซับ" to Color.Black.copy(alpha = 0.7f)
                else -> null
            }
            if (badge != null) {
                Text(
                    badge.first,
                    color = Color.White,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                        .clip(RoundedCornerShape(5.dp)).background(badge.second).padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
        Text(
            card.title,
            color = text,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            lineHeight = 17.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
        val sub = cardSubtitle(card)
        if (sub.isNotEmpty()) Text(sub, color = text3, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

fun cardSubtitle(card: SeriesCard): String {
    val status = when {
        card.fullTitle.contains("ยังไม่จบ") -> "ยังไม่จบ"
        card.fullTitle.contains("จบแล้ว") -> "จบแล้ว"
        else -> ""
    }
    return listOf(card.episodeRangeText, status).filter { it.isNotEmpty() }.joinToString(" · ")
}

@Composable
fun SkeletonPosterCard(modifier: Modifier = Modifier) {
    Column(modifier) {
        SkeletonBox(Modifier.fillMaxWidth().aspectRatio(2f / 3f), RoundedCornerShape(12.dp))
        SkeletonBox(Modifier.padding(top = 8.dp).fillMaxWidth(0.8f).height(11.dp))
    }
}

/** Inline error with "ลองใหม่". */
@Composable
fun InlineError(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(errSoft).padding(start = 14.dp, top = 6.dp, bottom = 6.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(Icons.Outlined.ErrorOutline, null, Modifier.size(18.dp), tint = err)
        Text(message, color = text, fontSize = 13.sp, modifier = Modifier.weight(1f))
        AppButton("ลองใหม่", onRetry, Modifier.height(40.dp), style = ButtonStyle.Secondary)
    }
}

// ------------------------------------------------------------------ video feed (YouTube-style cards)

/** Filter chip of the home feed: 32dp chip (radius 8), selected = light fill; 48dp touch target. */
@Composable
fun FeedChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(8.dp)
    val bg by animateColorAsState(if (selected) text else surface3, tween(Motion.Fast), label = "chipBg")
    val fg by animateColorAsState(if (selected) Color.Black else text, tween(Motion.Fast), label = "chipFg")
    Box(
        modifier.pressClickable(onClick = onClick).minimumInteractiveComponentSize()
            .semantics { this.selected = selected },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.height(32.dp).clip(shape).background(bg).padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(label, color = fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

/** Where the series poster is put when it stands in for a 16:9 picture: crop anchored ~22% from the top. */
val PosterCropAlignment = BiasAlignment(0f, -0.56f)

/**
 * 16:9 picture: [spec].primary (episode still / video thumbnail); the series poster, cropped, when there is
 * none or it fails to load. Dark surface while loading.
 */
@Composable
fun VideoThumb(spec: ThumbSpec, modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(0.dp), colorFilter: ColorFilter? = null) {
    var failed by remember(spec.primary) { mutableStateOf(false) }
    val useFallback = spec.primary.isNullOrEmpty() || failed
    val url = if (useFallback) spec.fallback else spec.primary
    Box(modifier.clip(shape).background(surface2)) {
        if (!url.isNullOrEmpty()) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                colorFilter = colorFilter,
                alignment = if (useFallback) PosterCropAlignment else Alignment.Center,
                onError = { if (!useFallback) failed = true },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * Feed card: 16:9 picture (tap = [onPlay]), duration chip, red progress line, "downloaded" tag; under it a round
 * series picture + 2-line title (tap = [onOpenSeries]) + one-line subtitle + optional ⋮ menu ([menu] draws its items).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoCard(
    thumb: ThumbSpec,
    avatarUrl: String?,
    title: String,
    subtitle: String,
    playLabel: String,
    onPlay: () -> Unit,
    onOpenSeries: () -> Unit,
    modifier: Modifier = Modifier,
    timeLabel: String? = null,
    progress: Float = 0f,
    downloaded: Boolean = false,
    onMenu: (() -> Unit)? = null,
    /** Badge in the picture's top-left corner (new episodes / finished); the "downloaded" tag moves to the top-right. */
    badge: (@Composable BoxScope.() -> Unit)? = null,
    /** Coloured first part of the subtitle ("ตอนใหม่ถึงตอน 232"), followed by [subtitle]. */
    subtitleAccent: String? = null,
    /** Finished series: pale picture and secondary title colour. */
    dimmed: Boolean = false,
) {
    Column(modifier.fillMaxWidth()) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                .semantics { contentDescription = "$playLabel: $title" }
                .pressClickable(
                    onClickLabel = playLabel, onClick = onPlay,
                    onLongClickLabel = "เมนู", onLongClick = onMenu,
                ),
        ) {
            VideoThumb(thumb, Modifier.fillMaxSize(), colorFilter = if (dimmed) DimFilter else null)
            if (badge != null) badge()
            if (downloaded) {
                Row(
                    Modifier.align(if (badge != null) Alignment.TopEnd else Alignment.TopStart).padding(6.dp).clip(RoundedCornerShape(4.dp))
                        .background(Color.Black.copy(alpha = 0.72f)).padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(Icons.Outlined.CheckCircle, null, Modifier.size(11.dp), tint = text)
                    Text("โหลดไว้แล้ว", color = text, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
            if (!timeLabel.isNullOrEmpty()) {
                Text(
                    timeLabel, color = text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(end = 6.dp, bottom = 8.dp)
                        .clip(RoundedCornerShape(4.dp)).background(Color.Black.copy(alpha = 0.8f))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                )
            }
            if (progress > 0f) {
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = 0.28f))) {
                    Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).fillMaxSize().background(accent))
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, top = 10.dp, bottom = 12.dp, end = if (onMenu == null) 12.dp else 0.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                Modifier.weight(1f)
                    .pressClickable(
                        shape = RoundedCornerShape(8.dp), onClickLabel = "เปิดหน้าเรื่อง", onClick = onOpenSeries,
                        onLongClickLabel = "เมนู", onLongClick = onMenu,
                    ),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Poster(avatarUrl, Modifier.size(36.dp), shape = CircleShape, alignment = BiasAlignment(0f, -0.7f))
                Column(Modifier.weight(1f)) {
                    Text(
                        title, color = if (dimmed) text2 else text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, lineHeight = 19.sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        if (subtitleAccent == null) AnnotatedString(subtitle) else buildAnnotatedString {
                            withStyle(SpanStyle(color = NewText, fontWeight = FontWeight.SemiBold)) { append(subtitleAccent) }
                            if (subtitle.isNotBlank()) append(" · $subtitle")
                        },
                        color = text3, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 3.dp),
                    )
                }
            }
            if (onMenu != null) {
                IconButton(onMenu, Modifier.size(48.dp).offset(y = (-6).dp)) { Icon(Icons.Outlined.MoreVert, "เมนูของ $title", tint = text2) }
            }
        }
    }
}

/** Pale picture of a finished series (mockup `.dim`: saturate .35, brightness .7). */
private val DimFilter = ColorFilter.colorMatrix(
    ColorMatrix().apply { setToSaturation(0.35f) }.also { m ->
        val v = m.values
        for (row in 0..2) for (col in 0..4) v[row * 5 + col] = v[row * 5 + col] * 0.7f
    },
)

/** Corner badge on a feed card's picture: "ตอนใหม่ N" (red) or "ดูจบทั้งเรื่อง" (green on black). */
@Composable
fun BoxScope.CardBadge(label: String, icon: ImageVector, description: String, container: Color, content: Color, bold: Boolean, showIcon: Boolean = true, inset: Dp = 8.dp) {
    Row(
        Modifier.align(Alignment.TopStart).padding(inset).clip(RoundedCornerShape(6.dp)).background(container)
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .semantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (showIcon) Icon(icon, null, Modifier.size(12.dp), tint = content)
        Text(label, color = content, fontSize = 12.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.SemiBold, maxLines = 1)
    }
}

/** Placeholder with the shape of [VideoCard] while the first data loads. */
@Composable
fun SkeletonVideoCard(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        SkeletonBox(Modifier.fillMaxWidth().aspectRatio(16f / 9f), RoundedCornerShape(0.dp))
        Row(Modifier.padding(start = 12.dp, top = 10.dp, bottom = 16.dp, end = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SkeletonBox(Modifier.size(36.dp), CircleShape)
            Column(Modifier.weight(1f)) {
                SkeletonBox(Modifier.fillMaxWidth(0.8f).height(13.dp))
                SkeletonBox(Modifier.padding(top = 8.dp).fillMaxWidth(0.5f).height(11.dp))
            }
        }
    }
}

/** Row with a 16:9 picture on the left (mockup `.lr` / `.er`): search results, wide home list, downloads. */
@Composable
fun VideoRow(
    thumb: ThumbSpec,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    thumbWidth: Dp = 136.dp,
    badge: String? = null,
    progress: Float = 0f,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    extra: @Composable () -> Unit = {},
    trailing: @Composable () -> Unit = {},
    /** Top-left corner badge ([CardBadge]); the duration [badge] stays bottom-right. */
    cornerBadge: (@Composable BoxScope.() -> Unit)? = null,
    subtitleAccent: String? = null,
    dimmed: Boolean = false,
) {
    val src = remember { MutableInteractionSource() }
    Row(
        modifier.fillMaxWidth().then(if (onClick != null) Modifier.pressScale(src) else Modifier).clip(RoundedCornerShape(10.dp))
            .background(if (selected) surface3 else Color.Transparent)
            .then(if (onClick != null) Modifier.clickable(interactionSource = src, indication = LocalIndication.current, role = Role.Button, onClick = onClick) else Modifier)
            .padding(start = 14.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.width(thumbWidth).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp))) {
            VideoThumb(thumb, Modifier.fillMaxSize(), colorFilter = if (dimmed) DimFilter else null)
            if (cornerBadge != null) cornerBadge()
            if (!badge.isNullOrEmpty()) {
                Text(
                    badge, color = text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp).clip(RoundedCornerShape(4.dp))
                        .background(Color.Black.copy(alpha = 0.8f)).padding(horizontal = 5.dp, vertical = 1.dp),
                )
            }
            if (progress > 0f) {
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = 0.28f))) {
                    Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).fillMaxSize().background(accent))
                }
            }
        }
        Column(Modifier.weight(1f).padding(top = 2.dp)) {
            Text(title, color = if (dimmed) text2 else text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                if (subtitleAccent == null) AnnotatedString(subtitle) else buildAnnotatedString {
                    withStyle(SpanStyle(color = NewText, fontWeight = FontWeight.SemiBold)) { append(subtitleAccent) }
                    if (subtitle.isNotBlank()) append(" · $subtitle")
                },
                color = text3, fontSize = 11.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
            extra()
        }
        trailing()
    }
}

/** One line of [CardMenuSheet]. */
data class CardMenuOption(val icon: ImageVector, val label: String, val danger: Boolean = false, val onClick: () -> Unit)

/** Bottom sheet of a feed card (mockup 3): picture + title + status on top, then the actions. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CardMenuSheet(thumb: ThumbSpec, title: String, status: String, options: List<CardMenuOption>, onDismiss: () -> Unit) {
    AppSheet(onDismiss, RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 10.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                VideoThumb(thumb, Modifier.width(96.dp).aspectRatio(16f / 9f), RoundedCornerShape(6.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, color = text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (status.isNotEmpty()) Text(status, color = text3, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(line))
            val first = remember { FocusRequester() }
            if (LocalContext.current.isTv) LaunchedEffect(Unit) { first.requestWhenReady() }
            options.forEachIndexed { i, o ->
                Row(
                    Modifier.fillMaxWidth().height(50.dp).then(if (i == 0) Modifier.focusRequester(first) else Modifier).clickable(role = Role.Button, onClick = o.onClick).padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    val tint = if (o.danger) Color(0xFFFCA5A5) else text
                    Icon(o.icon, null, Modifier.size(22.dp), tint = if (o.danger) tint else text2)
                    Text(o.label, color = tint, fontSize = 14.sp)
                }
            }
        }
    }
}
