package com.deathscoffer.szozsak.game

import java.text.Normalizer

/**
 * The row being typed is a list of tiles. A tile holds one Hungarian letter, or a doubled multi-letter
 * letter (sz, sz written "ssz") that counts as two letters. Keys add single tiles, so "s" then "z" is
 * two tiles. Space looks only at the last two tiles: two letters that spell one letter merge (s, z
 * becomes sz), and two equal multi-letter tiles become a doubled tile (sz, sz becomes ssz). A key that
 * would overflow the row first merges the leftmost pair that spells one letter, and failing that, the
 * last tile and the new key.
 */
data class Tile(val letter: String, val double: Boolean = false)

typealias Row = List<Tile>

val MULTI_LETTERS: Set<String> = setOf("cs", "dz", "dzs", "gy", "ly", "ny", "sz", "ty", "zs")
val SINGLE_LETTERS: Set<String> = "a á b c d e é f g h i í j k l m n o ó ö ő p q r s t u ú ü ű v w x y z".split(" ").toSet()
private val LOOKALIKES = mapOf("õ" to "ő", "ô" to "ő", "ũ" to "ű", "û" to "ű")

/** The letter a typed character stands for, or null for anything that is not a Hungarian letter. */
fun letterFromKey(key: String): String? {
    val lower = Normalizer.normalize(key.lowercase(), Normalizer.Form.NFC)
    val letter = LOOKALIKES[lower] ?: lower
    return if (letter in SINGLE_LETTERS) letter else null
}

/** What a key does to the row being typed. */
sealed interface Key {
    data class Letter(val letter: String) : Key
    data object Collapse : Key
    data object Backspace : Key
    data object Enter : Key
}

/** The keys in text the phone's keyboard committed: letters, space to collapse, a new line to send. The rest is dropped. */
fun keysOf(text: CharSequence): List<Key> = Normalizer.normalize(text, Normalizer.Form.NFC).mapNotNull { char ->
    when (char) {
        ' ' -> Key.Collapse
        '\n' -> Key.Enter
        else -> letterFromKey(char.toString())?.let(Key::Letter)
    }
}

/**
 * The keys that turn a keyboard's composing text from `previous` into `next`: a backspace for each letter that
 * is no longer there, then the keys of what was added. Keyboards that compose a word before committing it
 * send the whole word again on every key.
 */
fun composingKeys(previous: CharSequence, next: CharSequence): List<Key> {
    val before = Normalizer.normalize(previous, Normalizer.Form.NFC)
    val after = Normalizer.normalize(next, Normalizer.Form.NFC)
    val common = before.commonPrefixWith(after).length
    val removed = keysOf(before.substring(common)).count { it is Key.Letter }
    return List(removed) { Key.Backspace } + keysOf(after.substring(common))
}

/** The row's letters, a doubled tile counting as two. */
fun lettersOf(row: Row): List<String> = row.flatMap { if (it.double) listOf(it.letter, it.letter) else listOf(it.letter) }

fun letterCount(row: Row): Int = row.sumOf { if (it.double) 2 else 1 }

/** Joins the tiles at index and index + 1 when together they spell one letter: s, z gives sz. */
private fun joinAt(row: Row, index: Int): Row? {
    val first = row.getOrNull(index) ?: return null
    val second = row.getOrNull(index + 1) ?: return null
    if (first.double || second.double) return null
    val joined = first.letter + second.letter
    if (joined !in MULTI_LETTERS) return null
    return row.subList(0, index) + Tile(joined) + row.subList(index + 2, row.size)
}

/** Space: joins the last two tiles into one letter, or two equal multi-letter tiles into a doubled tile. */
fun collapseLast(row: Row): Row {
    joinAt(row, row.size - 2)?.let { return it }
    val first = row.getOrNull(row.size - 2)
    val second = row.getOrNull(row.size - 1)
    if (first != null && second != null && !first.double && !second.double && first.letter == second.letter && first.letter.length > 1) {
        return row.dropLast(2) + Tile(first.letter, double = true)
    }
    return row
}

/** Adds a letter, joining a pair to make room when the row is full. Null when there is no room. */
fun typeLetter(row: Row, letter: String, length: Int): Row? {
    if (letterCount(row) < length) return row + Tile(letter)
    for (index in 0 until row.size - 1) {
        joinAt(row, index)?.let { return it + Tile(letter) }
    }
    return joinAt(row + Tile(letter), row.size - 1)
}

/** Removes the last letter. A doubled tile loses one of its two letters. */
fun backspace(row: Row): Row {
    val last = row.lastOrNull() ?: return emptyList()
    return if (last.double) row.dropLast(1) + Tile(last.letter) else row.dropLast(1)
}
