package com.araylab.memolume.data

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URISyntaxException
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.net.ssl.SSLException

internal class Connection(val server: String, val token: String)
internal data class Account(val name: String, val label: String, val avatarUrl: String = "")
internal data class Memo(
    val name: String,
    val content: String,
    val createdAt: Instant?,
    val visibility: MemoVisibility,
    val attachments: List<MemoAttachment>,
    val location: MemoLocation?,
    val linkedMemos: List<String>,
    val creator: String = "",
    val creatorLabel: String = "",
    val pinned: Boolean = false,
    val archived: Boolean = false,
    val tags: List<String> = emptyList(),
) {
    val fields get() = MemoFields(content, visibility, attachments.map(MemoAttachment::name), linkedMemos, location)
}
internal data class MemoPage(val memos: List<Memo>, val nextPageToken: String?)
internal data class AttachmentPage(val attachments: List<MemoAttachment>, val nextPageToken: String?) {
    fun append(page: AttachmentPage): AttachmentPage = AttachmentPage(
        attachments = (attachments + page.attachments).distinctBy(MemoAttachment::name),
        nextPageToken = page.nextPageToken?.takeUnless { it == nextPageToken },
    )
}

internal enum class Failure {
    InvalidAddress, InvalidToken, Unauthorized, Forbidden, UnsupportedServer,
    Unreachable, Certificate, ServerError, DeviceStorage, MemoRejected, MemoConflict, AttachmentRejected,
    EditConflict, MemoMissing,
}

internal class MemosException(val failure: Failure, val status: Int? = null) : IOException() {
    val rejectedWrite: Boolean get() = status in setOf(400, 401, 403, 413, 422)
}

internal class MemosApi(private val connection: Connection) {
    suspend fun checkInstance() {
        val profile = get("/api/instance/profile", authenticated = false)
        val version = versionPattern.matchEntire(profile.optString("version"))?.groupValues
        if (version == null || profile.optBoolean("needsSetup")) {
            throw MemosException(Failure.UnsupportedServer)
        }
        val major = version[1].toIntOrNull() ?: throw MemosException(Failure.UnsupportedServer)
        val minor = version[2].toIntOrNull() ?: throw MemosException(Failure.UnsupportedServer)
        val patch = version[3].toIntOrNull() ?: throw MemosException(Failure.UnsupportedServer)
        if (major < 26 || (major == 26 && (minor < 11 || (minor == 11 && patch < 2)))) {
            throw MemosException(Failure.UnsupportedServer)
        }
    }

    suspend fun account(): Account {
        val user = get("/api/auth/me").optJSONObject("user")
            ?: throw MemosException(Failure.UnsupportedServer)
        val name = user.optString("name")
        if (!userPattern.matches(name)) throw MemosException(Failure.UnsupportedServer)
        val label = user.text("displayName").ifBlank { user.text("username") }
        val avatarUrl = user.text("avatarUrl")
        return Account(name, label.ifBlank { name.substringAfter('/') }, avatarUrl)
    }

    suspend fun listAttachments(account: Account, pageToken: String?): AttachmentPage {
        val query = buildString {
            append("pageSize=30&filter=").append(encode("creator == \"${account.name}\""))
            if (pageToken != null) append("&pageToken=").append(encode(pageToken))
        }
        val response = get("/api/attachments?$query")
        if (!response.isNull("attachments") && response.optJSONArray("attachments") == null) {
            throw MemosException(Failure.UnsupportedServer)
        }
        val attachments = try {
            response.objects("attachments").mapNotNull(::decodeAttachment)
        } catch (_: JSONException) {
            throw MemosException(Failure.UnsupportedServer)
        }
        return AttachmentPage(
            attachments.distinctBy(MemoAttachment::name),
            response.text("nextPageToken").ifBlank { null },
        )
    }

