package dev.xscrollguard

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.xscrollguard.detect.RedditExceptions
import dev.xscrollguard.engine.AppPolicy
import dev.xscrollguard.engine.Closure
import dev.xscrollguard.engine.ClosureLog
import dev.xscrollguard.engine.DailyAllowance
import dev.xscrollguard.engine.DailyUsage
import dev.xscrollguard.engine.GuardedApps
import dev.xscrollguard.engine.NsfwApps
import dev.xscrollguard.engine.ReelApps
import dev.xscrollguard.engine.SocialApps
import dev.xscrollguard.engine.SocialChoice
import dev.xscrollguard.engine.SocialSettings
import dev.xscrollguard.engine.TimeWindows
import dev.xscrollguard.vision.Sensitivity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

data class GuardSettings(
    val policies: List<AppPolicy>,
    val cooldowns: Map<String, Long>,
    val allowance: DailyAllowance,
    /** Apps whose reels use the allowance. */
    val reelPackages: Set<String>,
    val nsfw: NsfwSettings,
    /** Apps the picture check closed, and until when. */
    val closed: Map<String, Long>,
    val social: SocialSettings = SocialSettings(),
) {
    fun policy(packageName: String): AppPolicy = policies.first { it.packageName == packageName }
}

data class NsfwSettings(
    val enabled: Boolean = true,
    val sensitivity: Sensitivity = Sensitivity.BALANCED,
    /** Apps the user ticked or unticked; the rest follow [NsfwApps.picked]. */
    val choices: Map<String, Boolean> = emptyMap(),
    /** What passes Reddit's NSFW tag. The picture check is not touched by it. */
    val reddit: RedditExceptions = RedditExceptions.DEFAULT,
) {
    fun picked(browsers: Set<String>): Set<String> =
        if (enabled) NsfwApps.picked(browsers, choices) else emptySet()
}

/**
 * Settings, cooldowns, apps closed by the adult-content check, its closures of the last 7 days and today's
 * reel and social time, in local DataStore only.
 */
class SettingsStore(context: Context) {
    private val store = context.applicationContext.dataStore

    val settings: Flow<GuardSettings> = store.data.map { prefs ->
        GuardSettings(
            policies = GuardedApps.defaults.map { read(prefs, it) },
            cooldowns = GuardedApps.defaults.mapNotNull { d ->
                prefs[longPreferencesKey("${d.packageName}.cooldownUntil")]?.let { d.packageName to it }
            }.toMap(),
            allowance = readAllowance(prefs),
            reelPackages = ReelApps.all.map { it.packageName }
                .filterTo(LinkedHashSet()) { prefs[reelsEnabledKey(it)] ?: true },
            nsfw = NsfwSettings(
                enabled = prefs[NSFW_ENABLED] ?: true,
                sensitivity = Sensitivity.entries.firstOrNull { it.name == prefs[NSFW_SENSITIVITY] }
                    ?: Sensitivity.BALANCED,
                choices = prefs.perApp<Boolean>(NSFW_APP, ""),
                reddit = RedditExceptions(
                    allowed = prefs[REDDIT_ALLOWED] ?: RedditExceptions.DEFAULT.allowed,
                    textPostsPass = prefs[REDDIT_TEXT_POSTS] ?: RedditExceptions.DEFAULT.textPostsPass,
                ),
            ),
            closed = prefs.perApp<Long>(NSFW_CLOSED, CLOSED_UNTIL),
            social = SocialSettings(
                allowance = readSocialAllowance(prefs),
                apps = SocialChoice(prefs.perApp<Boolean>(SOCIAL_APP, ""), prefs.perApp<Long>(SOCIAL_REMOVED, "")),
            ),
        )
    }

    /** The adult-content closures still kept, oldest first. Backup and device transfer are off for the app. */
    val closures: Flow<List<Closure>> = store.data.map { ClosureLog.decode(it[NSFW_CLOSURES].orEmpty()) }

    suspend fun addClosure(closure: Closure) = editClosures { ClosureLog.kept(it + closure, closure.atMs) }

    suspend fun pruneClosures(nowMs: Long) = editClosures { ClosureLog.kept(it, nowMs) }

    suspend fun eraseClosures() = editClosures { emptyList() }

    private suspend fun editClosures(change: (List<Closure>) -> List<Closure>) {
        store.edit {
            val left = change(ClosureLog.decode(it[NSFW_CLOSURES].orEmpty()))
            if (left.isEmpty()) it.remove(NSFW_CLOSURES) else it[NSFW_CLOSURES] = ClosureLog.encode(left)
        }
    }

    val theme: Flow<ThemeSetting> = store.data.map { ThemeSetting.of(it[THEME]) }

