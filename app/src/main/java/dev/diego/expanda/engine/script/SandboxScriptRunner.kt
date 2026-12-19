package dev.diego.expanda.engine.script

import android.content.Context
import androidx.javascriptengine.IsolateStartupParameters
import androidx.javascriptengine.JavaScriptIsolate
import androidx.javascriptengine.JavaScriptSandbox
import dev.diego.expanda.engine.ScriptContext
import dev.diego.expanda.engine.ScriptException
import dev.diego.expanda.engine.ScriptRunner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

/**
 * Runs user scripts in WebView's JavaScriptSandbox: V8 in a separate, isolated process with no
 * network, files or Android APIs. Every run gets a fresh isolate, so scripts cannot keep state
 * or see each other; a run that takes too long or uses too much memory is killed. The sandbox
 * connects on first use and disconnects after a minute without scripts.
 */
class SandboxScriptRunner(
    private val context: Context,
    private val scope: CoroutineScope,
) : ScriptRunner {
    private val lock = Mutex()
    private var sandbox: JavaScriptSandbox? = null
    private var idleClose: Job? = null

    /** False on devices whose WebView cannot run an isolated sandbox. */
    val isSupported: Boolean by lazy { runCatching { JavaScriptSandbox.isSupported() }.getOrDefault(false) }

    /** Connects ahead of time so the first script does not pay for it. */
    fun warmUp() {
        if (isSupported) scope.launch { runCatching { connected() } }
    }

    override suspend fun run(code: String, input: String, context: ScriptContext): Result<String> {
        if (!isSupported) return Result.failure(ScriptException(ScriptException.Kind.UNAVAILABLE, "unsupported"))
        var isolate: JavaScriptIsolate? = null
        return try {
            val box = connected()
            isolate = box.createIsolate(startupParameters(box))
            val raw = withTimeout(TIME_LIMIT_MS) {
                isolate.evaluateJavaScriptAsync(wrap(code, input, context)).await()
            }
            decode(raw)
        } catch (_: TimeoutCancellationException) {
            Result.failure(ScriptException(ScriptException.Kind.TIMEOUT, "timeout"))
        } catch (error: Exception) {
            // A crashed sandbox is reconnected on the next run.
            if (error.javaClass.simpleName == "SandboxDeadException") lock.withLock { sandbox = null }
            Result.failure(ScriptException(ScriptException.Kind.ERROR, error.message ?: error.javaClass.simpleName))
        } finally {
            runCatching { isolate?.close() }
            scheduleIdleClose()
        }
    }

    private suspend fun connected(): JavaScriptSandbox = lock.withLock {
        idleClose?.cancel()
        sandbox ?: JavaScriptSandbox.createConnectedInstanceAsync(context.applicationContext).await().also { sandbox = it }
    }

    private fun startupParameters(box: JavaScriptSandbox) = IsolateStartupParameters().apply {
        if (box.isFeatureSupported(JavaScriptSandbox.JS_FEATURE_ISOLATE_MAX_HEAP_SIZE)) maxHeapSizeBytes = HEAP_LIMIT_BYTES
    }

    private fun scheduleIdleClose() {
        idleClose?.cancel()
        idleClose = scope.launch {
            delay(IDLE_CLOSE_MS)
            lock.withLock {
                runCatching { sandbox?.close() }
                sandbox = null
            }
        }
    }

    companion object {
        private const val TIME_LIMIT_MS = 3_000L
        private const val IDLE_CLOSE_MS = 60_000L
        private const val HEAP_LIMIT_BYTES = 32L * 1024 * 1024

        /**
         * Evaluates the user's code with an indirect eval inside try/catch, so syntax errors are
         * reported too, and returns JSON: {"v": result} or {"e": message, "l": line}. The text and
         * context go in as JSON string literals: they are data, never code.
         */
        internal fun wrap(code: String, input: String, context: ScriptContext): String {
            val ctx = JSONObject().put("scope", context.scope.key).put("locale", context.locale).toString()
            val source = code + "\n;(typeof transform === 'function' ? transform : undefined)\n//# sourceURL=script.js"
            return """
                (function () {
                  try {
                    var fn = (0, eval)(${JSONObject.quote(source)});
                    if (typeof fn !== 'function') return JSON.stringify({ e: 'transform(text, ctx) is not defined' });
                    var r = fn(${JSONObject.quote(input)}, $ctx);
                    return JSON.stringify({ v: r === undefined || r === null ? '' : String(r) });
                  } catch (err) {
                    var m = /script\.js:(\d+)/.exec(String(err && err.stack));
                    return JSON.stringify({ e: String((err && err.message) || err), l: m ? Number(m[1]) : null });
                  }
                })()
            """.trimIndent()
        }

        internal fun decode(raw: String): Result<String> {
            val json = runCatching { JSONObject(raw) }.getOrNull()
                ?: return Result.failure(ScriptException(ScriptException.Kind.ERROR, raw.take(200)))
            if (json.has("v")) return Result.success(json.getString("v"))
            val line = json.optInt("l", 0).takeIf { it > 0 }
            return Result.failure(ScriptException(ScriptException.Kind.ERROR, json.optString("e", "error"), line))
        }
    }
}
