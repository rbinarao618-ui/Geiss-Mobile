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

    @Test
    fun `martin style md2 preset with gmegabuf loop reg00 dollar pi and shaders parses and evaluates`() {
        val martinMilk = """
            MILKDROP_PRESET_VERSION=201
            PSVERSION=2
            PSVERSION_WARP=2
            PSVERSION_COMP=2
            [preset00]
            fRating=5.0 // classic martin rating
            fDecay=0.985
            fGammaAdj=1.8
            bMotionVectorsOn=0
            per_frame_init_1=reg00 = 0; i = 0; loop(8, gmegabuf(i) = i * 2; i += 1;);
            per_frame_1=e = 1.5;
            per_frame_2=reg01 = exec2(a = 3, a + ${'$'}pi);
            per_frame_3=q1 = gmegabuf(5) + exec3(x0 = 1, x1 = 2, x0 + x1 + e)
            per_frame_4=megabuf(2) = reg01 * 2;
            per_pixel_1=zoom = zoom + 0.02 * sin(rad * ${'$'}pi);
            wavecode_0_enabled=1
            wavecode_0_samples=256
            wave_0_init1=t1 = 12.5;
            wave_0_per_frame1=t1 = t1 + 0.5;
            wave_0_per_point1=x = sample; y = 0.5 + 0.1 * sin(t1);
            shapecode_0_enabled=1
            shapecode_0_num_inst=4
            shape_0_init1=t2 = 0.25;
            shape_0_per_frame1=t2 = t2 + 0.1; x = t2;
            warp_1=`shader_body {
            warp_2=`float2 uv1 = mul(uv - 0.5, float2x2(q1, 0, 0, 1)) + 0.5;
            warp_3=`float3 c = float3(1, 2, 3) * 0.1 + tex2D(sampler_fc_main, uv1).rgb;
            warp_4=`ret = saturate(c - GetBlur1(uv) * 0.2);
            warp_5=`}
            comp_1=`shader_body {
            comp_2=`ret = lerp(GetPixel(uv), GetBlur2(uv), 0.5) * hue_shader;
            comp_3=`}
        """.trimIndent()

        val parsed = MilkPresetParser.parse(martinMilk, name = "martin - reflections")
        assertEquals("martin", parsed.author)
        assertEquals("reflections", parsed.name)
        assertEquals(2, parsed.psVersion)
        assertEquals(false, parsed.bMotionVectorsOn)
        assertEquals(1, parsed.customWaves.size)
        assertEquals(1, parsed.customShapes.size)
        assertTrue(parsed.customWaves[0].initCode.contains("t1 = 12.5"))
        assertTrue(parsed.customShapes[0].initCode.contains("t2 = 0.25"))

        val ctx = MilkVariableContext()
        val initExpr = MilkExpressionCompiler.compile(parsed.perFrameInitCode, ctx)!!
        val frameExpr = MilkExpressionCompiler.compile(parsed.perFrameCode, ctx)!!
        val pixelExpr = MilkExpressionCompiler.compile(parsed.perPixelCode, ctx)!!
        initExpr.eval(ctx)
        frameExpr.eval(ctx)
        ctx.vars[ctx.slotZoom] = 1.0
        ctx.vars[ctx.slotRad] = 0.5
        pixelExpr.eval(ctx)

        assertEquals(10.0 + 4.5, ctx.vars[ctx.slotQ[0]], 1e-6)
        assertEquals(2.0 * (3.0 + Math.PI), ctx.readBuffer(isGlobal = false, index = 2.0), 1e-6)
        assertEquals(1.02, ctx.vars[ctx.slotZoom], 1e-6)

        val roundTrip = MilkPresetParser.parse(MilkPresetParser.toMilkText(parsed))
        assertEquals(parsed.customWaves.size, roundTrip.customWaves.size)
        assertEquals(parsed.customShapes.size, roundTrip.customShapes.size)
        assertTrue(roundTrip.warpShaderCode.contains("shader_body"))
        assertTrue(roundTrip.compShaderCode.contains("shader_body"))

        val glslWarp = com.example.geiss.engine.MilkShaderTranslator.translateWarp(parsed.warpShaderCode)
        val glslComp = com.example.geiss.engine.MilkShaderTranslator.translateComp(parsed.compShaderCode)
        assertNotNull(glslWarp)
        assertNotNull(glslComp)
        assertTrue(glslWarp!!.contains("vec3(1.0, 2.0, 3.0)"))
        assertTrue(glslWarp.contains("mat2("))
        assertTrue(!glslWarp.contains("mul("))
        assertTrue(glslComp!!.contains("mix("))
    }

    @Test
    fun `rovastar attack of the beast style preset preserves fShader borders and per_pixel equations`() {
        val beastMilk = """
            [preset00]
            fRating=5.000000
            fGammaAdj=1.000000
            fDecay=0.995000
            fVideoEchoZoom=0.996630
            fVideoEchoAlpha=0.500000
            nVideoEchoOrientation=3
            nWaveMode=0
            bAdditiveWaves=1
            bWaveDots=0
            bModWaveAlphaByVolume=0
            bMaximizeWaveColor=1
            bTexWrap=0
            bDarkenCenter=0
            bMotionVectorsOn=1
            fWaveAlpha=1.000000
            fWaveScale=0.625343
            fWaveSmoothing=0.900000
            fWaveParam=-0.400000
            fZoomExponent=1.000000
            fShader=1.000000
            zoom=1.000000
            rot=0.000000
            cx=0.500000
            cy=0.500000
            dx=0.000000
            dy=0.000000
            warp=0.010000
            sx=1.000000
            sy=1.000000
            ob_size=0.010000
            ob_r=0.000000
            ob_g=0.000000
            ob_b=0.000000
            ob_a=0.500000
            ib_size=0.010000
            ib_r=0.250000
            ib_g=0.250000
            ib_b=0.250000
            ib_a=0.500000
            per_frame_1=wave_r = wave_r + 0.450*( 0.60*sin(0.954*time) + 0.40*sin(1.047*time) );
            per_frame_2=wave_g = wave_g + 0.450*( 0.60*sin(0.835*time) + 0.40*sin(1.081*time) );
            per_frame_3=wave_b = wave_b + 0.450*( 0.60*sin(0.814*time) + 0.40*sin(1.011*time) );
            per_frame_4=q1 = aspectx; q2 = aspecty;
            per_pixel_1=zoom = zoom + 0.02*sin(rad*12.0 - time*3.0);
            per_pixel_2=rot = rot + 0.02*sin(ang*4.0 + time);
        """.trimIndent()

        val parsed = MilkPresetParser.parse(beastMilk, name = "Rovastar - Attack of the Beast")
        assertEquals("Rovastar", parsed.author)
        assertEquals("Attack of the Beast", parsed.name)
        assertEquals(1.0f, parsed.fShader, 1e-4f)
        assertEquals(false, parsed.bTexWrap)

        val reparsed = MilkPresetParser.parse(MilkPresetParser.toMilkText(parsed))
        assertEquals(1.0f, reparsed.fShader, 1e-4f)
        assertEquals(0.5f, reparsed.obA, 1e-4f)
        assertTrue(reparsed.perFrameCode.contains("q1 = aspectx"))
        assertTrue(reparsed.perPixelCode.contains("sin(rad*12.0 - time*3.0)"))
    }
}
