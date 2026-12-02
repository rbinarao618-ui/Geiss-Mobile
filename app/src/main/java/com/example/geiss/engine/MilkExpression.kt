package com.example.geiss.engine

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.cosh
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.math.tanh
import kotlin.random.Random

/**
 * Fast slot-indexed variable & megabuf store for MilkDrop 1 & 2 (ns-eel / ns-eel2) equations.
 * Avoids HashMap lookups during 60fps per-pixel mesh evaluation and supports Martin's
 * megabuf / gmegabuf / reg00..reg99 / q1..q32 presets.
 */
class MilkVariableContext {
    companion object {
        const val MEGABUF_SIZE = 65536
        val globalMegaBuf = DoubleArray(MEGABUF_SIZE)
    }

    private val nameToSlot = HashMap<String, Int>(512)
    var vars = DoubleArray(512)
        private set
    private var nextSlot = 0

    val megabuf = DoubleArray(MEGABUF_SIZE)

    // Pre-allocated static slot IDs for built-in MilkDrop globals
    val slotTime = register("time")
    val slotFrame = register("frame")
    val slotFps = register("fps")
    val slotProgress = register("progress")

    val slotAspectX = register("aspectx")
    val slotAspectY = register("aspecty")
    val slotPixelsX = register("pixelsx")
    val slotPixelsY = register("pixelsy")
    val slotMeshX = register("meshx")
    val slotMeshY = register("meshy")

    val slotBass = register("bass")
    val slotMid = register("mid")
    val slotTreb = register("treb")
    val slotBassAtt = register("bass_att")
    val slotMidAtt = register("mid_att")
    val slotTrebAtt = register("treb_att")

    val slotZoom = register("zoom")
    val slotZoomExp = register("zoomexp")
    val slotRot = register("rot")
    val slotWarp = register("warp")
    val slotCx = register("cx")
    val slotCy = register("cy")
    val slotDx = register("dx")
    val slotDy = register("dy")
    val slotSx = register("sx")
    val slotSy = register("sy")

    val slotWaveR = register("wave_r")
    val slotWaveG = register("wave_g")
    val slotWaveB = register("wave_b")
    val slotWaveA = register("wave_a")
    val slotWaveX = register("wave_x")
    val slotWaveY = register("wave_y")
    val slotWaveMystery = register("wave_mystery")
    val slotWaveMode = register("wave_mode")
    val slotWaveUseDots = register("wave_usedots")
    val slotWaveThick = register("wave_thick")
    val slotWaveAdditive = register("wave_additive")
    val slotWaveBrighten = register("wave_brighten")

    val slotDecay = register("decay")
    val slotGammaAdj = register("gamma")
    val slotEchoZoom = register("echo_zoom")
    val slotEchoAlpha = register("echo_alpha")
    val slotEchoOrient = register("echo_orient")

    val slotObSize = register("ob_size")
    val slotObR = register("ob_r")
    val slotObG = register("ob_g")
    val slotObB = register("ob_b")
    val slotObA = register("ob_a")

    val slotIbSize = register("ib_size")
    val slotIbR = register("ib_r")
    val slotIbG = register("ib_g")
    val slotIbB = register("ib_b")
    val slotIbA = register("ib_a")

    val slotMvX = register("mv_x")
    val slotMvY = register("mv_y")
    val slotMvDx = register("mv_dx")
    val slotMvDy = register("mv_dy")
    val slotMvL = register("mv_l")
    val slotMvR = register("mv_r")
    val slotMvG = register("mv_g")
    val slotMvB = register("mv_b")
    val slotMvA = register("mv_a")

    val slotDarkenCenter = register("darken_center")
    val slotWrap = register("wrap")
    val slotBrighten = register("brighten")
    val slotDarken = register("darken")
    val slotSolarize = register("solarize")
    val slotInvert = register("invert")

    val slotX = register("x")
    val slotY = register("y")
    val slotRad = register("rad")
    val slotAng = register("ang")

