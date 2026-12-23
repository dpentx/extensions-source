package eu.kanade.tachiyomi.extension.tr.sadscans

import eu.kanade.tachiyomi.source.model.FilterList
import keiyoushi.annotation.Source
import keiyoushi.lib.textinterceptor.TextInterceptor
import keiyoushi.lib.textinterceptor.TextInterceptorHelper
import keiyoushi.network.Fetch
import keiyoushi.network.get
import keiyoushi.network.post
import keiyoushi.source.KeiSource
import keiyoushi.source.model.MangasPage
import keiyoushi.source.model.Page
import keiyoushi.source.model.SChapter
import keiyoushi.source.model.SManga
import keiyoushi.source.model.SMangaUpdate
import keiyoushi.utils.asJsoup
import keiyoushi.utils.firstInstanceOrNull
import keiyoushi.utils.parseAs
import keiyoushi.utils.runWebView
import keiyoushi.utils.toJsonRequestBody
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Response
import okio.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.seconds

@Source
abstract class Sadscans : KeiSource() {

    override val supportsLatest = false

    // The site renames its tRPC routers between builds; these are replaced by the names its scripts use.
    private val routers = ConcurrentHashMap(
        mapOf(
            SERIES_LIST to "_s4d7g2k9m0",
            SERIES_DATA to "_n3p6q1v8x5",
        ),
    )

    override fun OkHttpClient.Builder.configureClient() = addInterceptor(TextInterceptor())

    override suspend fun getPopularMangaList(page: Int): MangasPage = getSearchMangaList(page, "", getFilterList(null))

    override suspend fun getLatestMangaList(page: Int): MangasPage = throw UnsupportedOperationException()

    override suspend fun getSearchMangaList(page: Int, query: String, filters: FilterList): MangasPage {
        val input = SeriesListInput(
            sortBy = filters.firstInstanceOrNull<SortFilter>()?.selected ?: "views",
            page = page,
            limit = SERIES_LIMIT,
            search = query.trim().ifEmpty { null },
            type = filters.firstInstanceOrNull<TypeFilter>()?.selected,
            status = filters.firstInstanceOrNull<StatusFilter>()?.selected,
        )
        val series = trpc<_, List<SeriesItemDto>>(SERIES_LIST, input, "$baseUrl/seriler")
        return MangasPage(series.map { it.toSManga(baseUrl) }, series.size == SERIES_LIMIT)
    }

    override suspend fun getMangaByUrl(url: HttpUrl): SManga? {
        val slug = url.pathSegments.getOrNull(1)?.ifEmpty { null } ?: return null
        if (url.pathSegments[0] != "seriler") return null
        return getSeriesData(slug, 1).series?.toSManga(slug, baseUrl)
    }

    override fun getMangaUrl(manga: SManga) = "$baseUrl/seriler/${manga.url.toSlug()}"

    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate {
        val slug = manga.url.toSlug()
        val first = getSeriesData(slug, 1)
        return SMangaUpdate(
            manga = first.series?.toSManga(manga.url, baseUrl) ?: manga,
            chapters = {
                if (fetchChapters) {
                    val rest = (2..first.totalPages).flatMap { getSeriesData(slug, it).chapters }
                    (first.chapters + rest)
                        .mapNotNull { it.toSChapter() }
                        .distinctBy { it.url }
                        .sortedByDescending { it.number }
                } else {
                    chapters
                }
            },
        )
    }

    private suspend fun getSeriesData(slug: String, page: Int): SeriesDataDto = trpc(
        SERIES_DATA,
        SeriesInput(slug, page, CHAPTER_LIMIT),
        "$baseUrl/seriler/$slug",
    )

    override fun getChapterUrl(chapter: SChapter) = "$baseUrl/reader/${chapter.url}"

    override suspend fun getPageList(chapter: SChapter): List<Page> {
        val url = getChapterUrl(chapter)
        client.get(url, Fetch.DOCUMENT).close()

        val script = readerScript(chapter.url.toSlug())
        val reader = runWebView<ReaderDto>(60.seconds) {
            userAgent = headers["User-Agent"]!!
            injectAtDocumentStart(RECORD_API_SCRIPT, setOf(baseUrl))
            poll(1.seconds) {
                evaluateJs(script) { json ->
                    val state = json.parseAs<String?>()?.parseAs<ReaderDto>()
                    if (state?.ready == true) resolve(state)
                }
            }
            loadUrl(url)
        }

        // Test build only: the last page tells what the reader page holds.
        val report = TextInterceptorHelper.createUrl("SadScans tanı raporu", reader.report.toHtml())
        return (reader.images + report).mapIndexed { index, image -> Page(index, imageUrl = image) }
    }

    override fun getFilterList(data: JsonElement?) = FilterList(SortFilter(), TypeFilter(), StatusFilter())

    private suspend inline fun <reified I, reified O> trpc(procedure: String, input: I, pageUrl: String): O {
        var response = send(procedure, input)
        if (response.code == 404) {
            response.close()
            updateRouter(procedure, pageUrl)
            response = send(procedure, input)
        }
        if (!response.isSuccessful) {
            val message = response.use { it.body.string().take(300) }
            throw IOException("$procedure: HTTP ${response.code} $message")
        }
        return response.parseAs<List<TrpcResponse<O>>>().first().json
    }

    private suspend inline fun <reified I> send(procedure: String, input: I): Response = client.post(
        "$baseUrl/api/trpc/${routers[procedure]}.$procedure?batch=1",
        Fetch.XHR,
        mapOf("0" to TrpcInput(input)).toJsonRequestBody(),
        ensureSuccess = false,
    )

    private suspend fun updateRouter(procedure: String, pageUrl: String) {
        val scripts = client.get(pageUrl, Fetch.DOCUMENT).asJsoup()
            .select("script[src*=/_next/static/]")
            .map { it.absUrl("src") }
        for (script in scripts) {
            val source = client.get(script, Fetch.SCRIPT).use { it.body.string() }
            findRouter(source, procedure)?.let {
                routers[procedure] = it
                return
            }
        }
        throw IOException("$procedure bulunamadı (${scripts.size} betik)")
    }

    companion object {
        private const val SERIES_LIST = "getSeries"
        private const val SERIES_DATA = "getSeriesData"
        private const val SERIES_LIMIT = 15
        private const val CHAPTER_LIMIT = 10
    }
}

fun findRouter(source: String, procedure: String): String? = Regex("""\b(_\w{4,60})\.$procedure\b""").find(source)?.groupValues?.get(1)

private fun String.toHtml() = replace("&", "&amp;").replace("<", "&lt;").replace("\n", "<br>")
