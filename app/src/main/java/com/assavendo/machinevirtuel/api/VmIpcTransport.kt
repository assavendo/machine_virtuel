package com.assavendo.machinevirtuel.api

import android.net.LocalServerSocket
import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.os.Process
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * App-private line-oriented transport. The caller owns authorization and dispatch;
 * this class only accepts bounded protocol frames and never exposes a TCP port.
 */
class VmIpcServer(
    private val socketName: String,
    private val authorizedUid: Int = Process.myUid(),
    private val handler: (VmIpcRequest) -> VmIpcResponse,
) : AutoCloseable {
    private val running = AtomicBoolean(false)
    private val workers: ExecutorService = Executors.newCachedThreadPool()
    private var server: LocalServerSocket? = null

    @Synchronized
    fun start() {
        check(running.compareAndSet(false, true)) { "IPC server is already running." }
        require(socketName.matches(Regex("[A-Za-z0-9._-]{1,100}"))) { "Invalid IPC socket name." }
        server = LocalServerSocket(LocalSocketAddress(socketName, LocalSocketAddress.Namespace.ABSTRACT).name)
        workers.execute {
            while (running.get()) {
                val client = runCatching { server?.accept() }.getOrNull() ?: break
                workers.execute { serve(client) }
            }
        }
    }

    private fun serve(client: LocalSocket) {
        client.use { socket ->
            socket.soTimeout = 30_000
            val reader = BufferedReader(InputStreamReader(socket.inputStream, StandardCharsets.UTF_8))
            val writer = BufferedWriter(OutputStreamWriter(socket.outputStream, StandardCharsets.UTF_8))
            val line = reader.readLine() ?: return
            val response = runCatching {
                require(socket.peerCredentials.uid == authorizedUid) { "IPC peer is not authorized for this app." }
                handler(VmIpcRequest.decode(line))
            }.getOrElse { error ->
                VmIpcResponse(
                    requestId = "invalid",
                    apiVersion = API_VERSION,
                    ok = false,
                    errorCode = if (error.message?.contains("not authorized") == true) "UNAUTHORIZED" else "BAD_REQUEST",
                    errorMessage = error.message?.take(512) ?: "Invalid IPC request.",
                )
            }
            val encoded = response.encode()
            require(encoded.toByteArray(StandardCharsets.UTF_8).size <= VmIpcRequest.MAX_FRAME_BYTES) {
                "IPC response is too large."
            }
            writer.write(encoded)
            writer.newLine()
            writer.flush()
        }
    }

    @Synchronized
    override fun close() {
        if (!running.compareAndSet(true, false)) return
        runCatching { server?.close() }
        server = null
        workers.shutdownNow()
    }
}

class VmIpcClient(private val socketName: String) {
    fun call(request: VmIpcRequest): VmIpcResponse {
        require(socketName.matches(Regex("[A-Za-z0-9._-]{1,100}"))) { "Invalid IPC socket name." }
        return LocalSocket().use { socket ->
            socket.connect(LocalSocketAddress(socketName, LocalSocketAddress.Namespace.ABSTRACT))
            socket.soTimeout = 30_000
            val reader = BufferedReader(InputStreamReader(socket.inputStream, StandardCharsets.UTF_8))
            val writer = BufferedWriter(OutputStreamWriter(socket.outputStream, StandardCharsets.UTF_8))
            writer.write(request.encode())
            writer.newLine()
            writer.flush()
            val line = reader.readLine() ?: error("IPC server returned no response.")
            val json = org.json.JSONObject(line)
            VmIpcResponse(
                requestId = json.getString("request_id"),
                apiVersion = json.getInt("api_version"),
                ok = json.getBoolean("ok"),
                result = json.optJSONObject("result") ?: org.json.JSONObject(),
                errorCode = if (json.isNull("error_code")) null else json.getString("error_code"),
                errorMessage = if (json.isNull("error_message")) null else json.getString("error_message"),
            )
        }
    }
}
