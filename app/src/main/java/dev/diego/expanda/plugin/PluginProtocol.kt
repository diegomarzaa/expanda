package dev.diego.expanda.plugin

import android.os.Bundle
import java.security.MessageDigest
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * Open versioned v1 IPC contract between Expanda and optional companion/third-party APKs.
 *
 * Security boundaries:
 * - Zero DexClassLoader or arbitrary downloaded code in core.
 * - Zero ambient accessibility screen text or clipboard dumps shared with plugins.
 * - Explicit user consent + SHA-256 signing-certificate pinning.
 * - Strict 2-second timeout + 3-strike circuit breaker fault isolation.
 */
object PluginProtocol {
    const val PROTOCOL_VERSION = 1
    const val ACTION_PLUGIN_PROVIDER = "dev.diego.expanda.action.PLUGIN_PROVIDER"
    const val ACTION_PLUGIN_ACTIVITY = "dev.diego.expanda.action.PLUGIN_ACTIVITY"
    const val CALL_TIMEOUT_MS = 2_000L
    const val FAILURE_THRESHOLD = 3

    const val METHOD_MANIFEST = "manifest"
    const val METHOD_RESOLVE_VARIABLE = "resolve_variable"
    const val METHOD_LIST_COMMANDS = "list_commands"
    const val METHOD_RUN_COMMAND = "run_command"

    const val KEY_PROTOCOL_VERSION = "protocol_version"
    const val KEY_PLUGIN_ID = "plugin_id"
    const val KEY_NAME = "name"
    const val KEY_DESCRIPTION = "description"
    const val KEY_VERSION = "version"
    const val KEY_CAPABILITIES = "capabilities"
    const val KEY_VAR_KEY = "var_key"
    const val KEY_VAR_PARAMS_JSON = "params_json"
    const val KEY_RESULT_TEXT = "result_text"
    const val KEY_COMMANDS_JSON = "commands_json"
    const val KEY_COMMAND_ID = "command_id"
    const val KEY_COMMAND_PAYLOAD = "command_payload"
    const val KEY_OK = "ok"
    const val KEY_ERROR = "error"

    private val executor = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "expanda-plugin-ipc").apply { isDaemon = true }
    }

    fun <T> runWithTimeout(
        timeoutMs: Long = CALL_TIMEOUT_MS,
        block: () -> T,
    ): Result<T> {
        val future = executor.submit(Callable { block() })
        return try {
            Result.success(future.get(timeoutMs, TimeUnit.MILLISECONDS))
        } catch (_: TimeoutException) {
            future.cancel(true)
            Result.failure(PluginTimeoutException("Plugin timed out after ${timeoutMs}ms"))
        } catch (error: Throwable) {
            val cause = error.cause ?: error
            Result.failure(cause)
        }
    }

    fun parseCapabilities(raw: List<String>?): Set<PluginCapability> =
        raw.orEmpty().mapNotNullTo(linkedSetOf()) { token ->
            runCatching { PluginCapability.valueOf(token.trim().uppercase()) }.getOrNull()
        }

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }

    fun bundleOfSingleVar(key: String, paramsJson: String): Bundle = Bundle().apply {
        putInt(KEY_PROTOCOL_VERSION, PROTOCOL_VERSION)
        putString(KEY_VAR_KEY, key)
        putString(KEY_VAR_PARAMS_JSON, paramsJson)
    }

    class PluginTimeoutException(message: String) : RuntimeException(message)
}
