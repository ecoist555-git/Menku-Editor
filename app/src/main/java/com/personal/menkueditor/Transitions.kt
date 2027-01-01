package com.personal.menkueditor

data class TransitionSpec(
    val id: String,
    val name: String,
    val glslBody: String
)

object TransitionRegistry {
    const val NONE_ID = "none"

    val ALL: List<TransitionSpec> = listOf(
        TransitionSpec(
            id = "dissolve",
            name = "Cross Dissolve",
            glslBody = """
                vec4 transition(vec2 uv, float p) {
                    return mix(texture2D(uFromTex, uv), texture2D(uToTex, uv), p);
                }
            """.trimIndent()
        ),
        TransitionSpec(
            id = "dip_black",
            name = "Dip to Black",
            glslBody = """
                vec4 transition(vec2 uv, float p) {
                    if (p < 0.5) {
                        float k = p * 2.0;
                        return mix(texture2D(uFromTex, uv), vec4(0.0, 0.0, 0.0, 1.0), k);
                    } else {
                        float k = (p - 0.5) * 2.0;
                        return mix(vec4(0.0, 0.0, 0.0, 1.0), texture2D(uToTex, uv), k);
                    }
                }
            """.trimIndent()
        ),
        TransitionSpec(
            id = "flash_white",
            name = "White Flash",
            glslBody = """
                vec4 transition(vec2 uv, float p) {
                    vec4 base = (p < 0.5) ? texture2D(uFromTex, uv) : texture2D(uToTex, uv);
                    float flash = 1.0 - abs(p - 0.5) * 2.0;
                    flash = flash * flash;
                    return mix(base, vec4(1.0, 1.0, 1.0, base.a), flash);
                }
            """.trimIndent()
        ),
        TransitionSpec(
            id = "slide_left",
            name = "Slide Left",
            glslBody = """
                vec4 transition(vec2 uv, float p) {
                    float e = p * p * (3.0 - 2.0 * p);
                    vec2 fromUv = vec2(uv.x + e, uv.y);
                    vec2 toUv = vec2(uv.x - (1.0 - e), uv.y);
                    if (uv.x < 1.0 - e) {
                        return texture2D(uFromTex, fromUv);
                    } else {
                        return texture2D(uToTex, toUv);
                    }
                }
            """.trimIndent()
        ),
        TransitionSpec(
            id = "slide_right",
            name = "Slide Right",
            glslBody = """
                vec4 transition(vec2 uv, float p) {
                    float e = p * p * (3.0 - 2.0 * p);
                    vec2 fromUv = vec2(uv.x - e, uv.y);
                    vec2 toUv = vec2(uv.x + (1.0 - e), uv.y);
                    if (uv.x > e) {
                        return texture2D(uFromTex, fromUv);
                    } else {
                        return texture2D(uToTex, toUv);
                    }
                }
            """.trimIndent()
        ),
        TransitionSpec(
            id = "slide_up",
            name = "Slide Up",
            glslBody = """
                vec4 transition(vec2 uv, float p) {
                    float e = p * p * (3.0 - 2.0 * p);
                    if (uv.y > e) {
                        return texture2D(uFromTex, vec2(uv.x, uv.y - e));
                    } else {
                        return texture2D(uToTex, vec2(uv.x, uv.y + (1.0 - e)));
                    }
                }
            """.trimIndent()
        ),
        TransitionSpec(
            id = "slide_down",
            name = "Slide Down",
            glslBody = """
                vec4 transition(vec2 uv, float p) {
                    float e = p * p * (3.0 - 2.0 * p);
                    if (uv.y < 1.0 - e) {
                        return texture2D(uFromTex, vec2(uv.x, uv.y + e));
                    } else {
                        return texture2D(uToTex, vec2(uv.x, uv.y - (1.0 - e)));
                    }
                }
            """.trimIndent()
        ),
        TransitionSpec(
            id = "wipe",
            name = "Wipe",
            glslBody = """
                vec4 transition(vec2 uv, float p) {
                    float e = p * p * (3.0 - 2.0 * p);
                    float edge = smoothstep(e - 0.04, e + 0.04, uv.x);
                    return mix(texture2D(uToTex, uv), texture2D(uFromTex, uv), edge);
                }
            """.trimIndent()
        ),
        TransitionSpec(
            id = "wipe_circle",
            name = "Circle Iris",
            glslBody = """
                vec4 transition(vec2 uv, float p) {
                    float e = p * p * (3.0 - 2.0 * p);
                    vec2 d = (uv - 0.5) * vec2(1.777, 1.0);
                    float dist = length(d);
                    float radius = e * 1.06;
                    float edge = smoothstep(radius - 0.04, radius + 0.04, dist);
                    return mix(texture2D(uToTex, uv), texture2D(uFromTex, uv), edge);
                }
            """.trimIndent()
        ),
        TransitionSpec(
            id = "zoom_push",
            name = "Zoom Push",
            glslBody = """
                vec4 transition(vec2 uv, float p) {
                    float e = p * p * (3.0 - 2.0 * p);
                    vec2 center = vec2(0.5, 0.5);
                    vec2 fromUv = (uv - center) / (1.0 + e * 0.65) + center;
                    vec2 toUv = (uv - center) * (1.5 - e * 0.5) + center;
                    vec4 fromCol = texture2D(uFromTex, clamp(fromUv, 0.0, 1.0));
                    vec4 toCol = (toUv.x >= 0.0 && toUv.x <= 1.0 && toUv.y >= 0.0 && toUv.y <= 1.0)
                        ? texture2D(uToTex, toUv)
                        : vec4(0.0);
                    return mix(fromCol, toCol, e);
                }
            """.trimIndent()
        ),
        TransitionSpec(
            id = "zoom_spin",
            name = "Spin Zoom",
            glslBody = """
                vec4 transition(vec2 uv, float p) {
                    float e = p * p * (3.0 - 2.0 * p);
                    float angle = (1.0 - e) * 1.2;
                    float c = cos(angle);
                    float s = sin(angle);
                    vec2 d = uv - 0.5;
                    vec2 rotD = vec2(d.x * c - d.y * s, d.x * s + d.y * c);
                    vec2 toUv = rotD * (1.4 - e * 0.4) + 0.5;
                    vec2 fromUv = d / (1.0 + e * 0.5) + 0.5;
                    vec4 fromCol = texture2D(uFromTex, clamp(fromUv, 0.0, 1.0));
                    vec4 toCol = texture2D(uToTex, clamp(toUv, 0.0, 1.0));
                    return mix(fromCol, toCol, e);
                }
            """.trimIndent()
        ),
        TransitionSpec(
            id = "glitch",
            name = "RGB Glitch",
            glslBody = """
                vec4 transition(vec2 uv, float p) {
                    float intensity = 1.0 - abs(p - 0.5) * 2.0;
                    float band = floor(uv.y * 18.0);
                    float n = fract(sin(band * 17.3 + p * 43.1) * 91.7) - 0.5;
                    float shift = n * 0.14 * intensity;
                    vec2 gUv = vec2(clamp(uv.x + shift, 0.0, 1.0), uv.y);
                    float rgbSplit = 0.025 * intensity;
                    vec4 base = (p < 0.5) ? texture2D(uFromTex, gUv) : texture2D(uToTex, gUv);
                    float r = (p < 0.5)
                        ? texture2D(uFromTex, vec2(clamp(gUv.x + rgbSplit, 0.0, 1.0), gUv.y)).r
                        : texture2D(uToTex, vec2(clamp(gUv.x + rgbSplit, 0.0, 1.0), gUv.y)).r;
                    float b = (p < 0.5)
                        ? texture2D(uFromTex, vec2(clamp(gUv.x - rgbSplit, 0.0, 1.0), gUv.y)).b
                        : texture2D(uToTex, vec2(clamp(gUv.x - rgbSplit, 0.0, 1.0), gUv.y)).b;
                    return vec4(r, base.g, b, base.a);
                }
            """.trimIndent()
        )
    )

    fun findById(id: String): TransitionSpec? = ALL.find { it.id == id }
}