    suspend fun listMemos(
        account: Account,
        pageToken: String?,
        archived: Boolean = false,
        extraFilter: String? = null,
    ): MemoPage {
        // The resource name is validated in account(). CEL rejects JSON's escaped slash.
        val baseFilter = "creator == \"${account.name}\" && parent == null"
        val filter = if (extraFilter.isNullOrBlank()) baseFilter else "$baseFilter && $extraFilter"
        val query = buildString {
            append("pageSize=30&orderBy=").append(encode("pinned desc, create_time desc"))
            append("&state=").append(if (archived) "ARCHIVED" else "NORMAL")
            append("&filter=").append(encode(filter))
            if (pageToken != null) append("&pageToken=").append(encode(pageToken))
        }
        val response = get("/api/memos?$query")
        val rows = response.optJSONArray("memos")
        if (rows == null && response.has("memos") && !response.isNull("memos")) {
            throw MemosException(Failure.UnsupportedServer)
        }
        val memos = buildList {
            for (index in 0 until (rows?.length() ?: 0)) {
                val memo = rows?.optJSONObject(index)
                    ?: throw MemosException(Failure.UnsupportedServer)
                val name = memo.optString("name")
                if (memo.optString("creator") == account.name &&
                    memo.text("parent").isBlank() && memoResource.matches(name)
                ) {
                    add(decodeMemo(memo, account.label))
                }
            }
        }
        return MemoPage(memos, response.text("nextPageToken").ifBlank { null })
    }

    suspend fun listMemosByDate(
        account: Account,
        date: LocalDate,
        zone: ZoneId,
        pageToken: String?,
    ): MemoPage {
        val start = date.atStartOfDay(zone).toInstant().epochSecond
        val end = date.plusDays(1).atStartOfDay(zone).toInstant().epochSecond
        return try {
            listMemos(
                account = account,
                pageToken = pageToken,
                archived = false,
                extraFilter = "created_ts >= $start && created_ts < $end",
            )
        } catch (error: MemosException) {
            if (error.failure != Failure.UnsupportedServer) throw error
            listMemos(
                account = account,
                pageToken = pageToken,
                archived = false,
                extraFilter = "display_time_after >= $start && display_time_before < $end",
            )
        }
    }

    suspend fun listExploreMemos(pageToken: String?): MemoPage {
        val filter = "visibility == \"PUBLIC\" && parent == null"
        val query = buildString {
            append("pageSize=30&orderBy=").append(encode("create_time desc"))
            append("&state=NORMAL")
            append("&filter=").append(encode(filter))
            if (pageToken != null) append("&pageToken=").append(encode(pageToken))
        }
        val response = get("/api/memos?$query")
        val rows = response.optJSONArray("memos")
        if (rows == null && response.has("memos") && !response.isNull("memos")) {
            throw MemosException(Failure.UnsupportedServer)
        }
        val creatorNames = mutableMapOf<String, String>()
        val memos = buildList {
            for (index in 0 until (rows?.length() ?: 0)) {
                val memo = rows?.optJSONObject(index)
                    ?: throw MemosException(Failure.UnsupportedServer)
                val name = memo.optString("name")
                if (memo.text("parent").isBlank() && memoResource.matches(name)) {
                    val creator = memo.text("creator")
                    val label = if (userPattern.matches(creator)) {
                        creatorNames.getOrPut(creator) { resolveUserLabel(creator) }
                    } else ""
                    add(decodeMemo(memo, label))
                }
            }
        }
        return MemoPage(memos, response.text("nextPageToken").ifBlank { null })
    }

    private suspend fun resolveUserLabel(userName: String): String {
        val fallback = userName.substringAfter('/')
        val json = runCatching { getIfPresent("/api/$userName") }.getOrNull() ?: return fallback
        return json.text("displayName").ifBlank { json.text("username") }.ifBlank { fallback }
    }

