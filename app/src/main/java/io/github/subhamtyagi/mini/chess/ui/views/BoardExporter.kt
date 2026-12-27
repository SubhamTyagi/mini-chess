package io.github.subhamtyagi.mini.chess.ui.views

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import io.github.subhamtyagi.mini.chess.chess.BoardArrow
import io.github.subhamtyagi.mini.chess.chess.BoardCircle
import io.github.subhamtyagi.mini.chess.chess.BoardTheme
import io.github.subhamtyagi.mini.chess.chess.ChessPosition
import io.github.subhamtyagi.mini.chess.chess.Move
import io.github.subhamtyagi.mini.chess.chess.Square
import java.io.File
import java.io.FileOutputStream
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

internal object BoardExporter {
    private const val BOARD_IMAGE_SIZE_PX = 1024
    private const val SHARED_BOARD_DIR = "shared_boards"
    private const val SHARED_BOARD_FILENAME = "chess_board.png"

    fun renderBoardBitmap(
        context: Context,
        position: ChessPosition,
        boardTheme: BoardTheme,
        isFlipped: Boolean,
        lastMove: Move?,
        highlightLastMove: Boolean,
        checkSquare: Square?,
        showCoordinates: Boolean,
        arrows: List<BoardArrow>,
        circles: List<BoardCircle>,
        engineArrow: BoardArrow?,
        sizePx: Int = BOARD_IMAGE_SIZE_PX
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val cellSize = sizePx / 8f
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

        drawSquares(canvas, cellSize, boardTheme, isFlipped, lastMove, highlightLastMove, checkSquare, fillPaint)
        if (showCoordinates) {
            drawCoordinates(canvas, sizePx.toFloat(), cellSize, boardTheme, isFlipped)
        }
        drawPieces(context, canvas, cellSize, position, isFlipped)
        drawAnnotations(canvas, cellSize, isFlipped, engineArrow, arrows, circles, fillPaint, strokePaint)
        return bitmap
    }

