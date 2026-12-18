package com.finis.chessmod

enum class Side {
    WHITE,
    BLACK,
    UNKNOWN;

    fun opposite(): Side = when (this) {
        WHITE -> BLACK
        BLACK -> WHITE
        UNKNOWN -> UNKNOWN
    }
}

enum class HighlightStyle(val title: String) {
    ARROW("Стрелки"),
    SQUARES("Квадраты"),
    PULSE("Пульс"),
    CRYSTAL("Кристалл")
}

data class BoardPoint(
    val x: Float,
    val y: Float
)

data class ChessMove(
    val from: String,
    val to: String
) {
    val uci: String
        get() = from + to
}

object ChessLogic {

    private val squareRegex = Regex("[a-h][1-8]")

    private val moveRegex =
        Regex("move=([a-h][1-8])([a-h][1-8])")

    private val uciRegex =
        Regex("^([a-h][1-8])([a-h][1-8])([qrbn])?$")

    fun parseMove(text: String): ChessMove? {
        if (text.length > 16384) return null

        val match = moveRegex.find(text) ?: return null

        val from = match.groupValues[1]
        val to = match.groupValues[2]

        if (from == to) return null

        return ChessMove(from, to)
    }

    fun parseUci(text: String): ChessMove? {
        val match = uciRegex.matchEntire(text.trim()) ?: return null

        val from = match.groupValues[1]
        val to = match.groupValues[2]

        if (from == to) return null

        return ChessMove(from, to)
    }

    fun sideFromFen(fen: String): Side {
        if (fen.length !in 10..256) return Side.UNKNOWN

        val parts = fen.trim().split(Regex("\\s+"))

        if (parts.size != 6) return Side.UNKNOWN

        val ranks = parts[0].split('/')

        if (ranks.size != 8) return Side.UNKNOWN

        for (rank in ranks) {
            var count = 0

            for (symbol in rank) {
                count += when (symbol) {
                    in '1'..'8' -> symbol - '0'
                    in "prnbqkPRNBQK" -> 1
                    else -> return Side.UNKNOWN
                }

                if (count > 8) return Side.UNKNOWN
            }

            if (count != 8) return Side.UNKNOWN
        }

        if (parts[2] != "-" &&
            !Regex("K?Q?k?q?").matches(parts[2])
        ) {
            return Side.UNKNOWN
        }

        if (parts[3] != "-" &&
            !Regex("[a-h][36]").matches(parts[3])
        ) {
            return Side.UNKNOWN
        }

        val halfmove = parts[4].toIntOrNull()
            ?: return Side.UNKNOWN

        val fullmove = parts[5].toIntOrNull()
            ?: return Side.UNKNOWN

        if (halfmove < 0 || fullmove < 1) {
            return Side.UNKNOWN
        }

        return when (parts[1]) {
            "w" -> Side.WHITE
            "b" -> Side.BLACK
            else -> Side.UNKNOWN
        }
    }

    fun effectiveSide(
        side: Side,
        inverted: Boolean
    ): Side {
        return if (inverted) side.opposite() else side
    }

    fun isPlayerTurn(
        side: Side,
        playBlack: Boolean,
        inverted: Boolean
    ): Boolean {
        val actual = effectiveSide(side, inverted)

        if (actual == Side.UNKNOWN) return false

        val playerSide = if (playBlack) {
            Side.BLACK
        } else {
            Side.WHITE
        }

        return actual == playerSide
    }

    fun squareCenter(
        square: String,
        playBlack: Boolean
    ): BoardPoint? {
        if (!squareRegex.matches(square)) return null

        val file = square[0] - 'a'
        val rank = square[1] - '1'

        val column = if (playBlack) 7 - file else file
        val row = if (playBlack) rank else 7 - rank

        return BoardPoint(
            x = (column + 0.5f) / 8f,
            y = (row + 0.5f) / 8f
        )
    }
}