    val slotSamples = register("samples")
    val slotSample = register("sample")
    val slotValue1 = register("value1")
    val slotValue2 = register("value2")
    val slotSpectrum = register("spectrum")
    val slotScaling = register("scaling")
    val slotSmoothing = register("smoothing")
    val slotR = register("r")
    val slotG = register("g")
    val slotB = register("b")
    val slotA = register("a")
    val slotR2 = register("r2")
    val slotG2 = register("g2")
    val slotB2 = register("b2")
    val slotA2 = register("a2")
    val slotBorderR = register("border_r")
    val slotBorderG = register("border_g")
    val slotBorderB = register("border_b")
    val slotBorderA = register("border_a")
    val slotSides = register("sides")
    val slotThick = register("thick")
    val slotAdditive = register("additive")
    val slotTextured = register("textured")
    val slotTexAng = register("tex_ang")
    val slotTexZoom = register("tex_zoom")
    val slotInstances = register("instances")
    val slotInstance = register("instance")
    val slotMonitor = register("monitor")

    // Touch coordinates (MilkDrop mobile extension)
    val slotTouchX = register("touch_x")
    val slotTouchY = register("touch_y")
    val slotTouchDown = register("touch_down")

    val slotQ = IntArray(32) { i -> register("q${i + 1}") }
    val slotT = IntArray(8) { i -> register("t${i + 1}") }
    val slotReg = IntArray(100) { i -> register("reg%02d".format(i)) }

    fun register(name: String): Int {
        val key = name.lowercase()
        nameToSlot[key]?.let { return it }
        val slot = nextSlot++
        if (slot >= vars.size) {
            vars = vars.copyOf(vars.size * 2)
        }
        nameToSlot[key] = slot
        return slot
    }

    fun clearUserVariables() {
        vars.fill(0.0)
        megabuf.fill(0.0)
    }

    fun readBuffer(isGlobal: Boolean, index: Double): Double {
        val idx = index.toInt()
        if (idx < 0 || idx >= MEGABUF_SIZE) return 0.0
        return if (isGlobal) globalMegaBuf[idx] else megabuf[idx]
    }

    fun writeBuffer(isGlobal: Boolean, index: Double, value: Double): Double {
        val safe = if (value.isFinite()) value else 0.0
        val idx = index.toInt()
        if (idx in 0 until MEGABUF_SIZE) {
            if (isGlobal) globalMegaBuf[idx] = safe else megabuf[idx] = safe
        }
        return safe
    }
}

sealed interface ExprNode {
    fun eval(ctx: MilkVariableContext): Double
}

private class ConstNode(private val value: Double) : ExprNode {
    override fun eval(ctx: MilkVariableContext): Double = value
}

private class VarNode(val slot: Int) : ExprNode {
    override fun eval(ctx: MilkVariableContext): Double = ctx.vars[slot]
}

private class BufferNode(val isGlobal: Boolean, val indexExpr: ExprNode) : ExprNode {
    override fun eval(ctx: MilkVariableContext): Double {
        return ctx.readBuffer(isGlobal, indexExpr.eval(ctx))
    }
}

private class AssignNode(
    private val slot: Int,
    private val op: String,
    private val rhs: ExprNode
) : ExprNode {
    override fun eval(ctx: MilkVariableContext): Double {
        val r = rhs.eval(ctx)
        val cur = ctx.vars[slot]
        val v = when (op) {
            "=" -> r
            "+=" -> cur + r
            "-=" -> cur - r
            "*=" -> cur * r
            "/=" -> if (abs(r) < 1e-12) 0.0 else cur / r
            "%=" -> if (abs(r) < 1e-12) 0.0 else cur % r
            "^=" -> cur.pow(r)
            else -> r
        }
        val safe = if (v.isFinite()) v else 0.0
        ctx.vars[slot] = safe
        return safe
    }
}

private class BufferAssignNode(
    private val isGlobal: Boolean,
    private val indexExpr: ExprNode,
    private val op: String,
    private val rhs: ExprNode
) : ExprNode {
    override fun eval(ctx: MilkVariableContext): Double {
        val idx = indexExpr.eval(ctx)
        val r = rhs.eval(ctx)
        val v = if (op == "=") {
            r
        } else {
            val cur = ctx.readBuffer(isGlobal, idx)
            when (op) {
                "+=" -> cur + r
                "-=" -> cur - r
                "*=" -> cur * r
                "/=" -> if (abs(r) < 1e-12) 0.0 else cur / r
                "%=" -> if (abs(r) < 1e-12) 0.0 else cur % r
                "^=" -> cur.pow(r)
                else -> r
            }
        }
        return ctx.writeBuffer(isGlobal, idx, v)
    }
}