    suspend fun updateMemoState(name: String, pinned: Boolean? = null, archived: Boolean? = null): Memo {
        require(memoResource.matches(name))
        val body = JSONObject().put("name", name)
        val mask = mutableListOf<String>()
        if (pinned != null) {
            body.put("pinned", pinned)
            mask += "pinned"
        }
        if (archived != null) {
            body.put("state", if (archived) "ARCHIVED" else "NORMAL")
            mask += "state"
        }
        val response = request(
            "/api/$name?updateMask=${encode(mask.joinToString(","))}",
            body = body,
            method = "PATCH",
        )
        return decodeMemo(response)
    }

    suspend fun updateMemoContent(name: String, content: String): Memo {
        require(memoResource.matches(name))
        val body = JSONObject().put("name", name).put("content", content)
        val response = request(
            "/api/$name?updateMask=content",
            body = body,
            method = "PATCH",
        )
        return decodeMemo(response)
    }

    suspend fun saveMemo(
        account: Account,
        draft: Draft,
        file: (DraftAttachment) -> File,
        beforeSubmit: suspend () -> Unit,
    ): Memo {
        if (draft.edit != null) {
            return updateMemo(account, draft, draft.edit, file, beforeSubmit)
        }
        val resource = "memos/${draft.id}"
        if (draft.pending) {
            getIfPresent("/api/$resource")?.let { return confirmedMemo(it, account, draft, resource) }
        }
        for (attachment in draft.attachments.filter(DraftAttachment::local)) {
            uploadAttachment(account, attachment, file(attachment))
        }
        val body = draft.fields.toJson()
        beforeSubmit()
        val response = request("/api/memos?memoId=${encode(draft.id)}", body = body)
        return confirmedMemo(response, account, draft, resource)
    }

    suspend fun getOwnMemo(account: Account, name: String): Memo = decodeMemo(
        getOwnedMemoResponse(account, name) ?: throw MemosException(Failure.MemoMissing, 404),
    )

    suspend fun findTimelineMemo(account: Account, name: String): Memo? {
        val response = try {
            getOwnedMemoResponse(account, name)
        } catch (error: MemosException) {
            if (error.failure != Failure.Forbidden) throw error
            null
        } ?: return null
        if (response.text("parent").isNotBlank() || response.text("state").ifBlank { "NORMAL" } != "NORMAL") {
            return null
        }
        return decodeMemo(response, account.label)
    }

    private suspend fun getOwnedMemoResponse(account: Account, name: String): JSONObject? {
        require(memoResource.matches(name))
        val response = getIfPresent("/api/$name") ?: return null
        if (response.text("creator") != account.name || response.text("name") != name) {
            throw MemosException(Failure.Forbidden)
        }
        return response
    }

    suspend fun deleteMemo(name: String) {
        require(memoResource.matches(name))
        try {
            request("/api/$name", method = "DELETE")
        } catch (error: MemosException) {
            if (error.status != 404) throw error
        }
    }

    private suspend fun updateMemo(
        account: Account,
        draft: Draft,
        edit: EditBaseline,
        file: (DraftAttachment) -> File,
        beforeSubmit: suspend () -> Unit,
    ): Memo {
        val initial = edit.fields.toJson()
        val desired = draft.fields.toJson()
        val changed = desired.keys().asSequence().filter { initial[it].toString() != desired[it].toString() }.toList()
        var current = getOwnMemo(account, edit.name)
        var fields = updateFields(changed, initial, desired, current)
        if (fields.isEmpty()) return current
        if ("attachments" in fields) {
            val existing = current.attachments.map(MemoAttachment::name).toSet()
            val uploads = draft.attachments.filter { it.local && it.resourceName !in existing }
            for (attachment in uploads) uploadAttachment(account, attachment, file(attachment))
            if (uploads.isNotEmpty()) {
                current = getOwnMemo(account, edit.name)
                fields = updateFields(changed, initial, desired, current)
                if (fields.isEmpty()) return current
            }
        }

        val body = JSONObject().put("name", edit.name)
        fields.forEach { body.put(it, desired[it]) }
        beforeSubmit()
        val response = request(
            "/api/${edit.name}?updateMask=${encode(fields.joinToString(","))}",
            body = body,
            method = "PATCH",
        )
        val updated = decodeMemo(response)
        val actual = updated.fields.toJson()
        if (updated.name != edit.name || response.text("creator") != account.name ||
            changed.any { actual[it].toString() != desired[it].toString() }
        ) {
            throw MemosException(Failure.MemoConflict)
        }
        return updated
    }

