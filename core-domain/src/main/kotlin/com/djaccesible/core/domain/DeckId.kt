package com.djaccesible.core.domain

/** Identificador de deck. [index] es el índice que usa el motor C++ (0 = A, 1 = B). */
enum class DeckId(val index: Int) {
    A(0),
    B(1);

    val other: DeckId get() = if (this == A) B else A

    companion object {
        fun fromIndex(index: Int): DeckId = entries.first { it.index == index }
    }
}