private class SeqNode(private val statements: List<ExprNode>) : ExprNode {
    override fun eval(ctx: MilkVariableContext): Double {
        var last = 0.0
        for (i in statements.indices) {
            last = statements[i].eval(ctx)
        }
        return last
    }
}

private class UnaryNode(private val op: Char, private val expr: ExprNode) : ExprNode {
    override fun eval(ctx: MilkVariableContext): Double {
        val v = expr.eval(ctx)
        return when (op) {
            '-' -> -v
            '+' -> v
            '!' -> if (abs(v) < 1e-9) 1.0 else 0.0
            else -> v
        }
    }
}

private class BinaryNode(
    private val op: String,
    private val left: ExprNode,
    private val right: ExprNode
) : ExprNode {
    override fun eval(ctx: MilkVariableContext): Double {
        val a = left.eval(ctx)
        val b = right.eval(ctx)
        val res = when (op) {
            "+" -> a + b
            "-" -> a - b
            "*" -> a * b
            "/" -> if (abs(b) < 1e-12) 0.0 else a / b
            "%" -> if (abs(b) < 1e-12) 0.0 else a % b
            "^" -> a.pow(b)
            "|" -> if (abs(a) > 1e-9 || abs(b) > 1e-9) 1.0 else 0.0
            "&" -> if (abs(a) > 1e-9 && abs(b) > 1e-9) 1.0 else 0.0
            "==" -> if (abs(a - b) < 1e-7) 1.0 else 0.0
            "!=" -> if (abs(a - b) >= 1e-7) 1.0 else 0.0
            "<" -> if (a < b) 1.0 else 0.0
            "<=" -> if (a <= b) 1.0 else 0.0
            ">" -> if (a > b) 1.0 else 0.0
            ">=" -> if (a >= b) 1.0 else 0.0
            else -> 0.0
        }
        return if (res.isFinite()) res else 0.0
    }
}

private class IfNode(
    private val cond: ExprNode,
    private val trueBranch: ExprNode,
    private val falseBranch: ExprNode
) : ExprNode {
    override fun eval(ctx: MilkVariableContext): Double {
        return if (abs(cond.eval(ctx)) > 1e-9) {
            trueBranch.eval(ctx)
        } else {
            falseBranch.eval(ctx)
        }
    }
}

private class LoopNode(
    private val countExpr: ExprNode,
    private val bodyExpr: ExprNode
) : ExprNode {
    override fun eval(ctx: MilkVariableContext): Double {
        val count = countExpr.eval(ctx).toInt().coerceIn(0, 2048)
        var last = 0.0
        for (i in 0 until count) {
            last = bodyExpr.eval(ctx)
        }
        return last
    }
}

private class WhileNode(private val bodyExpr: ExprNode) : ExprNode {
    override fun eval(ctx: MilkVariableContext): Double {
        var count = 0
        var last = 0.0
        while (count < 2048) {
            val res = bodyExpr.eval(ctx)
            last = res
            if (abs(res) < 1e-9) break
            count++
        }
        return last
    }
}

private class Exec2Node(private val a: ExprNode, private val b: ExprNode) : ExprNode {
    override fun eval(ctx: MilkVariableContext): Double {
        a.eval(ctx)
        return b.eval(ctx)
    }
}

private class Exec3Node(private val a: ExprNode, private val b: ExprNode, private val c: ExprNode) : ExprNode {
    override fun eval(ctx: MilkVariableContext): Double {
        a.eval(ctx)
        b.eval(ctx)
        return c.eval(ctx)
    }
}