    private fun updateFields(
        changed: List<String>,
        baseline: JSONObject,
        desired: JSONObject,
        memo: Memo,
    ): List<String> {
        val actual = memo.fields.toJson()
        return changed.filter { field ->
            val current = actual[field].toString()
            if (current == desired[field].toString()) false
            else {
                if (current != baseline[field].toString()) throw MemosException(Failure.EditConflict)
                true
            }
        }
    }

    private suspend fun uploadAttachment(account: Account, attachment: DraftAttachment, file: File) =
        withContext(Dispatchers.IO) {
            val resource = attachment.resourceName
            getIfPresent("/api/$resource")?.let { existing ->
                verifyAttachment(existing, resource, account)
                return@withContext
            }
            val size = file.length()
            val metadata = JSONObject().put("filename", attachment.filename).put("type", attachment.mimeType)
            val spec = JSONObject().put("attachment", metadata)
                .put("attachmentId", attachment.id).put("totalSize", size.toString())
            val path = "/api/attachments:upload"
            val initial = request(path, body = JSONObject().put("spec", spec).put("writeOffset", "0"))
            val uploadId = initial.text("uploadId")
            val chunkSize = initial.optInt("maxChunkSize").coerceAtMost(256 * 1024)
            if (uploadId.isBlank() || chunkSize <= 0 || initial.optLong("committedSize", 0) != 0L) {
                throw MemosException(Failure.AttachmentRejected)
            }
            DataInputStream(file.inputStream().buffered()).use { data ->
                var position = 0L
                do {
                    val length = minOf(size - position, chunkSize.toLong()).toInt()
                    val bytes = ByteArray(length).also { data.readFully(it) }
                    val last = position + length == size
                    val payload = JSONObject().put("uploadId", uploadId).put("writeOffset", position.toString())
                        .put("data", Base64.encodeToString(bytes, Base64.NO_WRAP)).put("finishWrite", last)
                    val result = request(path, body = payload)
                    position += length
                    if (last) {
                        val uploaded = result.optJSONObject("attachment")
                            ?: throw MemosException(Failure.AttachmentRejected)
                        verifyAttachment(uploaded, resource, account)
                    } else if (result.optLong("committedSize", -1) != position) {
                        throw MemosException(Failure.AttachmentRejected)
                    }
                } while (!last)
            }
        }

    private fun verifyAttachment(json: JSONObject, resource: String, account: Account) {
        if (json.text("name") != resource || json.text("creator") != account.name) {
            throw MemosException(Failure.AttachmentRejected)
        }
    }

    private suspend fun getIfPresent(path: String): JSONObject? = try {
        get(path)
    } catch (error: MemosException) {
        if (error.status != 404) throw error
        null
    }

    private fun confirmedMemo(
        response: JSONObject,
        account: Account,
        draft: Draft,
        resource: String,
    ): Memo {
        val memo = decodeMemo(response)
        if (memo.name != resource || response.text("creator") != account.name ||
            memo.visibility != draft.visibility || memo.content != draft.content ||
            !memo.attachments.map(MemoAttachment::name).containsAll(draft.attachments.map(DraftAttachment::resourceName))
        ) {
            throw MemosException(Failure.MemoConflict)
        }
        return memo
    }

