package com.example.geiss.engine

/**
 * Curated collection of built-in authentic `.milk` presets inspired by classic Geiss & MilkDrop releases.
 * Each preset is defined as real `.milk` INI source code and parsed/compiled at runtime.
 */
object MilkPresets {

    val builtInPresets: List<MilkPreset> by lazy {
        listOf(
            MilkPresetParser.parse(
                rawText = PRESET_GEISS_CLASSIC_TUNNEL,
                id = "builtin_geiss_tunnel",
                name = "Geiss — Cosmic Tunnel",
                author = "Ryan Geiss (Port)",
                category = "Classic"
            ),
            MilkPresetParser.parse(
                rawText = PRESET_KALEIDOSCOPE_MANDALA,
                id = "builtin_kaleido_mandala",
                name = "MilkDrop — Kaleidoscope Mandala",
                author = "Geiss / Rovastar",
                category = "Psychedelic"
            ),
            MilkPresetParser.parse(
                rawText = PRESET_ELECTRIC_LISSAJOUS,
                id = "builtin_electric_lissajous",
                name = "Geiss — Electric Lissajous",
                author = "Geiss Engine",
                category = "Scope"
            ),
            MilkPresetParser.parse(
                rawText = PRESET_EMERALD_VORTEX,
                id = "builtin_emerald_vortex",
                name = "Rovastar — Emerald Vortex",
                author = "Rovastar (Port)",
                category = "Vortex"
            ),
            MilkPresetParser.parse(
                rawText = PRESET_PLASMA_HYPERCUBE,
                id = "builtin_plasma_hypercube",
                name = "Geiss — Plasma Hypercube",
                author = "GeissDrop Studio",
                category = "Geometric"
            ),
            MilkPresetParser.parse(
                rawText = PRESET_LIQUID_AURORA,
                id = "builtin_liquid_aurora",
                name = "Flexi — Liquid Aurora",
                author = "Flexi (Port)",
                category = "Ambient"
            ),
            MilkPresetParser.parse(
                rawText = PRESET_STARBURST_SUPERNOVA,
                id = "builtin_starburst_supernova",
                name = "Zylot — Starburst Supernova",
                author = "Zylot (Port)",
                category = "Bass Reactor"
            ),
            MilkPresetParser.parse(
                rawText = PRESET_NEON_CIRCUITRY,
                id = "builtin_neon_circuitry",
                name = "Krash — Neon Circuitry",
                author = "Krash (Port)",
                category = "Geometric"
            ),
            MilkPresetParser.parse(
                rawText = PRESET_DEEP_OCEAN,
                id = "builtin_deep_ocean",
                name = "Geiss — Deep Ocean Resonance",
                author = "Geiss Engine",
                category = "Ambient"
            ),
            MilkPresetParser.parse(
                rawText = PRESET_HYPERSPACE_REACTOR,
                id = "builtin_hyperspace_reactor",
                name = "Beat Reactor — Hyperspace",
                author = "GeissDrop Studio",
                category = "Bass Reactor"
            )
        )
    }

    private const val PRESET_GEISS_CLASSIC_TUNNEL = """
[preset00]
fRating=5.0
fGammaAdj=1.65
fDecay=0.985
fVideoEchoZoom=1.02
fVideoEchoAlpha=0.35
nVideoEchoOrientation=3
nWaveMode=0
bAdditiveWaves=1
bWaveDots=0
bWaveThick=1
bModWaveAlphaByVolume=0
bMaximizeWaveColor=1
bTexWrap=1
bDarkenCenter=1
fWaveAlpha=1.0
fWaveScale=1.15
fWaveSmoothing=0.72
fWaveParam=0.15
fWarpAnimSpeed=1.4
fWarpScale=1.8
fZoomExponent=1.02
zoom=1.035
rot=0.015
cx=0.5
cy=0.5
warp=0.18
wave_r=0.25
wave_g=0.85
wave_b=1.0
ob_size=0.008
ob_r=0.1
ob_g=0.0
ob_b=0.25
ob_a=0.25
nMotionVectorsX=16
nMotionVectorsY=12
mv_l=0.6
mv_r=0.1
mv_g=0.9
mv_b=1.0
mv_a=0.35
per_frame_1=wave_r = 0.55 + 0.45*sin(time*1.3 + bass_att);
per_frame_2=wave_g = 0.55 + 0.45*sin(time*0.9 + mid_att + 2.1);
per_frame_3=wave_b = 0.65 + 0.35*cos(time*1.7 + treb_att);
per_frame_4=rot = 0.025*sin(time*0.45) + 0.015*(bass - bass_att);
per_frame_5=zoom = 1.02 + 0.035*max(0, bass - 0.8);
per_frame_6=cx = 0.5 + 0.08*sin(time*0.7);
per_frame_7=cy = 0.5 + 0.08*cos(time*0.6);
per_frame_8=wave_x = cx;
per_frame_9=wave_y = cy;
per_frame_10=mv_dx = 0.02*sin(time);
per_frame_11=mv_dy = 0.02*cos(time*1.1);
per_pixel_1=zoom = zoom + 0.03*sin(rad*6.0 - time*2.2);
per_pixel_2=rot = rot + 0.02*cos(ang*3.0 + time*0.8);
"""

