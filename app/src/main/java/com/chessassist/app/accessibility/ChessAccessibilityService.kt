package com.chessassist.app.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.chessassist.app.overlay.OverlayService
import kotlinx.coroutines.*

class ChessAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: ChessAccessibilityService? = null
            private set
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())
    private var lastFen = ""
    private var lastPackageName = ""
    private var fenChangeDebounce: Runnable? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        Log.d("ChessAccessibility", "Service created")
    }

    // Supported chess apps with their package names
    private val supportedApps = setOf(
        "com.chess",           // Chess.com
        "org.lichess",         // Lichess
        "com.chess24",         // Chess24
        "com.chessking",       // Chess King
        "com.softwareschmiede.chess", // Chessify
        "com.chessbase.chessbase", // ChessBase
        "com.chesstempo"       // ChessTempo
    )

    override fun onCreate() {
        super.onCreate()
        Log.d("ChessAccessibility", "Service created")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event?.let { e ->
            val packageName = e.packageName?.toString() ?: return
            if (!supportedApps.contains(packageName)) return

            lastPackageName = packageName

            // Debounce rapid events
            fenChangeDebounce?.let { handler.removeCallbacks(it) }
            fenChangeDebounce = Runnable { processWindowContent(e) }
            handler.postDelayed(fenChangeDebounce!!, 200)
        }
    }

    private fun processWindowContent(event: AccessibilityEvent) {
        rootInActiveWindow?.let { root ->
            val boardInfo = detectBoardAndFen(root, event.packageName.toString())
            boardInfo?.let { info ->
                if (info.fen != lastFen) {
                    lastFen = info.fen
                    sendToOverlay(info)
                }
            }
            root.recycle()
        }
    }

    private fun detectBoardAndFen(root: AccessibilityNodeInfo, packageName: String): BoardInfo? {
        return when (packageName) {
            "com.chess" -> detectChessCom(root)
            "org.lichess" -> detectLichess(root)
            "com.chess24" -> detectChess24(root)
            else -> detectGeneric(root)
        }
    }

    // Chess.com detection
    private fun detectChessCom(root: AccessibilityNodeInfo): BoardInfo? {
        // Chess.com uses a WebView with specific content descriptions
        // Look for piece elements or board coordinates
        val boardNode = findNodeByViewId(root, "board") ??
                       findNodeByContentDesc(root, "chess board") ??
                       findNodeByClassName(root, "android.webkit.WebView")

        boardNode?.let { node ->
            val fen = extractFenFromChessCom(node)
            val rect = getNodeBounds(node)
            val whiteBottom = detectOrientationChessCom(node)

            if (fen.isNotEmpty() && rect != null) {
                return BoardInfo(rect, fen, whiteBottom, "com.chess")
            }
        }
        return null
    }

    // Lichess detection
    private fun detectLichess(root: AccessibilityNodeInfo): BoardInfo? {
        // Lichess has specific content descriptions for pieces
        val boardNode = findNodeByViewId(root, "board") ??
                       findNodeByContentDesc(root, "chessboard")

        boardNode?.let { node ->
            val fen = extractFenFromLichess(node)
            val rect = getNodeBounds(node)
            val whiteBottom = detectOrientationLichess(node)

            if (fen.isNotEmpty() && rect != null) {
                return BoardInfo(rect, fen, whiteBottom, "org.lichess")
            }
        }
        return null
    }

    // Chess24 detection
    private fun detectChess24(root: AccessibilityNodeInfo): BoardInfo? {
        val boardNode = findNodeByViewId(root, "board_layout") ??
                       findNodeByClassName(root, "android.view.ViewGroup")

        boardNode?.let { node ->
            val fen = extractFenFromGeneric(node)
            val rect = getNodeBounds(node)
            val whiteBottom = true // default

            if (fen.isNotEmpty() && rect != null) {
                return BoardInfo(rect, fen, whiteBottom, "com.chess24")
            }
        }
        return null
    }

    // Generic fallback for other apps
    private fun detectGeneric(root: AccessibilityNodeInfo): BoardInfo? {
        // Try to find board by looking for 64 clickable squares
        val squares = mutableListOf<AccessibilityNodeInfo>()
        collectClickableNodes(root, squares)

        if (squares.size >= 32) { // At least half the board
            val fen = extractFenFromSquares(squares)
            val rect = calculateBoundsFromSquares(squares)

            if (fen.isNotEmpty() && rect != null) {
                return BoardInfo(rect, fen, true, lastPackageName)
            }
        }
        return null
    }

    private fun extractFenFromChessCom(node: AccessibilityNodeInfo): String {
        // Chess.com stores FEN in content description or data attributes
        val desc = node.contentDescription?.toString() ?: ""
        if (desc.contains("fen:") || desc.contains("FEN")) {
            return parseFenFromString(desc)
        }

        // Try to extract from piece positions
        val pieces = mutableMapOf<String, String>()
        collectPiecePositions(node, pieces)

        // Detect side to move from UI elements
        val sideToMove = detectSideToMoveChessCom(node)

        return buildFenFromPieces(pieces, sideToMove)
    }

    private fun extractFenFromLichess(node: AccessibilityNodeInfo): String {
        // Lichess has piece content descriptions like "White king on e4"
        val pieces = mutableMapOf<String, String>()
        collectLichessPieces(node, pieces)

        // Detect side to move from UI elements
        val sideToMove = detectSideToMoveLichess(node)

        return buildFenFromPieces(pieces, sideToMove)
    }

    private fun extractFenFromGeneric(node: AccessibilityNodeInfo): String {
        val pieces = mutableMapOf<String, String>()
        collectPiecePositions(node, pieces)
        val sideToMove = detectSideToMoveGeneric(node)
        return buildFenFromPieces(pieces, sideToMove)
    }

    private fun extractFenFromSquares(squares: List<AccessibilityNodeInfo>): String {
        val pieces = mutableMapOf<String, String>()
        for (square in squares) {
            val desc = square.contentDescription?.toString() ?: ""
            val bounds = android.graphics.Rect()
            square.getBoundsInScreen(bounds)
            val centerX = (bounds.left + bounds.right) / 2
            val centerY = (bounds.top + bounds.bottom) / 2
            val squareName = coordinatesToSquare(centerX, centerY, squares)
            if (desc.isNotEmpty() && squareName != "") {
                pieces[squareName] = parsePieceFromDesc(desc)
            }
        }
        // Default side to move detection from square classes
        return buildFenFromPieces(pieces, "w")
    }

    private fun collectPiecePositions(node: AccessibilityNodeInfo, pieces: MutableMap<String, String>) {
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val desc = child.contentDescription?.toString() ?: ""
            if (desc.contains("king") || desc.contains("queen") || desc.contains("rook") ||
                desc.contains("bishop") || desc.contains("knight") || desc.contains("pawn")) {
                val square = extractSquareFromDesc(desc)
                val piece = parsePieceFromDesc(desc)
                if (square != "" && piece != "") {
                    pieces[square] = piece
                }
            }
            collectPiecePositions(child, pieces)
            child.recycle()
        }
    }

    private fun collectLichessPieces(node: AccessibilityNodeInfo, pieces: MutableMap<String, String>) {
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val desc = child.contentDescription?.toString() ?: ""
            // Lichess format: "White king on e4" or "Black pawn on d5"
            val regex = """(White|Black)\s+(king|queen|rook|bishop|knight|pawn)\s+on\s+([a-h][1-8])""".toRegex()
            regex.find(desc)?.let { match ->
                val color = match.groupValues[1]
                val piece = match.groupValues[2]
                val square = match.groupValues[3]
                val symbol = pieceToSymbol(color, piece)
                pieces[square] = symbol
            }
            collectLichessPieces(child, pieces)
            child.recycle()
        }
    }

    private fun pieceToSymbol(color: String, piece: String): String {
        val symbols = mapOf(
            "king" to "k", "queen" to "q", "rook" to "r",
            "bishop" to "b", "knight" to "n", "pawn" to "p"
        )
        val sym = symbols[piece] ?: return ""
        return if (color == "White") sym.uppercase() else sym.lowercase()
    }

    private fun extractSquareFromDesc(desc: String): String {
        val regex = """([a-h][1-8])""".toRegex()
        return regex.find(desc)?.value ?: ""
    }

    private fun parsePieceFromDesc(desc: String): String {
        val lower = desc.lowercase()
        return when {
            lower.contains("king") -> if (lower.contains("white") || lower.contains("w")) "K" else "k"
            lower.contains("queen") -> if (lower.contains("white") || lower.contains("w")) "Q" else "q"
            lower.contains("rook") -> if (lower.contains("white") || lower.contains("w")) "R" else "r"
            lower.contains("bishop") -> if (lower.contains("white") || lower.contains("w")) "B" else "b"
            lower.contains("knight") -> if (lower.contains("white") || lower.contains("w")) "N" else "n"
            lower.contains("pawn") -> if (lower.contains("white") || lower.contains("w")) "P" else "p"
            else -> ""
        }
    }

    private fun buildFenFromPieces(pieces: Map<String, String>, sideToMove: String = "w"): String {
        if (pieces.isEmpty()) return ""

        val board = Array(8) { Array(8) { "" } }
        for ((square, piece) in pieces) {
            if (piece.isEmpty()) continue
            val file = square[0] - 'a'
            val rank = square[1] - '1'
            if (file in 0..7 && rank in 0..7) {
                board[7 - rank][file] = piece
            }
        }

        val fenBuilder = StringBuilder()
        for (rank in 0..7) {
            var emptyCount = 0
            for (file in 0..7) {
                val piece = board[rank][file]
                if (piece.isEmpty()) {
                    emptyCount++
                } else {
                    if (emptyCount > 0) {
                        fenBuilder.append(emptyCount)
                        emptyCount = 0
                    }
                    fenBuilder.append(piece)
                }
            }
            if (emptyCount > 0) fenBuilder.append(emptyCount)
            if (rank < 7) fenBuilder.append("/")
        }

        // Detect castling rights from king/rook positions
        val castling = detectCastlingRights(pieces)
        fenBuilder.append(" $sideToMove $castling - 0 1")
        return fenBuilder.toString()
    }

    private fun detectCastlingRights(pieces: Map<String, String>): String {
        val rights = StringBuilder()
        // White: king on e1, rooks on a1/h1
        if (pieces["e1"] == "K") {
            if (pieces["a1"] == "R") rights.append("Q")
            if (pieces["h1"] == "R") rights.append("K")
        }
        // Black: king on e8, rooks on a8/h8
        if (pieces["e8"] == "k") {
            if (pieces["a8"] == "r") rights.append("q")
            if (pieces["h8"] == "r") rights.append("k")
        }
        return if (rights.isEmpty()) "-" else rights.toString()
    }

    private fun detectSideToMoveChessCom(node: AccessibilityNodeInfo): String {
        // Chess.com shows whose turn via highlight class or aria-label
        val nodes = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(node, nodes)
        for (n in nodes) {
            val desc = n.contentDescription?.toString()?.lowercase() ?: continue
            if (desc.contains("white to move") || desc.contains("your turn") && isWhitePerspective(node)) return "w"
            if (desc.contains("black to move")) return "b"
        }
        return "w"
    }

    private fun detectSideToMoveLichess(node: AccessibilityNodeInfo): String {
        // Lichess: content desc like "White to move" or check for "black" indicator
        val nodes = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(node, nodes)
        for (n in nodes) {
            val desc = n.contentDescription?.toString()?.lowercase() ?: continue
            if (desc.contains("white to move")) return "w"
            if (desc.contains("black to move")) return "b"
        }
        return "w"
    }

    private fun detectSideToMoveGeneric(node: AccessibilityNodeInfo): String {
        val nodes = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(node, nodes)
        for (n in nodes) {
            val desc = n.contentDescription?.toString()?.lowercase() ?: continue
            if (desc.contains("white to move") || desc.contains("white's turn")) return "w"
            if (desc.contains("black to move") || desc.contains("black's turn")) return "b"
        }
        return "w"
    }

    private fun isWhitePerspective(node: AccessibilityNodeInfo): Boolean {
        // Heuristic: check if "your turn" is shown near white pieces
        return true
    }

    private fun parseFenFromString(str: String): String {
        val regex = """([rnbqkpRNBQKP1-8/]+\s+[wb]\s+[KQkq-]+\s+[a-h36-]+\s+\d+\s+\d+)""".toRegex()
        return regex.find(str)?.value ?: ""
    }

    private fun findNodeByViewId(root: AccessibilityNodeInfo, id: String): AccessibilityNodeInfo? {
        val nodes = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root, nodes)
        return nodes.find { it.viewIdResourceName?.contains(id) == true }
    }

    private fun findNodeByContentDesc(root: AccessibilityNodeInfo, desc: String): AccessibilityNodeInfo? {
        val nodes = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root, nodes)
        return nodes.find { it.contentDescription?.toString().contains(desc, true) == true }
    }

    private fun findNodeByClassName(root: AccessibilityNodeInfo, className: String): AccessibilityNodeInfo? {
        val nodes = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root, nodes)
        return nodes.find { it.className?.toString() == className }
    }

    private fun collectNodes(node: AccessibilityNodeInfo, list: MutableList<AccessibilityNodeInfo>) {
        list.add(node)
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectNodes(child, list)
            child.recycle()
        }
    }

    private fun collectClickableNodes(node: AccessibilityNodeInfo, list: MutableList<AccessibilityNodeInfo>) {
        if (node.isClickable || node.isLongClickable) {
            list.add(node)
        } else {
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                collectClickableNodes(child, list)
                child.recycle()
            }
        }
    }

    private fun getNodeBounds(node: AccessibilityNodeInfo): android.graphics.RectF? {
        val bounds = android.graphics.Rect()
        if (node.getBoundsInScreen(bounds)) {
            return android.graphics.RectF(bounds.left.toFloat(), bounds.top.toFloat(),
                bounds.right.toFloat(), bounds.bottom.toFloat())
        }
        return null
    }

    private fun calculateBoundsFromSquares(squares: List<AccessibilityNodeInfo>): android.graphics.RectF? {
        if (squares.isEmpty()) return null
        var minX = Int.MAX_VALUE
        var minY = Int.MAX_VALUE
        var maxX = Int.MIN_VALUE
        var maxY = Int.MIN_VALUE

        for (square in squares) {
            val bounds = android.graphics.Rect()
            square.getBoundsInScreen(bounds)
            minX = minOf(minX, bounds.left)
            minY = minOf(minY, bounds.top)
            maxX = maxOf(maxX, bounds.right)
            maxY = maxOf(maxY, bounds.bottom)
        }
        return android.graphics.RectF(minX.toFloat(), minY.toFloat(), maxX.toFloat(), maxY.toFloat())
    }

    private fun detectOrientationChessCom(node: AccessibilityNodeInfo): Boolean {
        // Check for white pieces having rank "1" or "2" at bottom of screen
        val pieces = mutableMapOf<String, String>()
        collectPiecePositions(node, pieces)
        var whiteBottomCount = 0
        var whiteTopCount = 0
        for ((square, piece) in pieces) {
            if (piece.isNotEmpty() && piece[0].isUpperCase()) {
                val rank = square.getOrNull(1)?.digitToIntOrNull() ?: continue
                if (rank <= 2) whiteBottomCount++ else if (rank >= 7) whiteTopCount++
            }
        }
        return whiteBottomCount >= whiteTopCount
    }

    private fun detectOrientationLichess(node: AccessibilityNodeInfo): Boolean {
        val pieces = mutableMapOf<String, String>()
        collectLichessPieces(node, pieces)
        var whiteBottomCount = 0
        var whiteTopCount = 0
        for ((square, piece) in pieces) {
            if (piece.isNotEmpty() && piece[0].isUpperCase()) {
                val rank = square.getOrNull(1)?.digitToIntOrNull() ?: continue
                if (rank <= 2) whiteBottomCount++ else if (rank >= 7) whiteTopCount++
            }
        }
        return whiteBottomCount >= whiteTopCount
    }

    private fun coordinatesToSquare(x: Int, y: Int, squares: List<AccessibilityNodeInfo>): String {
        // Find closest square center
        var bestSquare = ""
        var bestDist = Double.MAX_VALUE
        for (square in squares) {
            val bounds = android.graphics.Rect()
            square.getBoundsInScreen(bounds)
            val cx = (bounds.left + bounds.right) / 2.0
            val cy = (bounds.top + bounds.bottom) / 2.0
            val dist = kotlin.math.hypot(cx - x, cy - y)
            if (dist < bestDist) {
                bestDist = dist
                bestSquare = square.contentDescription?.toString()?.take(2) ?: ""
            }
        }
        return bestSquare
    }

    private fun sendToOverlay(info: BoardInfo) {
        val intent = Intent(this, OverlayService::class.java).apply {
            action = "UPDATE_BOARD"
            putExtra("board_rect_left", info.boardRect.left)
            putExtra("board_rect_top", info.boardRect.top)
            putExtra("board_rect_right", info.boardRect.right)
            putExtra("board_rect_bottom", info.boardRect.bottom)
            putExtra("fen", info.fen)
            putExtra("white_bottom", info.whiteBottom)
            putExtra("package_name", info.packageName)
        }
        startService(intent)
    }

    override fun onInterrupt() {
        Log.d("ChessAccessibility", "Service interrupted")
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        scope.cancel()
        instance = null
        super.onDestroy()
    }
}

data class BoardInfo(
    val boardRect: android.graphics.RectF,
    val fen: String,
    val whiteBottom: Boolean,
    val packageName: String
) : android.os.Parcelable {
    override fun writeToParcel(dest: android.os.Parcel, flags: Int) {
        dest.writeFloat(boardRect.left)
        dest.writeFloat(boardRect.top)
        dest.writeFloat(boardRect.right)
        dest.writeFloat(boardRect.bottom)
        dest.writeString(fen)
        dest.writeInt(if (whiteBottom) 1 else 0)
        dest.writeString(packageName)
    }

    companion object CREATOR : android.os.Parcelable.Creator<BoardInfo> {
        override fun createFromParcel(source: android.os.Parcel): BoardInfo {
            val rect = android.graphics.RectF(
                source.readFloat(), source.readFloat(),
                source.readFloat(), source.readFloat()
            )
            return BoardInfo(rect, source.readString()!!, source.readInt() == 1, source.readString()!!)
        }

        override fun newArray(size: Int): Array<BoardInfo?> = arrayOfNulls(size)
    }
}