package local.animeseven.ui.components

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import local.animeseven.tv.isTv
import local.animeseven.ui.theme.surface2

/** Bottom sheet. On TV it opens in full and has no drag handle (a remote cannot drag, and the handle would take the focus). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSheet(
    onDismiss: () -> Unit,
    shape: Shape = BottomSheetDefaults.ExpandedShape,
    skipPartiallyExpanded: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val tv = LocalContext.current.isTv
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = skipPartiallyExpanded || tv),
        containerColor = surface2,
        shape = shape,
        dragHandle = if (tv) ({ Spacer(Modifier.height(16.dp)) }) else ({ BottomSheetDefaults.DragHandle() }),
        content = content,
    )
}
