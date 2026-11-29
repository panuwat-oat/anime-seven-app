package local.animeseven.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import local.animeseven.data.SeriesCard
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
        Box(modifier.clickable(role = Role.Button, onClick = onClick).minimumInteractiveComponentSize()) { body() }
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
    Box(modifier.clip(shape).background(surface2))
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
    Row(
        modifier.fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) surface2 else Color.Transparent)
            .clickable(onClick = onClick)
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
    Column(modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick)) {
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
