package app.hermesandroid.auto

import app.hermesandroid.net.HermesEvent
import app.hermesandroid.net.bool
import app.hermesandroid.net.num
import app.hermesandroid.net.str
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

internal const val CAR_HIDDEN_SOURCES = "cron,kanban,tool,oneshot"

internal fun carChatSource(source: String) = source !in CAR_HIDDEN_SOURCES.split(',')

internal data class CarReply(val id: String, val text: String, val time: Long)

private fun hiddenCarText(row: JsonObject) =
    row.str("display_kind") in setOf("hidden", "thought", "reasoning", "tool")

private fun carTextOf(content: JsonElement?): String = when (content) {
    is JsonPrimitive -> if (content.isString) content.contentOrNull.orEmpty() else ""
    is JsonArray -> content.joinToString("") { carTextOf(it) }
    is JsonObject -> if (content.str("type") in setOf(null, "text", "output_text"))
        content.str("text").orEmpty() else ""
    else -> ""
}

/** Only assistant text, never thought blocks, tool calls/results or system notes. */
internal fun carReplies(rows: List<JsonObject>): List<CarReply> =
    rows.sortedBy { it.num("id") ?: it.num("timestamp") ?: 0.0 }.mapNotNull { row ->
        if (row.str("role") != "assistant" || hiddenCarText(row) ||
            !(row["tool_calls"] as? JsonArray).isNullOrEmpty()) return@mapNotNull null
        val text = carTextOf(row["content"] ?: row["text"]).trim()
        if (text.isEmpty()) return@mapNotNull null
        val timestamp = row.num("timestamp") ?: row.num("created_at") ?: 0.0
        CarReply(row.str("id") ?: timestamp.toString(), text,
            (if (timestamp > 4e10) timestamp else timestamp * 1000).toLong())
    }

/** Buffer only the final assistant segment; never expose streaming tool commentary or reasoning. */
internal class CarTurn {
    private val text = StringBuilder()
    private var hidden = false
    fun clear() { text.clear(); hidden = false }
    fun accept(event: HermesEvent): String? {
        val p = event.payload
        when (event.type) {
            "message.start" -> { clear(); hidden = hiddenCarText(p) || p.str("role")?.let { it != "assistant" } == true }
            "message.delta" -> if (!hidden && !hiddenCarText(p)) p.str("text")?.let { text.append(it) }
            "tool.start", "tool_call", "message.interim" -> text.clear()
            "message.complete" -> {
                val reply = if (hidden || hiddenCarText(p) || p.str("status") in setOf("error", "interrupted")) null
                    else text.toString().trim().ifBlank {
                        if (p.bool("response_previewed") == true || p.bool("response_reused") == true) ""
                        else carTextOf(p["text"] ?: p["content"] ?: p["rendered"])
                    }.takeIf { it.isNotBlank() }
                clear()
                return reply
            }
            "error" -> clear()
        }
        return null
    }
}

internal fun activeCarAction(status: String) =
    status in setOf("running", "working", "queued", "waiting", "awaiting approval")

internal fun carPreviewMatches(preview: String, reply: String): Boolean {
    val prefix = preview.trim().removeSuffix("…").removeSuffix("...").trimEnd()
    return prefix.isNotEmpty() && reply.startsWith(prefix)
}
