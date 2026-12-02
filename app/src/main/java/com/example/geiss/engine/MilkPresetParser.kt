package com.example.geiss.engine

import java.util.TreeMap
import java.util.UUID

/**
 * Parses and serializes authentic Winamp MilkDrop 1 & 2 / projectM `.milk` preset files,
 * preserving custom waves, custom shapes, init blocks, and MilkDrop 2 warp/comp shader bodies.
 */
object MilkPresetParser {

    fun parse(
        rawText: String,
        id: String = UUID.randomUUID().toString(),
        name: String = "Custom Preset",
        author: String = "Community",
        category: String = "Imported",
        isUserImported: Boolean = false
    ): MilkPreset {
        val kv = HashMap<String, String>()
        val perFrameInitLines = TreeMap<Int, String>()
        val perFrameLines = TreeMap<Int, String>()
        val perPixelLines = TreeMap<Int, String>()
        val warpShaderLines = TreeMap<Int, String>()
        val compShaderLines = TreeMap<Int, String>()

        val waveInit = Array(4) { TreeMap<Int, String>() }
        val wavePerFrame = Array(4) { TreeMap<Int, String>() }
        val wavePerPoint = Array(4) { TreeMap<Int, String>() }
        val shapeInit = Array(4) { TreeMap<Int, String>() }
        val shapePerFrame = Array(4) { TreeMap<Int, String>() }

        // Infer "Author - Preset Name" from standard MilkDrop filenames when metadata comments aren't present
        var parsedName = name
        var parsedAuthor = author
        var parsedCategory = category
        var hasExplicitAuthor = false
        if (name.contains(" - ") && (author in setOf("Community", "Imported .milk") || author.endsWith(".zip", ignoreCase = true))) {
            val parts = name.split(" - ", limit = 2)
            if (parts[0].isNotBlank() && parts[1].isNotBlank()) {
                parsedAuthor = parts[0].trim()
                parsedName = parts[1].trim()
            }
        }

        rawText.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("[") || line.startsWith("//") || line.startsWith("#")) {
                if (line.startsWith("// NAME:", ignoreCase = true)) {
                    parsedName = line.substringAfter(":").trim().ifEmpty { parsedName }
                } else if (line.startsWith("// AUTHOR:", ignoreCase = true)) {
                    parsedAuthor = line.substringAfter(":").trim().ifEmpty { parsedAuthor }
                    hasExplicitAuthor = true
                } else if (line.startsWith("// CATEGORY:", ignoreCase = true)) {
                    parsedCategory = line.substringAfter(":").trim().ifEmpty { parsedCategory }
                }
                return@forEach
            }

            val eqIdx = line.indexOf('=')
            if (eqIdx <= 0) return@forEach
            val key = line.substring(0, eqIdx).trim()
            val value = line.substring(eqIdx + 1).trim()
            val lowerKey = key.lowercase()

