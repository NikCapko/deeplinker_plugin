package com.nikcapko.deeplinker

import com.nikcapko.deeplinker.adb.AdbDevice
import com.nikcapko.deeplinker.adb.AdbException
import com.nikcapko.deeplinker.adb.AdbService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assume.assumeFalse
import org.junit.Test
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions

class AdbServiceTest {

    @Test
    fun `parse devices keeps only connected devices and extracts model`() {
        val output = """
            * daemon not running; starting now at tcp:5037
            * daemon started successfully
            List of devices attached
            emulator-5554          device product:sdk_gphone64_arm64 model:sdk_gphone64_arm64 device:emu64a transport_id:1
            R58M123ABC             unauthorized usb:1-1 transport_id:2
            R58M999XYZ             device product:beyond1 model:SM_G973F device:beyond1 transport_id:3
            R58M000OFF             offline transport_id:4

        """.trimIndent()

        val devices = AdbService.parseDevices(output)

        assertEquals(
            listOf(
                AdbDevice("emulator-5554", "sdk gphone64 arm64"),
                AdbDevice("R58M999XYZ", "SM G973F"),
            ),
            devices,
        )
    }

    @Test
    fun `launch command includes serial and view intent`() {
        val command = AdbService.buildLaunchCommand("/sdk/adb", "SERIAL", "myapp://open?id=1")

        assertEquals(
            listOf(
                "/sdk/adb", "-s", "SERIAL", "shell", "am", "start",
                "-a", "android.intent.action.VIEW", "-d", "myapp://open?id=1",
            ),
            command,
        )
        assertEquals(
            listOf("/sdk/adb", "shell", "am", "start", "-a", "android.intent.action.VIEW", "-d", "myapp://x"),
            AdbService.buildLaunchCommand("/sdk/adb", null, "myapp://x"),
        )
    }

    @Test
    fun `launch passes arguments to adb and reports errors`() {
        assumeFalse(System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true))
        val dir = Files.createTempDirectory("fake-adb")
        val argsFile = dir.resolve("args.txt")
        val okScript = dir.resolve("adb-ok")
        Files.writeString(
            okScript,
            "#!/bin/sh\nfor a in \"\$@\"; do echo \"\$a\"; done > '$argsFile'\necho 'Starting: Intent { act=android.intent.action.VIEW }'\n",
        )
        Files.setPosixFilePermissions(okScript, PosixFilePermissions.fromString("rwxr-xr-x"))

        AdbService.launch(okScript.toString(), "SERIAL", "myapp://open?id=1")

        assertEquals(
            listOf("-s", "SERIAL", "shell", "am", "start", "-a", "android.intent.action.VIEW", "-d", "myapp://open?id=1"),
            Files.readAllLines(argsFile),
        )

        val failScript = dir.resolve("adb-fail")
        Files.writeString(failScript, "#!/bin/sh\necho 'Error: Activity not started, unable to resolve Intent'\nexit 0\n")
        Files.setPosixFilePermissions(failScript, PosixFilePermissions.fromString("rwxr-xr-x"))

        assertThrows(AdbException::class.java) {
            AdbService.launch(failScript.toString(), "SERIAL", "bad://link")
        }
    }
}
