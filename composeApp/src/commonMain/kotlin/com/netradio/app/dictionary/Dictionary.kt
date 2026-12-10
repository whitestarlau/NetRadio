package com.netradio.app.dictionary

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import netradio.composeapp.generated.resources.Res

/**
 * One dictionary hit, already shaped for the UI.
 *
 * [word] is what the listener tapped; [baseForm] is the headword it resolved to, which differs
 * whenever the tapped word was an inflection ("went" → go, "prices" → price).
 */
data class WordEntry(
    val word: String,
    val phonetic: String,
    val partOfSpeech: String?,
    val translation: String,
    val baseForm: String? = null,
    val formLabel: WordForm? = null,
)

/**
 * Offline English → Chinese lookups for tapped subtitle words.
 *
 * The two bundled tables (see `scripts/build-dict.py`) are sorted TSV, so a lookup is a binary
 * search straight over the raw UTF-8 bytes: no 58k-entry hash map is ever built and only ~4.5 MB
 * of heap is held while the popup feature is in use. The cost is that a lookup allocates a few
 * short strings while probing (16 comparisons), which is microseconds.
 *
 * [lookup] is suspend because the first tap has to read the resources; everything after that is
 * a blocking-but-tiny in-memory search.
 */
class Dictionary {

    private val mutex = Mutex()

    /** Guarded by [mutex]; both stay null until the first tap. */
    private var base: TsvTable? = null
    private var inflections: TsvTable? = null

    suspend fun lookup(token: String): WordEntry? {
        val word = normalize(token) ?: return null
        val (baseTable, inflTable) = tables() ?: return null
        return withContext(Dispatchers.Default) { resolve(baseTable, inflTable, word) }
    }

    /** Loads the tables on first use. Returns null when the bundled data cannot be read. */
    private suspend fun tables(): Pair<TsvTable, TsvTable>? {
        base?.let { loaded -> return inflections?.let { loaded to it } }
        return mutex.withLock {
            if (base == null) {
                withContext(Dispatchers.Default) {
                    // ~4.5 MB of bytes, split into line starts; no per-entry objects.
                    runCatching {
                        base = TsvTable(Res.readBytes(BASE_FILE))
                        inflections = TsvTable(Res.readBytes(INFL_FILE))
                    }.onFailure {
                        base = null
                        inflections = null
                    }
                }
            }
            val loaded = base
            val inflectionTable = inflections
            if (loaded != null && inflectionTable != null) loaded to inflectionTable else null
        }
    }

    private fun resolve(base: TsvTable, infl: TsvTable?, word: String): WordEntry? {
        // 1. The word is a headword itself: "running" has its own entry, so show it directly.
        base.find(word)?.let { return entryOf(base, it, word) }

        // 2. Possessive / contraction the tables may not carry: "people's" → people.
        if (word.endsWith("'s") && word.length > 3) {
            val stem = word.dropLast(2)
            base.find(stem)?.let { return entryOf(base, it, word, stem, WordForm.POSSESSIVE) }
        }

        // 3. Irregular inflection recorded by the data build: "went" → go past tense.
        infl?.find(word)?.let { line ->
            val lemma = infl.field(line, 1)
            if (lemma.isEmpty()) return@let
            base.find(lemma)?.let { row ->
                return entryOf(base, row, word, lemma, FORM_LABELS[infl.field(line, 2)] ?: WordForm.INFLECTION)
            }
        }

        // 4. Regular inflection the dump never listed: "prices", "sounding".
        for ((stem, label) in stemCandidates(word)) {
            base.find(stem)?.let { return entryOf(base, it, word, stem, label) }
        }
        return null
    }

