package dev.diego.expanda.data

import android.content.Context
import android.content.SharedPreferences
import dev.diego.expanda.engine.ActionEngine
import dev.diego.expanda.engine.ActionChain
import dev.diego.expanda.engine.CustomReplacement
import dev.diego.expanda.engine.UserActions
import dev.diego.expanda.engine.UserScript
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Keeps action toggles and user-defined shortcuts separate from general preferences.
 * Actions are opt-in: a fresh install starts with every typing action disabled.
 */
class ActionSettingsStore(context: Context) : SharedPreferences.OnSharedPreferenceChangeListener {
    private val appContext = context.applicationContext
    private val preferences = context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)
    private val mutableEnabledIds = MutableStateFlow(readEnabledIds())
    val enabledIds: StateFlow<Set<String>> = mutableEnabledIds.asStateFlow()
    private val mutableShortcutOverrides = MutableStateFlow(readShortcutOverrides())
    val shortcutOverrides: StateFlow<Map<String, String>> = mutableShortcutOverrides.asStateFlow()
    private val mutableOptions = MutableStateFlow(readOptions())
    /** Per-action settings such as the JSON indent, keyed by option key. */
    val options: StateFlow<Map<String, String>> = mutableOptions.asStateFlow()
    private val mutableUser = MutableStateFlow(readUser())
    /** The user's replacements, scripts and chains, each in the order they were created. */
    val userActions: StateFlow<UserActions> = mutableUser.asStateFlow()

    init {
        preferences.registerOnSharedPreferenceChangeListener(this)
        seedExamplesOnce()
    }

    /** Adds the example actions and scripts, switched off, the first time the store opens. */
    private fun seedExamplesOnce() {
        if (preferences.getBoolean(KEY_EXAMPLES_SEEDED, false)) return
        val examples = runCatching { ActionExamples.all(appContext) }.getOrNull() ?: return
        val user = readUser()
        writeUser(
            user.copy(
                scripts = user.scripts + examples.scripts.filter { user.script(it.id) == null },
                chains = user.chains + examples.chains.filter { user.chain(it.id) == null },
            ),
        )
        preferences.edit().putBoolean(KEY_EXAMPLES_SEEDED, true).apply()
    }

    fun isEnabled(id: String): Boolean = id in enabledIds.value

    fun setEnabled(id: String, enabled: Boolean) {
        if (ActionEngine.definitions.none { it.id == id }) return
        val enabledIds = readEnabledIds().toMutableSet().also {
            if (enabled) it.add(id) else it.remove(id)
        }
        val disabled = ActionEngine.definitions.mapTo(linkedSetOf()) { it.id }.apply { removeAll(enabledIds) }
        preferences.edit().putStringSet(KEY_DISABLED_IDS, disabled).apply()
    }

    fun setAllEnabled(enabled: Boolean) {
        val disabled = if (enabled) emptySet() else ActionEngine.definitions.mapTo(linkedSetOf()) { it.id }
        preferences.edit().putStringSet(KEY_DISABLED_IDS, disabled).apply()
    }

    fun setShortcut(id: String, shortcut: String) {
        val definition = ActionEngine.definitions.firstOrNull { it.id == id } ?: return
        val normalized = shortcut.trim()
        if (normalized.isEmpty()) return
        preferences.edit().apply {
            if (normalized == definition.shortcut) remove(KEY_SHORTCUT_PREFIX + id)
            else putString(KEY_SHORTCUT_PREFIX + id, normalized)
        }.apply()
    }

    fun resetShortcut(id: String) {
        preferences.edit().remove(KEY_SHORTCUT_PREFIX + id).apply()
    }

    fun setOption(key: String, value: String) {
        preferences.edit().putString(KEY_OPTION_PREFIX + key, value).apply()
        mutableOptions.value = readOptions()
    }

    fun removeOption(key: String) {
        preferences.edit().remove(KEY_OPTION_PREFIX + key).apply()
        mutableOptions.value = readOptions()
    }

    private fun readOptions(): Map<String, String> = preferences.all
        .filterKeys { it.startsWith(KEY_OPTION_PREFIX) }
        .mapNotNull { (key, value) -> (value as? String)?.let { key.removePrefix(KEY_OPTION_PREFIX) to it } }
        .toMap()

    fun saveCustom(rule: CustomReplacement) = writeUser(readUser().let { it.copy(replacements = it.replacements.upsert(rule) { r -> r.id }) })
    fun saveScript(script: UserScript) = writeUser(readUser().let { it.copy(scripts = it.scripts.upsert(script) { s -> s.id }) })
    fun saveChain(chain: ActionChain) = writeUser(readUser().let { it.copy(chains = it.chains.upsert(chain) { c -> c.id }) })

    /** Deletes the user action [id] and drops it from the chains that used it. */
    fun deleteUserAction(id: String) = writeUser(
        readUser().let { user ->
            UserActions(
                replacements = user.replacements.filterNot { it.id == id },
                scripts = user.scripts.filterNot { it.id == id },
                chains = user.chains.filterNot { it.id == id }.map { it.copy(steps = it.steps - id) },
            )
        },
    )

    fun replaceUserActions(actions: UserActions) = writeUser(actions)

    /** The user agreed that scripts may read the text they run on. */
    var scriptsConsented: Boolean
        get() = preferences.getBoolean(KEY_SCRIPT_CONSENT, false)
        set(value) = preferences.edit().putBoolean(KEY_SCRIPT_CONSENT, value).apply()

    private fun <T> List<T>.upsert(item: T, id: (T) -> String): List<T> =
        if (any { id(it) == id(item) }) map { if (id(it) == id(item)) item else it } else this + item

    private fun writeUser(user: UserActions) {
        preferences.edit()
            .putString(KEY_CUSTOM, CustomReplacement.listToJson(user.replacements).toString())
            .putString(KEY_SCRIPTS, UserActions.scriptsToJson(user.scripts).toString())
            .putString(KEY_CHAINS, UserActions.chainsToJson(user.chains).toString())
            .apply()
        mutableUser.value = user
    }

    private fun readUser(): UserActions = UserActions(
        replacements = runCatching {
            CustomReplacement.listFromJson(preferences.getString(KEY_CUSTOM, null)?.let { org.json.JSONArray(it) })
        }.getOrDefault(emptyList()),
        scripts = runCatching {
            UserActions.scriptsFromJson(preferences.getString(KEY_SCRIPTS, null)?.let { org.json.JSONArray(it) })
        }.getOrDefault(emptyList()),
        chains = runCatching {
            UserActions.chainsFromJson(preferences.getString(KEY_CHAINS, null)?.let { org.json.JSONArray(it) })
        }.getOrDefault(emptyList()),
    )

    fun snapshot(): BackupCodec.ActionSnapshot = readUser().let { user ->
        BackupCodec.ActionSnapshot(
            enabledIds = enabledIds.value,
            shortcutOverrides = shortcutOverrides.value,
            customReplacements = user.replacements,
            options = options.value,
            scripts = user.scripts,
            chains = user.chains,
            scriptsConsented = scriptsConsented,
        )
    }

    fun restore(snapshot: BackupCodec.ActionSnapshot) {
        val knownIds = ActionEngine.definitions.mapTo(linkedSetOf()) { it.id }
        val enabled = snapshot.enabledIds.intersect(knownIds)
        preferences.edit().apply {
            clear()
            putStringSet(KEY_DISABLED_IDS, knownIds - enabled)
            snapshot.shortcutOverrides.forEach { (id, shortcut) ->
                if (id in knownIds && shortcut.isNotBlank()) putString(KEY_SHORTCUT_PREFIX + id, shortcut.trim())
            }
            snapshot.options.forEach { (key, value) -> putString(KEY_OPTION_PREFIX + key, value) }
            if (snapshot.customReplacements.isNotEmpty()) {
                putString(KEY_CUSTOM, CustomReplacement.listToJson(snapshot.customReplacements).toString())
            }
            if (snapshot.scripts.isNotEmpty()) putString(KEY_SCRIPTS, UserActions.scriptsToJson(snapshot.scripts).toString())
            if (snapshot.chains.isNotEmpty()) putString(KEY_CHAINS, UserActions.chainsToJson(snapshot.chains).toString())
            if (snapshot.scriptsConsented) putBoolean(KEY_SCRIPT_CONSENT, true)
            // A restored backup decides which examples exist; never add them back on top.
            putBoolean(KEY_EXAMPLES_SEEDED, true)
        }.apply()
        mutableUser.value = readUser()
        mutableOptions.value = readOptions()
        mutableEnabledIds.value = readEnabledIds()
        mutableShortcutOverrides.value = readShortcutOverrides()
    }

    fun reset() {
        preferences.edit().clear().apply()
        mutableUser.value = UserActions.EMPTY
        seedExamplesOnce()
        mutableOptions.value = emptyMap()
        mutableEnabledIds.value = readEnabledIds()
        mutableShortcutOverrides.value = readShortcutOverrides()
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        if (key == KEY_DISABLED_IDS) mutableEnabledIds.value = readEnabledIds()
        if (key == KEY_CUSTOM || key == KEY_SCRIPTS || key == KEY_CHAINS) mutableUser.value = readUser()
        if (key?.startsWith(KEY_OPTION_PREFIX) == true) mutableOptions.value = readOptions()
        if (key?.startsWith(KEY_SHORTCUT_PREFIX) == true) {
            mutableShortcutOverrides.value = readShortcutOverrides()
        }
    }

    private fun readEnabledIds(): Set<String> {
        if (!preferences.contains(KEY_DISABLED_IDS)) return emptySet()
        val disabled = preferences.getStringSet(KEY_DISABLED_IDS, emptySet()).orEmpty()
        return ActionEngine.definitions
            .asSequence()
            .filter { it.id !in disabled }
            .mapTo(linkedSetOf()) { it.id }
    }

    private fun readShortcutOverrides(): Map<String, String> = buildMap {
        ActionEngine.definitions.forEach { definition ->
            preferences.getString(KEY_SHORTCUT_PREFIX + definition.id, null)
                ?.takeIf(String::isNotBlank)
                ?.let { put(definition.id, it) }
        }
    }

    companion object {
        private const val FILE_NAME = "action_settings"
        private const val KEY_DISABLED_IDS = "disabled_action_ids"
        private const val KEY_SHORTCUT_PREFIX = "action_shortcut_"
        private const val KEY_CUSTOM = "custom_replacements"
        private const val KEY_SCRIPTS = "user_scripts"
        private const val KEY_CHAINS = "action_chains"
        private const val KEY_SCRIPT_CONSENT = "scripts_consented"
        private const val KEY_EXAMPLES_SEEDED = "examples_seeded"
        private const val KEY_OPTION_PREFIX = "action_option_"
    }
}
