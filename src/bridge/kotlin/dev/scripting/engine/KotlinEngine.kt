package dev.scripting.engine

import dev.scripting.ScriptManager.ScriptDiagnostic
import dev.scripting.api.RuhtlesScript
import java.io.File
import java.util.concurrent.CountDownLatch
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine
import kotlin.script.experimental.api.CompiledScript
import kotlin.script.experimental.api.ResultValue
import kotlin.script.experimental.api.ResultWithDiagnostics
import kotlin.script.experimental.api.ScriptDiagnostic as KDiagnostic
import kotlin.script.experimental.host.toScriptSource
import kotlin.script.experimental.jvm.BasicJvmScriptEvaluator
import kotlin.script.experimental.jvm.baseClassLoader
import kotlin.script.experimental.jvm.defaultJvmScriptingHostConfiguration
import kotlin.script.experimental.jvm.jvm
import kotlin.script.experimental.jvm.loadDependencies
import kotlin.script.experimental.jvm.updateClasspath
import kotlin.script.experimental.jvmhost.JvmScriptCompiler
import kotlin.script.experimental.jvmhost.createJvmCompilationConfigurationFromTemplate
import kotlin.script.experimental.jvmhost.createJvmEvaluationConfigurationFromTemplate

/** The bridge between ScriptManager (Java) and the Kotlin scripting host. Compile on one background thread only. */
object KotlinEngine {
    class Compiled internal constructor(internal val script: CompiledScript)

    class Outcome internal constructor(
        @JvmField val compiled: Compiled?,
        @JvmField val diagnostics: List<ScriptDiagnostic>
    )

    private val compiler by lazy {
        System.setProperty("idea.io.use.nio2", "true")
        System.setProperty("idea.use.native.fs.notifier", "false")
        JvmScriptCompiler(defaultJvmScriptingHostConfiguration)
    }

    private val evaluator by lazy { BasicJvmScriptEvaluator() }

    @JvmStatic
    fun compile(name: String, text: String, classpath: List<File>): Outcome {
        val configuration = createJvmCompilationConfigurationFromTemplate<RuhtlesScript> {
            updateClasspath(classpath)
        }
        val result = runSuspend(600) { compiler(text.toScriptSource("$name.kts"), configuration) }
        val diagnostics = result.reports.mapNotNull { convert(it) }
        return when (result) {
            is ResultWithDiagnostics.Success -> Outcome(Compiled(result.value), diagnostics)
            is ResultWithDiagnostics.Failure -> Outcome(null, diagnostics.ifEmpty {
                listOf(ScriptDiagnostic(0, 0, "ERROR", "Compilation failed"))
            })
        }
    }

    /** Runs the script body (declares its modules). Returns the error the script threw, null when it ran through. */
    @JvmStatic
    fun evaluate(compiled: Compiled): Throwable? {
        val configuration = createJvmEvaluationConfigurationFromTemplate<RuhtlesScript> {
            jvm {
                baseClassLoader(RuhtlesScript::class.java.classLoader)
                loadDependencies(false)
            }
        }
        val result = runSuspend(30) { evaluator(compiled.script, configuration) }
        return when (result) {
            is ResultWithDiagnostics.Failure -> result.reports.firstNotNullOfOrNull { it.exception }
                ?: RuntimeException(result.reports.joinToString("\n") { it.message })
            is ResultWithDiagnostics.Success -> (result.value.returnValue as? ResultValue.Error)?.error
        }
    }

    /**
     * Panic ({@code .unhook}): releases the compiler's open jar handles so the data folder can be moved on Windows.
     * The Kotlin compiler keeps the classpath jars under {@code scripts/.cache} open through IntelliJ's jar file-system
     * cache for the life of the process; nothing short of clearing that cache frees them. Reflection keeps this tolerant
     * of the embeddable compiler's relocation/version; every failure is swallowed (it only runs at unhook, and the
     * folder move has its own fallbacks).
     */
    @JvmStatic
    fun shutdown() {
        // The one that actually closes the cached open jar/ZipFile handles.
        try {
            val zip = Class.forName("org.jetbrains.kotlin.com.intellij.openapi.vfs.impl.ZipHandler")
            zip.getMethod("clearFileAccessorCache").invoke(null)
        } catch (_: Throwable) {
        }
        // Tears down the shared application environment (VFS, caches) the compiler built.
        try {
            val env = Class.forName("org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreEnvironment")
            env.getMethod("disposeApplicationEnvironment").invoke(null)
        } catch (_: Throwable) {
        }
        try {
            System.gc()
        } catch (_: Throwable) {
        }
    }

    private fun convert(report: KDiagnostic): ScriptDiagnostic? {
        if (report.severity == KDiagnostic.Severity.DEBUG) return null
        val start = report.location?.start
        var message = report.message
        val exception = report.exception
        if (exception != null && exception.message != null && !message.contains(exception.message!!)) {
            message += ": " + exception
        }
        return ScriptDiagnostic(start?.line ?: 0, start?.col ?: 0, report.severity.name, message)
    }

    private fun <T> runSuspend(seconds: Long, block: suspend () -> T): T {
        var outcome: Result<T>? = null
        val latch = CountDownLatch(1)
        block.startCoroutine(Continuation(EmptyCoroutineContext) {
            outcome = it
            latch.countDown()
        })
        if (!latch.await(seconds, java.util.concurrent.TimeUnit.SECONDS)) throw IllegalStateException("timed out after $seconds s")
        return outcome!!.getOrThrow()
    }
}