    private fun entryOf(
        table: TsvTable,
        line: Int,
        tapped: String,
        baseForm: String? = null,
        formLabel: WordForm? = null,
    ): WordEntry {
        val translation = table.field(line, 2)
        val (partOfSpeech, remainder) = splitPartOfSpeech(translation)
        return WordEntry(
            word = tapped,
            phonetic = table.field(line, 1),
            partOfSpeech = partOfSpeech,
            translation = remainder.ifEmpty { translation },
            baseForm = baseForm?.takeIf { it != tapped },
            formLabel = formLabel,
        )
    }

    private companion object {
        const val BASE_FILE = "files/dict.base.tsv"
        const val INFL_FILE = "files/dict.infl.tsv"

        /** ECDICT's `exchange` type letters → the grammatical form shown in the popup. */
        val FORM_LABELS = mapOf(
            "p" to WordForm.PAST,
            "d" to WordForm.PAST_PARTICIPLE,
            "i" to WordForm.PRESENT_PARTICIPLE,
            "3" to WordForm.THIRD_PERSON_SINGULAR,
            "r" to WordForm.COMPARATIVE,
            "t" to WordForm.SUPERLATIVE,
            "s" to WordForm.PLURAL,
        )

        /**
         * Part-of-speech abbreviations the data puts at the front of a Chinese gloss
         * ("vt. 假定, 承担"). Longest first so "adv." is not eaten by "ad.".
         */
        val POS_PREFIXES = listOf(
            "interj.", "abbr.", "addr.", "adj.", "adv.", "aret.", "aux.", "conj.", "num.",
            "phr.", "pref.", "prep.", "pron.", "suf.", "verb.", "vi.", "vt.", "ad.", "a.",
            "n.", "v.", "pl.", "int.",
        )

        fun splitPartOfSpeech(translation: String): Pair<String?, String> {
            val prefix = POS_PREFIXES.firstOrNull { translation.startsWith(it) } ?: return null to translation
            val rest = translation.substring(prefix.length).trimStart(' ', ',', '，', ';')
            return prefix to rest
        }

        /** Case-folds and strips the quotes/punctuation an ASR decoder can leave on a token. */
        fun normalize(token: String): String? {
            val folded = buildString(token.length) {
                for (raw in token) {
                    val c = when (raw) {
                        '\u2018', '\u2019', '\u02bc', '`' -> '\''
                        else -> raw
                    }
                    if (c in 'A'..'Z') append(c + 32) else append(c)
                }
            }
            val trimmed = folded.trim { !it.isAsciiWordChar() }
            if (trimmed.isEmpty() || trimmed.length > 40) return null
            if (!trimmed.all { it.isAsciiWordChar() }) return null
            if (trimmed.none { it in 'a'..'z' }) return null
            return trimmed
        }

        fun Char.isAsciiWordChar(): Boolean =
            this in 'a'..'z' || this in 'A'..'Z' || this == '\'' || this == '-'

        /**
         * Cheap suffix guesses for regular forms, each paired with the label to show.
         * Only reached when the word is in neither table, so a wrong guess can only ever turn
         * a miss into a near-miss ("skills" → skill / 复数).
         */
        fun stemCandidates(word: String): List<Pair<String, WordForm>> {
            val out = ArrayList<Pair<String, WordForm>>(8)
            fun add(candidate: String, form: WordForm) {
                if (candidate.length >= 2 && candidate != word) out.add(candidate to form)
            }
            fun undouble(stem: String): String {
                val last = stem.length - 1
                return if (stem.length > 3 && stem[last] == stem[last - 1]) stem.dropLast(1) else ""
            }
            if (word.endsWith("ies") && word.length > 4) add(word.dropLast(3) + "y", WordForm.PLURAL)
            if (word.endsWith("es") && word.length > 3) add(word.dropLast(2), WordForm.PLURAL)
            if (word.endsWith("s") && !word.endsWith("ss") && word.length > 3) add(word.dropLast(1), WordForm.PLURAL)
            if (word.endsWith("ing") && word.length > 5) {
                val stem = word.dropLast(3)
                add(stem, WordForm.PRESENT_PARTICIPLE)
                add(stem + "e", WordForm.PRESENT_PARTICIPLE)
                add(undouble(stem), WordForm.PRESENT_PARTICIPLE)
            }
            if (word.endsWith("ied") && word.length > 4) add(word.dropLast(3) + "y", WordForm.PAST)
            if (word.endsWith("ed") && word.length > 4) {
                val stem = word.dropLast(2)
                add(stem, WordForm.PAST)
                add(stem + "e", WordForm.PAST)
                add(undouble(stem), WordForm.PAST)
            }
            if (word.endsWith("ier") && word.length > 4) add(word.dropLast(3) + "y", WordForm.COMPARATIVE)
            if (word.endsWith("er") && word.length > 4) add(word.dropLast(2), WordForm.COMPARATIVE)
            if (word.endsWith("iest") && word.length > 5) add(word.dropLast(4) + "y", WordForm.SUPERLATIVE)
            if (word.endsWith("est") && word.length > 5) add(word.dropLast(3), WordForm.SUPERLATIVE)
            return out
        }
    }
}

