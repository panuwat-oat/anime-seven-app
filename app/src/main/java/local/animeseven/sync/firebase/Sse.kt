package local.animeseven.sync.firebase

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

data class SseEvent(val event: String, val data: String)

/** Parses text/event-stream lines: an event ends at a blank line; `:` comments are skipped; multi-line data is joined with \n. */
fun parseSse(lines: Sequence<String>): Sequence<SseEvent> = sequence {
    var event = "message"
    val data = StringBuilder()
    var has = false
    for (line in lines) {
        when {
            line.isEmpty() -> {
                if (has) yield(SseEvent(event, data.toString()))
                event = "message"; data.setLength(0); has = false
            }
            line.startsWith(":") -> {}
            else -> {
                val name = line.substringBefore(':')
                val value = line.substringAfter(':', "").removePrefix(" ")
                when (name) {
                    "event" -> { event = value; has = true }
                    "data" -> { if (data.isNotEmpty()) data.append('\n'); data.append(value); has = true }
                }
            }
        }
    }
}

data class RtdbChange(val path: String, val data: JsonElement)

/** Body of an RTDB `put`/`patch` event: `{"path":"/x","data":...}`. */
fun parseRtdbData(data: String): RtdbChange {
    val o = Json.parseToJsonElement(data) as JsonObject
    return RtdbChange((o["path"] as? JsonPrimitive)?.contentOrNull ?: "/", o["data"] ?: kotlinx.serialization.json.JsonNull)
}