            when {
                lowerKey.startsWith("per_frame_init_") || lowerKey.startsWith("per_frame_init") -> {
                    val idx = lowerKey.removePrefix("per_frame_init").removePrefix("_").toIntOrNull()
                    if (idx != null) perFrameInitLines[idx] = value.removePrefix("`")
                }
                lowerKey.startsWith("per_frame_") || (lowerKey.startsWith("per_frame") && !lowerKey.contains("init")) -> {
                    val idx = lowerKey.removePrefix("per_frame").removePrefix("_").toIntOrNull()
                    if (idx != null) perFrameLines[idx] = value.removePrefix("`")
                }
                lowerKey.startsWith("per_pixel_") || lowerKey.startsWith("per_pixel") -> {
                    val idx = lowerKey.removePrefix("per_pixel").removePrefix("_").toIntOrNull()
                    if (idx != null) perPixelLines[idx] = value.removePrefix("`")
                }
                lowerKey.startsWith("warp_") -> {
                    val idx = lowerKey.removePrefix("warp_").toIntOrNull()
                    if (idx != null) warpShaderLines[idx] = value.removePrefix("`")
                }
                lowerKey.startsWith("comp_") -> {
                    val idx = lowerKey.removePrefix("comp_").toIntOrNull()
                    if (idx != null) compShaderLines[idx] = value.removePrefix("`")
                }
                lowerKey.startsWith("wave_") && lowerKey.contains("_init") -> {
                    val waveIdx = lowerKey.substringAfter("wave_").substringBefore("_").toIntOrNull()
                    val lineIdx = lowerKey.substringAfter("_init").removePrefix("_").toIntOrNull()
                    if (waveIdx != null && waveIdx in 0..3 && lineIdx != null) {
                        waveInit[waveIdx][lineIdx] = value.removePrefix("`")
                    }
                }
                lowerKey.startsWith("wave_") && lowerKey.contains("_per_frame") -> {
                    val waveIdx = lowerKey.substringAfter("wave_").substringBefore("_").toIntOrNull()
                    val lineIdx = lowerKey.substringAfter("_per_frame").removePrefix("_").toIntOrNull()
                    if (waveIdx != null && waveIdx in 0..3 && lineIdx != null) {
                        wavePerFrame[waveIdx][lineIdx] = value.removePrefix("`")
                    }
                }
                lowerKey.startsWith("wave_") && lowerKey.contains("_per_point") -> {
                    val waveIdx = lowerKey.substringAfter("wave_").substringBefore("_").toIntOrNull()
                    val lineIdx = lowerKey.substringAfter("_per_point").removePrefix("_").toIntOrNull()
                    if (waveIdx != null && waveIdx in 0..3 && lineIdx != null) {
                        wavePerPoint[waveIdx][lineIdx] = value.removePrefix("`")
                    }
                }
                lowerKey.startsWith("shape_") && lowerKey.contains("_init") -> {
                    val shapeIdx = lowerKey.substringAfter("shape_").substringBefore("_").toIntOrNull()
                    val lineIdx = lowerKey.substringAfter("_init").removePrefix("_").toIntOrNull()
                    if (shapeIdx != null && shapeIdx in 0..3 && lineIdx != null) {
                        shapeInit[shapeIdx][lineIdx] = value.removePrefix("`")
                    }
                }
                lowerKey.startsWith("shape_") && lowerKey.contains("_per_frame") -> {
                    val shapeIdx = lowerKey.substringAfter("shape_").substringBefore("_").toIntOrNull()
                    val lineIdx = lowerKey.substringAfter("_per_frame").removePrefix("_").toIntOrNull()
                    if (shapeIdx != null && shapeIdx in 0..3 && lineIdx != null) {
                        shapePerFrame[shapeIdx][lineIdx] = value.removePrefix("`")
                    }
                }
                else -> kv[lowerKey] = value
            }
        }

        fun scalar(k: String): String? = kv[k]?.substringBefore("//")?.trim()?.takeIf { it.isNotEmpty() }
        fun f(k: String, default: Float): Float = scalar(k)?.toFloatOrNull() ?: default
        fun i(k: String, default: Int): Int = scalar(k)?.toFloatOrNull()?.toInt() ?: default
        fun b(k: String, default: Boolean): Boolean = (scalar(k)?.toFloatOrNull() ?: if (default) 1f else 0f) >= 0.5f

        val waves = (0..3).mapNotNull { idx ->
            val p = "wavecode_${idx}_"
            val enabled = b("${p}enabled", false)
            val wi = waveInit[idx].values.joinToString("\n")
            val pf = wavePerFrame[idx].values.joinToString("\n")
            val pp = wavePerPoint[idx].values.joinToString("\n")
            if (!enabled && wi.isBlank() && pf.isBlank() && pp.isBlank()) null
            else CustomWaveConfig(
                index = idx,
                enabled = enabled,
                samples = i("${p}samples", 192).coerceIn(16, 512),
                bSpectrum = b("${p}bspectrum", false),
                bUseDots = b("${p}busedots", false),
                bDrawThick = b("${p}bdrawthick", false),
                bAdditive = b("${p}badditive", false),
                scaling = f("${p}scaling", 1.0f),
                smoothing = f("${p}smoothing", 0.5f),
                r = f("${p}r", 1.0f),
                g = f("${p}g", 1.0f),
                b = f("${p}b", 1.0f),
                a = f("${p}a", 1.0f),
                initCode = wi,
                perFrameCode = pf,
                perPointCode = pp
            )
        }

        val shapes = (0..3).mapNotNull { idx ->
            val p = "shapecode_${idx}_"
            val enabled = b("${p}enabled", false)
            val si = shapeInit[idx].values.joinToString("\n")
            val pf = shapePerFrame[idx].values.joinToString("\n")
            if (!enabled && si.isBlank() && pf.isBlank()) null
            else CustomShapeConfig(
                index = idx,
                enabled = enabled,
                sides = i("${p}sides", 4).coerceIn(3, 64),
                additive = b("${p}additive", false),
                thickOutline = b("${p}thickoutline", false),
                textured = b("${p}textured", false),
                numInst = i("${p}num_inst", 1).coerceIn(1, 128),
                x = f("${p}x", 0.5f),
                y = f("${p}y", 0.5f),
                rad = f("${p}rad", 0.1f),
                ang = f("${p}ang", 0.0f),
                texAng = f("${p}tex_ang", 0.0f),
                texZoom = f("${p}tex_zoom", 1.0f),
                r = f("${p}r", 1.0f),
                g = f("${p}g", 0.0f),
                b = f("${p}b", 0.0f),
                a = f("${p}a", 1.0f),
                r2 = f("${p}r2", 0.0f),
                g2 = f("${p}g2", 1.0f),
                b2 = f("${p}b2", 0.0f),
                a2 = f("${p}a2", 0.0f),
                borderR = f("${p}border_r", 1.0f),
                borderG = f("${p}border_g", 1.0f),
                borderB = f("${p}border_b", 1.0f),
                borderA = f("${p}border_a", 0.0f),
                initCode = si,
                perFrameCode = pf
            )
        }

        val psVer = i("psversion", 0)
        val psWarp = i("psversion_warp", psVer)
        val psComp = i("psversion_comp", psVer)
        val warpCode = warpShaderLines.values.joinToString("\n")
        val compCode = compShaderLines.values.joinToString("\n")
        if (!hasExplicitAuthor && (psVer >= 2 || warpCode.isNotBlank() || compCode.isNotBlank()) && parsedCategory == "Imported") {
            parsedCategory = "MilkDrop 2"
        }

        return MilkPreset(
            id = id,
            name = parsedName,
            author = parsedAuthor,
            category = parsedCategory,
            rating = f("frating", 4.5f),
            fDecay = f("fdecay", 0.98f).coerceIn(0.5f, 1.0f),
            fGammaAdj = f("fgammaadj", 1.5f).coerceIn(0.35f, 4.0f),
            fVideoEchoZoom = f("fvideoechozoom", 1.0f),
            fVideoEchoAlpha = f("fvideoechoalpha", 0.0f).coerceIn(0f, 1f),
            nVideoEchoOrientation = i("nvideoechoorientation", 0).coerceIn(0, 3),
            nWaveMode = i("nwavemode", 0).coerceIn(0, 7),
            bAdditiveWaves = b("badditivewaves", false),
            bWaveDots = b("bwavedots", false),
            bWaveThick = b("bwavethick", false),
            bModWaveAlphaByVolume = b("bmodwavealphabyvolume", false),
            bMaximizeWaveColor = b("bmaximizewavecolor", true),
            bTexWrap = b("btexwrap", true),
            bDarkenCenter = b("bdarkencenter", false),
            bMotionVectorsOn = b("bmotionvectorson", true),
            bBrighten = b("bbrighten", false),
            bDarken = b("bdarken", false),
            bSolarize = b("bsolarize", false),
            bInvert = b("binvert", false),
            fWaveAlpha = f("fwavealpha", 1.0f),
            fWaveScale = f("fwavescale", 1.0f),
            fWaveSmoothing = f("fwavesmoothing", 0.75f).coerceIn(0f, 0.99f),
            fWaveParam = f("fwaveparam", 0.0f),
            fModWaveAlphaStart = f("fmodwavealphastart", 0.75f),
            fModWaveAlphaEnd = f("fmodwavealphaend", 0.95f),
            fWarpAnimSpeed = f("fwarpanimspeed", 1.0f),
            fWarpScale = f("fwarpscale", 1.0f),
            fZoomExponent = f("fzoomexponent", 1.0f),
            fShader = f("fshader", 0.0f),
            zoom = f("zoom", 1.0f),
            rot = f("rot", 0.0f),
            cx = f("cx", 0.5f),
            cy = f("cy", 0.5f),
            dx = f("dx", 0.0f),
            dy = f("dy", 0.0f),
            warp = f("warp", 0.01f),
            sx = f("sx", 1.0f),
            sy = f("sy", 1.0f),
            waveR = f("wave_r", 1.0f),
            waveG = f("wave_g", 1.0f),
            waveB = f("wave_b", 1.0f),
            waveX = f("wave_x", 0.5f),
            waveY = f("wave_y", 0.5f),
            obSize = f("ob_size", 0.01f),
            obR = f("ob_r", 0.0f),
            obG = f("ob_g", 0.0f),
            obB = f("ob_b", 0.0f),
            obA = f("ob_a", 0.0f),
            ibSize = f("ib_size", 0.01f),
            ibR = f("ib_r", 0.25f),
            ibG = f("ib_g", 0.25f),
            ibB = f("ib_b", 0.25f),
            ibA = f("ib_a", 0.0f),
            nMotionVectorsX = f("nmotionvectorsx", 12.0f),
            nMotionVectorsY = f("nmotionvectorsy", 9.0f),
            mvDx = f("mv_dx", 0.0f),
            mvDy = f("mv_dy", 0.0f),
            mvL = f("mv_l", 0.9f),
            mvR = f("mv_r", 1.0f),
            mvG = f("mv_g", 1.0f),
            mvB = f("mv_b", 1.0f),
            mvA = f("mv_a", 0.0f),
            perFrameInitCode = perFrameInitLines.values.joinToString("\n"),
            perFrameCode = perFrameLines.values.joinToString("\n"),
            perPixelCode = perPixelLines.values.joinToString("\n"),
            customWaves = waves,
            customShapes = shapes,
            psVersion = psVer,
            psVersionWarp = psWarp,
            psVersionComp = psComp,
            warpShaderCode = warpCode,
            compShaderCode = compCode,
            rawSource = rawText,
            isUserImported = isUserImported
        )
    }

    fun toMilkText(preset: MilkPreset): String {
        val sb = StringBuilder()
        sb.appendLine("// NAME: ${preset.name}")
        sb.appendLine("// AUTHOR: ${preset.author}")
        sb.appendLine("// CATEGORY: ${preset.category}")
        if (preset.psVersion > 0) sb.appendLine("MILKDROP_PRESET_VERSION=201")
        if (preset.psVersion > 0) sb.appendLine("PSVERSION=${preset.psVersion}")
        if (preset.psVersionWarp > 0) sb.appendLine("PSVERSION_WARP=${preset.psVersionWarp}")
        if (preset.psVersionComp > 0) sb.appendLine("PSVERSION_COMP=${preset.psVersionComp}")
        sb.appendLine("[preset00]")
        sb.appendLine("fRating=${preset.rating}")
        sb.appendLine("fGammaAdj=${preset.fGammaAdj}")
        sb.appendLine("fDecay=${preset.fDecay}")
        sb.appendLine("fVideoEchoZoom=${preset.fVideoEchoZoom}")
        sb.appendLine("fVideoEchoAlpha=${preset.fVideoEchoAlpha}")
        sb.appendLine("nVideoEchoOrientation=${preset.nVideoEchoOrientation}")
        sb.appendLine("nWaveMode=${preset.nWaveMode}")
        sb.appendLine("bAdditiveWaves=${if (preset.bAdditiveWaves) 1 else 0}")
        sb.appendLine("bWaveDots=${if (preset.bWaveDots) 1 else 0}")
        sb.appendLine("bWaveThick=${if (preset.bWaveThick) 1 else 0}")
        sb.appendLine("bModWaveAlphaByVolume=${if (preset.bModWaveAlphaByVolume) 1 else 0}")
        sb.appendLine("bMaximizeWaveColor=${if (preset.bMaximizeWaveColor) 1 else 0}")
        sb.appendLine("bTexWrap=${if (preset.bTexWrap) 1 else 0}")
        sb.appendLine("bDarkenCenter=${if (preset.bDarkenCenter) 1 else 0}")
        sb.appendLine("bMotionVectorsOn=${if (preset.bMotionVectorsOn) 1 else 0}")
        sb.appendLine("bBrighten=${if (preset.bBrighten) 1 else 0}")
        sb.appendLine("bDarken=${if (preset.bDarken) 1 else 0}")
        sb.appendLine("bSolarize=${if (preset.bSolarize) 1 else 0}")
        sb.appendLine("bInvert=${if (preset.bInvert) 1 else 0}")
        sb.appendLine("fWaveAlpha=${preset.fWaveAlpha}")
        sb.appendLine("fWaveScale=${preset.fWaveScale}")
        sb.appendLine("fWaveSmoothing=${preset.fWaveSmoothing}")
        sb.appendLine("fWaveParam=${preset.fWaveParam}")
        sb.appendLine("fModWaveAlphaStart=${preset.fModWaveAlphaStart}")
        sb.appendLine("fModWaveAlphaEnd=${preset.fModWaveAlphaEnd}")
        sb.appendLine("fWarpAnimSpeed=${preset.fWarpAnimSpeed}")
        sb.appendLine("fWarpScale=${preset.fWarpScale}")
        sb.appendLine("fZoomExponent=${preset.fZoomExponent}")
        sb.appendLine("fShader=${preset.fShader}")
        sb.appendLine("zoom=${preset.zoom}")
        sb.appendLine("rot=${preset.rot}")
        sb.appendLine("cx=${preset.cx}")
        sb.appendLine("cy=${preset.cy}")
        sb.appendLine("dx=${preset.dx}")
        sb.appendLine("dy=${preset.dy}")
        sb.appendLine("warp=${preset.warp}")
        sb.appendLine("sx=${preset.sx}")
        sb.appendLine("sy=${preset.sy}")
        sb.appendLine("wave_r=${preset.waveR}")
        sb.appendLine("wave_g=${preset.waveG}")
        sb.appendLine("wave_b=${preset.waveB}")
        sb.appendLine("wave_x=${preset.waveX}")
        sb.appendLine("wave_y=${preset.waveY}")
        sb.appendLine("ob_size=${preset.obSize}")
        sb.appendLine("ob_r=${preset.obR}")
        sb.appendLine("ob_g=${preset.obG}")
        sb.appendLine("ob_b=${preset.obB}")
        sb.appendLine("ob_a=${preset.obA}")
        sb.appendLine("ib_size=${preset.ibSize}")
        sb.appendLine("ib_r=${preset.ibR}")
        sb.appendLine("ib_g=${preset.ibG}")
        sb.appendLine("ib_b=${preset.ibB}")
        sb.appendLine("ib_a=${preset.ibA}")
        sb.appendLine("nMotionVectorsX=${preset.nMotionVectorsX}")
        sb.appendLine("nMotionVectorsY=${preset.nMotionVectorsY}")
        sb.appendLine("mv_dx=${preset.mvDx}")
        sb.appendLine("mv_dy=${preset.mvDy}")
        sb.appendLine("mv_l=${preset.mvL}")
        sb.appendLine("mv_r=${preset.mvR}")
        sb.appendLine("mv_g=${preset.mvG}")
        sb.appendLine("mv_b=${preset.mvB}")
        sb.appendLine("mv_a=${preset.mvA}")

        preset.customWaves.forEach { w ->
            val p = "wavecode_${w.index}_"
            sb.appendLine("${p}enabled=${if (w.enabled) 1 else 0}")
            sb.appendLine("${p}samples=${w.samples}")
            sb.appendLine("${p}bSpectrum=${if (w.bSpectrum) 1 else 0}")
            sb.appendLine("${p}bUseDots=${if (w.bUseDots) 1 else 0}")
            sb.appendLine("${p}bDrawThick=${if (w.bDrawThick) 1 else 0}")
            sb.appendLine("${p}bAdditive=${if (w.bAdditive) 1 else 0}")
            sb.appendLine("${p}scaling=${w.scaling}")
            sb.appendLine("${p}smoothing=${w.smoothing}")
            sb.appendLine("${p}r=${w.r}")
            sb.appendLine("${p}g=${w.g}")
            sb.appendLine("${p}b=${w.b}")
            sb.appendLine("${p}a=${w.a}")
            w.initCode.lines().filter { it.isNotBlank() }.forEachIndexed { idx, line ->
                sb.appendLine("wave_${w.index}_init${idx + 1}=$line")
            }
            w.perFrameCode.lines().filter { it.isNotBlank() }.forEachIndexed { idx, line ->
                sb.appendLine("wave_${w.index}_per_frame${idx + 1}=$line")
            }
            w.perPointCode.lines().filter { it.isNotBlank() }.forEachIndexed { idx, line ->
                sb.appendLine("wave_${w.index}_per_point${idx + 1}=$line")
            }
        }

        preset.customShapes.forEach { s ->
            val p = "shapecode_${s.index}_"
            sb.appendLine("${p}enabled=${if (s.enabled) 1 else 0}")
            sb.appendLine("${p}sides=${s.sides}")
            sb.appendLine("${p}additive=${if (s.additive) 1 else 0}")
            sb.appendLine("${p}thickOutline=${if (s.thickOutline) 1 else 0}")
            sb.appendLine("${p}textured=${if (s.textured) 1 else 0}")
            sb.appendLine("${p}num_inst=${s.numInst}")
            sb.appendLine("${p}x=${s.x}")
            sb.appendLine("${p}y=${s.y}")
            sb.appendLine("${p}rad=${s.rad}")
            sb.appendLine("${p}ang=${s.ang}")
            sb.appendLine("${p}tex_ang=${s.texAng}")
            sb.appendLine("${p}tex_zoom=${s.texZoom}")
            sb.appendLine("${p}r=${s.r}")
            sb.appendLine("${p}g=${s.g}")
            sb.appendLine("${p}b=${s.b}")
            sb.appendLine("${p}a=${s.a}")
            sb.appendLine("${p}r2=${s.r2}")
            sb.appendLine("${p}g2=${s.g2}")
            sb.appendLine("${p}b2=${s.b2}")
            sb.appendLine("${p}a2=${s.a2}")
            sb.appendLine("${p}border_r=${s.borderR}")
            sb.appendLine("${p}border_g=${s.borderG}")
            sb.appendLine("${p}border_b=${s.borderB}")
            sb.appendLine("${p}border_a=${s.borderA}")
            s.initCode.lines().filter { it.isNotBlank() }.forEachIndexed { idx, line ->
                sb.appendLine("shape_${s.index}_init${idx + 1}=$line")
            }
            s.perFrameCode.lines().filter { it.isNotBlank() }.forEachIndexed { idx, line ->
                sb.appendLine("shape_${s.index}_per_frame${idx + 1}=$line")
            }
        }

        preset.perFrameInitCode.lines().filter { it.isNotBlank() }.forEachIndexed { idx, line ->
            sb.appendLine("per_frame_init_${idx + 1}=$line")
        }
        preset.perFrameCode.lines().filter { it.isNotBlank() }.forEachIndexed { idx, line ->
            sb.appendLine("per_frame_${idx + 1}=$line")
        }
        preset.perPixelCode.lines().filter { it.isNotBlank() }.forEachIndexed { idx, line ->
            sb.appendLine("per_pixel_${idx + 1}=$line")
        }
        preset.warpShaderCode.lines().filter { it.isNotBlank() }.forEachIndexed { idx, line ->
            sb.appendLine("warp_${idx + 1}=`$line")
        }
        preset.compShaderCode.lines().filter { it.isNotBlank() }.forEachIndexed { idx, line ->
            sb.appendLine("comp_${idx + 1}=`$line")
        }
        return sb.toString()
    }
}
