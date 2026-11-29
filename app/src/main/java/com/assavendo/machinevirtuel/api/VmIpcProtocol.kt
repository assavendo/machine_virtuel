package com.assavendo.machinevirtuel.api

import org.json.JSONObject

/** Stable line-oriented request/response envelope for a future local transport. */
data class VmIpcRequest(
    val requestId: String,
    val apiVersion: Int,
    val method: String,
    val vmId: String? = null,
    val arguments: JSONObject = JSONObject(),
) {
    fun encode(): String = JSONObject()
        .put("request_id", requestId)
        .put("api_version", apiVersion)
        .put("method", method)
        .put("vm_id", vmId)
        .put("arguments", arguments)
        .toString()

    companion object {
        private val requestIdPattern = Regex("[A-Za-z0-9._:-]{1,128}")
        private val methodPattern = Regex("[a-z][a-z0-9_.-]{0,63}")
        const val MAX_FRAME_BYTES = 64 * 1024

        fun decode(frame: String): VmIpcRequest {
            require(frame.toByteArray(Charsets.UTF_8).size <= MAX_FRAME_BYTES) { "IPC frame is too large." }
            val json = JSONObject(frame)
            val requestId = json.getString("request_id")
            val method = json.getString("method")
            val apiVersion = json.getInt("api_version")
            require(requestIdPattern.matches(requestId)) { "Invalid IPC request id." }
            require(methodPattern.matches(method)) { "Invalid IPC method." }
            require(apiVersion in MIN_SUPPORTED_API_VERSION..API_VERSION) { "Unsupported IPC API version." }
            val vmId = if (json.isNull("vm_id")) null else json.getString("vm_id")
            require(vmId == null || vmId.matches(Regex("[A-Za-z0-9-]{1,64}"))) { "Invalid IPC VM id." }
            val arguments = json.optJSONObject("arguments") ?: JSONObject()
            return VmIpcRequest(requestId, apiVersion, method, vmId, arguments)
        }
    }
}

data class VmIpcResponse(
    val requestId: String,
    val apiVersion: Int,
    val ok: Boolean,
    val result: JSONObject = JSONObject(),
    val errorCode: String? = null,
    val errorMessage: String? = null,
) {
    fun encode(): String = JSONObject()
        .put("request_id", requestId)
        .put("api_version", apiVersion)
        .put("ok", ok)
        .put("result", result)
        .put("error_code", errorCode)
        .put("error_message", errorMessage)
        .toString()
}
