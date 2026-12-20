package com.aliothmoon.maafw.ui.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.Surface
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.res.painterResource
import androidx.annotation.DrawableRes
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.semantics.Role
import com.aliothmoon.maafw.domain.Diagnostic
import com.aliothmoon.maafw.domain.DiagnosticSeverity
import com.aliothmoon.maafw.i18n.asString
import com.aliothmoon.maafw.theme.MaaDesignTokens
import com.aliothmoon.maafw.theme.MaaIcons
import com.aliothmoon.maafw.theme.MaaTheme
import com.aliothmoon.maafw.theme.ManMotion
import com.aliothmoon.maafw.theme.LocalOpaqueColorScheme
import com.aliothmoon.maafw.theme.MaaTone
import com.aliothmoon.maafw.theme.ThemeStyle
import com.aliothmoon.maafw.ui.i18n.asUiText

internal val CardExpand = androidx.compose.animation.EnterTransition.None
internal val CardCollapse = androidx.compose.animation.ExitTransition.None

/**
 * [collapsible] 要求有 [title]：折叠靠点标题行，没标题就没有可点的表头
 *
 * 展开态只活在本次会话（[rememberSaveable]）——收起是临时整理视线，不是配置，不该进 DataStore
 */
@Composable
fun MaaCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    collapsible: Boolean = false,
    /** 仅首次组合生效；折叠态随 rememberSaveable 存续，之后由用户点击决定 */
    initiallyExpanded: Boolean = true,
    /** 收起时贴着箭头展示的单行摘要；展开后隐藏——正文自己会说明当前选择 */
    summary: String? = null,
    // 分组内边距跟随当前主题。
    contentPadding: PaddingValues = PaddingValues(
        horizontal = MaaTheme.style.cardInnerPadding,
        vertical = if (collapsible) 12.dp else MaaTheme.style.cardInnerPadding,
    ),
    /** 非空且变了就展开一次（设置搜索定位用）；不锁定，用户之后照样能收起 */
    revealToken: Any? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    // 不要给 rememberSaveable 传 key：运行时已废弃它，理由正是会绕开位置作用域造成状态串卡
    var expanded by rememberSaveable { mutableStateOf(initiallyExpanded) }
    val canCollapse = collapsible && title != null
    if (canCollapse && revealToken != null) {
        LaunchedEffect(revealToken) { expanded = true }
    }

    val inline = LocalSettingsGroup.current && MaaTheme.themeStyle == ThemeStyle.REFINED
    val padding = if (inline) PaddingValues(vertical = MaaDesignTokens.Spacing.sm) else contentPadding
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = if (inline) Color.Transparent else MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = MaaTheme.style.cardElevation),
        border = if (LocalSettingsGroup.current) null else BorderStroke(MaaDesignTokens.Separator.thickness,
            if (MaaTheme.themeStyle == ThemeStyle.REFINED) MaterialTheme.colorScheme.outlineVariant else MaterialTheme.colorScheme.outline),
    ) {
        CompositionLocalProvider(
            LocalSettingsGroup provides false,
            LocalCardRowBleed provides padding.calculateStartPadding(LayoutDirection.Ltr),
        ) {
            Column(
                modifier = Modifier.padding(padding),
                verticalArrangement = Arrangement.spacedBy(
                    if (MaaTheme.themeStyle == ThemeStyle.REFINED) MaaDesignTokens.Spacing.md else MaaDesignTokens.Spacing.sm,
                ),
            ) {
                val chevron: @Composable () -> Unit = {
                    Icon(
                        imageVector = MaaIcons.ChevronDown,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(MaaDesignTokens.IconSize.sm)
                            .rotate(if (expanded) 180f else 0f),
                    )
                }
                when {
                    // trailing 已占住表头右侧，此时只有箭头本身可点，避免与开关抢同一片区域
                    trailing != null -> MaaLabeledControlRow(
                        label = title.orEmpty(),
                        labelStyle = if (canCollapse) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.titleMedium,
                        leading = leading,
                        trailing = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(MaaDesignTokens.Spacing.sm),
                            ) {
                                trailing()
                                if (canCollapse) {
                                    Box(
                                        Modifier.clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                        ) { expanded = !expanded },
                                    ) {
                                        chevron()
                                    }
                                }
                            }
                        },
                    )

                    title != null -> {
                        val toggle = if (canCollapse) {
                            Modifier.cardRowClickable(LocalCardRowBleed.current, enabled = true) {
                                expanded = !expanded
                            }.defaultMinSize(minHeight = 30.dp)
                        } else {
                            Modifier
                        }
                        if (canCollapse && !expanded && summary != null) {
                            // 摘要是资源名这类外部文本，可能很长：标题按自身宽度先排，摘要只拿剩下的并截断，
                            // 反过来标题会被挤成一列一个字
                            Row(
                                modifier = toggle.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(MaaDesignTokens.Spacing.md),
                            ) {
                                leading?.invoke()
                                Text(text = title, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(MaaDesignTokens.Spacing.sm, Alignment.End),
                                ) {
                                    Text(
                                        text = summary,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    chevron()
                                }
                            }
                        } else {
                            MaaLabeledControlRow(
                                label = title,
                                labelStyle = if (canCollapse) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.titleMedium,
                                leading = leading,
                                modifier = toggle,
                                trailing = { if (canCollapse) chevron() },
                            )
                        }
                    }
                }
                if (canCollapse) {
                    if (expanded) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(MaaDesignTokens.Spacing.sm),
                            content = content,
                        )
                    }
                } else {
                    content()
                }
            }
        }
    }
}