    private fun decodeAttachment(response: JSONObject): MemoAttachment? {
        val name = response.text("name")
        if (!attachmentResource.matches(name)) return null
        return MemoAttachment(name, response.text("filename"), response.text("type"))
    }

    private fun decodeMemo(response: JSONObject, creatorLabel: String = ""): Memo {
        val timestamp = runCatching { Instant.parse(response.text("createTime")) }.getOrNull()
        val attachments = response.objects("attachments").mapNotNull(::decodeAttachment)
        val name = response.text("name")
        val content = response.text("content")
        val creator = response.text("creator")
        val links = response.objects("relations").mapNotNull { relation ->
            if (relation.text("type") == "REFERENCE" && relation.optJSONObject("memo")?.text("name") == name) {
                relation.optJSONObject("relatedMemo")?.text("name")
            } else null
        }.filter(memoResource::matches).distinct().sorted()
        val apiTags = response.optJSONArray("tags")?.let { array ->
            List(array.length()) { array.optString(it) }.filter(String::isNotBlank)
        }.orEmpty()
        val tags = extractMemoTags(content, apiTags)
        return Memo(
            name = name,
            content = content,
            createdAt = timestamp,
            visibility = MemoVisibility.read(response.text("visibility")),
            attachments = attachments,
            location = response.optJSONObject("location")?.let(MemoLocation::fromJson),
            linkedMemos = links,
            creator = creator,
            creatorLabel = creatorLabel.ifBlank { creator.substringAfter('/') },
            pinned = response.optBoolean("pinned", false),
            archived = response.text("state") == "ARCHIVED",
            tags = tags,
        )
    }

    private fun extractMemoTags(content: String, apiTags: List<String>): List<String> {
        val stripped = content.replace(fencedCodePattern, "")
        val inlineTags = inlineTagPattern.findAll(stripped).map { it.groupValues[1] }.toList()
        return (apiTags + inlineTags).map { it.trim('/') }.filter(String::isNotBlank).distinct()
    }

