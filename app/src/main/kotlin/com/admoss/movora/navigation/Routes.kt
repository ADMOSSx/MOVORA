package com.admoss.movora.navigation

object Routes {
    const val ONBOARDING = "onboarding"
    const val HOME = "home"
    const val LIBRARY = "library"
    const val SHARE = "share"
    const val COLLECTIONS = "collections"
    const val SETTINGS = "settings"
    const val SEND = "send"
    const val RECEIVE = "receive"
    const val TRANSFER = "transfer"
    const val DIAGNOSTICS = "diagnostics"
    const val BENCHMARK = "benchmark"

    const val SERIES = "series/{id}"
    const val MOVIE = "movie/{id}"
    const val COLLECTION = "collection/{id}"
    const val PLAYER = "player/{id}"
    const val SHARE_SERIES = "share/series/{id}"
    const val SHARE_MOVIE = "share/movie/{id}"
    const val SHARE_COLLECTION = "share/collection/{id}"

    fun series(id: Long) = "series/$id"
    fun movie(id: Long) = "movie/$id"
    fun collection(id: Long) = "collection/$id"
    fun player(id: Long) = "player/$id"
    fun shareSeries(id: Long) = "share/series/$id"
    fun shareMovie(id: Long) = "share/movie/$id"
    fun shareCollection(id: Long) = "share/collection/$id"
}
