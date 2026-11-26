package de.lennart.embyfuse.ui

class Lang(val code: String, val name: String, val aliases: Set<String>)

val languages = listOf(
    Lang("de", "Deutsch", setOf("de", "ger", "deu")),
    Lang("en", "Englisch", setOf("en", "eng")),
    Lang("ja", "Japanisch", setOf("ja", "jpn")),
    Lang("fr", "Französisch", setOf("fr", "fra", "fre")),
    Lang("es", "Spanisch", setOf("es", "spa")),
    Lang("it", "Italienisch", setOf("it", "ita")),
    Lang("ko", "Koreanisch", setOf("ko", "kor")),
    Lang("pt", "Portugiesisch", setOf("pt", "por")),
    Lang("ru", "Russisch", setOf("ru", "rus")),
    Lang("tr", "Türkisch", setOf("tr", "tur")),
    Lang("nl", "Niederländisch", setOf("nl", "nld", "dut")),
    Lang("pl", "Polnisch", setOf("pl", "pol")),
    Lang("zh", "Chinesisch", setOf("zh", "zho", "chi")),
)

fun languageMatches(streamLanguage: String?, code: String): Boolean {
    if (streamLanguage.isNullOrBlank() || code.isEmpty()) return false
    val aliases = languages.firstOrNull { it.code == code }?.aliases ?: setOf(code)
    return streamLanguage.lowercase().substringBefore('-') in aliases
}