private class Func1Node(private val fn: String, private val arg: ExprNode) : ExprNode {
    override fun eval(ctx: MilkVariableContext): Double {
        val x = arg.eval(ctx)
        val res = when (fn) {
            "sin" -> sin(x)
            "cos" -> cos(x)
            "tan" -> tan(x)
            "asin" -> asin(x.coerceIn(-1.0, 1.0))
            "acos" -> acos(x.coerceIn(-1.0, 1.0))
            "atan" -> atan(x)
            "sinh" -> sinh(x.coerceIn(-20.0, 20.0))
            "cosh" -> cosh(x.coerceIn(-20.0, 20.0))
            "tanh" -> tanh(x)
            "sqr" -> x * x
            "sqrt" -> sqrt(abs(x))
            "invsqrt" -> 1.0 / sqrt(max(1e-12, abs(x)))
            "exp" -> exp(x.coerceIn(-40.0, 40.0))
            "log" -> ln(max(1e-9, abs(x)))
            "log10" -> log10(max(1e-9, abs(x)))
            "abs" -> abs(x)
            "sign" -> sign(x)
            "int" -> if (x >= 0.0) floor(x) else ceil(x)
            "floor" -> floor(x)
            "ceil" -> ceil(x)
            "bnot", "bitnot" -> if (abs(x) < 1e-9) 1.0 else 0.0
            "rand" -> if (x <= 0.0) 0.0 else Random.nextDouble() * x
            "freembuf" -> 0.0
            else -> 0.0
        }
        return if (res.isFinite()) res else 0.0
    }
}

private class Func2Node(
    private val fn: String,
    private val arg1: ExprNode,
    private val arg2: ExprNode
) : ExprNode {
    override fun eval(ctx: MilkVariableContext): Double {
        val a = arg1.eval(ctx)
        val b = arg2.eval(ctx)
        val res = when (fn) {
            "atan2" -> atan2(a, b)
            "pow" -> a.pow(b)
            "min" -> min(a, b)
            "max" -> max(a, b)
            "sigmoid" -> 1.0 / (1.0 + exp((-a * b).coerceIn(-40.0, 40.0)))
            "bor" -> if (abs(a) > 1e-9 || abs(b) > 1e-9) 1.0 else 0.0
            "band" -> if (abs(a) > 1e-9 && abs(b) > 1e-9) 1.0 else 0.0
            "equal" -> if (abs(a - b) < 1e-7) 1.0 else 0.0
            "above" -> if (a > b) 1.0 else 0.0
            "below" -> if (a < b) 1.0 else 0.0
            "fmod", "mod" -> if (abs(b) < 1e-12) 0.0 else a % b
            else -> 0.0
        }
        return if (res.isFinite()) res else 0.0
    }
}

private class MemOpNode(
    private val isCopy: Boolean,
    private val dstExpr: ExprNode,
    private val srcOrValExpr: ExprNode,
    private val lenExpr: ExprNode
) : ExprNode {
    override fun eval(ctx: MilkVariableContext): Double {
        val dst = dstExpr.eval(ctx).toInt()
        val srcOrVal = srcOrValExpr.eval(ctx)
        val len = lenExpr.eval(ctx).toInt().coerceIn(0, 4096)
        if (isCopy) {
            val src = srcOrVal.toInt()
            for (i in 0 until len) {
                val d = dst + i
                val s = src + i
                if (d in 0 until MilkVariableContext.MEGABUF_SIZE && s in 0 until MilkVariableContext.MEGABUF_SIZE) {
                    ctx.megabuf[d] = ctx.megabuf[s]
                }
            }
        } else {
            val safe = if (srcOrVal.isFinite()) srcOrVal else 0.0
            for (i in 0 until len) {
                val d = dst + i
                if (d in 0 until MilkVariableContext.MEGABUF_SIZE) {
                    ctx.megabuf[d] = safe
                }
            }
        }
        return len.toDouble()
    }
}

class MilkSyntaxException(message: String) : IllegalArgumentException(message)

object MilkExpressionCompiler {
    private enum class TokType {
        NUM, IDENT, OP, LPAREN, RPAREN, COMMA, SEMI, EOF
    }

    private data class Tok(val type: TokType, val text: String, val pos: Int, val line: Int)

    fun compile(source: String, ctx: MilkVariableContext): ExprNode? {
        val cleaned = stripComments(source).trim()
        if (cleaned.isEmpty()) return null
        val tokens = tokenize(cleaned)
        if (tokens.isEmpty() || tokens[0].type == TokType.EOF) return null
        val parser = Parser(tokens, ctx)
        return parser.parseProgram()
    }