    private const val PRESET_KALEIDOSCOPE_MANDALA = """
[preset00]
fRating=5.0
fGammaAdj=1.55
fDecay=0.975
fVideoEchoZoom=1.00
fVideoEchoAlpha=0.45
nVideoEchoOrientation=2
nWaveMode=5
bAdditiveWaves=1
bWaveThick=1
bMaximizeWaveColor=1
bTexWrap=1
bDarkenCenter=0
fWaveAlpha=1.0
fWaveScale=1.35
fWaveSmoothing=0.65
fWarpAnimSpeed=1.6
fWarpScale=2.4
zoom=1.01
rot=0.0
warp=0.32
ob_size=0.012
ob_r=0.8
ob_g=0.15
ob_b=0.6
ob_a=0.35
per_frame_1=q1 = time*0.6 + bass_att*0.4;
per_frame_2=wave_r = 0.5 + 0.5*sin(time*1.8);
per_frame_3=wave_g = 0.5 + 0.5*sin(time*1.2 + 2.09);
per_frame_4=wave_b = 0.5 + 0.5*sin(time*1.5 + 4.18);
per_frame_5=zoom = 1.00 + 0.025*sin(time*0.9) + 0.02*max(0, mid - mid_att);
per_frame_6=ob_r = wave_r*0.5;
per_frame_7=ob_b = wave_b*0.7;
per_pixel_1=k = sin(ang*6.0 + q1);
per_pixel_2=zoom = zoom + 0.045*k*rad;
per_pixel_3=rot = rot + 0.035*cos(rad*8.0 - time*2.0)*sin(ang*3.0);
wavecode_0_enabled=1
wavecode_0_samples=160
wavecode_0_bDrawThick=1
wavecode_0_bAdditive=1
wavecode_0_r=0.2
wavecode_0_g=0.95
wavecode_0_b=1.0
wavecode_0_a=0.85
wave_0_per_frame1=t1 = time*1.5;
wave_0_per_point1=a_ang = sample*6.28318*2.0 + t1;
wave_0_per_point2=rr = 0.22 + 0.12*sin(sample*18.84 + t1) + value1*0.18;
wave_0_per_point3=x = 0.5 + rr*cos(a_ang);
wave_0_per_point4=y = 0.5 + rr*sin(a_ang);
wave_0_per_point5=r = 0.5 + 0.5*sin(sample*6.28 + time);
wave_0_per_point6=g = 0.5 + 0.5*cos(sample*6.28 - time);
wave_0_per_point7=b = 1.0;
"""

    private const val PRESET_ELECTRIC_LISSAJOUS = """
[preset00]
fRating=4.8
fGammaAdj=1.6
fDecay=0.988
fVideoEchoZoom=1.01
fVideoEchoAlpha=0.28
nVideoEchoOrientation=1
nWaveMode=1
bAdditiveWaves=1
bWaveThick=1
bMaximizeWaveColor=1
bTexWrap=1
fWaveAlpha=1.0
fWaveScale=1.65
fWaveSmoothing=0.55
fWaveParam=0.25
zoom=0.992
rot=0.008
warp=0.06
dx=0.002
dy=-0.001
per_frame_1=wave_r = 0.2 + 0.8*above(bass, bass_att*1.1);
per_frame_2=wave_g = 0.85 + 0.15*sin(time*2.0);
per_frame_3=wave_b = 1.0;
per_frame_4=rot = 0.012*sin(time*0.5);
per_frame_5=dx = 0.006*cos(time*0.8);
per_frame_6=dy = 0.006*sin(time*0.7);
per_frame_7=wave_mystery = 0.4*sin(time*0.35);
per_pixel_1=zoom = zoom + 0.015*cos(rad*5.0 - time);
per_pixel_2=dx = dx + 0.004*sin(y*12.0 + time*2.0);
"""

