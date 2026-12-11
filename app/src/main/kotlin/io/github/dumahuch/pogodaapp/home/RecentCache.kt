package io.github.dumahuch.pogodaapp.home

/**
 * Небольшой кэш последних значений: при переполнении выбрасывается то, к чему дольше всего не обращались.
 * Потокобезопасен (все вызовы под одним замком); значение считается под замком, поэтому [compute] должен быть быстрым.
 */
internal class RecentCache<K : Any, V : Any>(private val limit: Int) {

    init {
        require(limit > 0) { "limit must be positive" }
    }

    private val kept = object : LinkedHashMap<K, V>(limit, LOAD_FACTOR, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean = size > limit
    }

    /** Значение по ключу [key]; если его нет, считает [compute] и запоминает. */
    @Synchronized
    fun getOrPut(key: K, compute: () -> V): V = kept[key] ?: compute().also { kept[key] = it }

    /** Сколько значений сейчас хранится. */
    @get:Synchronized
    val size: Int get() = kept.size

    private companion object {
        const val LOAD_FACTOR = 0.75f
    }
}