    suspend fun saveTheme(theme: ThemeSetting) {
        store.edit { it[THEME] = theme.name }
    }

    /** Written by the service only. */
    val reelsUsage: Flow<DailyUsage> = store.data.map { prefs ->
        DailyUsage(day = prefs[REELS_DAY] ?: 0L, usedMs = prefs[REELS_USED_MS] ?: 0L)
    }

    suspend fun saveReelsUsage(usage: DailyUsage) {
        store.edit {
            it[REELS_DAY] = usage.day
            it[REELS_USED_MS] = usage.usedMs
        }
    }

    /** Saves the reels settings. [today] decides whether the new number waits for tomorrow. */
    suspend fun saveReels(minutes: Int, enabled: Map<String, Boolean>, today: Long): DailyAllowance {
        var saved = DailyAllowance()
        store.edit { prefs ->
            saved = readAllowance(prefs).changedTo(minutes, today)
            prefs[REELS_MINUTES] = saved.minutes
            prefs[REELS_HELD_MINUTES] = saved.heldMinutes
            val raisedOn = saved.raisedOnDay
            if (raisedOn == null) prefs.remove(REELS_RAISED_ON) else prefs[REELS_RAISED_ON] = raisedOn
            enabled.forEach { (pkg, on) -> prefs[reelsEnabledKey(pkg)] = on }
        }
        return saved
    }

    /** Written by the service only, like [socialWarnedOnDay]. */
    val socialUsage: Flow<DailyUsage> = store.data.map { prefs ->
        DailyUsage(day = prefs[SOCIAL_DAY] ?: 0L, usedMs = prefs[SOCIAL_USED_MS] ?: 0L)
    }

    val socialWarnedOnDay: Flow<Long?> = store.data.map { it[SOCIAL_WARNED_ON] }

    suspend fun saveSocialUsage(usage: DailyUsage, warnedOnDay: Long?) {
        store.edit {
            it[SOCIAL_DAY] = usage.day
            it[SOCIAL_USED_MS] = usage.usedMs
            if (warnedOnDay != null) it[SOCIAL_WARNED_ON] = warnedOnDay
        }
    }

    /** As [saveReels]: a higher number waits for the day after [today]. */
    suspend fun saveSocialMinutes(minutes: Int, today: Long) {
        store.edit { prefs ->
            val saved = readSocialAllowance(prefs).changedTo(minutes, today)
            prefs[SOCIAL_MINUTES] = saved.minutes
            prefs[SOCIAL_HELD_MINUTES] = saved.heldMinutes
            val raisedOn = saved.raisedOnDay
            if (raisedOn == null) prefs.remove(SOCIAL_RAISED_ON) else prefs[SOCIAL_RAISED_ON] = raisedOn
        }
    }

    suspend fun saveSocialApp(packageName: String, on: Boolean, today: Long) {
        store.edit { prefs ->
            val saved = SocialChoice(prefs.perApp<Boolean>(SOCIAL_APP, ""), prefs.perApp<Long>(SOCIAL_REMOVED, ""))
                .changed(packageName, on, today)
            prefs[booleanPreferencesKey("$SOCIAL_APP$packageName")] = on
            val removedOn = saved.removedOnDay[packageName]
            val key = longPreferencesKey("$SOCIAL_REMOVED$packageName")
            if (removedOn == null) prefs.remove(key) else prefs[key] = removedOn
        }
    }

    suspend fun saveNsfw(nsfw: NsfwSettings) {
        store.edit { prefs ->
            prefs[NSFW_ENABLED] = nsfw.enabled
            prefs[NSFW_SENSITIVITY] = nsfw.sensitivity.name
            nsfw.choices.forEach { (pkg, on) -> prefs[booleanPreferencesKey("$NSFW_APP$pkg")] = on }
            prefs[REDDIT_ALLOWED] = nsfw.reddit.allowed
            prefs[REDDIT_TEXT_POSTS] = nsfw.reddit.textPostsPass
        }
    }

    suspend fun saveClosed(closed: Map<String, Long>) {
        store.edit { prefs ->
            prefs.perApp<Long>(NSFW_CLOSED, CLOSED_UNTIL).keys
                .forEach { prefs.remove(longPreferencesKey("$NSFW_CLOSED$it$CLOSED_UNTIL")) }
            closed.forEach { (pkg, until) -> prefs[longPreferencesKey("$NSFW_CLOSED$pkg$CLOSED_UNTIL")] = until }
        }
    }

    /** The values stored under [prefix]<package>[suffix], by package. */
    private inline fun <reified T> Preferences.perApp(prefix: String, suffix: String): Map<String, T> =
        asMap().entries.mapNotNull { (key, value) ->
            if (!key.name.startsWith(prefix) || !key.name.endsWith(suffix) || value !is T) return@mapNotNull null
            key.name.removePrefix(prefix).removeSuffix(suffix) to value
        }.toMap()