    suspend fun downloadAvatar(avatarUrl: String): ByteArray? = withContext(Dispatchers.IO) {
        val raw = avatarUrl.trim()
        if (raw.isEmpty()) return@withContext null
        if (raw.startsWith("data:image/", ignoreCase = true)) {
            val base64Index = raw.indexOf(";base64,", ignoreCase = true)
            if (base64Index < 0) return@withContext null
            return@withContext runCatching {
                Base64.decode(raw.substring(base64Index + ";base64,".length), Base64.DEFAULT)
            }.getOrNull()
        }
        val targetUri = runCatching {
            when {
                raw.startsWith("/") -> URI.create(connection.server + raw)
                raw.startsWith("https://", ignoreCase = true) -> URI.create(raw)
                else -> null
            }
        }.getOrNull() ?: return@withContext null
        val serverUri = runCatching { URI.create(connection.server) }.getOrNull()
        val sameOrigin = serverUri != null &&
            targetUri.scheme.equals(serverUri.scheme, ignoreCase = true) &&
            targetUri.rawAuthority == serverUri.rawAuthority
        val request = (targetUri.toURL().openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            useCaches = false
            connectTimeout = 8_000
            readTimeout = 10_000
            if (sameOrigin) setRequestProperty("Authorization", "Bearer ${connection.token}")
        }
        try {
            if (request.responseCode !in 200..299) return@withContext null
            val maxBytes = 2 * 1024 * 1024
            request.inputStream.use { input ->
                val buffer = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = input.read(chunk)
                    if (read <= 0) break
                    total += read
                    if (total > maxBytes) return@withContext null
                    buffer.write(chunk, 0, read)
                }
                buffer.toByteArray()
            }
        } catch (_: Exception) {
            null
        } finally {
            request.disconnect()
        }
    }

    suspend fun download(attachment: MemoAttachment, destination: File, thumbnail: Boolean = false) =
        withContext(Dispatchers.IO) {
            require(attachmentResource.matches(attachment.name))
            val path = "/file/${attachment.name}" + if (thumbnail) "?thumbnail=true" else ""
            val request = openRequest(path, authenticated = true)
            try {
                val status = request.responseCode
                if (status !in 200..299) throw MemosException(Failure.AttachmentRejected, status)
                request.inputStream.use { input -> destination.outputStream().use { input.copyTo(it) } }
            } finally {
                request.disconnect()
            }
        }

    private fun openRequest(path: String, authenticated: Boolean): HttpURLConnection =
        (URI.create(connection.server + path).toURL().openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            useCaches = false
            connectTimeout = 10_000
            readTimeout = 15_000
            if (authenticated) setRequestProperty("Authorization", "Bearer ${connection.token}")
        }

    private suspend fun get(path: String, authenticated: Boolean = true): JSONObject =
        request(path, authenticated)

    private suspend fun request(
        path: String,
        authenticated: Boolean = true,
        body: JSONObject? = null,
        method: String = if (body == null) "GET" else "POST",
    ): JSONObject = withContext(Dispatchers.IO) {
        val request = openRequest(path, authenticated)
        try {
            request.requestMethod = method
            request.setRequestProperty("Accept", "application/json")
            if (body != null) {
                val bytes = body.toString().encodeToByteArray()
                request.doOutput = true
                request.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                request.setFixedLengthStreamingMode(bytes.size)
                request.outputStream.use { it.write(bytes) }
            }
            val status = request.responseCode
            when {
                status in 200..299 -> request.inputStream.bufferedReader(Charsets.UTF_8).use {
                    val json = it.readText()
                    if (json.isBlank() && method == "DELETE") JSONObject() else JSONObject(json)
                }
                status == 401 -> throw MemosException(Failure.Unauthorized, status)
                status == 403 -> throw MemosException(Failure.Forbidden, status)
                status in setOf(400, 413, 422) && body != null ->
                    throw MemosException(
                        if (path.startsWith("/api/attachments")) Failure.AttachmentRejected else Failure.MemoRejected,
                        status,
                    )
                status in 300..399 || status in setOf(400, 404, 405, 410, 501) ->
                    throw MemosException(Failure.UnsupportedServer, status)
                else -> throw MemosException(Failure.ServerError, status)
            }
        } catch (error: MemosException) {
            throw error
        } catch (_: SSLException) {
            throw MemosException(Failure.Certificate)
        } catch (_: IOException) {
            throw MemosException(Failure.Unreachable)
        } catch (_: JSONException) {
            throw MemosException(Failure.UnsupportedServer)
        } finally {
            request.disconnect()
        }
    }

    companion object {
        private val versionPattern = Regex("""v?(\d+)\.(\d+)\.(\d+)(?:[-+].*)?""")
        private val userPattern = Regex("""users/[A-Za-z0-9_-]+""")
        private val fencedCodePattern = Regex("""```[\s\S]*?```""")
        private val inlineTagPattern = Regex("""(?:^|\s)#([^\s#`\[\](){}.,!?;:'"<>]+)""")

        fun connection(address: String, token: String): Connection {
            val uri = try {
                URI(address.trim())
            } catch (_: URISyntaxException) {
                throw MemosException(Failure.InvalidAddress)
            }
            if (!uri.scheme.equals("https", ignoreCase = true) || uri.host.isNullOrBlank() ||
                uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null ||
                uri.port == 0 || uri.port > 65535
            ) {
                throw MemosException(Failure.InvalidAddress)
            }
            val credential = token.trim()
            if (credential.isEmpty() || credential.any { it !in '!'..'~' }) {
                throw MemosException(Failure.InvalidToken)
            }
            val server = "https://${uri.rawAuthority}${uri.normalize().rawPath.trimEnd('/')}"
            return Connection(server, credential)
        }

        private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
    }
}
