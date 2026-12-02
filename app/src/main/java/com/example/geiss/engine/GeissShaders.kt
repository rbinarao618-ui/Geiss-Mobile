package com.example.geiss.engine

/**
 * High-performance OpenGL ES 2.0 GLSL Shaders for Geiss / MilkDrop.
 * Moves spatial warp field displacement to the GPU fragment shader and avoids
 * costly per-pixel pow() when gamma is neutral.
 */
object GeissShaders {

    const val WARP_VERTEX = """
        attribute vec2 aPosition;
        attribute vec2 aTexCoord;
        varying vec2 vTexCoord;
        void main() {
            vTexCoord = aTexCoord;
            gl_Position = vec4(aPosition, 0.0, 1.0);
        }
    """

    const val WARP_FRAGMENT = """
        precision mediump float;
        uniform sampler2D uPrevTex;
        uniform float uDecay;
        uniform float uDarkenCenter;
        uniform float uWarpAmount;
        uniform float uWarpTime;
        uniform float uWarpScale;
        varying vec2 vTexCoord;
        void main() {
            vec2 uv = vTexCoord;
            if (uWarpAmount != 0.0) {
                float s = uWarpScale * 4.0;
                uv.x += uWarpAmount * sin(uWarpTime * 1.13 + (uv.y * 3.1 + uv.x * 1.7) * s);
                uv.y += uWarpAmount * cos(uWarpTime * 0.97 + (uv.x * 3.3 - uv.y * 1.9) * s);
            }
            vec4 c = texture2D(uPrevTex, uv);
            float centerFactor = 1.0;
            if (uDarkenCenter > 0.5) {
                vec2 d = uv - vec2(0.5, 0.5);
                centerFactor = clamp(0.97 + 0.06 * length(d), 0.96, 1.0);
            }
            gl_FragColor = vec4(c.rgb * uDecay * centerFactor, 1.0);
        }
    """

    const val COLOR_VERTEX = """
        attribute vec2 aPosition;
        attribute vec4 aColor;
        uniform float uPointSize;
        varying vec4 vColor;
        void main() {
            vColor = aColor;
            gl_PointSize = uPointSize;
            gl_Position = vec4(aPosition, 0.0, 1.0);
        }
    """

    const val COLOR_FRAGMENT = """
        precision mediump float;
        varying vec4 vColor;
        void main() {
            gl_FragColor = vColor;
        }
    """

    const val COMPOSITE_VERTEX = """
        attribute vec2 aPosition;
        attribute vec2 aTexCoord;
        varying vec2 vTexCoord;
        void main() {
            vTexCoord = aTexCoord;
            gl_Position = vec4(aPosition, 0.0, 1.0);
        }
    """

    const val COMPOSITE_FRAGMENT = """
        precision mediump float;
        uniform sampler2D uCurrTex;
        uniform sampler2D uOldTex;
        uniform float uInvGamma;
        uniform float uEchoZoom;
        uniform float uEchoAlpha;
        uniform int uEchoOrient;
        uniform float uBrighten;
        uniform float uDarken;
        uniform float uSolarize;
        uniform float uInvert;
        uniform float uCrossfade;
        varying vec2 vTexCoord;

        vec2 echoUv(vec2 uv, float zoom, int orient) {
            vec2 c = (uv - 0.5) / max(0.1, zoom) + 0.5;
            if (orient == 1 || orient == 3) c.x = 1.0 - c.x;
            if (orient == 2 || orient == 3) c.y = 1.0 - c.y;
            return clamp(c, 0.001, 0.999);
        }

        void main() {
            vec3 col = texture2D(uCurrTex, vTexCoord).rgb;
            if (uEchoAlpha > 0.005) {
                vec2 euv = echoUv(vTexCoord, uEchoZoom, uEchoOrient);
                vec3 echoCol = texture2D(uCurrTex, euv).rgb;
                col = mix(col, max(col, echoCol), uEchoAlpha);
            }
            col = clamp(col, 0.0, 1.0);
            if (abs(uInvGamma - 1.0) > 0.02) {
                col = pow(col, vec3(uInvGamma));
            }
            if (uBrighten > 0.5) {
                col = sqrt(col);
            }
            if (uDarken > 0.5) {
                col = col * col;
            }
            if (uSolarize > 0.5) {
                vec3 inv = 1.0 - col;
                col = mix(col, inv, step(vec3(0.5), col));
            }
            if (uInvert > 0.5) {
                col = 1.0 - col;
            }
            if (uCrossfade < 0.999) {
                vec3 oldCol = texture2D(uOldTex, vTexCoord).rgb;
                col = mix(oldCol, col, uCrossfade);
            }
            gl_FragColor = vec4(col, 1.0);
        }
    """
}
