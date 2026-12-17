package eu.kanade.tachiyomi.animeextension.es.veraninja

import eu.kanade.tachiyomi.animesource.model.AnimeFilter
import eu.kanade.tachiyomi.animesource.model.AnimeFilterList

open class UriPartFilter(displayName: String, private val vals: Array<Pair<String, String>>) : AnimeFilter.Select<String>(displayName, vals.map { it.first }.toTypedArray()) {
    fun toUriPart() = vals[state].second
}

class TypeFilter :
    UriPartFilter(
        "Tipo",
        arrayOf(
            "Todos" to "anime",
            "Películas" to "pelicula",
        ),
    )

class GenreFilter :
    UriPartFilter(
        "Género",
        arrayOf(
            "Todos" to "",
            "Audio Latino" to "audio-latino",
            "Audio Castellano" to "audio-castellano",
            "Acción" to "accion",
            "Antropomórfico" to "antropomorfico",
            "Artes Marciales" to "artes-marciales",
            "Aventura" to "aventura",
            "BL" to "bl",
            "Carreras" to "carreras",
            "Ciencia Ficción" to "ciencia-ficcion",
            "Comedia" to "comedia",
            "Cosas de la vida" to "cosas-de-la-vida",
            "Crime" to "crime",
            "Deportes" to "deportes",
            "Detectives" to "detectives",
            "Drama" to "drama",
            "Ecchi" to "ecchi",
            "Elenco Adulto" to "elenco-adulto",
            "Erótico" to "erotico",
            "Escolares" to "escolares",
            "Espacial" to "espacial",
            "Familia" to "familia",
            "Fantasía" to "fantasia",
            "GL" to "gl",
            "Gore" to "gore",
            "Gourmet" to "gourmet",
            "Guerra y política" to "guerra-y-politica",
            "Harem" to "harem",
            "Hentai" to "hentai",
            "Histórico" to "historico",
            "Idol" to "idol",
            "Idols (Hombre)" to "idols-hombre",
            "Idols (Mujer)" to "idols-mujer",
            "Infantil" to "infantil",
            "Isekai" to "isekai",
            "Josei" to "josei",
            "Juegos Estrategia" to "juegos-estrategia",
            "Kids" to "kids",
            "Mahou Shoujo" to "mahou-shoujo",
            "Mecha" to "mecha",
            "Militar" to "militar",
            "Misterio" to "misterio",
            "Mitología" to "mitologia",
            "Música" to "musica",
            "Paizuri" to "paizuri",
            "Parodia" to "parodia",
            "Psicológico" to "psicologico",
            "Recuentos de la Vida" to "recuentos-de-la-vida",
            "Romance" to "romance",
            "Samurai" to "samurai",
            "Sci-Fi" to "sci-fi",
            "Seinen" to "seinen",
            "Shoujo" to "shoujo",
            "Shoujo Ai" to "shoujo-ai",
            "Shounen" to "shounen",
            "Shounen Ai" to "shounen-ai",
            "Slice of Life" to "slice-of-life",
            "Sobrenatural" to "sobrenatural",
            "Superpoderes" to "superpoderes",
            "Suspenso" to "suspenso",
            "Teacher" to "teacher",
            "Terror" to "terror",
            "Tetonas" to "tetonas",
            "Threesome" to "threesome",
            "Thriller" to "thriller",
            "Vampiros" to "vampiros",
            "Vanilla" to "vanilla",
            "Virgenes" to "virgenes",
            "Western" to "western",
        ),
    )

object VerAniNinjaFilters {
    fun getFilterList() = AnimeFilterList(
        AnimeFilter.Header("Los filtros se ignoran si se usa el buscador"),
        TypeFilter(),
        GenreFilter(),
    )
}
