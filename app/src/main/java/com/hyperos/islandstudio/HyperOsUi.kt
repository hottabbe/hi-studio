package com.hyperos.islandstudio

import com.hyperos.islandstudio.Text

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Based on HyperOS 4 Settings.apk's Miuix colors, typography and dimensions.
// Some text colors are adjusted for contrast; the system supplies day/night.
private val hyperOsLight = lightColorScheme(
    primary = Color(0xFF005DC6), onPrimary = Color.White,
    primaryContainer = Color(0xFFE7F1FF), onPrimaryContainer = Color(0xFF004DAD),
    secondaryContainer = Color(0xFFE7F1FF), onSecondaryContainer = Color(0xFF104B8E),
    tertiaryContainer = Color(0xFFE9F4ED), onTertiaryContainer = Color(0xFF215934),
    background = Color(0xFFF3F3F3), onBackground = Color(0xFF171717),
    surface = Color.White, onSurface = Color(0xFF171717),
    surfaceVariant = Color(0xFFF3F3F3), onSurfaceVariant = Color(0xFF626262),
    surfaceContainerLow = Color.White, surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFF0F0F0), surfaceContainerHighest = Color(0xFFE8E8E8),
    outline = Color(0xFF777777), outlineVariant = Color(0xFFE5E5E5),
    error = Color(0xFFBB242B)
)

private val hyperOsDark = darkColorScheme(
    primary = Color(0xFF83B2FF), onPrimary = Color(0xFF092C5B),
    primaryContainer = Color(0xFF19345A), onPrimaryContainer = Color(0xFFB7D3FF),
    secondaryContainer = Color(0xFF19345A), onSecondaryContainer = Color(0xFFB7D3FF),
    tertiaryContainer = Color(0xFF1B3626), onTertiaryContainer = Color(0xFFB1DFBF),
    background = Color.Black, onBackground = Color(0xFFF2F2F2),
    surface = Color(0xFF242424), onSurface = Color(0xFFF2F2F2),
    surfaceVariant = Color(0xFF303030), onSurfaceVariant = Color(0xFFB1B1B1),
    surfaceContainerLow = Color(0xFF242424), surfaceContainer = Color(0xFF242424),
    surfaceContainerHigh = Color(0xFF303030), surfaceContainerHighest = Color(0xFF383838),
    outline = Color(0xFF919191), outlineVariant = Color(0xFF383838),
    error = Color(0xFFFF9A9F)
)

private val hyperOsTypography = Typography(
    headlineSmall = TextStyle(fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.Medium),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium),
    titleSmall = TextStyle(fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 15.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
)

@Composable
internal fun HyperOsTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) hyperOsDark else hyperOsLight,
        typography = hyperOsTypography,
        shapes = Shapes(
            extraSmall = RoundedCornerShape(8.dp),
            small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(16.dp),
            large = RoundedCornerShape(20.dp),
            extraLarge = RoundedCornerShape(24.dp)
        ),
        content = content
    )
}

@Composable
internal fun HyperOsCard(
    modifier: Modifier = Modifier,
    colors: CardColors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    content: @Composable ColumnScope.() -> Unit
) {
    Card(modifier = modifier, shape = MaterialTheme.shapes.large, colors = colors, content = content)
}

@Composable
internal fun HyperOsSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val dark = isSystemInDarkTheme()
    val offset by animateDpAsState(if (checked) 25.dp else 4.dp, label = "Switch thumb")
    val trackColor = when {
        checked && dark -> Color(0xFF277AF7)
        checked -> Color(0xFF3482FF)
        dark -> Color(0xFF626262)
        else -> Color(0xFF929292)
    }
    Box(
        modifier.clip(CircleShape)
            .toggleable(checked, role = Role.Switch, onValueChange = onCheckedChange)
            .size(52.dp, 48.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.size(49.dp, 28.dp).background(trackColor, CircleShape)) {
            Box(
                Modifier.align(Alignment.CenterStart).offset(x = offset).size(20.dp)
                    .background(Color.White, CircleShape)
                    .border(1.dp, colors.onSurface.copy(alpha = 0.06f), CircleShape)
            )
        }
    }
}

@Composable
internal fun HyperOsSettingsIcon(icon: ImageVector, modifier: Modifier = Modifier) {
    Box(
        modifier.size(34.dp).background(Color(0xFF2878DE), MaterialTheme.shapes.extraSmall),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, null, Modifier.size(19.dp), tint = Color.White)
    }
}

@Composable
internal fun HyperOsDialog(
    onDismissRequest: () -> Unit,
    title: @Composable () -> Unit,
    text: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = title,
        text = text,
        confirmButton = confirmButton,
        dismissButton = dismissButton,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.extraLarge
    )
}

@Composable
internal fun HyperOsButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    prominent: Boolean = false,
    content: @Composable RowScope.() -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        shape = MaterialTheme.shapes.small,
        colors = if (prominent) ButtonDefaults.buttonColors() else ButtonDefaults.buttonColors(
            containerColor = colors.primaryContainer, contentColor = colors.onPrimaryContainer
        ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        content = content
    )
}

@Composable
internal fun HyperOsTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: (@Composable () -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    singleLine: Boolean = false,
    isError: Boolean = false
) {
    val colors = MaterialTheme.colorScheme
    TextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.clip(MaterialTheme.shapes.small),
        label = label,
        placeholder = placeholder,
        leadingIcon = leadingIcon,
        singleLine = singleLine,
        isError = isError,
        shape = MaterialTheme.shapes.small,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = colors.surfaceVariant,
            unfocusedContainerColor = colors.surfaceVariant,
            errorContainerColor = colors.surfaceVariant,
            unfocusedIndicatorColor = Color.Transparent
        )
    )
}

@Composable
internal fun HyperOsChoice(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = label,
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        border = null,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = colors.surfaceVariant,
            selectedContainerColor = colors.primaryContainer,
            selectedLabelColor = colors.onPrimaryContainer
        )
    )
}

@Composable
internal fun HyperOsBottomBar(content: @Composable RowScope.() -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Column {
            HorizontalDivider()
            Row(
                Modifier.fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.displayCutout)
                        .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                    .selectableGroup(),
                content = content
            )
        }
    }
}

@Composable
internal fun RowScope.HyperOsDestination(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit
) {
    val color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        Modifier.weight(1f)
            .selectable(selected, onClick = onClick, role = Role.Tab)
            .heightIn(min = 54.dp)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = color)
        Spacer(Modifier.height(2.dp))
        Text(label, color = color, style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}