/**
 * Read-only view over one sorted TSV file.
 *
 * The file is never parsed into objects: only the byte offset of every line is recorded, so
 * memory is the file itself (~4.5 MB for both tables) plus 4 bytes per line for the index.
 */
private class TsvTable(private val bytes: ByteArray) {

    private val lineStarts: IntArray

    init {
        var newlines = 0
        for (byte in bytes) if (byte == NEWLINE) newlines++
        val endsWithNewline = bytes.isNotEmpty() && bytes[bytes.size - 1] == NEWLINE
        lineStarts = IntArray(if (endsWithNewline) newlines else newlines + 1)
        var index = 0
        var start = 0
        for (i in bytes.indices) {
            if (bytes[i] == NEWLINE) {
                lineStarts[index++] = start
                start = i + 1
            }
        }
        if (!endsWithNewline && start < bytes.size) lineStarts[index] = start
    }

    /**
     * Index of the line whose first field equals [query], or null. Nullable on purpose: with a
     * sentinel like -1, an `?.let` at the call site would happily pass the miss downstream.
     * [query] must be lowercase ASCII.
     */
    fun find(query: String): Int? {
        var low = 0
        var high = lineStarts.size - 1
        while (low <= high) {
            val mid = (low + high) ushr 1
            val comparison = compareKey(mid, query)
            when {
                comparison == 0 -> return mid
                comparison < 0 -> low = mid + 1
                else -> high = mid - 1
            }
        }
        return null
    }

    fun field(line: Int, column: Int): String {
        if (line !in lineStarts.indices) return ""
        var cursor = lineStarts[line]
        var current = 0
        var fieldStart = cursor
        while (cursor < bytes.size && bytes[cursor] != NEWLINE) {
            if (bytes[cursor] == TAB) {
                if (current == column) return decode(fieldStart, cursor)
                current++
                fieldStart = cursor + 1
            }
            cursor++
        }
        return if (current == column) decode(fieldStart, cursor) else ""
    }

    private fun decode(from: Int, to: Int): String =
        if (to <= from) "" else bytes.decodeToString(from, to)

    private fun compareKey(line: Int, query: String): Int {
        var cursor = lineStarts[line]
        var queryIndex = 0
        while (cursor < bytes.size && bytes[cursor] != TAB && bytes[cursor] != NEWLINE) {
            if (queryIndex >= query.length) return 1 // key is longer: key > query
            val keyChar = bytes[cursor].toInt()
            val queryChar = query[queryIndex].code
            if (keyChar != queryChar) return if (keyChar < queryChar) -1 else 1
            cursor++
            queryIndex++
        }
        return if (queryIndex == query.length) 0 else -1
    }

    private companion object {
        val NEWLINE: Byte = '\n'.code.toByte()
        val TAB: Byte = '\t'.code.toByte()
    }
}
