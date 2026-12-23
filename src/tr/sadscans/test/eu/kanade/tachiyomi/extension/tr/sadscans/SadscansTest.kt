package eu.kanade.tachiyomi.extension.tr.sadscans

import keiyoushi.source.model.SManga
import keiyoushi.utils.parseAs
import keiyoushi.utils.toJsonString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.BeforeClass
import org.junit.Test
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.addSingleton

class SadscansTest {

    companion object {
        @JvmStatic
        @BeforeClass
        fun setUp() {
            // jsonInstance = Injekt.get(); the app's configuration.
            Injekt.addSingleton(
                Json {
                    ignoreUnknownKeys = true
                    explicitNulls = false
                },
            )
        }
    }

    private val baseUrl = "https://sadscans.net"

    @Test
    fun listInput() {
        val input = mapOf("0" to TrpcInput(SeriesListInput("views", 2, 15, search = "kız")))
        assertEquals("""{"0":{"json":{"sortBy":"views","page":2,"limit":15,"search":"kız"}}}""", input.toJsonString())
    }

    @Test
    fun list() {
        val json = """[{"result":{"data":{"json":[{"href":"/seriler/ornek-seri","name":"Örnek","thumb":"/uploads/a.jpg","x":1}]}}}]"""
        val manga = json.parseAs<List<TrpcResponse<List<SeriesItemDto>>>>().first().json.single().toSManga(baseUrl)
        assertEquals("ornek-seri", manga.url)
        assertEquals("https://sadscans.net/uploads/a.jpg", manga.thumbnailUrl)
    }

    @Test
    fun details() {
        val json = """[{"result":{"data":{"json":{"series":{"name":"Örnek","status":"Bırakıldı","genres":[{"name":"Dram"},"Aksiyon"]},
            "chapters":[{"chap_id":42,"no":"12.5","name":"Son","createdAt":"2026-01-02T03:04:05.000Z"},
            {"href":"/reader/ornek/43","no":13,"name":null},{"name":"kimliksiz"}],"pagination":{"totalPages":3}}}}}]"""
        val data = json.parseAs<List<TrpcResponse<SeriesDataDto>>>().first().json
        val manga = data.series!!.toSManga("ornek", baseUrl)
        assertEquals(SManga.Status.DROPPED, manga.status)
        assertEquals(listOf("Dram", "Aksiyon"), manga.genres)
        assertEquals(3, data.totalPages)

        val chapters = data.chapters.map { it.toSChapter() }
        assertEquals("42", chapters[0]!!.url)
        assertEquals("12.5. Bölüm - Son", chapters[0]!!.name)
        assertEquals(1767323045000, chapters[0]!!.dateUpload)
        assertEquals("ornek/43", chapters[1]!!.url)
        assertEquals("13. Bölüm", chapters[1]!!.name)
        assertNull(chapters[2])
    }

    @Test
    fun router() {
        val source = "let a=i.F._zz11yy22.getSeriesData.useQuery(e),b=i.F._aa33bb44.getSeries.useInfiniteQuery(t)"
        assertEquals("_aa33bb44", findRouter(source, "getSeries"))
        assertEquals("_zz11yy22", findRouter(source, "getSeriesData"))
        assertNull(findRouter("utils.getSeries()", "getSeries"))
    }

    @Test
    fun slug() {
        assertEquals("ornek", "/series/ornek/".toSlug())
        assertEquals("ornek", "ornek".toSlug())
    }
}
