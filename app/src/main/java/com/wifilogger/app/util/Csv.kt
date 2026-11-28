package com.wifilogger.app.util

/** Utility CSV minimali (RFC 4180). */
object Csv {

    /** Divide una riga CSV rispettando i campi tra virgolette. */
    fun parseLine(line: String): List<String> {
        val out = mutableListOf<String>()
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                inQuotes && c == '"' && i + 1 < line.length && line[i + 1] == '"' -> {
                    sb.append('"')
                    i++
                }
                c == '"' -> inQuotes = !inQuotes
                c == ',' && !inQuotes -> {
                    out += sb.toString()
                    sb.setLength(0)
                }
                else -> sb.append(c)
            }
            i++
        }
        out += sb.toString()
        return out
    }

    /**
     * Prepara un valore testuale per il CSV. Neutralizza anche le "formule"
     * (=, +, @) che un foglio di calcolo eseguirebbe aprendo il file.
     */
    fun escapeText(value: String?): String {
        if (value == null) return ""
        var v = value
        if (v.isNotEmpty() && v[0] in FORMULA_CHARS) v = "'$v"
        val needsQuotes = v.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        return if (needsQuotes) "\"" + v.replace("\"", "\"\"") + "\"" else v
    }

    private val FORMULA_CHARS = charArrayOf('=', '+', '@', '\t')
}
