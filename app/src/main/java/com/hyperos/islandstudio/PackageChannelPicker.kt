package com.hyperos.islandstudio

import android.content.pm.ApplicationInfo
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

private val PickerCardShape = RoundedCornerShape(20.dp)
private val PickerIconShape = RoundedCornerShape(12.dp)

/**
 * English only for strings that this sheet uses. They are deliberately kept
 * out of the shared localization maps so those files stay untouched; whenever
 * a shared tr() translation exists, it wins.
 */
private fun pickerText(ru: String, en: String): String =
    if (activeAppLocale.language.startsWith("en")) {
        tr(ru).takeIf { it != ru } ?: en
    } else {
        ru
    }

private data class PickerApp(
    val label: String,
    val packageName: String,
    val isSystem: Boolean,
    val icon: Drawable?
)

private enum class TriState { Checked, Indeterminate, Unchecked }

/**
 * Нижний лист выбора приложений и каналов уведомлений.
 *
 * Пустой [selectedPackages] означает «Любое приложение». Для приложения без
 * записи в [selections] действуют все каналы; явная запись с allChannels=true
 * делает то же самое, но сохраняет выбор пользователя. Запись с
 * allChannels=false и пустым списком означает «приложение выбрано, но каналы
 * не разрешены».
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PackageChannelPickerSheet(
    selectedPackages: Set<String>,
    selections: Map<String, PackageChannelSelection>,
    onApply: (Set<String>, Map<String, PackageChannelSelection>) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var editedPackages by remember(selectedPackages) { mutableStateOf(selectedPackages) }
    var editedSelections by remember(selections) { mutableStateOf(selections) }
    var query by remember { mutableStateOf("") }
    var showSystem by remember { mutableStateOf(false) }
    var apps by remember { mutableStateOf<List<PickerApp>?>(null) }
    var expandedPackage by remember { mutableStateOf<String?>(null) }
    var loadingPackages by remember { mutableStateOf<Set<String>>(emptySet()) }
    val channelCache = remember { mutableStateMapOf<String, List<IslandChannelInfo>>() }

    LaunchedEffect(context) {
        if (apps != null) return@LaunchedEffect
        apps = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            @Suppress("DEPRECATION")
            pm.getInstalledApplications(0)
                .mapNotNull { info ->
                    if (info.packageName == context.packageName) return@mapNotNull null
                    val label = runCatching { pm.getApplicationLabel(info).toString() }
                        .getOrNull()?.takeIf { it.isNotBlank() } ?: info.packageName
                    val system = (info.flags and
                        (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0
                    PickerApp(
                        label = label,
                        packageName = info.packageName,
                        isSystem = system,
                        icon = runCatching { pm.getApplicationIcon(info) }.getOrNull()
                    )
                }
                .distinctBy { it.packageName }
                .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
        }
    }

    suspend fun ensureChannels(packageName: String, force: Boolean = false) {
        if (packageName in loadingPackages) return
        if (!force && channelCache.containsKey(packageName)) return
        loadingPackages = loadingPackages + packageName
        try {
            val loaded = withContext(Dispatchers.IO) {
                runCatching { IslandNotificationChannelStore.load(context, packageName) }
                    .getOrDefault(emptyList())
            }
            channelCache[packageName] = loaded
        } finally {
            loadingPackages = loadingPackages - packageName
        }
    }

    // Подсчёты «2 из 5» для уже сохранённых частичных выборов должны быть
    // точными сразу, поэтому их каналы подгружаем при открытии листа.
    LaunchedEffect(Unit) {
        editedSelections.values
            .filter { !it.allChannels }
            .map { it.packageName }
            .distinct()
            .forEach { ensureChannels(it) }
    }

    // При раскрытии перечитываем список: приложение могло создать новые
    // каналы, а прошлая попытка могла не дойти до слушателя. Если запрос
    // не удался, load() вернёт накопленный кэш.
    LaunchedEffect(expandedPackage) {
        expandedPackage?.let { ensureChannels(it, force = true) }
    }

    fun reset() {
        editedPackages = emptySet()
        editedSelections = emptyMap()
        expandedPackage = null
    }

    // Названия пакетов из старых копий могут отличаться регистром: движок
    // сравнивает их без учёта регистра, поэтому и пикер обязан так же.
    fun selectionFor(packageName: String): PackageChannelSelection? =
        editedSelections[packageName]
            ?: editedSelections.entries.firstOrNull {
                it.key.equals(packageName, ignoreCase = true)
            }?.value

    fun toggleApp(packageName: String) {
        if (packageName in editedPackages) {
            editedPackages = editedPackages - packageName
            if (expandedPackage == packageName) expandedPackage = null
        } else {
            editedPackages = editedPackages + packageName
            // Явный выбор каналов снимаем: новое приложение разрешает все.
            editedSelections = editedSelections - packageName
        }
    }

    fun selectAllChannels(packageName: String) {
        val current = selectionFor(packageName)
        val next = if (current == null || current.allChannels) {
            // Повторное нажатие снимает выбор: приложение остаётся выбранным,
            // но ни один канал не разрешён.
            PackageChannelSelection(
                packageName = packageName,
                channelIds = emptyList(),
                allChannels = false
            )
        } else {
            PackageChannelSelection(packageName = packageName, allChannels = true)
        }
        editedPackages = editedPackages + packageName
        editedSelections = editedSelections - packageName + (packageName to next)
    }

    fun toggleChannel(packageName: String, channelId: String, availableIds: List<String>) {
        val selection = selectionFor(packageName)
        val selectedIds = when {
            packageName !in editedPackages -> emptySet()
            selection == null || selection.allChannels -> availableIds.toSet()
            else -> selection.channelIds.toSet()
        }
        val next = if (channelId in selectedIds) selectedIds - channelId else selectedIds + channelId
        editedPackages = editedPackages + packageName
        editedSelections = editedSelections - packageName + (packageName to PackageChannelSelection(
            packageName = packageName,
            channelIds = next.toList(),
            allChannels = false
        ))
    }

    val filteredApps = remember(apps, query, showSystem, editedPackages, editedSelections) {
        val all = apps.orEmpty()
        val visible = if (showSystem) all else all.filter {
            !it.isSystem || it.packageName in editedPackages ||
                editedSelections.keys.any { key -> key.equals(it.packageName, ignoreCase = true) }
        }
        val needle = query.trim().lowercase(Locale.ROOT)
        if (needle.isEmpty()) visible else visible.filter {
            it.label.lowercase(Locale.ROOT).contains(needle) ||
                it.packageName.lowercase(Locale.ROOT).contains(needle)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .imePadding()
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        pickerText("Приложения и каналы", "Apps and channels"),
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        pickerText(
                            "Уведомления только из выбранных приложений и каналов",
                            "Notifications only from selected apps and channels"
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = tr("Закрыть"),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                HyperOsTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    placeholder = {
                        Text(
                            pickerText(
                                "Поиск приложения или пакета",
                                "Search app or package"
                            )
                        )
                    }
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.small)
                        .toggleable(showSystem, role = Role.Switch) { showSystem = it }
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            pickerText(
                                "Показывать системные приложения",
                                "Show system apps"
                            ),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            pickerText(
                                "Служебные компоненты, драйверы и навигация",
                                "Service components, drivers and navigation"
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    HyperOsSwitch(
                        checked = showSystem,
                        onCheckedChange = { showSystem = it },
                        modifier = Modifier.semantics {
                            contentDescription = pickerText(
                                "Показывать системные приложения",
                                "Show system apps"
                            )
                        }
                    )
                }
            }

            LazyColumn(
                Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "any") {
                    AnyAppRow(
                        selected = editedPackages.isEmpty(),
                        onClick = ::reset
                    )
                }
                when {
                    apps == null -> item(key = "apps-loading") { AppsLoadingRow() }
                    filteredApps.isEmpty() -> item(key = "apps-empty") {
                        Text(
                            pickerText("Приложения не найдены", "No apps found"),
                            Modifier.padding(vertical = 20.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    else -> items(filteredApps, key = { it.packageName }) { app ->
                        val selected = app.packageName in editedPackages
                        val selection = selectionFor(app.packageName)
                        val channels = channelCache[app.packageName]
                        val expanded = expandedPackage == app.packageName
                        AppRowCard(
                            app = app,
                            selected = selected,
                            selection = selection,
                            channels = channels,
                            channelsLoading = expanded && channels == null,
                            expanded = expanded,
                            onToggleApp = { toggleApp(app.packageName) },
                            onToggleExpanded = {
                                expandedPackage = if (expanded) null else app.packageName
                            },
                            onToggleChannel = { channelId ->
                                toggleChannel(
                                    packageName = app.packageName,
                                    channelId = channelId,
                                    availableIds = channels.orEmpty().map { it.id }
                                )
                            },
                            onSelectAllChannels = { selectAllChannels(app.packageName) }
                        )
                    }
                }
            }

            HorizontalDivider(
                Modifier.padding(horizontal = 16.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                HyperOsButton(
                    onClick = ::reset,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(tr("Сбросить"))
                }
                HyperOsButton(
                    onClick = {
                        val cleaned = editedSelections
                            .filterKeys { key ->
                                editedPackages.any { it.equals(key, ignoreCase = true) }
                            }
                            .mapValues { (packageName, selection) ->
                                if (selection.allChannels) {
                                    PackageChannelSelection(
                                        packageName = packageName,
                                        allChannels = true
                                    )
                                } else {
                                    PackageChannelSelection(
                                        packageName = packageName,
                                        channelIds = selection.channelIds.distinct(),
                                        allChannels = false
                                    )
                                }
                            }
                        onApply(editedPackages, cleaned)
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                    prominent = true
                ) {
                    Text(tr("Готово"))
                }
            }
        }
    }
}

@Composable
private fun AnyAppRow(selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = PickerCardShape, color = colors.surfaceContainer) {
        Row(
            Modifier
                .fillMaxWidth()
                .toggleable(selected, role = Role.Checkbox) { onClick() }
                .semantics {
                    stateDescription = if (selected) {
                        pickerText("Выбраны все приложения", "All apps selected")
                    } else {
                        pickerText("Не выбрано", "Not selected")
                    }
                }
                .heightIn(min = 64.dp)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(PickerIconShape)
                    .background(colors.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.Apps,
                    contentDescription = null,
                    tint = colors.onPrimaryContainer
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    pickerText("Любое приложение", "Any app"),
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    if (selected) {
                        pickerText(
                            "Уведомления всех приложений",
                            "Notifications from all apps"
                        )
                    } else {
                        pickerText(
                            "Снять выбор со всех приложений",
                            "Clear selection of all apps"
                        )
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
            TriStateMark(if (selected) TriState.Checked else TriState.Unchecked)
        }
    }
}

@Composable
private fun AppRowCard(
    app: PickerApp,
    selected: Boolean,
    selection: PackageChannelSelection?,
    channels: List<IslandChannelInfo>?,
    channelsLoading: Boolean,
    expanded: Boolean,
    onToggleApp: () -> Unit,
    onToggleExpanded: () -> Unit,
    onToggleChannel: (String) -> Unit,
    onSelectAllChannels: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = PickerCardShape, color = colors.surfaceContainer) {
        Column {
            Row(
                Modifier
                    .fillMaxWidth()
                    .toggleable(selected, role = Role.Checkbox) { onToggleApp() }
                    .semantics {
                        stateDescription = appStateDescription(selected, selection, channels)
                    }
                    .heightIn(min = 64.dp)
                    .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppIcon(app.icon)
                Spacer(Modifier.width(12.dp))
                Column(
                    Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    Text(
                        app.label,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        app.packageName,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (selected) {
                        Text(
                            channelSubtitle(selection, channels),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selection != null && !selection.allChannels)
                                colors.primary else colors.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
                TriStateMark(
                    when {
                        !selected -> TriState.Unchecked
                        selection == null || selection.allChannels -> TriState.Checked
                        else -> TriState.Indeterminate
                    }
                )
                IconButton(onClick = onToggleExpanded, modifier = Modifier.size(48.dp)) {
                    Icon(
                        if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (expanded) {
                            pickerText("Скрыть каналы", "Hide channels")
                        } else {
                            pickerText("Показать каналы", "Show channels")
                        },
                        tint = colors.onSurfaceVariant
                    )
                }
            }
            if (expanded) {
                HorizontalDivider(
                    Modifier.padding(horizontal = 16.dp),
                    color = colors.outlineVariant
                )
                ChannelList(
                    appSelected = selected,
                    selection = selection,
                    channels = channels,
                    loading = channelsLoading,
                    onToggleChannel = onToggleChannel,
                    onSelectAllChannels = onSelectAllChannels
                )
            }
        }
    }
}

@Composable
private fun ChannelList(
    appSelected: Boolean,
    selection: PackageChannelSelection?,
    channels: List<IslandChannelInfo>?,
    loading: Boolean,
    onToggleChannel: (String) -> Unit,
    onSelectAllChannels: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val available = channels.orEmpty()
    val availableIds = available.map { it.id }
    // Сохранённые каналы, которых больше нет в системе: показываем отдельно,
    // чтобы частичный выбор не выглядел как «все» и его можно было почистить.
    val unavailableIds = if (selection == null || selection.allChannels) {
        emptyList()
    } else {
        selection.channelIds.filter { it !in availableIds }.distinct()
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 8.dp, top = 4.dp, bottom = 10.dp)
    ) {
        when {
            loading || channels == null -> Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(
                    Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = colors.primary
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    pickerText("Загружаем каналы…", "Loading channels…"),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
            available.isEmpty() && unavailableIds.isEmpty() -> Text(
                pickerText(
                    "Каналы ещё не обнаружены. Они появятся после первого уведомления приложения.",
                    "No channels discovered yet. They will appear after the app posts its first notification."
                ),
                Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant
            )
            else -> {
                val allSelected = appSelected && (selection == null || selection.allChannels)
                val selectedIds = when {
                    !appSelected -> emptySet()
                    allSelected -> availableIds.toSet()
                    else -> selection?.channelIds.orEmpty().toSet()
                }
                ChannelToggleRow(
                    name = pickerText("Выбрать все каналы", "Select all channels"),
                    channelId = null,
                    checked = allSelected,
                    onToggle = onSelectAllChannels
                )
                HorizontalDivider(
                    Modifier.padding(horizontal = 8.dp),
                    color = colors.outlineVariant
                )
                available.forEach { channel ->
                    ChannelToggleRow(
                        name = channel.name,
                        channelId = channel.id,
                        checked = channel.id in selectedIds,
                        onToggle = { onToggleChannel(channel.id) }
                    )
                }
                unavailableIds.forEach { channelId ->
                    ChannelToggleRow(
                        name = channelId,
                        channelId = channelId,
                        checked = channelId in selectedIds,
                        unavailable = true,
                        onToggle = { onToggleChannel(channelId) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ChannelToggleRow(
    name: String,
    channelId: String?,
    checked: Boolean,
    unavailable: Boolean = false,
    onToggle: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(checked, role = Role.Checkbox) { onToggle() }
            .semantics(mergeDescendants = true) {
                contentDescription = if (channelId != null) {
                    pickerText("Канал $name", "Channel $name")
                } else {
                    name
                }
                stateDescription = if (checked) {
                    pickerText("Выбрано", "Selected")
                } else {
                    pickerText("Не выбрано", "Not selected")
                }
            }
            .heightIn(min = 48.dp)
            .padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                name,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            when {
                unavailable -> Text(
                    pickerText("Недоступен в приложении", "Unavailable in app"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                channelId != null && channelId != name -> Text(
                    channelId,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun AppsLoadingRow() {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        CircularProgressIndicator(
            Modifier.size(22.dp),
            strokeWidth = 2.dp,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.width(10.dp))
        Text(
            pickerText("Загружаем приложения…", "Loading apps…"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun AppIcon(drawable: Drawable?) {
    val bitmap by produceState<ImageBitmap?>(initialValue = null, key1 = drawable) {
        value = withContext(Dispatchers.IO) {
            runCatching { drawable?.toBitmap(96, 96)?.asImageBitmap() }.getOrNull()
        }
    }
    val image = bitmap
    if (image != null) {
        Image(
            bitmap = image,
            contentDescription = null,
            modifier = Modifier
                .size(40.dp)
                .clip(PickerIconShape)
        )
    } else {
        Box(
            Modifier
                .size(40.dp)
                .clip(PickerIconShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Default.Apps,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun TriStateMark(state: TriState) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
        when (state) {
            TriState.Checked -> Box(
                Modifier
                    .size(24.dp)
                    .background(colors.primary, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.Check,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = colors.onPrimary
                )
            }
            TriState.Indeterminate -> Box(
                Modifier
                    .size(24.dp)
                    .background(colors.primary, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier
                        .width(12.dp)
                        .height(2.dp)
                        .background(colors.onPrimary, CircleShape)
                )
            }
            TriState.Unchecked -> Box(
                Modifier
                    .size(24.dp)
                    .border(1.5.dp, colors.outline, CircleShape)
            )
        }
    }
}

private fun channelSubtitle(
    selection: PackageChannelSelection?,
    channels: List<IslandChannelInfo>?
): String {
    if (selection == null || selection.allChannels) {
        return pickerText("Каналы: все", "Channels: all")
    }
    return pickerText("Каналы: ", "Channels: ") + channelCountText(selection, channels)
}

private fun channelCountText(
    selection: PackageChannelSelection,
    channels: List<IslandChannelInfo>?
): String {
    val selectedIds = selection.channelIds.distinct()
    val selectedCount = selectedIds.size
    if (channels == null) return pickerText("$selectedCount из …", "$selectedCount of …")
    val availableIds = channels.mapTo(HashSet()) { it.id }
    // Недоступные сохранённые id входят и в выбранные, и в общее число:
    // иначе счётчик «2 из 3» врал бы после удаления канала приложением.
    val unavailableCount = selectedIds.count { it !in availableIds }
    val total = channels.size + unavailableCount
    return pickerText("$selectedCount из $total", "$selectedCount of $total")
}

private fun appStateDescription(
    selected: Boolean,
    selection: PackageChannelSelection?,
    channels: List<IslandChannelInfo>?
): String = when {
    !selected -> pickerText("Не выбрано", "Not selected")
    selection == null || selection.allChannels ->
        pickerText("Выбрано, все каналы", "Selected, all channels")
    else -> pickerText("Выбрано частично, каналы: ", "Partially selected, channels: ") +
        channelCountText(selection, channels)
}