/**
 * 卡片的水平内边距；卡里的通栏可点行按它外扩，按下高亮铺到卡片两边，
 * 由卡片的圆角裁掉，不再缩在内容区里露出方角
 */
val LocalCardRowBleed = staticCompositionLocalOf { 0.dp }
internal val LocalSettingsGroup = staticCompositionLocalOf { false }

/** 横向外扩 [bleed]，占位宽度不变；随后补回同样的内边距，内容位置不动 */
fun Modifier.cardRowClickable(bleed: Dp, enabled: Boolean = true, onClick: () -> Unit): Modifier =
    horizontalBleed(bleed)
        .maaClickable(enabled = enabled, onClick = onClick)
        .padding(horizontal = bleed)

internal fun Modifier.horizontalBleed(bleed: Dp): Modifier =
    if (bleed == 0.dp) this else layout { measurable, constraints ->
        val extra = (bleed * 2).roundToPx()
        val placeable = measurable.measure(constraints.offset(horizontal = extra))
        layout((placeable.width - extra).coerceAtLeast(0), placeable.height) {
            placeable.place(-extra / 2, 0)
        }
    }

/** 尾控件固宽，标签占剩余并换行，避免长 label 挤掉 Switch/Icon */
@Composable
fun MaaLabeledControlRow(
    label: String,
    modifier: Modifier = Modifier,
    labelStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    labelColor: Color = Color.Unspecified,
    leading: (@Composable () -> Unit)? = null,
    trailing: @Composable () -> Unit,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MaaDesignTokens.Spacing.md),
    ) {
        leading?.invoke()
        Text(
            text = label,
            style = labelStyle,
            color = labelColor,
            modifier = Modifier.weight(1f),
        )
        Box(
            modifier = Modifier.wrapContentWidth(),
            contentAlignment = Alignment.Center,
        ) {
            trailing()
        }
    }
}

/** 统一按钮形状、语义、最小触控区和按压反馈；颜色与内边距由场景传入。 */
@Composable
fun MaaButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(MaaTheme.style.radii.button),
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    MaaButtonSurface(onClick, modifier, enabled, shape, colors, null, contentPadding, content)
}

@Composable
fun MaaOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(MaaTheme.style.radii.button),
    colors: ButtonColors = ButtonDefaults.outlinedButtonColors(),
    border: BorderStroke? = ButtonDefaults.outlinedButtonBorder(enabled),
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    MaaButtonSurface(onClick, modifier, enabled, shape, colors, border, contentPadding, content)
}

/** 不借用窗口级的原生 ripple；按压与取消均归当前按钮所有。 */
@Composable
private fun MaaButtonSurface(
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    shape: Shape,
    colors: ButtonColors,
    border: BorderStroke?,
    contentPadding: PaddingValues,
    content: @Composable RowScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val container = if (enabled) colors.containerColor else colors.disabledContainerColor
    val foreground = if (enabled) colors.contentColor else colors.disabledContentColor
    Surface(
        modifier = modifier.minimumInteractiveComponentSize()
            .clip(shape)
            .clickable(
                interactionSource = source,
                indication = MaaPressIndication(shape),
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            ),
        shape = shape,
        color = container,
        contentColor = foreground,
        border = border,
    ) {
        ProvideTextStyle(MaterialTheme.typography.labelLarge) {
            Row(
                Modifier.defaultMinSize(minWidth = ButtonDefaults.MinWidth, minHeight = ButtonDefaults.MinHeight)
                    .padding(contentPadding),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
                content = content,
            )
        }
    }
}

/**
 * 语义色描边按钮：描边跟内容同语义色（error / secondary…），不用默认灰描边
 *
 * 语义色给足时太抢，内容压 [contentAlpha]（默认 0.82）、描边压 [borderAlpha]（默认 0.45）——
 * 品牌主色等要给足的场景传 1f / 0.55f；描边宽度固定 `Border.selected`，与选中态同档
 */