    private fun drawSquares(
        canvas: Canvas,
        cellSize: Float,
        boardTheme: BoardTheme,
        isFlipped: Boolean,
        lastMove: Move?,
        highlightLastMove: Boolean,
        checkSquare: Square?,
        paint: Paint
    ) {
        val lightColor = boardTheme.lightSquare.toArgb()
        val darkColor = boardTheme.darkSquare.toArgb()
        val lastLightColor = boardTheme.lastMoveLight.toArgb()
        val lastDarkColor = boardTheme.lastMoveDark.toArgb()

        for (row in 0..7) {
            for (col in 0..7) {
                val file = if (isFlipped) 7 - col else col
                val rank = if (isFlipped) row else 7 - row
                val square = Square.of(file, rank)
                val isLast = highlightLastMove && lastMove != null &&
                    (square == lastMove.from || square == lastMove.to)
                paint.shader = null
                paint.color = when {
                    isLast -> if (square.isLight) lastLightColor else lastDarkColor
                    square.isLight -> lightColor
                    else -> darkColor
                }
                val left = col * cellSize
                val top = row * cellSize
                canvas.drawRect(left, top, left + cellSize, top + cellSize, paint)

                if (square == checkSquare) {
                    val cx = left + cellSize / 2f
                    val cy = top + cellSize / 2f
                    paint.shader = RadialGradient(
                        cx, cy, cellSize * 0.65f,
                        intArrayOf(0xE6EB0000.toInt(), 0x73EB0000, Color.TRANSPARENT),
                        floatArrayOf(0f, 0.55f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawRect(left, top, left + cellSize, top + cellSize, paint)
                    paint.shader = null
                }
            }
        }
    }

    private fun drawCoordinates(
        canvas: Canvas,
        boardSize: Float,
        cellSize: Float,
        boardTheme: BoardTheme,
        isFlipped: Boolean
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.DEFAULT_BOLD
            textSize = (cellSize * 0.23f).coerceIn(10f, 36f)
        }
        val pad = (cellSize * 0.06f).coerceAtLeast(2f)
        val fm = paint.fontMetrics
        val lightColor = boardTheme.lightSquare.toArgb()
        val darkColor = boardTheme.darkSquare.toArgb()

        for (i in 0..7) {
            paint.textAlign = Paint.Align.LEFT
            paint.color = if (i % 2 == 0) darkColor else lightColor
            val rankLabel = if (isFlipped) (i + 1).toString() else (8 - i).toString()
            canvas.drawText(rankLabel, pad, i * cellSize + pad - fm.ascent, paint)

            paint.textAlign = Paint.Align.RIGHT
            paint.color = if (i % 2 == 1) darkColor else lightColor
            val fileLabel = if (isFlipped) ('h' - i).toString() else ('a' + i).toString()
            canvas.drawText(fileLabel, (i + 1) * cellSize - pad, boardSize - pad - fm.descent, paint)
        }
    }

    private fun drawPieces(
        context: Context,
        canvas: Canvas,
        cellSize: Float,
        position: ChessPosition,
        isFlipped: Boolean
    ) {
        for (i in 0 until 64) {
            val square = Square(i)
            val piece = position[square] ?: continue
            val drawable = ContextCompat.getDrawable(context, pieceDrawableRes(piece)) ?: continue
            val col = if (isFlipped) 7 - square.file else square.file
            val row = if (isFlipped) square.rank else 7 - square.rank
            val left = (col * cellSize).toInt()
            val top = (row * cellSize).toInt()
            val right = ((col + 1) * cellSize).toInt()
            val bottom = ((row + 1) * cellSize).toInt()
            drawable.setBounds(left, top, right, bottom)
            drawable.draw(canvas)
        }
    }

    private fun drawAnnotations(
        canvas: Canvas,
        cellSize: Float,
        isFlipped: Boolean,
        engineArrow: BoardArrow?,
        arrows: List<BoardArrow>,
        circles: List<BoardCircle>,
        fillPaint: Paint,
        strokePaint: Paint
    ) {
        fun centerX(sq: Square): Float = ((if (isFlipped) 7 - sq.file else sq.file) + 0.5f) * cellSize
        fun centerY(sq: Square): Float = ((if (isFlipped) sq.rank else 7 - sq.rank) + 0.5f) * cellSize

        if (engineArrow != null) {
            drawArrow(
                canvas,
                centerX(engineArrow.from), centerY(engineArrow.from),
                centerX(engineArrow.to), centerY(engineArrow.to),
                cellSize, engineArrow.color.argb.toInt(), null, fillPaint, strokePaint
            )
        }
        strokePaint.strokeWidth = cellSize * 0.085f
        for (circle in circles) {
            strokePaint.color = circle.color.argb.toInt()
            canvas.drawCircle(centerX(circle.square), centerY(circle.square), cellSize * 0.44f, strokePaint)
        }
        for (arrow in arrows) {
            drawArrow(
                canvas,
                centerX(arrow.from), centerY(arrow.from),
                centerX(arrow.to), centerY(arrow.to),
                cellSize, arrow.color.argb.toInt(), arrow.number, fillPaint, strokePaint
            )
        }
    }

    private fun drawArrow(
        canvas: Canvas,
        fromX: Float,
        fromY: Float,
        toX: Float,
        toY: Float,
        cellSize: Float,
        colorArgb: Int,
        number: Int?,
        fillPaint: Paint,
        strokePaint: Paint
    ) {
        val dx = toX - fromX
        val dy = toY - fromY
        if (hypot(dx.toDouble(), dy.toDouble()) < cellSize * 0.25) return

        val angle = atan2(dy, dx)
        val cosA = cos(angle)
        val sinA = sin(angle)
        val perpX = -sinA
        val perpY = cosA

        val sx = fromX + cosA * (cellSize * 0.20f)
        val sy = fromY + sinA * (cellSize * 0.20f)
        val tipX = toX - cosA * (cellSize * 0.08f)
        val tipY = toY - sinA * (cellSize * 0.08f)
        val baseX = tipX - cosA * (cellSize * 0.36f)
        val baseY = tipY - sinA * (cellSize * 0.36f)
        val shaftHalf = cellSize * 0.08f
        val headHalf = cellSize * 0.21f

        val path = Path().apply {
            moveTo(sx + perpX * shaftHalf, sy + perpY * shaftHalf)
            lineTo(baseX + perpX * shaftHalf, baseY + perpY * shaftHalf)
            lineTo(baseX + perpX * headHalf, baseY + perpY * headHalf)
            lineTo(tipX, tipY)
            lineTo(baseX - perpX * headHalf, baseY - perpY * headHalf)
            lineTo(baseX - perpX * shaftHalf, baseY - perpY * shaftHalf)
            lineTo(sx - perpX * shaftHalf, sy - perpY * shaftHalf)
            close()
        }
        fillPaint.shader = null
        fillPaint.color = colorArgb
        canvas.drawPath(path, fillPaint)

        if (number != null) {
            val bx = sx + (baseX - sx) * 0.45f
            val by = sy + (baseY - sy) * 0.45f
            val radius = cellSize * 0.165f
            fillPaint.color = colorArgb
            canvas.drawCircle(bx, by, radius, fillPaint)
            strokePaint.color = Color.WHITE
            strokePaint.strokeWidth = (cellSize * 0.028f).coerceAtLeast(1.5f)
            canvas.drawCircle(bx, by, radius, strokePaint)

            val label = number.toString()
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textAlign = Paint.Align.CENTER
                typeface = Typeface.DEFAULT_BOLD
                textSize = if (label.length >= 2) cellSize * 0.19f else cellSize * 0.23f
            }
            val fm = textPaint.fontMetrics
            canvas.drawText(label, bx, by - (fm.ascent + fm.descent) / 2f, textPaint)
        }
    }

    fun shareText(context: Context, title: String, text: String): Result<Unit> = runCatching {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(sendIntent, title).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun shareBoardImage(context: Context, bitmap: Bitmap): Result<Unit> = runCatching {
        val dir = File(context.cacheDir, SHARED_BOARD_DIR).apply { mkdirs() }
        val file = File(dir, SHARED_BOARD_FILENAME)
        FileOutputStream(file).use { out ->
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) { "PNG compression failed" }
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(sendIntent, "Share board image").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun saveBoardImageToGallery(context: Context, bitmap: Bitmap): Result<Uri> = runCatching {
        val fileName = "mini_chess_${System.currentTimeMillis()}.png"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/ChessAnalysisMini")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("Could not create MediaStore entry")
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) { "PNG compression failed" }
                } ?: error("Could not open output stream")
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                uri
            } catch (e: Throwable) {
                resolver.delete(uri, null, null)
                throw e
            }
        } else {
            val dir = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.filesDir
            val outFile = File(dir, fileName)
            FileOutputStream(outFile).use { out ->
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) { "PNG compression failed" }
            }
            Uri.fromFile(outFile)
        }
    }
}
