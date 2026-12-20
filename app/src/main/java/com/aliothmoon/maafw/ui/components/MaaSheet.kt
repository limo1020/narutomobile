package com.aliothmoon.maafw.ui.components

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.aliothmoon.maafw.R
import com.aliothmoon.maafw.theme.MaaDesignTokens
import com.aliothmoon.maafw.theme.MaaTheme
import com.aliothmoon.maafw.theme.OpaqueTheme

private const val SheetScrimAlpha = 0.52f

/**
 * 统一的 modal sheet 脚手架：固定 3/4 高度、跳过半展开、禁手势拖拽（无把手），
 * 关闭走遮罩点击 / 返回键 / 标题栏按钮
 *
 * content 收到的 Modifier 已带高度/水平边距/顶部间距/导航栏与输入法 inset
 */
@Composable
fun MaaModalSheet(
    onDismiss: () -> Unit,
    content: @Composable (Modifier) -> Unit,
) {
    OpaqueTheme {
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        ) {
            Box(Modifier.fillMaxSize()) {
                // 遮罩：alpha 读在 drawBehind，只重绘不重组；点空白处关
                Box(
                    Modifier
                        .fillMaxSize()
                        .drawBehind { drawRect(MaaDesignTokens.Media.backdrop, alpha = SheetScrimAlpha) }
                        .pointerInput(Unit) { detectTapGestures(onTap = { onDismiss() }) },
                )
                // 顶角走风格 large（DEFAULT 12 / Semi modal 12；不用静态 pill，否则 Semi 主题顶角过圆）
                val topRadius = MaaTheme.style.radii.large
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .fillMaxHeight(MaaDesignTokens.Sheet.heightFraction),
                    shape = RoundedCornerShape(topStart = topRadius, topEnd = topRadius),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    content(
                        Modifier
                            .fillMaxSize()
                            // 另开的窗口，主窗口根部那层空白失焦的命中树够不到这里
                            .clearFocusOnBlankTap()
                            .padding(horizontal = MaaDesignTokens.Spacing.lg)
                            .padding(top = MaaDesignTokens.Spacing.sm)
                            .navigationBarsPadding()
                            .imePadding(),
                    )
                }
            }
        }
    }
}

/** 无拖拽把手 sheet 的统一标题栏：可选返回键 + 标题 + 关闭钮（M3 默认 ≥48dp 触控） */
@Composable
fun MaaSheetHeader(
    title: String,
    onClose: () -> Unit,
    onBack: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.common_back))
            }
        }
        if (onBack == null) ChapterMark()
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
            maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onClose) {
            Box(Modifier.size(30.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest,
                androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.common_close),
                    modifier = Modifier.size(18.dp))
            }
        }
    }
}
