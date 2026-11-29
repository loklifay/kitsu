package dev.loklifay.kitsu.data.playlist

/**
 * RFC 4180 reader: quoted fields may hold the delimiter, a line break, or a doubled quote
 * (`"Kino, Viktor Tsoi"` is one field).
 */
internal fun parseCsv(text: String, delimiter: Char): List<List<String>> = CsvScanner(delimiter).scan(text)

private class CsvScanner(private val delimiter: Char) {

    private val rows = mutableListOf<List<String>>()
    private var row = mutableListOf<String>()
    private val field = StringBuilder()
    private var quoted = false

    fun scan(text: String): List<List<String>> {
        var index = 0
        while (index < text.length) {
            index += consume(text, index)
        }
        if (field.isNotEmpty() || row.isNotEmpty()) endRow()
        return rows
    }

    /** Returns how many characters were taken: two for an escaped quote, one otherwise. */
    private fun consume(text: String, index: Int): Int {
        val char = text[index]
        if (quoted && char == '"' && text.getOrNull(index + 1) == '"') {
            field.append('"')
            return 2
        }
        when {
            char == '"' -> quoted = !quoted
            quoted -> field.append(char)
            char == delimiter -> endField()
            char == '\n' -> endRow()
            char == '\r' -> Unit
            else -> field.append(char)
        }
        return 1
    }

    private fun endField() {
        row.add(field.toString())
        field.setLength(0)
    }

    private fun endRow() {
        endField()
        if (row.size > 1 || row.first().isNotBlank()) rows.add(row)
        row = mutableListOf()
    }
}

/**
 * Excel writes semicolons where the comma is the decimal separator; some exporters use tabs.
 * The delimiter yielding the most fields on the header line wins.
 */
internal fun sniffDelimiter(headerLine: String): Char = listOf(',', ';', '\t').maxByOrNull { candidate ->
    parseCsv(headerLine, candidate).firstOrNull()?.size ?: 0
} ?: ','
