package com.hyperos.islandstudio

import android.app.NotificationChannel
import android.content.Context
import android.os.Process
import android.os.UserHandle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.util.concurrent.ConcurrentHashMap

/**
 * Канал уведомлений приложения, который можно показать в пикере.
 * Текст уведомлений здесь не хранится: только идентификатор, название
 * и важность, полученные от системы.
 */
data class IslandChannelInfo(
    val id: String,
    val name: String,
    val importance: Int = 0
)

/**
 * Кэш каналов уведомлений по пакетам.
 *
 * Служба [HyperIslandNotificationService] должна вызвать [attach] в onCreate и
 * [detach] в onDestroy, а в onNotificationPosted — [remember] для каждого
 * нового уведомления. Пикер вызывает [load] на фоновом потоке.
 *
 * [remember] никогда не обращается к binder: служба вызывается на каждое
 * уведомление, и синхронный запрос списка каналов там недопустим. Полный
 * список запрашивает только [load] на IO-потоке, а при ошибке доступа
 * возвращается то, что уже накопилось в кэше.
 *
 * Кэш разделён по пользователю: один и тот же пакет в основном профиле и в
 * рабочем профиле — разные наборы каналов. Все операции потокобезопасны.
 */
object IslandNotificationChannelStore {

    @Volatile
    private var service: NotificationListenerService? = null

    private data class PackageKey(val user: UserHandle, val packageName: String)

    private val cache =
        ConcurrentHashMap<PackageKey, ConcurrentHashMap<String, IslandChannelInfo>>()

    /** Подключает активный слушатель уведомлений (вызывать в onCreate). */
    fun attach(listener: NotificationListenerService) {
        service = listener
    }

    /** Отключает слушатель. Если передан другой экземпляр — ничего не делает. */
    fun detach(listener: NotificationListenerService? = null) {
        if (listener == null || service === listener) service = null
    }

    /**
     * Запоминает пакет и канал из нового уведомления без запросов к binder.
     *
     * Если передан [ranking] из onNotificationPosted(sbn, rankingMap), название
     * и важность канала берутся из его метаданных — они уже пришли вместе с
     * уведомлением. Иначе временно используется id канала; настоящее название
     * подставит [load], когда пикер откроется.
     */
    fun remember(
        sbn: StatusBarNotification,
        ranking: NotificationListenerService.RankingMap? = null
    ) {
        val packageName = sbn.packageName ?: return
        val channelId = sbn.notification?.channelId ?: return
        val user = sbn.user ?: UserHandle.getUserHandleForUid(sbn.uid)
        val channels = cache.computeIfAbsent(keyFor(packageName, user)) { ConcurrentHashMap() }

        val existing = channels[channelId]
        // Настоящее название уже известно — не тратим время на ranking.
        if (existing != null && existing.name != existing.id) return

        val ranked = rankingChannel(ranking, sbn.key)
            ?.takeIf { it.id == channelId }
        val info = ranked?.let(::toInfo) ?: IslandChannelInfo(channelId, channelId)
        if (existing == null || info.name != info.id) {
            channels[channelId] = info
        }
    }

    /**
     * Возвращает каналы пакета: системный список (если слушатель подключён)
     * объединяется с уже накопленным кэшем. Метод блокирующий, вызывать
     * только с фонового потока. При ошибках доступа отдаёт кэш.
     */
    fun load(
        context: Context,
        packageName: String,
        user: UserHandle = Process.myUserHandle()
    ): List<IslandChannelInfo> {
        if (packageName.isBlank() || packageName == context.packageName) return emptyList()

        val key = keyFor(packageName, user)
        val cached = cache[key]?.values?.toList().orEmpty()
        val resolved = resolveChannels(packageName, user)

        if (resolved.isNotEmpty()) {
            val map = cache.computeIfAbsent(key) { ConcurrentHashMap() }
            resolved.forEach { map[it.id] = it }
        }

        val merged = LinkedHashMap<String, IslandChannelInfo>()
        cached.forEach { merged[it.id] = it }
        // Системные данные важнее названия-заглушки из remember().
        resolved.forEach { merged[it.id] = it }

        return merged.values.sortedWith(CHANNEL_ORDER)
    }

    /** Есть ли в кэше хотя бы один канал этого пакета. */
    fun hasCached(
        packageName: String,
        user: UserHandle = Process.myUserHandle()
    ): Boolean = cache[keyFor(packageName, user)]?.isNotEmpty() == true

    private fun keyFor(packageName: String, user: UserHandle): PackageKey =
        PackageKey(user, packageName)

    private fun rankingChannel(
        ranking: NotificationListenerService.RankingMap?,
        key: String
    ): NotificationChannel? {
        if (ranking == null) return null
        return try {
            val out = NotificationListenerService.Ranking()
            if (ranking.getRanking(key, out)) out.channel else null
        } catch (t: Throwable) {
            null
        }
    }

    private fun resolveChannels(
        packageName: String,
        user: UserHandle
    ): List<IslandChannelInfo> {
        val listener = service ?: return emptyList()
        return try {
            listener.getNotificationChannels(packageName, user)
                .orEmpty()
                .mapNotNull(::toInfo)
        } catch (t: Throwable) {
            // SecurityException, DeadObjectException и любые сбои HyperOS:
            // остаёмся на кэше, пикер покажет то, что уже видели.
            emptyList()
        }
    }

    private fun toInfo(channel: NotificationChannel): IslandChannelInfo? {
        val id = channel.id?.takeIf { it.isNotBlank() } ?: return null
        val name = channel.name?.toString()?.trim()?.takeIf { it.isNotEmpty() } ?: id
        return IslandChannelInfo(id = id, name = name, importance = channel.importance)
    }

    private val CHANNEL_ORDER = Comparator<IslandChannelInfo> { a, b ->
        val byImportance = b.importance.compareTo(a.importance)
        if (byImportance != 0) byImportance
        else String.CASE_INSENSITIVE_ORDER.compare(a.name, b.name)
    }
}
