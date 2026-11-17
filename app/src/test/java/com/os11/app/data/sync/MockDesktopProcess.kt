package com.os11.app.data.sync

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assume.assumeTrue
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * The Node mock desktop (`tools/mock-desktop`) as a child process, with the events it prints (`--json`)
 * collected. Skips the test (JUnit assumption) when Node or the mock's packages are not there.
 */
class MockDesktopProcess {
    private val mockDir = File("../tools/mock-desktop")
    private val events = CopyOnWriteArrayList<JsonObject>()
    private var process: Process? = null

    lateinit var host: String
        private set
    var port = 0
        private set
    lateinit var fingerprint: String
        private set
    lateinit var deviceId: String
        private set

    fun start(outbox: Int = 3) {
        assumeTrue("the mock desktop is not in this checkout", File(mockDir, "src/server.js").exists())
        assumeTrue("run npm install in tools/mock-desktop", File(mockDir, "node_modules/ws").exists())
        val nodeWorks = runCatching {
            ProcessBuilder("node", "--version").redirectErrorStream(true).start().waitFor(10, TimeUnit.SECONDS)
        }.getOrDefault(false)
        assumeTrue("Node is not on the PATH", nodeWorks)

        val state = Files.createTempDirectory("os11-mock-desktop").toFile()
        val started = ProcessBuilder(
            "node", "src/server.js", "--json", "--port", "0", "--host", "127.0.0.1",
            "--state", state.absolutePath, "--fresh", "--outbox", outbox.toString(),
        ).directory(mockDir).redirectErrorStream(true).start()
        process = started
        thread(isDaemon = true) {
            started.inputStream.bufferedReader().forEachLine { line ->
                runCatching { Json.parseToJsonElement(line).jsonObject }.getOrNull()?.let { events += it }
            }
        }
        val listening = waitFor("listening")
        host = "127.0.0.1"
        port = listening.getValue("port").jsonPrimitive.int
        fingerprint = listening.getValue("fingerprint").jsonPrimitive.content
        deviceId = listening.getValue("deviceId").jsonPrimitive.content
    }

    fun stop() {
        process?.destroyForcibly()?.waitFor(10, TimeUnit.SECONDS)
    }

    fun named(name: String): List<JsonObject> = events.filter { it["event"]?.jsonPrimitive?.content == name }

    /** The first event called [name] after the first [skip] of them. */
    fun waitFor(name: String, skip: Int = 0, timeoutMs: Long = 20_000): JsonObject {
        val until = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < until) {
            named(name).getOrNull(skip)?.let { return it }
            Thread.sleep(25)
        }
        error("The mock desktop never reported '$name'. Saw: ${events.map { it["event"] }}")
    }

    /** The token in the pairing code the mock shows now ([skip] = how many codes were shown and replaced before). */
    fun pairingToken(skip: Int = 0): String =
        waitFor("pairing", skip).getValue("payload").jsonObject.getValue("otp").jsonPrimitive.content
}
