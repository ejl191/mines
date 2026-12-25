package io.github.ejl191.mines

import kotlin.random.Random

enum class Suit { CLUBS, DIAMONDS, HEARTS, SPADES; val red get() = this == DIAMONDS || this == HEARTS }

/** A playing card and which way up it lies, in one number. [copy] tells the same card of different decks apart. */
@JvmInline
value class Card(val code: Int) {
    constructor(suit: Suit, rank: Int, copy: Int = 0) : this(copy * 128 + suit.ordinal * 13 + rank - 1)

    val suit get() = Suit.entries[(code and 63) / 13]
    /** 1 is the ace, 11 to 13 the jack, queen and king. */
    val rank get() = (code and 63) % 13 + 1
    val red get() = suit.red
    val up get() = code and UP != 0
    /** The same whichever way up the card is. */
    val id get() = code and UP.inv()
    val faceUp get() = Card(code or UP)
    val faceDown get() = Card(id)

    val rankName get() = when (rank) { 1 -> "A"; 11 -> "J"; 12 -> "Q"; 13 -> "K"; else -> "$rank" }
    val spoken get() = when (rank) { 1 -> "Ace"; 11 -> "Jack"; 12 -> "Queen"; 13 -> "King"; else -> "$rank" } + " of " + suit.name.lowercase()
    override fun toString() = rankName + suit.name[0]

    companion object {
        private const val UP = 64
        fun deck(copy: Int = 0) = Suit.entries.flatMap { s -> (1..13).map { Card(s, it, copy) } }
    }
}

/** Piles of cards as text, for keeping a game between visits. */
object Piles {
    fun write(piles: List<List<Card>>) = piles.joinToString("/") { p -> p.joinToString(".") { "${it.code}" } }
    fun read(s: String): List<MutableList<Card>> =
        s.split('/').map { p -> if (p.isEmpty()) mutableListOf() else p.split('.').mapTo(mutableListOf()) { Card(it.toInt()) } }
}

internal fun <T> MutableList<T>.takeLastOff(n: Int): List<T> = takeLast(n).also { repeat(n) { removeAt(lastIndex) } }
internal fun shuffled(cards: List<Card>, random: Random) = cards.shuffled(random).toMutableList()