    private fun readAllowance(prefs: Preferences): DailyAllowance {
        val minutes = prefs[REELS_MINUTES] ?: DailyAllowance.DEFAULT_MINUTES
        return DailyAllowance(minutes, prefs[REELS_HELD_MINUTES] ?: minutes, prefs[REELS_RAISED_ON])
    }

    private fun readSocialAllowance(prefs: Preferences): DailyAllowance {
        val minutes = prefs[SOCIAL_MINUTES] ?: SocialApps.DEFAULT_MINUTES
        return DailyAllowance(minutes, prefs[SOCIAL_HELD_MINUTES] ?: minutes, prefs[SOCIAL_RAISED_ON])
    }

    suspend fun savePolicy(policy: AppPolicy) {
        val p = policy.packageName
        store.edit {
            it[booleanPreferencesKey("$p.enabled")] = policy.enabled
            it[intPreferencesKey("$p.scrollBudgetScreens")] = policy.scrollBudgetScreens
            it[intPreferencesKey("$p.maxSessionMinutes")] = policy.maxSessionMinutes
            it[stringPreferencesKey("$p.windows")] = TimeWindows.format(policy.windows)
            it[intPreferencesKey("$p.cooldownMinutes")] = policy.cooldownMinutes
            it[booleanPreferencesKey("$p.shortVideoKickOut")] = policy.shortVideoKickOut
        }
    }

    suspend fun saveCooldowns(cooldowns: Map<String, Long>) {
        store.edit { prefs ->
            for (d in GuardedApps.defaults) {
                val key = longPreferencesKey("${d.packageName}.cooldownUntil")
                val until = cooldowns[d.packageName]
                if (until == null) prefs.remove(key) else prefs[key] = until
            }
        }
    }

    private fun read(prefs: Preferences, default: AppPolicy): AppPolicy {
        val p = default.packageName
        val windows = prefs[stringPreferencesKey("$p.windows")]
            ?.let { (TimeWindows.parse(it) as? TimeWindows.Parsed.Ok)?.windows }
            ?: default.windows
        return default.copy(
            enabled = prefs[booleanPreferencesKey("$p.enabled")] ?: default.enabled,
            scrollBudgetScreens = prefs[intPreferencesKey("$p.scrollBudgetScreens")] ?: default.scrollBudgetScreens,
            maxSessionMinutes = prefs[intPreferencesKey("$p.maxSessionMinutes")] ?: default.maxSessionMinutes,
            windows = windows,
            cooldownMinutes = prefs[intPreferencesKey("$p.cooldownMinutes")] ?: default.cooldownMinutes,
            shortVideoKickOut = prefs[booleanPreferencesKey("$p.shortVideoKickOut")] ?: default.shortVideoKickOut,
        )
    }

    private fun reelsEnabledKey(packageName: String) = booleanPreferencesKey("reels.$packageName.enabled")

    private companion object {
        val THEME = stringPreferencesKey("ui.theme")
        val NSFW_ENABLED = booleanPreferencesKey("nsfw.enabled")
        val NSFW_SENSITIVITY = stringPreferencesKey("nsfw.sensitivity")
        const val NSFW_APP = "nsfw.app."
        const val NSFW_CLOSED = "nsfw.closed."
        const val CLOSED_UNTIL = ".until"
        val NSFW_CLOSURES = stringPreferencesKey("nsfw.closures")
        val REDDIT_ALLOWED = stringSetPreferencesKey("nsfw.reddit.allowedSubreddits")
        val REDDIT_TEXT_POSTS = booleanPreferencesKey("nsfw.reddit.textPostsPass")
        val REELS_MINUTES = intPreferencesKey("reels.minutes")
        val REELS_HELD_MINUTES = intPreferencesKey("reels.heldMinutes")
        val REELS_RAISED_ON = longPreferencesKey("reels.raisedOnDay")
        val REELS_DAY = longPreferencesKey("reels.usage.day")
        val REELS_USED_MS = longPreferencesKey("reels.usage.usedMs")
        val SOCIAL_MINUTES = intPreferencesKey("social.minutes")
        val SOCIAL_HELD_MINUTES = intPreferencesKey("social.heldMinutes")
        val SOCIAL_RAISED_ON = longPreferencesKey("social.raisedOnDay")
        val SOCIAL_DAY = longPreferencesKey("social.usage.day")
        val SOCIAL_USED_MS = longPreferencesKey("social.usage.usedMs")
        val SOCIAL_WARNED_ON = longPreferencesKey("social.warnedOnDay")
        const val SOCIAL_APP = "social.app."
        const val SOCIAL_REMOVED = "social.removed."
    }
}
