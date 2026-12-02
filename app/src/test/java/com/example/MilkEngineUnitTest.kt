package com.example

import com.example.geiss.engine.MilkExpressionCompiler
import com.example.geiss.engine.MilkPresetParser
import com.example.geiss.engine.MilkPresets
import com.example.geiss.engine.MilkSyntaxException
import com.example.geiss.engine.MilkVariableContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MilkEngineUnitTest {

    @Test
    fun `all built-in milk presets parse and compile without syntax errors`() {
        val ctx = MilkVariableContext()
        val presets = MilkPresets.builtInPresets
        assertTrue(presets.size >= 10)
        for (preset in presets) {
            if (preset.perFrameInitCode.isNotBlank()) {
                assertNotNull(MilkExpressionCompiler.compile(preset.perFrameInitCode, ctx))
            }
            if (preset.perFrameCode.isNotBlank()) {
                assertNotNull(MilkExpressionCompiler.compile(preset.perFrameCode, ctx))
            }
            if (preset.perPixelCode.isNotBlank()) {
                assertNotNull(MilkExpressionCompiler.compile(preset.perPixelCode, ctx))
            }
            for (w in preset.customWaves) {
                if (w.perFrameCode.isNotBlank()) {
                    assertNotNull(MilkExpressionCompiler.compile(w.perFrameCode, ctx))
                }
                if (w.perPointCode.isNotBlank()) {
                    assertNotNull(MilkExpressionCompiler.compile(w.perPointCode, ctx))
                }
            }
            for (s in preset.customShapes) {
                if (s.perFrameCode.isNotBlank()) {
                    assertNotNull(MilkExpressionCompiler.compile(s.perFrameCode, ctx))
                }
            }
        }
    }

    @Test
    fun `expression evaluator handles math functions, conditionals, and custom vars`() {
        val ctx = MilkVariableContext()
        ctx.vars[ctx.slotBass] = 1.8
        ctx.vars[ctx.slotBassAtt] = 1.0
        val ast = MilkExpressionCompiler.compile(
            """
            q1 = bass / max(0.2, bass_att);
            hit = above(q1, 1.5);
            zoom = if(hit, 1.08, 1.01) + 0.02 * sin(0);
            rot = sqr(2) - sqrt(9);
            """.trimIndent(),
            ctx
        )!!
        ast.eval(ctx)
        assertEquals(1.8, ctx.vars[ctx.slotQ[0]], 1e-6)
        assertEquals(1.08, ctx.vars[ctx.slotZoom], 1e-6)
        assertEquals(1.0, ctx.vars[ctx.slotRot], 1e-6)
    }

    @Test(expected = MilkSyntaxException::class)
    fun `invalid expression throws MilkSyntaxException`() {
        val ctx = MilkVariableContext()
        MilkExpressionCompiler.compile("zoom = 1.0 + sin(", ctx)
    }

    @Test
    fun `milk preset round-trip preserves key fields and equations`() {
        val original = MilkPresets.builtInPresets.first()
        val serialized = MilkPresetParser.toMilkText(original)
        val reparsed = MilkPresetParser.parse(serialized)
        assertEquals(original.name, reparsed.name)
        assertEquals(original.fDecay, reparsed.fDecay, 1e-4f)
        assertEquals(original.nWaveMode, reparsed.nWaveMode)
        assertTrue(reparsed.perFrameCode.contains("wave_r"))
        assertTrue(reparsed.perPixelCode.contains("zoom"))
    }
}
