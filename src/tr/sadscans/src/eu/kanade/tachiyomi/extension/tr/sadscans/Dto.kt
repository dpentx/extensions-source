package eu.kanade.tachiyomi.extension.tr.sadscans

import keiyoushi.source.model.SChapter
import keiyoushi.source.model.SManga
import keiyoushi.utils.MarkdownDescription
import keiyoushi.utils.tryParse
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.util.Locale
import kotlin.time.Instant

@Serializable
class TrpcInput<T>(private val json: T)

@Serializable
class TrpcResponse<T>(private val result: TrpcResult<T>) {
    val json get() = result.data.json
}

@Serializable
class TrpcResult<T>(val data: TrpcData<T>)

@Serializable
class TrpcData<T>(val json: T)

@Serializable
class SeriesListInput(
    private val sortBy: String,
    private val page: Int,
    private val limit: Int,
    private val search: String? = null,
    private val type: String? = null,
    private val status: String? = null,
)

@Serializable
class SeriesInput(
    private val sef: String,
    private val page: Int,
    private val limit: Int,
)

@Serializable
class SeriesItemDto(
    private val href: String,
    private val name: String,
    private val thumb: String? = null,
) {
    fun toSManga(baseUrl: String) = SManga(
        url = href.toSlug(),
        title = name,
        thumbnailUrl = thumb?.resolve(baseUrl),
    )
}

@Serializable
class SeriesDataDto(
    val series: SeriesDto? = null,
    val chapters: List<ChapterDto> = emptyList(),
    private val pagination: PaginationDto? = null,
) {
    val totalPages get() = pagination?.totalPages ?: 1
}

@Serializable
class PaginationDto(val totalPages: Int? = null)

@Serializable
class SeriesDto(
    private val name: String,
    private val cover: String? = null,
    private val thumb: String? = null,
    private val description: String? = null,
    private val author: String? = null,
    private val artist: String? = null,
    private val status: String? = null,
    private val genres: JsonElement? = null,
) {
    fun toSManga(slug: String, baseUrl: String) = SManga(
        url = slug,
        title = name,
        thumbnailUrl = (cover ?: thumb)?.resolve(baseUrl),
        author = author,
        artist = artist,
        status = status.toStatus(),
        description = MarkdownDescription.Builder().description(description).build(),
        genres = genres.names(),
    )
}

@Serializable
class ChapterDto(
    @SerialName("chap_id") private val chapId: JsonPrimitive? = null,
    private val href: String? = null,
    private val name: String? = null,
    private val no: JsonPrimitive? = null,
    private val createdAt: String? = null,
    private val date: String? = null,
) {
    private val path get() = href?.substringAfter("/reader/", "")?.trim('/')?.ifEmpty { null }
        ?: chapId?.contentOrNull

    fun toSChapter(): SChapter? {
        val number = no?.contentOrNull?.replace(',', '.')?.removeSuffix(".0")
        val title = name?.trim()?.ifEmpty { null }
        return SChapter(
            url = path ?: return null,
            name = when {
                number == null -> title ?: return null
                title == null || title == number -> "$number. Bölüm"
                title.contains("bölüm", ignoreCase = true) -> title
                else -> "$number. Bölüm - $title"
            },
            number = number?.toDoubleOrNull() ?: Double.NaN,
            dateUpload = Instant.tryParse(createdAt ?: date),
        )
    }
}

@Serializable
class ReaderDto(
    val ready: Boolean,
    val images: List<String>,
    val report: String,
)

fun String.toSlug() = substringBefore('?').trimEnd('/').substringAfterLast('/')

private fun String.resolve(baseUrl: String) = baseUrl.toHttpUrl().resolve(this)?.toString()

private fun JsonElement?.names(): List<String> = (this as? JsonArray).orEmpty().mapNotNull {
    when (it) {
        is JsonObject -> (it["name"] as? JsonPrimitive)?.contentOrNull
        is JsonPrimitive -> it.contentOrNull
        else -> null
    }
}

private val turkish = Locale.forLanguageTag("tr")

private fun String?.toStatus(): SManga.Status {
    val status = this?.lowercase(turkish) ?: return SManga.Status.UNKNOWN
    return when {
        "devam" in status -> SManga.Status.ONGOING
        "tamamland" in status -> SManga.Status.COMPLETED
        "bırak" in status || "birak" in status -> SManga.Status.DROPPED
        else -> SManga.Status.UNKNOWN
    }
}
