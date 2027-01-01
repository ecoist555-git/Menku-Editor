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
            id = "flash_flip",
            name = "3D Flip",
            glslBody = """
                vec4 transition(vec2 uv, float p) {
                    float e = p * p * p * (p * (p * 6.0 - 15.0) + 10.0);
                    float angle = e * 3.14159265;
                    float ca = cos(angle);
                    float sa = sin(angle);

                    float camZ = 2.6;
                    float pushZ = -0.45 * sa;
                    vec2 ndc = (uv - 0.5) * 2.0;

                    float num = (pushZ - camZ) * ca;
                    float den = ndc.x * sa - camZ * ca;
                    if (abs(den) < 0.001) return vec4(0.0);

                    float t = num / den;
                    if (t <= 0.0) return vec4(0.0);

                    float hx = t * ndc.x;
                    float hy = t * ndc.y;
                    float hz = camZ - t * camZ;

                    float lx = hx * ca - (hz - pushZ) * sa;
                    float ly = hy;

                    float edgeX = 1.0 - smoothstep(0.990, 1.002, abs(lx));
                    float edgeY = 1.0 - smoothstep(0.990, 1.002, abs(ly));
                    float cardMask = edgeX * edgeY;
                    if (cardMask <= 0.001) return vec4(0.0);

                    vec2 cardUv = vec2(
                        (ca >= 0.0) ? (lx * 0.5 + 0.5) : (-lx * 0.5 + 0.5),
                        ly * 0.5 + 0.5
                    );
                    vec4 col = (ca >= 0.0) ? texture2D(uFromTex, cardUv) : texture2D(uToTex, cardUv);
                    float shade = 0.52 + 0.48 * abs(ca);
                    return vec4(col.rgb * shade * cardMask, col.a * cardMask);
                }
            """.trimIndent()
        ),
        TransitionSpec(
            id = "film_burn",
            name = "Film Burn",
            glslBody = """
                float burnHash(vec2 st) {
                    return fract(sin(dot(st, vec2(12.9, 78.2))) * 87.3);
                }
                float burnNoise(vec2 st) {
                    vec2 i = floor(st);
                    vec2 f = fract(st);
                    vec2 u = f * f * (3.0 - 2.0 * f);
                    return mix(
                        mix(burnHash(i), burnHash(i + vec2(1.0, 0.0)), u.x),
                        mix(burnHash(i + vec2(0.0, 1.0)), burnHash(i + vec2(1.0, 1.0)), u.x),
                        u.y
                    );
                }
                vec4 transition(vec2 uv, float p) {
                    float e = p * p * (3.0 - 2.0 * p);
                    float n = burnNoise(uv * 3.5 + vec2(e * 1.4, -e * 0.9)) * 0.65
                            + burnNoise(uv * 8.0 - vec2(e * 2.1, e * 1.2)) * 0.35;
                    float peak = 1.0 - abs(e - 0.5) * 2.0;
                    float burnAmt = clamp((peak * 1.45) - (1.0 - n) * 0.65, 0.0, 1.0);
                    vec4 base = (e < 0.5) ? texture2D(uFromTex, uv) : texture2D(uToTex, uv);
                    vec3 fireCol = mix(vec3(1.0, 0.28, 0.04), vec3(1.0, 0.92, 0.65), burnAmt);
                    return vec4(mix(base.rgb, base.rgb + fireCol * 1.15, burnAmt), base.a);
                }
            """.trimIndent()
        ),
        TransitionSpec(
            id = "paper_tear",
            name = "Paper Tear",
            glslBody = """
                float tearEdge(float y) {
                    float a = fract(sin(floor(y * 36.0) * 19.7) * 73.1) - 0.5;
                    float b = sin(y * 22.0) * 0.35;
                    return 0.5 + (a * 0.055) + (b * 0.025);
                }
                vec4 transition(vec2 uv, float p) {
                    float e = p * p * (3.0 - 2.0 * p);
                    float shift = e * 0.65;
                    vec4 under = texture2D(uToTex, uv);
                    float leftSeam = tearEdge(uv.y) - shift;
                    float rightSeam = tearEdge(uv.y) + shift;
                    if (uv.x < leftSeam) {
                        float edgeDist = leftSeam - uv.x;
                        vec4 f = texture2D(uFromTex, vec2(uv.x + shift, uv.y));
                        return (edgeDist < 0.018) ? mix(f, vec4(0.96, 0.95, 0.92, f.a), 0.9) : f;
                    }
                    if (uv.x > rightSeam) {
                        float edgeDist = uv.x - rightSeam;
                        vec4 f = texture2D(uFromTex, vec2(uv.x - shift, uv.y));
                        return (edgeDist < 0.018) ? mix(f, vec4(0.96, 0.95, 0.92, f.a), 0.9) : f;
                    }
                    float shadow = min(smoothstep(0.0, 0.04, uv.x - leftSeam), smoothstep(0.0, 0.04, rightSeam - uv.x));
                    return vec4(under.rgb * mix(0.45, 1.0, shadow), under.a);
                }
            """.trimIndent()
        ),
        TransitionSpec(
            id = "brush_wipe",
            name = "Brush Wipe",
            glslBody = """
                vec4 transition(vec2 uv, float p) {
                    float e = p * p * (3.0 - 2.0 * p);
                    float band = floor(uv.y * 14.0);
                    float stagger = fract(sin(band * 23.7) * 61.3) * 0.35;
                    float bristle = (fract(sin(floor(uv.y * 110.0) * 13.1) * 47.9) - 0.5) * 0.06;
                    float progressBand = clamp((e * 1.45) - stagger, 0.0, 1.0);
                    float mask = smoothstep(progressBand - 0.06, progressBand + 0.02, uv.x + bristle);
                    return mix(texture2D(uToTex, uv), texture2D(uFromTex, uv), mask);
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