    private fun stripComments(src: String): String {
        val sb = StringBuilder(src.length)
        var i = 0
        var inBlockComment = false
        while (i < src.length) {
            val c = src[i]
            val next = if (i + 1 < src.length) src[i + 1] else '\u0000'
            if (inBlockComment) {
                if (c == '*' && next == '/') {
                    inBlockComment = false
                    i += 2
                } else {
                    i++
                }
            } else {
                if (c == '/' && next == '/') {
                    while (i < src.length && src[i] != '\n') i++
                } else if (c == '/' && next == '*') {
                    inBlockComment = true
                    i += 2
                } else if (c == '`') {
                    // MilkDrop 2 editor optional line prefix
                    i++
                } else {
                    sb.append(c)
                    i++
                }
            }
        }
        return sb.toString()
    }

    private fun tokenize(src: String): List<Tok> {
        val out = ArrayList<Tok>(src.length / 2 + 8)
        var i = 0
        var line = 1
        val n = src.length
        while (i < n) {
            val c = src[i]
            when {
                c.isWhitespace() -> {
                    if (c == '\n') line++
                    i++
                }
                c == '(' -> {
                    out.add(Tok(TokType.LPAREN, "(", i, line))
                    i++
                }
                c == ')' -> {
                    out.add(Tok(TokType.RPAREN, ")", i, line))
                    i++
                }
                c == ',' -> {
                    out.add(Tok(TokType.COMMA, ",", i, line))
                    i++
                }
                c == ';' -> {
                    out.add(Tok(TokType.SEMI, ";", i, line))
                    i++
                }
                c.isDigit() || (c == '.' && i + 1 < n && src[i + 1].isDigit()) -> {
                    val start = i
                    if (c == '0' && i + 1 < n && (src[i + 1] == 'x' || src[i + 1] == 'X')) {
                        i += 2
                        while (i < n && (src[i].isDigit() || src[i] in 'a'..'f' || src[i] in 'A'..'F')) i++
                        val hexVal = src.substring(start + 2, i).toLongOrNull(16)?.toDouble() ?: 0.0
                        out.add(Tok(TokType.NUM, hexVal.toString(), start, line))
                    } else {
                        while (i < n && (src[i].isDigit() || src[i] == '.')) i++
                        if (i < n && (src[i] == 'e' || src[i] == 'E')) {
                            val expPos = i
                            i++
                            if (i < n && (src[i] == '+' || src[i] == '-')) i++
                            val digStart = i
                            while (i < n && src[i].isDigit()) i++
                            if (i == digStart) i = expPos
                        }
                        out.add(Tok(TokType.NUM, src.substring(start, i), start, line))
                    }
                }
                c.isLetter() || c == '_' || c == '$' -> {
                    val start = i
                    i++
                    while (i < n && (src[i].isLetterOrDigit() || src[i] == '_' || src[i] == '$')) i++
                    out.add(Tok(TokType.IDENT, src.substring(start, i), start, line))
                }
                else -> {
                    val two = if (i + 1 < n) src.substring(i, i + 2) else ""
                    when (two) {
                        "==", "!=", "<=", ">=", "&&", "||" -> {
                            val norm = when (two) {
                                "&&" -> "&"
                                "||" -> "|"
                                else -> two
                            }
                            out.add(Tok(TokType.OP, norm, i, line))
                            i += 2
                        }
                        "+=", "-=", "*=", "/=", "%=", "^=" -> {
                            out.add(Tok(TokType.OP, two, i, line))
                            i += 2
                        }
                        else -> {
                            if (c in "+-*/%^=&|!<>") {
                                out.add(Tok(TokType.OP, c.toString(), i, line))
                                i++
                            } else {
                                throw MilkSyntaxException("Unexpected character '$c' at position $i")
                            }
                        }
                    }
                }
            }
        }
        out.add(Tok(TokType.EOF, "", n, line))
        return out
    }

