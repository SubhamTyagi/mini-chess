package io.github.subhamtyagi.mini.chess.positionocr

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp

/**
 * Lightweight Compose chessboard preview rendering the piece-placement field of any FEN string.
 */
@Composable
fun OcrChessboardPreview(
    fen: String,
    modifier: Modifier = Modifier,
    lightSquare: Color = Color(0xFFF0D9B5),
    darkSquare: Color = Color(0xFFB58863)
) {
    val grid = remember(fen) { parseBoardPlacement(fen) }

    Column(
        modifier = modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(6.dp))
            .border(1.dp, Color(0xFF3A3733), RoundedCornerShape(6.dp))
    ) {
        for (rank in 0 until 8) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                for (file in 0 until 8) {
                    val isLight = (rank + file) % 2 == 0
                    val piece = grid[rank * 8 + file]
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(if (isLight) lightSquare else darkSquare),
                        contentAlignment = Alignment.Center
                    ) {
                        val drawableRes = pieceDrawable(piece)
                        if (drawableRes != null) {
                            Image(
                                painter = painterResource(id = drawableRes),
                                contentDescription = piece.toString(),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(1.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun parseBoardPlacement(rawFen: String): CharArray {
    val board = CharArray(64) { ' ' }
    val placement = rawFen.trim().substringBefore(' ')
    val ranks = placement.split('/')
    for (r in 0 until minOf(8, ranks.size)) {
        var c = 0
        for (ch in ranks[r]) {
            if (c >= 8) break
            when {
                ch in '1'..'8' -> c += (ch - '0')
                ch in VALID_PIECE_CHARS -> {
                    board[r * 8 + c] = ch
                    c++
                }
            }
        }
    }
    return board
}

private val VALID_PIECE_CHARS = setOf(
    'P', 'N', 'B', 'R', 'Q', 'K',
    'p', 'n', 'b', 'r', 'q', 'k'
)

private fun pieceDrawable(piece: Char): Int? = when (piece) {
    'P' -> R.drawable.piece_wp
    'N' -> R.drawable.piece_wn
    'B' -> R.drawable.piece_wb
    'R' -> R.drawable.piece_wr
    'Q' -> R.drawable.piece_wq
    'K' -> R.drawable.piece_wk
    'p' -> R.drawable.piece_bp
    'n' -> R.drawable.piece_bn
    'b' -> R.drawable.piece_bb
    'r' -> R.drawable.piece_br
    'q' -> R.drawable.piece_bq
    'k' -> R.drawable.piece_bk
    else -> null
}
