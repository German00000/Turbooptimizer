package com.turbooptimizer.core.shizuku

import java.io.InputStream
import java.util.concurrent.ExecutorService
import java.util.concurrent.Future
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.system.exitProcess

/**
 * Se ejecuta DENTRO del proceso que crea Shizuku (uid shell/ADB), no en el proceso de la app.
 * Shizuku lo instancia por reflexión con el constructor vacío.
 *
 * Seguridad:
 *  - Revalida cada comando con [CommandPolicy] (defensa en profundidad).
 *  - Ejecuta el binario por ruta absoluta en /system/bin con ProcessBuilder (sin shell).
 *  - Limita el tamaño de salida y el tiempo de ejecución.
 *
 * Hilos: stdout y stderr se leen en un pool reutilizable (los hilos inactivos se cierran solos a
 * los 30 s). Antes se creaban dos hilos nuevos por comando, es decir, varios por segundo mientras
 * se monitoriza un juego.
 */
class ShellUserService : IShellService.Stub() {

    private val readers: ExecutorService = ThreadPoolExecutor(
        0, MAX_READERS, 30, TimeUnit.SECONDS, SynchronousQueue(),
        { r -> Thread(r, "shell-reader").apply { isDaemon = true } },
        ThreadPoolExecutor.CallerRunsPolicy(),
    )

    override fun destroy() {
        readers.shutdownNow()
        exitProcess(0)
    }

    override fun exec(command: Array<String>?, timeoutMs: Long): String {
        val cmd = command?.toList().orEmpty()
        val verdict = CommandPolicy.check(cmd)
        if (verdict is CommandPolicy.Verdict.Denied) {
            return ShellResult.encode(ShellResult(ShellResult.CODE_DENIED, "", "Denegado por la política de seguridad: ${verdict.reason}"))
        }
        return try {
            val argv = listOf("/system/bin/${cmd[0]}") + cmd.drop(1)
            val process = ProcessBuilder(argv).start()
            process.outputStream.close()
            val timeout = timeoutMs.coerceIn(500L, 30_000L)
            val out = StringBuilder()
            val err = StringBuilder()
            val fOut: Future<*> = readers.submit { readLimited(process.inputStream, out) }
            val fErr: Future<*> = readers.submit { readLimited(process.errorStream, err) }
            val finished = process.waitFor(timeout, TimeUnit.MILLISECONDS)
            if (!finished) process.destroyForcibly()
            awaitReader(fOut)
            awaitReader(fErr)
            val result = if (finished) {
                ShellResult(process.exitValue(), synchronized(out) { out.toString() }, synchronized(err) { err.toString() })
            } else {
                ShellResult(ShellResult.CODE_TIMEOUT, synchronized(out) { out.toString() }, "Tiempo de espera agotado")
            }
            ShellResult.encode(result)
        } catch (t: Throwable) {
            ShellResult.encode(ShellResult(-1, "", t.toString()))
        }
    }

    /** Espera como mucho 1 s a que el lector termine (igual que el antiguo `join(1_000)`). */
    private fun awaitReader(f: Future<*>) {
        try {
            f.get(1_000, TimeUnit.MILLISECONDS)
        } catch (_: TimeoutException) {
            f.cancel(true)
        } catch (_: Throwable) {
        }
    }

    private fun readLimited(stream: InputStream, sb: StringBuilder) {
        try {
            stream.bufferedReader().use { reader ->
                val buf = CharArray(8192)
                while (true) {
                    val n = reader.read(buf)
                    if (n < 0) break
                    synchronized(sb) {
                        if (sb.length < MAX_OUTPUT) sb.append(buf, 0, minOf(n, MAX_OUTPUT - sb.length))
                    }
                }
            }
        } catch (_: Throwable) {
        }
    }

    private companion object {
        const val MAX_OUTPUT = 400_000 // < 1 MB de límite de Binder
        /** Dos lectores por comando; holgura para varios comandos simultáneos. */
        const val MAX_READERS = 8
    }
}