@Composable
fun MaaSemanticOutlinedButton(
    onClick: () -> Unit,
    semantic: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentAlpha: Float = 0.82f,
    borderAlpha: Float = 0.45f,
    filled: Boolean = false,
    shape: Shape = RoundedCornerShape(MaaTheme.style.radii.button),
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    if (filled && semantic == MaterialTheme.colorScheme.primary) {
        MaaButton(onClick, modifier, enabled, shape, contentPadding = contentPadding, content = content)
        return
    }
    val background = (LocalOpaqueColorScheme.current ?: MaterialTheme.colorScheme).surface
    val onSurface = MaterialTheme.colorScheme.onSurface
    val ink = remember(semantic, contentAlpha, background, onSurface) {
        val initial = semantic.copy(alpha = contentAlpha).compositeOver(background)
        fun contrast(color: Color): Float {
            val a = color.luminance()
            val b = background.luminance()
            return (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f)
        }
        // 保留原语义色，在必要时才向正文色收紧；透明壁纸上也有稳定的按钮底色。
        if (contrast(initial) >= 5f) initial else {
            var low = 0f
            var high = 1f
            repeat(10) {
                val mid = (low + high) / 2f
                if (contrast(lerp(initial, onSurface, mid)) >= 5f) high = mid else low = mid
            }
            lerp(initial, onSurface, high)
        }
    }
    MaaOutlinedButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = shape,
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = if (filled) background else ink,
            containerColor = if (filled) semantic else background.copy(alpha = 0.96f),
        ),
        border = BorderStroke(
            MaaDesignTokens.Border.selected,
            semantic.copy(alpha = if (filled) 1f else borderAlpha),
        ),
        contentPadding = contentPadding,
        content = content,
    )
}

/**
 * 最常见的那种设置行：标签 + 开关
 *
 * [MaaLabeledControlRow] 的尾部什么控件都能放，这个只固定成开关——省掉每处再写一遍
 * `trailing = { MaaSwitch(...) }`。尾部不是开关（状态点、转圈、下拉）时仍用前者
 */
@Composable
fun MaaSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    @DrawableRes icon: Int? = null,
) {
    MaaLabeledControlRow(
        label = label,
        leading = icon?.let { { LineIcon(it) } },
        modifier = modifier,
        trailing = {
            MaaSwitch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
        },
    )
}

/**
 * 点进二级页面的一行：标题 + 说明 + 右侧箭头
 *
 * 与 [MaaLabeledControlRow] 分开：那个的尾部是控件、点的是控件本身；这个整行可点，
 * 语义是「离开当前页」
 */
@Composable
fun MaaNavigationRow(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .cardRowClickable(LocalCardRowBleed.current, onClick = onClick)
            .padding(vertical = MaaDesignTokens.Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MaaDesignTokens.Spacing.md),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(MaaDesignTokens.Spacing.xxs),
        ) {
            Text(text = label, style = MaterialTheme.typography.bodyLarge)
            description?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(MaaDesignTokens.IconSize.md),
        )
    }
}

/** 卡片配方 Surface；普通内容卡用 [MaaCard] */
@Composable
fun MaaCardSurface(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surface,
    border: BorderStroke = BorderStroke(MaaDesignTokens.Separator.thickness, MaterialTheme.colorScheme.outline),
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = color,
        shadowElevation = MaaTheme.style.cardElevation,
        border = border,
        content = content,
    )
}

/** A 40 × 24 track with a full-size touch target. No animation or offscreen layer. */
@Composable
fun MaaSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val tokens = MaaDesignTokens.Toggle
    val fraction by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = tween(ManMotion.fadeMs, easing = ManMotion.settle),
        label = "switch",
    )
    val track = lerp(colors.outline, colors.primary, fraction)
    val opacity = if (enabled) 1f else tokens.disabledOpacity
    val thumb = lerp(colors.surface, colors.onPrimary, fraction)
    Box(
        modifier.toggleable(
            value = checked, enabled = enabled, role = Role.Switch,
            interactionSource = null, indication = MaaPressIndication(CircleShape),
            onValueChange = onCheckedChange,
        ).minimumInteractiveComponentSize(),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(tokens.width, tokens.height).background(
                track.copy(alpha = track.alpha * opacity), CircleShape,
            ).padding(tokens.inset),
            contentAlignment = BiasAlignment(2f * fraction - 1f, 0f),
        ) {
            Box(Modifier.size(tokens.knob).background(thumb.copy(alpha = thumb.alpha * opacity), CircleShape))
        }
    }
}

@Composable
internal fun LineIcon(@DrawableRes icon: Int) {
    Icon(
        painter = painterResource(icon), contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(MaaDesignTokens.IconSize.md),
    )
}

