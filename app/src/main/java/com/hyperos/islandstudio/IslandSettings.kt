package com.hyperos.islandstudio

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

internal data class IslandSettings(
    val enabled: Boolean = true,
    val fileLogging: Boolean = false,
    val language: AppLanguage = AppLanguage.SYSTEM,
    val ongoingNotification: StudioNotificationConfig = StudioNotificationConfig()
)

internal object IslandPreferences {
    private val state = MutableStateFlow(IslandSettings())
    val settings = state.asStateFlow()

    fun init(context: Context) {
        val prefs = context.getSharedPreferences(ISLAND_PREFS_NAME, Context.MODE_PRIVATE)
        val language = AppLanguage.entries.firstOrNull {
            it.persisted == prefs.getString("app_language", AppLanguage.SYSTEM.persisted)
        } ?: AppLanguage.SYSTEM
        state.value = IslandSettings(
            prefs.getBoolean("enabled", true), prefs.getBoolean("fileLogging", false), language,
            StudioNotificationConfig.fromJson(runCatching {
                prefs.getString("ongoing_notification", null)?.let(::JSONObject)
            }.getOrNull())
        )
    }

    fun write(editor: SharedPreferences.Editor, updated: IslandSettings) = editor
        .putBoolean("enabled", updated.enabled).putBoolean("fileLogging", updated.fileLogging)
        .putString("app_language", updated.language.persisted)
        .putString("ongoing_notification", updated.ongoingNotification.toJson().toString())

    /** True when the user already has any persisted app setting. */
    fun hasStored(context: Context): Boolean {
        val prefs = context.getSharedPreferences(ISLAND_PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.contains("enabled") || prefs.contains("fileLogging") || prefs.contains("app_language")
    }

    /** Re-reads persisted settings after a first-run atomic write. */
    fun refresh(context: Context) {
        init(context)
        refreshActiveLocale(context)
    }

    fun change(context: Context, updated: IslandSettings, persist: Boolean = true) {
        val previous = state.value
        if (previous == updated) return
        if (previous.fileLogging && !updated.fileLogging) IslandFileLog.record(context, "file_logging_disabled")
        if (persist) write(context.getSharedPreferences(ISLAND_PREFS_NAME, Context.MODE_PRIVATE).edit(), updated).apply()
        if (previous.language != updated.language) refreshActiveLocale(context)
        state.value = updated
        if (previous.enabled != updated.enabled) {
            if (updated.enabled) IslandKeepAliveService.start(context)
            else {
                IslandLifecycle.dismissAll(context)
                context.stopService(android.content.Intent(context, IslandKeepAliveService::class.java))
            }
            runCatching { TileService.requestListeningState(context, ComponentName(context, IslandQuickSettingsTile::class.java)) }
            IslandFileLog.record(context, if (updated.enabled) "studio_enabled" else "studio_disabled")
        }
        if (updated.fileLogging && !previous.fileLogging) IslandFileLog.record(context, "file_logging_enabled")
    }
}

class IslandStudioApplication : Application() {
    // Не оборачивайте базовый контекст приложения в ContextWrapper: HyperOS
    // приводит его к ContextImpl при доставке broadcast в receiver и падает
    // с ClassCastException. Локаль для Activity задаётся в MainActivity.
    override fun onCreate() {
        super.onCreate()
        refreshActiveLocale(this)
        IslandPreferences.init(this)
        IslandRuleRepository.init(this)
        IslandPrivacy.register(this)
        IslandFileLog.record(this, "process_started")
    }
}

class IslandQuickSettingsTile : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    override fun onClick() {
        super.onClick()
        val current = IslandPreferences.settings.value
        IslandPreferences.change(applicationContext, current.copy(enabled = !current.enabled))
        updateTile()
    }

    private fun updateTile() {
        val active = IslandPreferences.settings.value.enabled
        qsTile?.apply {
            state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            subtitle = null
            updateTile()
        }
    }
}

internal object IslandFileLog {
    private const val MAX_BYTES = 2L * 1024 * 1024
    private val writer = Executors.newSingleThreadExecutor()
    private fun file(context: Context) = File(context.noBackupFilesDir, "hyperisland-events.jsonl")
    private fun archive(context: Context) = File(context.noBackupFilesDir, "hyperisland-events.previous.jsonl")

    fun record(context: Context, type: String, source: TriggerSourceType? = null, ruleId: String? = null) {
        if (!IslandPreferences.settings.value.fileLogging) return
        val app = context.applicationContext
        val line = JSONObject().put("time", System.currentTimeMillis()).put("event", type)
            .put("source", source?.name).put("rule", ruleId).toString() + "\n"
        writer.execute {
            runCatching {
                val target = file(app)
                if (target.length() >= MAX_BYTES && !target.renameTo(archive(app))) {
                    target.writeText("")
                }
                target.appendText(line)
            }.onFailure { android.util.Log.w("IslandFileLog", "Не удалось записать журнал", it) }
        }
    }

    fun hasSavedEvents(context: Context): Boolean = writer.submit<Boolean> {
        archive(context).length() > 0 || file(context).length() > 0
    }.get()

    fun snapshot(context: Context): ByteArray = writer.submit<ByteArray> {
        listOf(archive(context), file(context)).filter(File::isFile).fold(ByteArray(0)) { bytes, next ->
            bytes + next.readBytes()
        }
    }.get()
}
