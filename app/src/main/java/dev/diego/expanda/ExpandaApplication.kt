package dev.diego.expanda

import android.app.Application
import dev.diego.expanda.data.ClipboardMonitor
import dev.diego.expanda.data.ExpandaDatabase
import dev.diego.expanda.data.MatchRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class ExpandaApplication : Application() {
    internal val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val database by lazy { ExpandaDatabase(this) }
    val matchRepository by lazy { MatchRepository(database) }
    val clipboardRepository by lazy { dev.diego.expanda.data.ClipboardRepository(database) }
    val clipboardMonitor by lazy {
        ClipboardMonitor(
            context = this,
            historyEnabled = { settingsRepository.settings.value.clipboardHistoryEnabled },
            historyWriter = { text ->
                applicationScope.launch {
                    if (settingsRepository.settings.value.clipboardHistoryEnabled) {
                        clipboardRepository.add(text)
                    }
                }
            },
        )
    }
    val settingsRepository by lazy { dev.diego.expanda.data.SettingsRepository(this, applicationScope) }
    val espansoSourceRepository by lazy {
        dev.diego.expanda.data.EspansoSourceRepository(this, matchRepository, settingsRepository)
    }
    val onboardingStore by lazy { dev.diego.expanda.data.OnboardingStore(this, applicationScope) }
    val actionSettingsStore by lazy { dev.diego.expanda.data.ActionSettingsStore(this) }
    /** Runs user JavaScript actions in an isolated sandbox; connects on first use. */
    val scriptRunner by lazy { dev.diego.expanda.engine.script.SandboxScriptRunner(this, applicationScope) }
    val pluginRegistry by lazy { dev.diego.expanda.plugin.PluginRegistry(this) }

    fun consumePendingTutorialAfterUpgrade(): Boolean = database.consumePendingTutorialAfterUpgrade()

    override fun onCreate() {
        super.onCreate()
        settingsRepository
        espansoSourceRepository
        onboardingStore
        actionSettingsStore
        pluginRegistry
        clipboardMonitor.start()
        applicationScope.launch {
            dev.diego.expanda.plugin.NoteEntryPoints(this@ExpandaApplication, pluginRegistry).keepInSync()
        }
        applicationScope.launch {
            matchRepository.refresh()
            espansoSourceRepository.initialize()
            clipboardRepository.refresh()
        }
    }
}
