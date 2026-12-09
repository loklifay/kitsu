package dev.loklifay.kitsu.util

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import androidx.core.content.edit
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The app language for every entry point. From API 33 the system keeps it as the per-app locales; below that
 * each component wraps its base context in a locale override read from a synchronous cache.
 */
object AppLanguage {

    const val SYSTEM = "system"

    /** Kept in step with res/xml/locales_config.xml, `localeFilters` and the language menu. */
    private val SHIPPED = setOf("en", "ru")

    private const val CACHE = "kitsu_locale"

    /** Below API 33: the language component contexts are built in. */
    private const val KEY_APPLIED = "app_language"

    /** From API 33: the choice last agreed with the system's per-app locales. */
    private const val KEY_SYSTEM = "system_language"

    private val appliedState = MutableStateFlow(SYSTEM)

    /** The language contexts are built in below API 33; it never moves from 33 on. */
    val applied: StateFlow<String> = appliedState.asStateFlow()

    /** The locale a stored choice stands for; null for the system language and for a tag the app does not ship. */
    fun localeOf(choice: String?): Locale? = choice?.takeIf { it in SHIPPED }?.let(Locale::forLanguageTag)

    /** The stored choice for the per-app locale the system reports: [SYSTEM] for none or one the app does not ship. */
    fun choiceOf(primary: Locale?): String = primary?.language?.takeIf { it in SHIPPED } ?: SYSTEM

    fun localesOf(choice: String?): LocaleList = localeOf(choice)?.let(::LocaleList) ?: LocaleList.getEmptyLocaleList()

    /** Only the locale is set: every field left undefined keeps following the system (night mode, font scale). */
    fun overrideOf(choice: String?): Configuration? = localeOf(choice)?.let { locale ->
        Configuration().apply { setLocale(locale) }
    }

    /** [base] in [choice] below API 33; from 33 the system localizes every context itself. */
    fun wrap(base: Context, choice: String = applied.value, sdk: Int = Build.VERSION.SDK_INT): Context {
        if (sdk >= Build.VERSION_CODES.TIRAMISU) return base
        val override = overrideOf(choice) ?: return base
        return base.createConfigurationContext(override)
    }

    /** The Application's base below API 33: reads the cache once per process and sets the default locale to match. */
    fun wrapApplication(base: Context, sdk: Int = Build.VERSION.SDK_INT): Context {
        if (sdk >= Build.VERSION_CODES.TIRAMISU) return base
        val choice = cache(base).getString(KEY_APPLIED, null) ?: SYSTEM
        appliedState.value = choice
        localeOf(choice)?.let(Locale::setDefault)
        return wrap(base, choice, sdk)
    }

    /** The choice last made effective, or null before the first sync. */
    fun synced(context: Context, sdk: Int = Build.VERSION.SDK_INT): String? =
        cache(context).getString(keyFor(sdk), null)

    fun remember(context: Context, choice: String, sdk: Int = Build.VERSION.SDK_INT) {
        cache(context).edit { putString(keyFor(sdk), choice) }
        if (sdk < Build.VERSION_CODES.TIRAMISU) appliedState.value = choice
    }

    /** The choice the system's per-app locales stand for; null below API 33, where there are none. */
    fun systemChoice(context: Context): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        val localeManager = context.getSystemService(LocaleManager::class.java) ?: return null
        return choiceOf(localeManager.applicationLocales.get(0))
    }

    fun handToSystem(context: Context, choice: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        context.getSystemService(LocaleManager::class.java)?.applicationLocales = localesOf(choice)
    }

    private fun keyFor(sdk: Int) = if (sdk >= Build.VERSION_CODES.TIRAMISU) KEY_SYSTEM else KEY_APPLIED

    private fun cache(context: Context) = context.getSharedPreferences(CACHE, Context.MODE_PRIVATE)
}

/** What a sync between the stored choice, the cache and the system's per-app locales has to do. */
sealed interface LanguageSync {
    data object InSync : LanguageSync

    /** The stored choice moved (the in-app switch, an import, a reset): the system and the cache follow it. */
    data class Apply(val choice: String) : LanguageSync

    /** The system setting moved: the stored choice and the cache follow it. */
    data class Follow(val choice: String) : LanguageSync
}

/** [system] is null below API 33, where the app alone holds the choice. */
fun languageSyncOf(stored: String, synced: String?, system: String?): LanguageSync = when {
    // A language picked in the system settings before the first sync wins over the default.
    system != null && synced == null && stored == AppLanguage.SYSTEM -> LanguageSync.Follow(system)

    stored != synced -> LanguageSync.Apply(stored)

    system != null && system != stored -> LanguageSync.Follow(system)

    else -> LanguageSync.InSync
}
