package com.example.geiss.engine

/**
 * Best-effort HLSL `shader_body` -> OpenGL ES 2.0 GLSL translator for MilkDrop 2
 * `warp_*` and `comp_*` shaders (such as Martin's, Flexi's, and Rovastar's MD2 presets).
 * Any shader rejected by the device GLSL compiler falls back cleanly to the built-in shader.
 */
object MilkShaderTranslator {

    fun translateWarp(hlsl: String): String? {
        if (hlsl.isBlank() || !hlsl.contains("shader_body")) return null
        val (preamble, body) = extractBody(hlsl) ?: return null
        val glslPreamble = translateSyntax(preamble)
        val glslBody = translateSyntax(body)
        return buildFragmentShader(
            isWarp = true,
            extraHelpers = glslPreamble,
            body = glslBody
        )
    }

    fun translateComp(hlsl: String): String? {
        if (hlsl.isBlank() || !hlsl.contains("shader_body")) return null
        val (preamble, body) = extractBody(hlsl) ?: return null
        val glslPreamble = translateSyntax(preamble)
        val glslBody = translateSyntax(body)
        return buildFragmentShader(
            isWarp = false,
            extraHelpers = glslPreamble,
            body = glslBody
        )
    }

    private fun extractBody(src: String): Pair<String, String>? {
        val sbIdx = src.indexOf("shader_body")
        if (sbIdx < 0) return null
        val openBrace = src.indexOf('{', sbIdx)
        if (openBrace < 0) return null
        var depth = 0
        var closeBrace = -1
        for (i in openBrace until src.length) {
            when (src[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) {
                        closeBrace = i
                        break
                    }
                }
            }
        }
        if (closeBrace <= openBrace) return null
        val preamble = src.substring(0, sbIdx)
        val body = src.substring(openBrace + 1, closeBrace)
        return preamble to body
    }

    private fun translateSyntax(code: String): String {
        var s = code
        // Strip HLSL float suffixes like 1.0f, .5f, 2f
        s = s.replace(Regex("(\\d+\\.\\d*|\\.\\d+)[fFhH]\\b"), "$1")
        s = s.replace(Regex("\\b(\\d+)[fFhH]\\b"), "$1.0")
        // Strip HLSL static qualifier and sampler declarations
        s = s.replace(Regex("\\bstatic\\s+"), "")
        s = s.replace(Regex("sampler\\w*\\s+\\w+\\s*;"), "")
        s = s.replace(Regex("#define\\s+GetBlur.*"), "")
        // Types
        s = s.replace(Regex("\\bfloat2x2\\b"), "mat2")
        s = s.replace(Regex("\\bfloat3x3\\b"), "mat3")
        s = s.replace(Regex("\\bfloat4x4\\b"), "mat4")
        s = s.replace(Regex("\\bfloat2\\b"), "vec2")
        s = s.replace(Regex("\\bfloat3\\b"), "vec3")
        s = s.replace(Regex("\\bfloat4\\b"), "vec4")
        s = s.replace(Regex("\\bhalf2\\b"), "vec2")
        s = s.replace(Regex("\\bhalf3\\b"), "vec3")
        s = s.replace(Regex("\\bhalf4\\b"), "vec4")
        s = s.replace(Regex("\\bhalf\\b"), "float")
        s = s.replace(Regex("\\bint2\\b"), "ivec2")
        s = s.replace(Regex("\\bint3\\b"), "ivec3")
        s = s.replace(Regex("\\bint4\\b"), "ivec4")
        // Functions
        s = s.replace(Regex("\\bfrac\\s*\\("), "fract(")
        s = s.replace(Regex("\\blerp\\s*\\("), "mix(")
        s = s.replace(Regex("\\batan2\\s*\\("), "atan(")
        s = s.replace(Regex("\\brsqrt\\s*\\("), "mdRsqrt(")
        s = s.replace(Regex("\\btex2D\\s*\\("), "texture2D(")
        s = s.replace(Regex("\\btex2Dlod\\s*\\("), "mdTex2Dlod(")
        s = s.replace(Regex("\\bclip\\s*\\("), "mdClip(")
        s = replaceMulCalls(s)
        // Normalize integer-only float literals safely without corrupting int/for declarations or vec3(1, 2, 3)
        val intLiteralRegex = Regex("([+\\-*/=,(]\\s*)(-?\\d+)(?=\\s*[+\\-*/;),])")
        s = s.lineSequence().joinToString("\n") { line ->
            val trimmed = line.trimStart()
            if (trimmed.startsWith("int ") || trimmed.startsWith("ivec") || trimmed.startsWith("for(") || trimmed.startsWith("for ")) {
                line
            } else {
                intLiteralRegex.replace(line) { m -> "${m.groupValues[1]}${m.groupValues[2]}.0" }
            }
        }
        return s
    }

    private fun replaceMulCalls(src: String): String {
        var result = src
        var searchFrom = 0
        while (true) {
            val match = Regex("\\bmul\\s*\\(").find(result, searchFrom) ?: break
            val openParen = match.range.last
            var depth = 0
            var commaIdx = -1
            var closeParen = -1
            for (i in openParen until result.length) {
                when (result[i]) {
                    '(' -> depth++
                    ')' -> {
                        depth--
                        if (depth == 0) {
                            closeParen = i
                            break
                        }
                    }
                    ',' -> if (depth == 1 && commaIdx < 0) commaIdx = i
                }
            }
            if (commaIdx > openParen && closeParen > commaIdx) {
                val lhs = result.substring(openParen + 1, commaIdx).trim()
                val rhs = result.substring(commaIdx + 1, closeParen).trim()
                val replacement = "(($lhs) * ($rhs))"
                result = result.substring(0, match.range.first) + replacement + result.substring(closeParen + 1)
                searchFrom = match.range.first
            } else {
                searchFrom = match.range.last + 1
            }
        }
        return result
    }

    private fun buildFragmentShader(isWarp: Boolean, extraHelpers: String, body: String): String {
        val qDefines = buildString {
            for (i in 0 until 32) {
                val vecIdx = i / 4
                val comp = when (i % 4) {
                    0 -> "x"
                    1 -> "y"
                    2 -> "z"
                    else -> "w"
                }
                appendLine("#define q${i + 1} uQ[$vecIdx].$comp")
            }
        }

        val postamble = if (isWarp) {
            """
            float centerFactor = 1.0;
            if (uDarkenCenter > 0.5) {
                vec2 d = vOrigUv - vec2(0.5, 0.5);
                centerFactor = clamp(0.97 + 0.06 * length(d), 0.96, 1.0);
            }
            gl_FragColor = vec4(clamp(ret, 0.0, 1.0) * uDecay * centerFactor, 1.0);
            """.trimIndent()
        } else {
            """
            vec3 col = clamp(ret, 0.0, 1.0);
            if (abs(uInvGamma - 1.0) > 0.02) {
                col = pow(max(col, vec3(0.0001)), vec3(uInvGamma));
            }
            if (uBrighten > 0.5) col = sqrt(col);
            if (uDarken > 0.5) col = col * col;
            if (uSolarize > 0.5) col = mix(col, 1.0 - col, step(vec3(0.5), col));
            if (uInvert > 0.5) col = 1.0 - col;
            if (uCrossfade < 0.999) {
                vec3 oldCol = texture2D(uOldTex, vTexCoord).rgb;
                col = mix(oldCol, col, uCrossfade);
            }
            gl_FragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
            """.trimIndent()
        }

        val texUniforms = if (isWarp) {
            """
            uniform sampler2D uPrevTex;
            uniform sampler2D uNoiseTex;
            uniform float uDecay;
            uniform float uDarkenCenter;
            uniform float uTexWrap;
            uniform float uWarpTime;
            uniform float uWarpScale;
            varying vec2 vTexCoord;
            varying vec2 vOrigUv;
            varying float vWarp;
            #define sampler_main uPrevTex
            #define sampler_fc_main uPrevTex
            #define sampler_pw_main uPrevTex
            """.trimIndent()
        } else {
            """
            uniform sampler2D uCurrTex;
            uniform sampler2D uOldTex;
            uniform sampler2D uNoiseTex;
            uniform float uInvGamma;
            uniform float uEchoZoom;
            uniform float uEchoAlpha;
            uniform int uEchoOrient;
            uniform float uBrighten;
            uniform float uDarken;
            uniform float uSolarize;
            uniform float uInvert;
            uniform float uShaderAmount;
            uniform float uShaderTime;
            uniform float uCrossfade;
            varying vec2 vTexCoord;
            #define sampler_main uCurrTex
            #define sampler_fc_main uCurrTex
            #define sampler_pw_main uCurrTex
            """.trimIndent()
        }

        val mainTexName = if (isWarp) "uPrevTex" else "uCurrTex"

        return """
            #ifdef GL_FRAGMENT_PRECISION_HIGH
            precision highp float;
            #else
            precision mediump float;
            #endif
            $texUniforms
            uniform vec4 uQ[8];
            uniform vec4 uAudio;
            uniform vec4 uAudioAtt;
            uniform vec4 uTimeFrame;
            uniform vec4 uTexSize;
            uniform vec4 uRoamCos;
            uniform vec4 uRoamSin;
            uniform vec4 uSlowRoamCos;
            uniform vec4 uSlowRoamSin;
            uniform vec4 uRandPreset;
            uniform vec4 uRandFrame;
            uniform vec3 uHueShader;

            #define sampler_fw_main $mainTexName
            #define sampler_pc_main $mainTexName
            #define sampler_blur1 $mainTexName
            #define sampler_blur2 $mainTexName
            #define sampler_blur3 $mainTexName
            #define sampler_fc_blur1 $mainTexName
            #define sampler_fc_blur2 $mainTexName
            #define sampler_fc_blur3 $mainTexName
            #define sampler_pw_blur1 $mainTexName
            #define sampler_pw_blur2 $mainTexName
            #define sampler_pw_blur3 $mainTexName
            #define sampler_fw_blur1 $mainTexName
            #define sampler_fw_blur2 $mainTexName
            #define sampler_fw_blur3 $mainTexName
            #define sampler_noise_lq uNoiseTex
            #define sampler_noise_lq_lite uNoiseTex
            #define sampler_pw_noise_lq uNoiseTex
            #define sampler_pw_noise_mq uNoiseTex
            #define sampler_pw_noise_hq uNoiseTex
            #define sampler_noise_mq uNoiseTex
            #define sampler_noise_hq uNoiseTex
            #define sampler_fw_noise_lq uNoiseTex
            #define sampler_noisevol_lq uNoiseTex
            #define sampler_noisevol_hq uNoiseTex
            #define sampler_rand00 uNoiseTex
            #define sampler_rand01 uNoiseTex
            #define sampler_rand02 uNoiseTex
            #define sampler_rand03 uNoiseTex

            #define time uTimeFrame.x
            #define frame uTimeFrame.y
            #define fps uTimeFrame.z
            #define progress uTimeFrame.w
            #define bass uAudio.x
            #define mid uAudio.y
            #define treb uAudio.z
            #define bass_att uAudioAtt.x
            #define mid_att uAudioAtt.y
            #define treb_att uAudioAtt.z
            #define texsize uTexSize
            #define roam_cos uRoamCos
            #define roam_sin uRoamSin
            #define slow_roam_cos uSlowRoamCos
            #define slow_roam_sin uSlowRoamSin
            #define rand_preset uRandPreset
            #define rand_frame uRandFrame
            #define hue_shader uHueShader
            #define aspect vec4(uTexSize.x / max(1.0, uTexSize.y), uTexSize.y / max(1.0, uTexSize.x), 1.0, 1.0)
            $qDefines

            float saturate(float x) { return clamp(x, 0.0, 1.0); }
            vec2 saturate(vec2 x) { return clamp(x, 0.0, 1.0); }
            vec3 saturate(vec3 x) { return clamp(x, 0.0, 1.0); }
            vec4 saturate(vec4 x) { return clamp(x, 0.0, 1.0); }
            float mdRsqrt(float x) { return inversesqrt(max(1e-6, x)); }
            vec2 mdRsqrt(vec2 x) { return inversesqrt(max(vec2(1e-6), x)); }
            vec3 mdRsqrt(vec3 x) { return inversesqrt(max(vec3(1e-6), x)); }
            float lum(vec3 c) { return dot(c, vec3(0.32, 0.49, 0.19)); }
            float log10(float x) { return log(max(1e-6, x)) * 0.4342944819; }
            vec3 log10(vec3 x) { return log(max(vec3(1e-6), x)) * 0.4342944819; }
            float fwidth(float v) { return 0.0; }
            vec2 fwidth(vec2 v) { return vec2(0.0); }
            vec3 fwidth(vec3 v) { return vec3(0.0); }
            float ddx(float v) { return 0.0; }
            vec2 ddx(vec2 v) { return vec2(0.0); }
            vec3 ddx(vec3 v) { return vec3(0.0); }
            float ddy(float v) { return 0.0; }
            vec2 ddy(vec2 v) { return vec2(0.0); }
            vec3 ddy(vec3 v) { return vec3(0.0); }
            void mdClip(float v) { if (v < 0.0) discard; }
            vec4 mdTex2Dlod(sampler2D s, vec4 uv4) { return texture2D(s, uv4.xy); }

            vec2 mdSafeUv(vec2 u) {
                ${if (isWarp) "return (uTexWrap > 0.5) ? fract(u) : clamp(u, 0.001, 0.999);" else "return clamp(u, 0.001, 0.999);"}
            }

            vec3 GetPixel(vec2 u) {
                return texture2D($mainTexName, mdSafeUv(u)).rgb;
            }
            vec3 GetMain(vec2 u) {
                return GetPixel(u);
            }
            vec3 GetBlur1(vec2 u) {
                vec2 d = uTexSize.zw * 2.5;
                vec3 acc = GetPixel(u) * 0.4;
                acc += GetPixel(u + vec2(d.x, 0.0)) * 0.15;
                acc += GetPixel(u - vec2(d.x, 0.0)) * 0.15;
                acc += GetPixel(u + vec2(0.0, d.y)) * 0.15;
                acc += GetPixel(u - vec2(0.0, d.y)) * 0.15;
                return acc;
            }
            vec3 GetBlur2(vec2 u) {
                vec2 d = uTexSize.zw * 6.5;
                vec3 acc = GetPixel(u) * 0.2;
                acc += GetPixel(u + vec2(d.x, d.y)) * 0.2;
                acc += GetPixel(u + vec2(-d.x, d.y)) * 0.2;
                acc += GetPixel(u + vec2(d.x, -d.y)) * 0.2;
                acc += GetPixel(u + vec2(-d.x, -d.y)) * 0.2;
                return acc;
            }
            vec3 GetBlur3(vec2 u) {
                vec2 d = uTexSize.zw * 14.0;
                vec3 acc = GetPixel(u) * 0.2;
                acc += GetPixel(u + vec2(d.x, d.y)) * 0.2;
                acc += GetPixel(u + vec2(-d.x, d.y)) * 0.2;
                acc += GetPixel(u + vec2(d.x, -d.y)) * 0.2;
                acc += GetPixel(u + vec2(-d.x, -d.y)) * 0.2;
                return acc;
            }

            $extraHelpers

            void main() {
                vec2 uv = vTexCoord;
                vec2 uv_orig = ${if (isWarp) "vOrigUv" else "vTexCoord"};
                vec2 d_c = (uv_orig - vec2(0.5, 0.5)) * 2.0;
                float rad = length(d_c);
                float ang = atan(d_c.y, d_c.x);
                vec3 ret = GetPixel(uv);
                $body
                $postamble
            }
        """.trimIndent()
    }
}
