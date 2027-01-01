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
        )
    )

    fun findById(id: String): TransitionSpec? = ALL.find { it.id == id }
}