    private const val PRESET_EMERALD_VORTEX = """
[preset00]
fRating=4.9
fGammaAdj=1.55
fDecay=0.98
fVideoEchoZoom=0.99
fVideoEchoAlpha=0.30
nVideoEchoOrientation=0
nWaveMode=6
bAdditiveWaves=1
bWaveThick=1
bMaximizeWaveColor=1
bTexWrap=1
bDarkenCenter=1
fWaveAlpha=0.95
fWaveScale=1.25
fWaveSmoothing=0.7
fZoomExponent=1.35
zoom=1.03
rot=0.04
warp=0.14
ib_size=0.01
ib_r=0.1
ib_g=0.95
ib_b=0.5
ib_a=0.22
per_frame_1=rot = 0.045 + 0.03*sin(time*0.6) + 0.02*(treb - treb_att);
per_frame_2=zoom = 1.02 + 0.025*(bass_att - 0.5);
per_frame_3=wave_r = 0.15 + 0.4*sin(time*0.9);
per_frame_4=wave_g = 0.95;
per_frame_5=wave_b = 0.45 + 0.45*cos(time*1.3);
per_frame_6=ib_a = 0.12 + 0.25*max(0, bass - 1.0);
per_pixel_1=rot = rot + 0.08*(1.0 - rad)*sin(time*0.7 + rad*4.0);
per_pixel_2=zoom = zoom + 0.02*(rad - 0.4)*sin(ang*4.0 + time);
"""

    private const val PRESET_PLASMA_HYPERCUBE = """
[preset00]
fRating=4.8
fGammaAdj=1.7
fDecay=0.972
fVideoEchoZoom=1.03
fVideoEchoAlpha=0.38
nVideoEchoOrientation=3
nWaveMode=3
bAdditiveWaves=1
bWaveThick=1
bTexWrap=1
fWaveAlpha=0.9
fWaveScale=1.1
fWaveSmoothing=0.6
zoom=1.025
rot=0.01
warp=0.12
nMotionVectorsX=14
nMotionVectorsY=10
mv_l=0.8
mv_r=1.0
mv_g=0.2
mv_b=0.7
mv_a=0.45
per_frame_1=wave_r = 1.0;
per_frame_2=wave_g = 0.25 + 0.6*sin(time*1.6);
per_frame_3=wave_b = 0.75 + 0.25*cos(time*2.1);
per_frame_4=rot = 0.015*sin(time*0.8);
per_frame_5=mv_dx = 0.03*cos(time*1.2);
per_frame_6=mv_dy = 0.03*sin(time*1.2);
per_frame_7=invert = above(bass, bass_att*1.65);
per_pixel_1=sx = 1.0 + 0.02*sin(x*10.0 + time*2.0);
per_pixel_2=sy = 1.0 + 0.02*cos(y*10.0 - time*2.0);
shapecode_0_enabled=1
shapecode_0_sides=4
shapecode_0_additive=1
shapecode_0_thickOutline=1
shapecode_0_rad=0.26
shapecode_0_r=0.0
shapecode_0_g=0.95
shapecode_0_b=1.0
shapecode_0_a=0.65
shapecode_0_r2=1.0
shapecode_0_g2=0.15
shapecode_0_b2=0.65
shapecode_0_a2=0.0
shapecode_0_border_r=0.2
shapecode_0_border_g=1.0
shapecode_0_border_b=1.0
shapecode_0_border_a=0.85
shape_0_per_frame1=ang = time*1.2 + bass_att*0.5;
shape_0_per_frame2=rad = 0.18 + 0.12*min(1.5, bass);
shape_0_per_frame3=x = 0.5 + 0.12*sin(time*0.7);
shape_0_per_frame4=y = 0.5 + 0.12*cos(time*0.9);
shapecode_1_enabled=1
shapecode_1_sides=6
shapecode_1_additive=1
shapecode_1_rad=0.16
shapecode_1_r=1.0
shapecode_1_g=0.2
shapecode_1_b=0.65
shapecode_1_a=0.7
shapecode_1_r2=0.3
shapecode_1_g2=0.0
shapecode_1_b2=1.0
shapecode_1_a2=0.0
shapecode_1_border_r=1.0
shapecode_1_border_g=0.5
shapecode_1_border_b=0.9
shapecode_1_border_a=0.9
shape_1_per_frame1=ang = -time*1.6;
shape_1_per_frame2=rad = 0.12 + 0.08*min(1.5, treb);
shape_1_per_frame3=x = 0.5 - 0.12*sin(time*0.7);
shape_1_per_frame4=y = 0.5 - 0.12*cos(time*0.9);
"""

