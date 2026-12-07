package com.araylab.memolume.data

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

internal enum class MemoVisibility {
    PRIVATE, PUBLIC, PROTECTED, SPACE;

    companion object {
        fun read(value: String) = entries.firstOrNull { it.name == value } ?: PRIVATE
    }
}

internal val memoResource = Regex("""memos/[A-Za-z0-9-]+""")
internal val attachmentResource = Regex("""attachments/[A-Za-z0-9-]+""")

internal data class MemoLocation(val label: String, val latitude: Double, val longitude: Double) {
    fun toJson() = JSONObject()
        .put("placeholder", label)
        .put("latitude", latitude)
        .put("longitude", longitude)

    companion object {
        fun fromJson(json: JSONObject) = MemoLocation(
            json.text("placeholder"),
            json.optDouble("latitude", 0.0),
            json.optDouble("longitude", 0.0),
        )
    }
}

internal data class DraftAttachment(
    val id: String,
    val filename: String,
    val mimeType: String,
    val local: Boolean = true,
) {
    val resourceName get() = "attachments/$id"
    val imageMarkdown get() = "![${filename.replace("\\", "\\\\").replace("[", "\\[").replace("]", "\\]")}](/file/attachments/$id)"

    fun removeInlineFrom(content: String): String {
        val path = Regex.escape("/file/$resourceName")
        val image = Regex("""!\[(?:\\.|[^]])*]\($path(?:\?[^)\s]*)?\)""")
        return content.replace(image, "")
    }

    fun toJson() = JSONObject().put("id", id).put("filename", filename).put("type", mimeType).put("local", local)

    companion object {
        fun fromJson(json: JSONObject): DraftAttachment {
            val local = json.optBoolean("local", true)
            val id = json.getString("id")
            require(if (local) UUID.fromString(id).toString() == id else attachmentResource.matches("attachments/$id"))
            return DraftAttachment(id, json.getString("filename"), json.getString("type"), local)
        }
    }
}

internal data class MemoAttachment(val name: String, val filename: String, val mimeType: String)

internal data class MemoFields(
    val content: String,
    val visibility: MemoVisibility,
    val attachments: List<String>,
    val links: List<String>,
    val location: MemoLocation?,
) {
    fun toJson() = JSONObject()
        .put("content", content)
        .put("visibility", visibility.name)
        .put("attachments", JSONArray(attachments.map { JSONObject().put("name", it) }))
        .put("relations", JSONArray(links.sorted().map {
            JSONObject().put("type", "REFERENCE").put("relatedMemo", JSONObject().put("name", it))
        }))
        .put("location", location?.toJson() ?: JSONObject.NULL)

    companion object {
        fun fromJson(json: JSONObject): MemoFields = MemoFields(
            json.text("content"),
            MemoVisibility.read(json.text("visibility")),
            json.objects("attachments").map { it.getString("name") }.filter(attachmentResource::matches),
            json.objects("relations").mapNotNull { it.optJSONObject("relatedMemo")?.text("name") }
                .filter(memoResource::matches).distinct().sorted(),
            json.optJSONObject("location")?.let(MemoLocation::fromJson),
        )
    }
}

internal data class EditBaseline(val name: String, val fields: MemoFields) {
    init {
        require(memoResource.matches(name))
    }

    fun toJson() = JSONObject().put("name", name).put("fields", fields.toJson())
}

internal data class Draft(
    val id: String = UUID.randomUUID().toString(),
    val content: String = "",
    val pending: Boolean = false,
    val visibility: MemoVisibility = MemoVisibility.PRIVATE,
    val attachments: List<DraftAttachment> = emptyList(),
    val linkedMemos: List<String> = emptyList(),
    val location: MemoLocation? = null,
    val edit: EditBaseline? = null,
) {
    val fields get() = MemoFields(content, visibility, attachments.map(DraftAttachment::resourceName), linkedMemos.sorted(), location)
    val canSave get() = (content.isNotBlank() || attachments.isNotEmpty()) &&
        (edit == null || fields != edit.fields)
    val shouldKeep get() = if (edit == null) canSave || linkedMemos.isNotEmpty() || location != null
        else pending || fields != edit.fields

    fun toJson() = JSONObject()
        .put("id", id)
        .put("content", content)
        .put("pending", pending)
        .put("visibility", visibility.name)
        .put("attachments", JSONArray(attachments.map { it.toJson() }))
        .put("linkedMemos", JSONArray(linkedMemos))
        .put("location", location?.toJson())
        .put("edit", edit?.toJson())

    companion object {
        fun fromMemo(memo: Memo) = Draft(
            content = memo.content,
            visibility = memo.visibility,
            attachments = memo.attachments.map {
                DraftAttachment(it.name.substringAfter('/'), it.filename, it.mimeType, local = false)
            },
            linkedMemos = memo.linkedMemos,
            location = memo.location,
            edit = EditBaseline(memo.name, memo.fields),
        )

        fun fromJson(json: JSONObject): Draft = Draft(
            id = UUID.fromString(json.getString("id")).toString(),
            content = json.getString("content"),
            pending = json.getBoolean("pending"),
            visibility = MemoVisibility.read(json.text("visibility")),
            attachments = json.objects("attachments").map(DraftAttachment::fromJson),
            linkedMemos = json.optJSONArray("linkedMemos")?.let { array ->
                List(array.length()) { array.getString(it) }
            }.orEmpty(),
            location = json.optJSONObject("location")?.let(MemoLocation::fromJson),
            edit = json.optJSONObject("edit")?.let { EditBaseline(it.getString("name"), MemoFields.fromJson(it.getJSONObject("fields"))) },
        )
    }
}

internal fun JSONObject.text(key: String): String = if (isNull(key)) "" else optString(key)
internal fun JSONObject.objects(key: String): List<JSONObject> {
    val array = optJSONArray(key) ?: return emptyList()
    return List(array.length()) { array.getJSONObject(it) }
}
