package dev.loklifay.kitsu.ui.screens.settings

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * A declaration whose tile was deleted puts phantom settings in search, so each title must be passed
 * to something that renders it, not merely mentioned. Robolectric only maps a `titleRes` to its name.
 */
@RunWith(RobolectricTestRunner::class)
class SettingsSearchIndexTest {

    @Test
    fun everyIndexedSettingIsRenderedByItsScreen() {
        val resources = RuntimeEnvironment.getApplication().resources

        val shared = sharedTiles()
        val orphans = SettingsSearchIndex.entries.filterNot { entry ->
            val rendered = "stringResource(R.string.${resources.getResourceEntryName(entry.titleRes)})"
            val source = sourceOf(entry.target)
            source.contains(rendered) ||
                shared.any { (tile, body) -> body.contains(rendered) && source.contains("$tile(") }
        }.map { resources.getResourceEntryName(it.titleRes) to it.target }

        assertTrue(
            "Settings search points at titles their screen does not render: $orphans",
            orphans.isEmpty(),
        )
    }

    /** A hit on a hidden setting falls back to its parent, which must be a tile the same screen draws. */
    @Test
    fun everyParentIsIndexedOnTheSameScreen() {
        val resources = RuntimeEnvironment.getApplication().resources
        val indexed = SettingsSearchIndex.entries.map { it.titleRes to it.target }.toSet()

        val strays = SettingsSearchIndex.entries.filter { entry ->
            entry.parentRes != null && (entry.parentRes to entry.target) !in indexed
        }.map { resources.getResourceEntryName(it.titleRes) }

        assertTrue("Settings whose parent is not indexed beside them: $strays", strays.isEmpty())
    }

    /** A tile under `NestedSettings` vanishes with its switch; search must know where to go instead. */
    @Test
    fun everyNestedSettingNamesItsParent() {
        val resources = RuntimeEnvironment.getApplication().resources

        val unparented = SettingsSearchIndex.entries.filter { entry ->
            val rendered = "stringResource(R.string.${resources.getResourceEntryName(entry.titleRes)})"
            entry.parentRes == null && nestedBlocks(sourceOf(entry.target)).any { it.contains(rendered) }
        }.map { resources.getResourceEntryName(it.titleRes) to it.target }

        assertTrue("Nested settings with no parent for search: $unparented", unparented.isEmpty())
    }

    @Test
    fun indexHasNoDuplicateTitles() {
        val duplicates = SettingsSearchIndex.entries.groupBy { it.titleRes }.filterValues { it.size > 1 }
        assertTrue("Duplicated settings search entries: ${duplicates.keys}", duplicates.isEmpty())
    }

    @Test
    fun everyTargetDeclaresItsSettings() {
        val silent = SettingsTarget.entries.filterNot { target ->
            SettingsSearchIndex.entries.any { it.target == target }
        }
        assertTrue("Settings screens missing from search entirely: $silent", silent.isEmpty())
    }

    @Test
    fun theBuilderFileHoldsNoIndexOfItsOwn() {
        val builder = Class.forName("dev.loklifay.kitsu.ui.screens.settings.SettingsSearchIndexKt")
        assertTrue(
            "Screens call settingsIndex() while initializing, so its file class must stay " +
                "stateless — anything it holds is read half-built: " +
                builder.declaredFields.map { it.name },
            builder.declaredFields.isEmpty(),
        )
    }

    private fun sourceOf(target: SettingsTarget): String {
        val file = File(SCREEN_ROOT, screenFileName(target))
        assertTrue("Missing settings screen source: ${file.path}", file.isFile)
        return file.readText()
    }

    /** Each function in `components/` with its own body, for a title a shared tile renders itself. */
    private fun sharedTiles(): List<Pair<String, String>> =
        File(SCREEN_ROOT, "components").listFiles { file -> file.extension == "kt" }.orEmpty().flatMap { file ->
            val text = file.readText()
            val starts = FUNCTION.findAll(text).toList()
            starts.mapIndexed { index, match ->
                val end = starts.getOrNull(index + 1)?.range?.first ?: text.length
                match.groupValues[1] to text.substring(match.range.first, end)
            }
        }

    /** The bodies of `NestedSettings(visible = …) { … }` that can hide, matched by braces. */
    private fun nestedBlocks(source: String): List<String> = NESTED.findAll(source).map { match ->
        var depth = 1
        var index = match.range.last + 1
        while (depth > 0 && index < source.length) {
            when (source[index]) {
                '{' -> depth++
                '}' -> depth--
            }
            index++
        }
        source.substring(match.range.last + 1, index)
    }.toList()

    private fun screenFileName(target: SettingsTarget): String = when (target) {
        SettingsTarget.APPEARANCE -> "AppearanceSettingsScreen.kt"
        SettingsTarget.PLAYBACK -> "PlaybackSettingsScreen.kt"
        SettingsTarget.LIBRARY -> "LibrarySettingsScreen.kt"
        SettingsTarget.BLUETOOTH -> "BluetoothSettingsScreen.kt"
        SettingsTarget.NOTIFICATIONS -> "NotificationsSettingsScreen.kt"
        SettingsTarget.INTEGRATIONS -> "IntegrationsSettingsScreen.kt"
        SettingsTarget.PERFORMANCE -> "PerformanceSettingsScreen.kt"
        SettingsTarget.PRIVACY -> "PrivacySettingsScreen.kt"
        SettingsTarget.ACCESSIBILITY -> "AccessibilitySettingsScreen.kt"
        SettingsTarget.BEHAVIOR -> "BehaviorSettingsScreen.kt"
        SettingsTarget.ADVANCED -> "AdvancedSettingsScreen.kt"
        SettingsTarget.ABOUT -> "AboutScreen.kt"
    }

    private companion object {
        /** Unit tests run with the module directory as the working directory. */
        const val SCREEN_ROOT = "src/main/java/dev/loklifay/kitsu/ui/screens/settings"
        val FUNCTION = Regex("""\bfun (\w+)\(""")

        /** `visible = true` never hides, so it needs no parent. */
        val NESTED = Regex("""NestedSettings\(visible = (?!true\))[^{]*\{""")
    }
}