    private const val PRESET_LIQUID_AURORA = """
[preset00]
fRating=4.9
fGammaAdj=1.5
fDecay=0.986
fVideoEchoZoom=1.015
fVideoEchoAlpha=0.32
nVideoEchoOrientation=2
nWaveMode=7
bAdditiveWaves=1
bWaveThick=1
bMaximizeWaveColor=1
bTexWrap=1
fWaveAlpha=1.0
fWaveScale=1.45
fWaveSmoothing=0.82
zoom=1.008
rot=0.0
warp=0.26
fWarpAnimSpeed=0.85
fWarpScale=1.5
per_frame_1=wave_r = 0.25 + 0.35*sin(time*0.6);
per_frame_2=wave_g = 0.75 + 0.25*sin(time*0.8 + 1.2);
per_frame_3=wave_b = 0.85 + 0.15*cos(time*0.5);
per_frame_4=dy = -0.008 - 0.004*sin(time*0.4);
per_frame_5=dx = 0.005*sin(time*0.55);
per_pixel_1=dx = dx + 0.008*sin(y*9.0 + time*1.4);
per_pixel_2=dy = dy + 0.006*cos(x*7.0 - time*1.1);
per_pixel_3=zoom = zoom + 0.01*sin(rad*4.0 + time);
"""

    private const val PRESET_STARBURST_SUPERNOVA = """
[preset00]
fRating=4.9
fGammaAdj=1.75
fDecay=0.974
fVideoEchoZoom=1.04
fVideoEchoAlpha=0.40
nVideoEchoOrientation=0
nWaveMode=0
bAdditiveWaves=1
bWaveThick=1
bWaveDots=0
bMaximizeWaveColor=1
bTexWrap=1
bDarkenCenter=1
fWaveAlpha=1.0
fWaveScale=1.6
fWaveSmoothing=0.5
zoom=1.05
rot=0.01
warp=0.22
per_frame_1=beat_hit = above(bass, bass_att*1.25);
per_frame_2=zoom = 1.03 + 0.07*beat_hit + 0.02*sin(time*2.0);
per_frame_3=rot = 0.02*sin(time*0.7) + 0.03*beat_hit;
per_frame_4=wave_r = 1.0;
per_frame_5=wave_g = 0.55 + 0.45*sin(time*2.2);
per_frame_6=wave_b = 0.15 + 0.75*beat_hit;
per_pixel_1=zoom = zoom + 0.06*(1.0 - rad)*sin(ang*8.0 + time*3.0);
per_pixel_2=warp = warp + 0.25*sin(rad*10.0 - time*4.0);
wavecode_0_enabled=1
wavecode_0_samples=128
wavecode_0_bAdditive=1
wavecode_0_bDrawThick=1
wave_0_per_frame1=t1 = time*2.5;
wave_0_per_point1=sp = sample*6.28318;
wave_0_per_point2=spike = 0.15 + 0.22*abs(sin(sp*4.0 + t1)) + 0.25*abs(value1);
wave_0_per_point3=x = 0.5 + spike*cos(sp + t1*0.3);
wave_0_per_point4=y = 0.5 + spike*sin(sp + t1*0.3);
wave_0_per_point5=r = 1.0;
wave_0_per_point6=g = 0.35 + 0.65*sample;
wave_0_per_point7=b = 0.2 + 0.8*(1.0 - sample);
wave_0_per_point8=a = 0.9;
"""

