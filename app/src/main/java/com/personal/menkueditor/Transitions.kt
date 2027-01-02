package com.personal.menkueditor

import android.content.Context
import java.util.Locale

data class TransitionSpec(
    val id: String,
    val name: String,
    val glslBody: String,
    val isGlTransitionsFormat: Boolean = false
)

object TransitionRegistry {
    const val NONE_ID = "none"

    private val BUILT_IN: List<TransitionSpec> = listOf(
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
                vec2 mirrorUv(vec2 u) {
                    vec2 t = fract(u * 0.5) * 2.0;
                    return clamp(1.0 - abs(t - 1.0), 0.006, 0.994);
                }
                vec4 transition(vec2 uv, float p) {
                    bool firstHalf = p < 0.5;
                    float k = firstHalf ? (p * 2.0) : ((p - 0.5) * 2.0);
                    float e = firstHalf ? (k * k) : (1.0 - (1.0 - k) * (1.0 - k));

                    float maxAngle = 0.38;
                    float angle = firstHalf ? (e * maxAngle) : ((e - 1.0) * maxAngle);
                    float ca = cos(angle);
                    float sa = sin(angle);

                    float camZ = 2.6;
                    float pushPulse = firstHalf ? e : (1.0 - e);
                    float pushZ = 0.20 * pushPulse;
                    vec2 ndc = (uv - 0.5) * 2.0;

                    float num = (pushZ - camZ) * ca;
                    float den = ndc.x * sa - camZ * ca;
                    float t = num / ((abs(den) < 0.001) ? -0.001 : den);

                    float hx = t * ndc.x;
                    float hy = t * ndc.y;
                    float hz = camZ - t * camZ;

                    float lx = hx * ca - (hz - pushZ) * sa;
                    float ly = hy;

                    vec2 cardUv = mirrorUv(vec2(lx * 0.5 + 0.5, ly * 0.5 + 0.5));
                    return firstHalf ? texture2D(uFromTex, cardUv) : texture2D(uToTex, cardUv);
                }
            """.trimIndent()
        ),
        TransitionSpec(
            id = "film_burn",
            name = "Film Burn",
            glslBody = """
                float burnHash(vec2 p) {
                    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
                    p3 += dot(p3, p3.yzx + 33.33);
                    return fract((p3.x + p3.y) * p3.z);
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
                vec2 rot2(vec2 p) {
                    return vec2(p.x * 0.80 - p.y * 0.60, p.x * 0.60 + p.y * 0.80);
                }
                float burnFbm(vec2 p) {
                    float v = 0.0;
                    float a = 0.50;
                    for (int i = 0; i < 4; i++) {
                        v += a * burnNoise(p);
                        p = rot2(p) * 2.05 + vec2(3.7, 1.9);
                        a *= 0.50;
                    }
                    return v;
                }
                vec4 transition(vec2 uv, float p) {
                    float e = p * p * (3.0 - 2.0 * p);
                    vec2 d = (uv - 0.5) * vec2(1.777, 1.0);
                    float dist = length(d);

                    vec2 nUv = vec2(uv.x * 1.777, uv.y);
                    vec2 warp = vec2(
                        burnNoise(nUv * 3.8 + vec2(1.7, 4.2)),
                        burnNoise(nUv * 3.8 + vec2(6.3, 2.1))
                    );
                    float n = burnFbm(nUv * 4.2 + warp * 1.35);
                    float spark = burnNoise(nUv * 34.0 + warp * 3.0) * 0.60
                                + burnNoise(nUv * 68.0 - vec2(e * 2.0, 1.5)) * 0.40;

                    float burnField = dist + (1.0 - n) * 0.65;
                    float front = mix(-0.07, 1.72, e);
                    float delta = burnField - front;

                    vec4 fromCol = texture2D(uFromTex, uv);
                    vec4 toCol = texture2D(uToTex, uv);

                    if (delta <= -0.015) return toCol;
                    if (delta >= 0.056) return fromCol;

                    if (delta > 0.036) {
                        float sAmt = 1.0 - smoothstep(0.036, 0.056, delta);
                        return vec4(mix(fromCol.rgb, vec3(0.20, 0.04, 0.01), sAmt * 0.85), fromCol.a);
                    }

                    float heat = 1.0 - clamp((delta + 0.015) / 0.051, 0.0, 1.0);
                    float flameMix = clamp(heat * 0.65 + spark * 0.60, 0.0, 1.0);
                    vec3 fireCol = mix(vec3(1.0, 0.28, 0.02), vec3(1.0, 0.94, 0.14), flameMix);
                    float innerMask = smoothstep(-0.015, 0.004, delta);
                    return mix(toCol, vec4(fireCol, max(fromCol.a, toCol.a)), innerMask);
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

    private val customTransitions = mutableListOf<TransitionSpec>()

    val ALL: List<TransitionSpec>
        get() = BUILT_IN + customTransitions

    fun findById(id: String): TransitionSpec? = ALL.find { it.id == id }

    fun loadFromAssets(context: Context) {
        customTransitions.clear()
        val files = try {
            context.assets.list("transitions")?.sorted() ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }

        val uniformWithDefaultRegex = Regex("""^\s*uniform\s+(\w+)\s+(\w+)\s*;\s*//\s*=\s*(.+?)\s*$""")
        val uniformNoDefaultRegex = Regex("""^\s*uniform\s+(\w+)\s+(\w+)\s*;.*$""")
        val intLiteralRegex = Regex("""^-?\d+$""")
        val precisionRegex = Regex("""^\s*precision\s+(lowp|mediump|highp)\s+float\s*;\s*$""")

        for (fileName in files) {
            if (!fileName.endsWith(".glsl", ignoreCase = true) &&
                !fileName.endsWith(".txt", ignoreCase = true)
            ) continue

            try {
                val raw = context.assets.open("transitions/$fileName")
                    .bufferedReader()
                    .use { it.readText() }

                if (raw.contains("uniform sampler2D", ignoreCase = true)) {
                    AppLogger.log("TRANSITIONS", "Skipped $fileName (extra sampler2D not supported yet)")
                    continue
                }

                val sanitized = raw.lines().mapNotNull { line ->
                    if (precisionRegex.matches(line)) return@mapNotNull null

                    val mDefault = uniformWithDefaultRegex.matchEntire(line)
                    if (mDefault != null) {
                        val type = mDefault.groupValues[1]
                        val name = mDefault.groupValues[2]
                        var expr = mDefault.groupValues[3].substringBefore("//").trim()
                        if (type == "float" && intLiteralRegex.matches(expr)) {
                            expr = "$expr.0"
                        }
                        return@mapNotNull "const $type $name = $expr;"
                    }

                    val mNoDefault = uniformNoDefaultRegex.matchEntire(line)
                    if (mNoDefault != null) {
                        val type = mNoDefault.groupValues[1]
                        val name = mNoDefault.groupValues[2]
                        val fallback = when (type) {
                            "float" -> "0.5"
                            "int" -> "1"
                            "bool" -> "false"
                            "vec2" -> "vec2(0.5, 0.5)"
                            "vec3" -> "vec3(0.5, 0.5, 0.5)"
                            "vec4" -> "vec4(0.0, 0.0, 0.0, 1.0)"
                            "ivec2" -> "ivec2(10, 10)"
                            else -> "0.0"
                        }
                        return@mapNotNull "const $type $name = $fallback;"
                    }

                    line.replace(Regex("""1e-[5-9]"""), "0.0001")
                }.joinToString("\n")

                val baseName = fileName.substringBeforeLast('.')
                val slug = baseName.lowercase(Locale.US).replace(Regex("""[^a-z0-9_]+"""), "_")
                val id = if (BUILT_IN.none { it.id == slug } && slug != NONE_ID) slug else "custom_$slug"
                val displayName = baseName
                    .replace('_', ' ')
                    .replace('-', ' ')
                    .trim()
                    .split(Regex("""\s+"""))
                    .joinToString(" ") { word ->
                        word.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
                    }

                if (customTransitions.none { it.id == id }) {
                    customTransitions.add(
                        TransitionSpec(
                            id = id,
                            name = displayName.ifEmpty { fileName },
                            glslBody = sanitized,
                            isGlTransitionsFormat = true
                        )
                    )
                }
            } catch (e: Exception) {
                AppLogger.log("TRANSITIONS", "Failed loading $fileName: ${e.message}")
            }
        }

        AppLogger.log("TRANSITIONS", "Loaded ${customTransitions.size} transitions from assets/transitions/")
    }
}
