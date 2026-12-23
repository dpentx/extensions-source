package eu.kanade.tachiyomi.extension.tr.sadscans

import eu.kanade.tachiyomi.source.model.Filter

open class SelectFilter(
    name: String,
    private val options: List<Pair<String, String?>>,
) : Filter.Select<String>(name, options.map { it.first }.toTypedArray()) {
    val selected get() = options[state].second
}

class SortFilter :
    SelectFilter(
        "Sıralama",
        listOf(
            "En çok okunan" to "views",
            "En az okunan" to "-views",
            "En yüksek puan" to "rating",
            "En düşük puan" to "-rating",
            "A-Z" to "name",
            "Z-A" to "-name",
        ),
    )

class TypeFilter :
    SelectFilter(
        "Tür",
        listOf(
            "Hepsi" to null,
            "Manga" to "Manga",
            "Webtoon" to "Webtoon",
            "One Shot" to "One Shot",
        ),
    )

class StatusFilter :
    SelectFilter(
        "Durum",
        listOf(
            "Hepsi" to null,
            "Devam Ediyor" to "devam-ediyor",
            "Tamamlandı" to "tamamlandi",
            "Bırakıldı" to "birakildi",
        ),
    )