    private const val PRESET_NEON_CIRCUITRY = """
[preset00]
fRating=4.7
fGammaAdj=1.6
fDecay=0.98
fVideoEchoZoom=1.0
fVideoEchoAlpha=0.3
nVideoEchoOrientation=1
nWaveMode=4
bAdditiveWaves=1
bWaveThick=1
bTexWrap=1
fWaveAlpha=1.0
fWaveScale=1.2
fWaveSmoothing=0.65
zoom=1.015
rot=0.0
warp=0.02
ob_size=0.015
ob_r=0.0
ob_g=0.9
ob_b=1.0
ob_a=0.3
per_frame_1=wave_r = 0.1 + 0.9*above(treb, treb_att*1.2);
per_frame_2=wave_g = 0.95;
per_frame_3=wave_b = 1.0;
per_frame_4=rot = 0.008*sin(int(time*2.0));
per_pixel_1=gx = int(x*10.0)/10.0;
per_pixel_2=gy = int(y*10.0)/10.0;
per_pixel_3=dx = 0.006*sin(gx*20.0 + time*2.5);
per_pixel_4=dy = 0.006*cos(gy*20.0 - time*2.5);
per_pixel_5=zoom = 1.015 + 0.02*sin((gx+gy)*12.0 + time);
"""

    private const val PRESET_DEEP_OCEAN = """
[preset00]
fRating=4.8
fGammaAdj=1.45
fDecay=0.988
fVideoEchoZoom=1.02
fVideoEchoAlpha=0.25
nVideoEchoOrientation=0
nWaveMode=2
bAdditiveWaves=1
bWaveThick=1
bWaveDots=0
bTexWrap=1
fWaveAlpha=0.9
fWaveScale=1.35
fWaveSmoothing=0.85
zoom=1.006
rot=0.004
warp=0.2
fWarpAnimSpeed=0.6
fWarpScale=1.2
per_frame_1=wave_r = 0.08 + 0.2*sin(time*0.7);
per_frame_2=wave_g = 0.65 + 0.3*sin(time*0.5 + 1.0);
per_frame_3=wave_b = 0.95;
per_frame_4=rot = 0.006*sin(time*0.3);
per_frame_5=zoom = 1.005 + 0.015*mid_att;
per_pixel_1=dx = 0.005*sin(y*8.0 + time*1.2);
per_pixel_2=dy = 0.005*cos(x*8.0 + time*0.9);
"""

    private const val PRESET_HYPERSPACE_REACTOR = """
[preset00]
fRating=5.0
fGammaAdj=1.7
fDecay=0.976
fVideoEchoZoom=1.05
fVideoEchoAlpha=0.42
nVideoEchoOrientation=3
nWaveMode=6
bAdditiveWaves=1
bWaveThick=1
bMaximizeWaveColor=1
bTexWrap=1
bDarkenCenter=1
fWaveAlpha=1.0
fWaveScale=1.4
fWaveSmoothing=0.6
zoom=1.06
rot=0.02
warp=0.15
per_frame_1=q1 = bass/max(0.2, bass_att);
per_frame_2=zoom = 1.04 + 0.06*max(0, q1 - 1.0);
per_frame_3=rot = 0.025*sin(time*0.8) + 0.02*(treb - treb_att);
per_frame_4=wave_r = 0.9 + 0.1*sin(time*3.0);
per_frame_5=wave_g = 0.35 + 0.65*max(0, mid - 0.5);
per_frame_6=wave_b = 1.0;
per_frame_7=solarize = above(q1, 1.55);
per_pixel_1=zoom = zoom + 0.04*rad*sin(ang*5.0 - time*3.0);
per_pixel_2=rot = rot + 0.025*cos(rad*6.0 + time*2.0);
shapecode_0_enabled=1
shapecode_0_sides=32
shapecode_0_additive=1
shapecode_0_thickOutline=1
shapecode_0_rad=0.14
shapecode_0_r=0.0
shapecode_0_g=0.95
shapecode_0_b=1.0
shapecode_0_a=0.35
shapecode_0_r2=1.0
shapecode_0_g2=0.1
shapecode_0_b2=0.7
shapecode_0_a2=0.0
shapecode_0_border_r=0.4
shapecode_0_border_g=1.0
shapecode_0_border_b=1.0
shapecode_0_border_a=0.8
shape_0_per_frame1=rad = 0.08 + 0.09*min(1.5, bass);
"""
}