    private class Parser(
        private val tokens: List<Tok>,
        private val ctx: MilkVariableContext
    ) {
        private var pos = 0

        private fun peek(): Tok = tokens[pos]
        private fun advance(): Tok = tokens[pos++]

        fun parseProgram(): ExprNode? {
            val stmts = ArrayList<ExprNode>()
            while (peek().type != TokType.EOF) {
                while (peek().type == TokType.SEMI) advance()
                if (peek().type == TokType.EOF) break
                stmts.add(parseAssign())
                val lastLine = if (pos > 0) tokens[pos - 1].line else 1
                var hadSemi = false
                while (peek().type == TokType.SEMI) {
                    hadSemi = true
                    advance()
                }
                if (!hadSemi && peek().type != TokType.EOF && peek().line == lastLine) {
                    throw MilkSyntaxException("Expected ';' before '${peek().text}' at position ${peek().pos}")
                }
            }
            return when (stmts.size) {
                0 -> null
                1 -> stmts[0]
                else -> SeqNode(stmts)
            }
        }

        private fun parseArgBlock(): ExprNode {
            val stmts = ArrayList<ExprNode>(2)
            while (peek().type != TokType.COMMA && peek().type != TokType.RPAREN && peek().type != TokType.EOF) {
                while (peek().type == TokType.SEMI) advance()
                if (peek().type == TokType.COMMA || peek().type == TokType.RPAREN || peek().type == TokType.EOF) break
                stmts.add(parseAssign())
                while (peek().type == TokType.SEMI) advance()
            }
            return when (stmts.size) {
                0 -> ConstNode(0.0)
                1 -> stmts[0]
                else -> SeqNode(stmts)
            }
        }

        private fun parseAssign(): ExprNode {
            val left = parseOr()
            val t = peek()
            if (t.type == TokType.OP && (t.text == "=" || t.text == "+=" || t.text == "-=" || t.text == "*=" || t.text == "/=" || t.text == "%=" || t.text == "^=")) {
                advance()
                val rhs = parseAssign()
                return when (left) {
                    is VarNode -> AssignNode(left.slot, t.text, rhs)
                    is BufferNode -> BufferAssignNode(left.isGlobal, left.indexExpr, t.text, rhs)
                    else -> throw MilkSyntaxException("Left side of '${t.text}' must be a variable or buffer at position ${t.pos}")
                }
            }
            return left
        }

        private fun parseOr(): ExprNode {
            var left = parseAnd()
            while (peek().type == TokType.OP && peek().text == "|") {
                advance()
                left = BinaryNode("|", left, parseAnd())
            }
            return left
        }

        private fun parseAnd(): ExprNode {
            var left = parseEquality()
            while (peek().type == TokType.OP && peek().text == "&") {
                advance()
                left = BinaryNode("&", left, parseEquality())
            }
            return left
        }

        private fun parseEquality(): ExprNode {
            var left = parseComparison()
            while (peek().type == TokType.OP && (peek().text == "==" || peek().text == "!=")) {
                val op = advance().text
                left = BinaryNode(op, left, parseComparison())
            }
            return left
        }

        private fun parseComparison(): ExprNode {
            var left = parseAddSub()
            while (peek().type == TokType.OP && peek().text in listOf("<", "<=", ">", ">=")) {
                val op = advance().text
                left = BinaryNode(op, left, parseAddSub())
            }
            return left
        }

        private fun parseAddSub(): ExprNode {
            var left = parseMulDiv()
            while (peek().type == TokType.OP && (peek().text == "+" || peek().text == "-")) {
                val op = advance().text
                left = BinaryNode(op, left, parseMulDiv())
            }
            return left
        }

        private fun parseMulDiv(): ExprNode {
            var left = parsePow()
            while (peek().type == TokType.OP && (peek().text == "*" || peek().text == "/" || peek().text == "%")) {
                val op = advance().text
                left = BinaryNode(op, left, parsePow())
            }
            return left
        }

        private fun parsePow(): ExprNode {
            val left = parseUnary()
            if (peek().type == TokType.OP && peek().text == "^") {
                advance()
                return BinaryNode("^", left, parsePow())
            }
            return left
        }

        private fun parseUnary(): ExprNode {
            val t = peek()
            if (t.type == TokType.OP && (t.text == "-" || t.text == "+" || t.text == "!")) {
                advance()
                return UnaryNode(t.text[0], parseUnary())
            }
            return parsePrimary()
        }

        private fun parsePrimary(): ExprNode {
            val t = peek()
            return when (t.type) {
                TokType.NUM -> {
                    advance()
                    ConstNode(t.text.toDoubleOrNull() ?: 0.0)
                }
                TokType.LPAREN -> {
                    advance()
                    val inner = parseArgBlock()
                    if (peek().type != TokType.RPAREN) {
                        throw MilkSyntaxException("Expected ')' at position ${peek().pos}")
                    }
                    advance()
                    inner
                }
                TokType.IDENT -> {
                    advance()
                    val name = t.text.lowercase()
                    if (peek().type == TokType.LPAREN) {
                        advance()
                        val args = ArrayList<ExprNode>(4)
                        if (peek().type != TokType.RPAREN) {
                            args.add(parseArgBlock())
                            while (peek().type == TokType.COMMA) {
                                advance()
                                args.add(parseArgBlock())
                            }
                        }
                        if (peek().type != TokType.RPAREN) {
                            throw MilkSyntaxException("Expected ')' after function '$name' at position ${peek().pos}")
                        }
                        advance()
                        buildFunction(name, args, t.pos)
                    } else {
                        when (name) {
                            "pi", "\$pi" -> ConstNode(Math.PI)
                            "\$e" -> ConstNode(Math.E)
                            "phi", "\$phi" -> ConstNode(1.618033988749895)
                            else -> VarNode(ctx.register(name))
                        }
                    }
                }
                else -> throw MilkSyntaxException("Unexpected token '${t.text}' at position ${t.pos}")
            }
        }

        private fun buildFunction(name: String, args: List<ExprNode>, pos: Int): ExprNode {
            return when (name) {
                "if" -> {
                    if (args.size != 3) throw MilkSyntaxException("if() requires 3 arguments at position $pos")
                    IfNode(args[0], args[1], args[2])
                }
                "megabuf" -> {
                    if (args.size != 1) throw MilkSyntaxException("megabuf() requires 1 argument at position $pos")
                    BufferNode(isGlobal = false, indexExpr = args[0])
                }
                "gmegabuf" -> {
                    if (args.size != 1) throw MilkSyntaxException("gmegabuf() requires 1 argument at position $pos")
                    BufferNode(isGlobal = true, indexExpr = args[0])
                }
                "loop" -> {
                    if (args.size != 2) throw MilkSyntaxException("loop() requires 2 arguments at position $pos")
                    LoopNode(args[0], args[1])
                }
                "while" -> {
                    if (args.size != 1) throw MilkSyntaxException("while() requires 1 argument at position $pos")
                    WhileNode(args[0])
                }
                "exec2" -> {
                    if (args.size != 2) throw MilkSyntaxException("exec2() requires 2 arguments at position $pos")
                    Exec2Node(args[0], args[1])
                }
                "exec3" -> {
                    if (args.size != 3) throw MilkSyntaxException("exec3() requires 3 arguments at position $pos")
                    Exec3Node(args[0], args[1], args[2])
                }
                "assign" -> {
                    if (args.size != 2) throw MilkSyntaxException("assign() requires 2 arguments at position $pos")
                    when (val target = args[0]) {
                        is VarNode -> AssignNode(target.slot, "=", args[1])
                        is BufferNode -> BufferAssignNode(target.isGlobal, target.indexExpr, "=", args[1])
                        else -> args[1]
                    }
                }
                "memcpy" -> {
                    if (args.size != 3) throw MilkSyntaxException("memcpy() requires 3 arguments at position $pos")
                    MemOpNode(isCopy = true, dstExpr = args[0], srcOrValExpr = args[1], lenExpr = args[2])
                }
                "memset" -> {
                    if (args.size != 3) throw MilkSyntaxException("memset() requires 3 arguments at position $pos")
                    MemOpNode(isCopy = false, dstExpr = args[0], srcOrValExpr = args[1], lenExpr = args[2])
                }
                "sin", "cos", "tan", "asin", "acos", "atan", "sinh", "cosh", "tanh",
                "sqr", "sqrt", "invsqrt", "exp", "log", "log10", "abs",
                "sign", "int", "floor", "ceil", "bnot", "bitnot", "rand", "freembuf" -> {
                    if (args.size != 1) throw MilkSyntaxException("$name() requires 1 argument at position $pos")
                    Func1Node(name, args[0])
                }
                "atan2", "pow", "min", "max", "sigmoid",
                "bor", "band", "equal", "above", "below", "fmod", "mod" -> {
                    if (args.size != 2) throw MilkSyntaxException("$name() requires 2 arguments at position $pos")
                    Func2Node(name, args[0], args[1])
                }
                else -> throw MilkSyntaxException("Unknown function '$name' at position $pos")
            }
        }
    }
}