@Composable
internal fun SectionLabel(text: String) {
    val sky = MaaTheme.themeStyle == ThemeStyle.REFINED
    Row(Modifier.padding(top = MaaDesignTokens.Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
        if (sky) {
            Box(Modifier.size(5.dp).rotate(45f).background(MaterialTheme.colorScheme.primary))
            Spacer(Modifier.width(MaaDesignTokens.Spacing.md))
        }
        Text(
            text, style = if (sky) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelMedium,
            color = if (sky) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * 同一 source 的多条并成一组：一个任务一次能报四五条，平铺时 source 前缀重复占满整屏，
 * 反而看不出到底是几个任务出了问题
 * 自身不滚动，高度受限的容器（AlertDialog 等）由调用方套 verticalScroll
 */
@Composable
fun MaaDiagnosticList(
    diagnostics: List<Diagnostic>,
    showSeverity: Boolean = false,
) {
    Column(verticalArrangement = Arrangement.spacedBy(MaaDesignTokens.Spacing.sm)) {
        diagnostics.groupBy { it.source }.forEach { (source, group) ->
            Column(verticalArrangement = Arrangement.spacedBy(MaaDesignTokens.Spacing.xxs)) {
                Text(
                    text = source,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                group.forEach {
                    val prefix = if (showSeverity) "[${it.severity.asUiText().asString()}] " else ""
                    Text(
                        text = "$prefix${it.message.asString()}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (it.severity == DiagnosticSeverity.Error) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
        }
    }
}

/**
 * 可选卡片：卡片配方 + 点击 + 选中态描边与底色
 *
 * 选中怎么表现集中在这里，各 Screen 不再各写一份 `if (selected) primaryContainer else surface`
 * [selected] 恒为 false 时就是一张普通可点卡片
 */
@Composable
fun MaaSelectableCard(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    MaaCardSurface(
        modifier = modifier
            .fillMaxWidth()
            .maaClickable(enabled = enabled, shape = MaterialTheme.shapes.medium, onClick = onClick)
            .alpha(if (enabled) 1f else MaaDesignTokens.Alpha.disabled),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            width = if (selected) MaaDesignTokens.Border.selected else MaaDesignTokens.Separator.thickness,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outline
            },
        ),
        content = content,
    )
}

/** [MaaSelectableCard] 行首的单选标记；选中填实并打勾 */
@Composable
fun MaaSelectionMarker(
    selected: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(MaaDesignTokens.IconContainer.xs)
            .clip(CircleShape)
            .border(
                width = MaaDesignTokens.Border.marker,
                color = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                shape = CircleShape,
            )
            .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent),
    ) {
        if (selected) {
            Icon(
                imageVector = Icons.Outlined.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(MaaDesignTokens.IconSize.xs),
            )
        }
    }
}

/** 图标外的一层圆或圆角方底；[shape] 默认圆角方，行尾的收起钮传 CircleShape */
@Composable
fun MaaIconBadge(
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    containerSize: Dp = MaaDesignTokens.IconContainer.md,
    shape: Shape? = null,
) {
    val badgeShape = shape ?: RoundedCornerShape(MaaTheme.style.radii.button)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(containerSize)
            .clip(badgeShape)
            .background(containerColor),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(MaaDesignTokens.IconSize.sm),
        )
    }
}

/** 卡片内一组控件的小标题；一张卡装多组时靠它区分，没有它几排 chip 分不清谁是谁 */
@Composable
fun MaaFieldLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}

@Composable
fun MaaInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(MaaDesignTokens.Spacing.lg),
        verticalAlignment = Alignment.Top,
    ) {
        // 标签按内容量宽：固定四六分会让「MaaFramework 版本」这类长标签在右侧还空着时就换行
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
        )
    }
}

/** 任务这一轮跑不了的原因；跳过不算出错，用警示色不用 error */
@Composable
fun MaaSkipReason(reason: String, modifier: Modifier = Modifier) {
    Text(
        text = reason,
        style = MaterialTheme.typography.bodySmall,
        color = MaaTheme.palette.warning.content,
        modifier = modifier,
    )
}

@Composable
fun MaaToneBadge(
    text: String,
    tone: MaaTone,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(MaaTheme.style.radii.inner))
            .background(tone.container)
            .padding(
                horizontal = MaaDesignTokens.Spacing.sm,
                vertical = MaaDesignTokens.Spacing.xxs,
            ),
        verticalAlignment = Alignment.CenterVertically,
        // 调用方定宽（列表里逐条对齐）时居中；自适应宽度没有多余空间，不受影响
        horizontalArrangement = Arrangement.spacedBy(MaaDesignTokens.Spacing.xs, Alignment.CenterHorizontally),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tone.content,
                modifier = Modifier.size(MaaDesignTokens.IconSize.xs),
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = tone.content,
        )
    }
}
