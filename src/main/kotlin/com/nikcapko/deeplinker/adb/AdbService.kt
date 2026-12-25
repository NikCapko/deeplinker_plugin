package com.nikcapko.deeplinker.adb

import java.io.File
import java.nio.file.Path
import java.util.concurrent.TimeUnit

data class AdbDevice(
    val serial: String,
    val model: String = "Unknown",
    val android: String = "?",
) {
    override fun toString(): String = "$serial | $model | Android $android"
}

class AdbException(message: String) : RuntimeException(message)

object AdbService {
    private val isWindows: Boolean = System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true)
    private val adbName: String = if (isWindows) "adb.exe" else "adb"

    /**
     * Ищет adb: явный путь из настроек, затем ANDROID_HOME/ANDROID_SDK_ROOT,
     * стандартные каталоги SDK и PATH. Возвращает null, если adb не найден.
     */
    fun resolveAdb(configuredPath: String): String? {
        val configured = configuredPath.trim().trim('"')
        if (configured.isNotEmpty()) {
            if (configured.contains('/') || configured.contains('\\')) {
                return configured.takeIf { File(it).isFile && File(it).canExecute() }
            }
            return findOnPath(configured)
        }

        val sdkRoots = buildList {
            System.getenv("ANDROID_HOME")?.takeIf { it.isNotBlank() }?.let(::add)
            System.getenv("ANDROID_SDK_ROOT")?.takeIf { it.isNotBlank() }?.let(::add)
            val home = System.getProperty("user.home").orEmpty()
            add(Path.of(home, "Library", "Android", "sdk").toString())
            add(Path.of(home, "Android", "Sdk").toString())
            add(Path.of(home, "AppData", "Local", "Android", "Sdk").toString())
        }
        sdkRoots.forEach { root ->
            val candidate = Path.of(root, "platform-tools", adbName).toString()
            if (File(candidate).isFile) return candidate
        }
        return findOnPath(adbName)
    }

    private fun findOnPath(command: String): String? {
        val path = System.getenv("PATH") ?: return null
        val separators = File.pathSeparator
        val names = if (isWindows && !command.contains('.')) {
            val exts = (System.getenv("PATHEXT") ?: ".EXE;.BAT;.CMD").split(';')
            listOf(command) + exts.map { command + it.lowercase() }
        } else {
            listOf(command)
        }
        return path.split(separators).asSequence()
            .filter { it.isNotBlank() }
            .flatMap { dir -> names.asSequence().map { name -> File(dir, name) } }
            .firstOrNull { it.isFile && it.canExecute() }
            ?.absolutePath
    }

    /** Возвращает только подключённые устройства (состояние device). */
    fun listDevices(adb: String): List<AdbDevice> {
        val result = run(adb, listOf("devices", "-l"), timeoutSeconds = 10)
        if (result.exitCode != 0) {
            throw AdbException(result.output.ifBlank { "adb завершился с кодом ${result.exitCode}" })
        }
        return parseDevices(result.output).map { device ->
            val version = try {
                run(adb, listOf("-s", device.serial, "shell", "getprop", "ro.build.version.release"), 2)
                    .output.trim().lineSequence().firstOrNull().orEmpty().ifBlank { "?" }
            } catch (_: Exception) {
                "?"
            }
            device.copy(android = version)
        }
    }

    fun parseDevices(output: String): List<AdbDevice> {
        val devices = mutableListOf<AdbDevice>()
        output.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("List of devices") || line.startsWith("*")) return@forEach
            val parts = line.split(Regex("\\s+"))
            if (parts.size < 2 || parts[1] != "device") return@forEach
            val serial = parts[0]
            var model = "Unknown"
            parts.drop(2).forEach { part ->
                if (part.startsWith("model:")) {
                    model = part.removePrefix("model:").replace('_', ' ')
                }
            }
            devices.add(AdbDevice(serial = serial, model = model))
        }
        return devices
    }

    fun buildLaunchCommand(adb: String, serial: String?, deeplink: String): List<String> = buildList {
        add(adb)
        if (!serial.isNullOrBlank()) {
            add("-s")
            add(serial)
        }
        addAll(listOf("shell", "am", "start", "-a", "android.intent.action.VIEW", "-d", deeplink))
    }

    fun launch(adb: String, serial: String?, deeplink: String) {
        val result = run(adb, buildLaunchCommand(adb, serial, deeplink).drop(1), timeoutSeconds = 15)
        val output = result.output.trim()
        if (result.exitCode != 0 || output.contains("Error:") || output.contains("Error type")) {
            throw AdbException(output.ifBlank { "adb завершился с кодом ${result.exitCode}" })
        }
    }

    private data class CommandResult(val exitCode: Int, val output: String)

    private fun run(adb: String, args: List<String>, timeoutSeconds: Long): CommandResult {
        val process = try {
            ProcessBuilder(listOf(adb) + args).redirectErrorStream(true).start()
        } catch (e: Exception) {
            throw AdbException("Не удалось запустить adb: ${e.message}")
        }
        val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
        if (!finished) {
            process.destroyForcibly()
            throw AdbException("ADB не ответил за $timeoutSeconds с")
        }
        val output = process.inputStream.bufferedReader().use { it.readText() }
        return CommandResult(process.exitValue(), output)
    }
}
