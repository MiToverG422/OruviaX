// Adapted from MiToverG422/ONextBox (ee2d691), ui/common/ColorOsPopupMaterialView.kt
package com.mi.couiopen17

// The Drawable and HWUI paths share the shape and arc distance, not the colour blend.
private const val EdgeFunctions = """
uniform float u_commonArray[12];
uniform float u_shadow;
uniform float u_shadowArray[16];
uniform float u_edge;
uniform float u_edgeArray[16];

const float EPS = 1e-6;
const float EFFECT_PARAM_THRESHOLD = 0.001;
const float DEFAULT_TRANSITION_PIXELS = 4.0;
const float kAbs = 1.0;
const float rRef = 80.0;
const float kMax = 26.6;
const float junctionXBand = 70.0;
const float junctionYBand = 60.0;

struct CommonDataRect {
    vec2 halfResolution;
    vec2 pos;
    vec2 halfSize;
    float coner;
    float weight;
    float preCalcMinC;
};

float getQuadrantValue(vec2 pos, vec4 values) {
    vec2 s = step(vec2(0.0), pos);
    float valueTop = mix(values.x, values.y, s.x);
    float valueBot = mix(values.w, values.z, s.x);
    return mix(valueTop, valueBot, s.y);
}

float noise(vec2 p) {
    return fract(sin(dot(p.yx, vec2(79.1214, 78.233))) * 43760.5453);
}

float softLight(float A, float B) {
    float l = B - (1.0 - 2.0 * A) * B * (1.0 - B);
    float h = B + (2.0 * A - 1.0) * (sqrt(B) - B);
    return mix(l, h, step(0.5, A));
}

float smoothAbs(float x, float k) {
    return sqrt(x * x + k * k);
}

float smoothMaxSqrt(float a, float b, float k) {
    float d = a - b;
    return 0.5 * (a + b + sqrt(d * d + k * k));
}

float sdCapsule(vec2 pLocal, vec2 halfSize, inout float zoneCap, inout float transitionPixels) {
    bool isVertical = halfSize.x < halfSize.y;
    vec2 hs = isVertical ? halfSize.yx : halfSize;
    vec2 pl = isVertical ? pLocal.yx : pLocal;
    vec2 q = vec2(smoothAbs(pl.x, kAbs), smoothAbs(pl.y, kAbs));
    float r = hs.y;
    float a = max(hs.x - r, 0.0);
    zoneCap = abs(pl.x) - a;
    float scale = r * 0.0125;
    float kMaxEff = kMax * scale;
    float xBandEff = junctionXBand * scale;
    float yBandEff = junctionYBand * scale;
    transitionPixels = max(DEFAULT_TRANSITION_PIXELS, xBandEff);
    float s = q.x - a;
    float xHard = max(s, 0.0);
    float xSoft = kMaxEff > 0.0 ? smoothMaxSqrt(s, 0.0, kMaxEff) : xHard;
    float wx = 1.0 - smoothstep(0.0, max(xBandEff, 1e-3), abs(s));
    float wy = smoothstep(r - max(yBandEff, 1e-3), r, q.y);
    float w = clamp(wx * wy, 0.0, 1.0);
    float x = mix(xHard, xSoft, w);
    return length(vec2(x, q.y)) - r;
}

float powFast(float x, float n) {
    x = max(x, 1e-8);
    return exp2(log2(x) * n);
}

float lpNorm(vec2 v, float n) {
    v = abs(v);
    float m = max(v.x, v.y);
    if (m < 1e-8) return 0.0;
    vec2 u = v / m;
    float s = powFast(u.x, n) + powFast(u.y, n);
    return m * exp2(log2(max(s, EPS)) / n);
}

float lpNorm4(vec2 v) {
    v = abs(v);
    vec2 v2 = v * v;
    vec2 v4 = v2 * v2;
    return sqrt(sqrt(max(v4.x + v4.y, 0.0)));
}

float sdRoundRect(vec2 p, vec2 halfSize, float r, float n, inout vec2 q) {
    q = abs(p) - halfSize + vec2(r);
    float nClamped = max(n, 2.0);
    float dCorner = abs(nClamped - 4.0) < 1e-3
        ? lpNorm4(max(q, 0.0))
        : lpNorm(max(q, 0.0), nClamped);
    if (q.x > 0.0 && q.y > 0.0) return dCorner - r;
    return max(q.x, q.y) - r;
}

float getDis(vec2 pos, vec2 halfsize) {
    vec2 rect = abs(pos - halfsize);
    return rect.x + rect.y;
}
"""

private const val ChromeDistance = """
float smoothSDF_D(vec2 p, vec2 b, float corner, float weight, inout float aaFactor) {
    float rectSdf = 0.0;
    float dCornerZone = 0.0;
    vec2 qRect = vec2(0.0);
    float transitionPixels = DEFAULT_TRANSITION_PIXELS;
    if (weight < 2.0) {
        float zoneCap = 0.0;
        if (weight > 1.005) {
            float t = smoothstep(2.0, 1.0, weight);
            float dG2 = sdRoundRect(p, b, corner, 2.0, qRect);
            float zoneG2 = min(qRect.x, qRect.y);
            float dCapsule = sdCapsule(p, b, zoneCap, transitionPixels);
            rectSdf = mix(dG2, dCapsule, t);
            dCornerZone = mix(zoneG2, zoneCap, t);
        } else {
            rectSdf = sdCapsule(p, b, zoneCap, transitionPixels);
            dCornerZone = zoneCap;
        }
    } else {
        rectSdf = sdRoundRect(p, b, corner, weight, qRect);
        dCornerZone = min(qRect.x, qRect.y);
    }
    aaFactor = smoothstep(-transitionPixels - 2.0, -transitionPixels * 0.2, dCornerZone);
    return rectSdf;
}

"""

// Launcher uses FULL (ordinary circular arcs), CONIC (the compact UX
// oval), or G2. Chrome's softened capsule junction dents a 1×1 circle.
private const val FolderDistance = """
float smoothSDF_D(vec2 p, vec2 b, float r, float weight, inout float aaFactor) {
    vec2 q;
    float d = sdRoundRect(p, b, r, weight, q);
    if (weight >= 1.0 || min(q.x, q.y) <= 0.0 || r <= 0.01) return d;
    // CONIC: find the closest point on the symmetric quarter cubic.
    float handle = r * (4.0 * weight) / (3.0 * (weight + 1.0));
    vec2 c0 = vec2(r, 0.0);
    vec2 c1 = vec2(0.0, 3.0 * handle);
    vec2 c2 = 3.0 * vec2(handle - r, r - 2.0 * handle);
    vec2 c3 = vec2(2.0 * r - 3.0 * handle, 3.0 * handle - 2.0 * r);
    float t = 0.5;
    for (int i = 0; i < 10; ++i) {
        vec2 delta = ((c3 * t + c2) * t + c1) * t + c0 - q;
        vec2 v = (3.0 * c3 * t + 2.0 * c2) * t + c1;
        vec2 a = 6.0 * c3 * t + 2.0 * c2;
        t = clamp(t - dot(delta, v) / max(dot(v, v) + dot(delta, a), 0.0001), 0.0, 1.0);
    }
    vec2 delta = ((c3 * t + c2) * t + c1) * t + c0 - q;
    vec2 tangent = (3.0 * c3 * t + 2.0 * c2) * t + c1;
    return dot(delta, vec2(-tangent.y, tangent.x)) > 0.0 ? length(delta) : -length(delta);
}
"""

private const val EdgeCoverage = """
float edgeCoverage(CommonDataRect rectData, float d) {
    vec2 lineNear = vec2(u_edgeArray[3], u_edgeArray[4]);
    vec2 lineFar = vec2(u_edgeArray[5], u_edgeArray[6]);
    vec2 lineAlphaParams = vec2(u_edgeArray[7], u_edgeArray[8]);
    vec4 lineFade = vec4(u_edgeArray[9], u_edgeArray[10], u_edgeArray[11], u_edgeArray[12]);
    float angle = u_edgeArray[13];
    float para1 = u_edgeArray[14];
    float para2 = u_edgeArray[15];
    if (d < -max(lineNear.y, lineFar.y)) return 0.0;
    float distanceAll = (rectData.halfSize.x + rectData.halfSize.y) * 2.0;
    vec2 halfSize = rectData.halfSize;
    float ratio = mod(angle + rectData.halfSize.x / distanceAll * 0.5 + 0.5, 1.0);
    vec2 dirPos = rectData.pos / max(length(rectData.pos), EPS);
    vec2 dirAbsPos = abs(dirPos);
    vec2 posN = min(
        vec2(dirAbsPos.xy * halfSize.yx / max(vec2(EFFECT_PARAM_THRESHOLD), dirAbsPos.yx)),
        halfSize
    ) * sign(dirPos);
    vec2 halfSizeSymbol = vec2(-halfSize.y, halfSize.x);
    float flag = mix(-1.0, 1.0, step(ratio, 0.5)) * dot(halfSizeSymbol, posN);
    float disPoint = distanceAll * min(ratio, 1.0 - ratio) * 2.0;
    float disPos = getDis(posN, halfSize);
    float distanceNear = mix(disPoint + disPos, abs(disPoint - disPos), step(0.0, flag));
    distanceNear = min(2.0 * distanceAll - distanceNear, distanceNear);
    float nearAlpha = lineAlphaParams.x * smoothstep(
        lineFade.y * distanceAll,
        lineFade.x * distanceAll,
        distanceNear
    );
    float farAlpha = lineAlphaParams.y * smoothstep(
        lineFade.w * distanceAll,
        lineFade.z * distanceAll,
        distanceAll - distanceNear
    );
    float nearSdf = smoothstep(-lineNear.y, -lineNear.x, d);
    float farSdf = smoothstep(-lineFar.y, -lineFar.x, d);
    if (para2 > EFFECT_PARAM_THRESHOLD) {
        nearSdf = pow(nearSdf, para1) * para2 + (1.0 - para2) * nearSdf;
        farSdf = pow(farSdf, para1) * para2 + (1.0 - para2) * farSdf;
    }
    return clamp(nearAlpha * nearSdf + farAlpha * farSdf, 0.0, 1.0);
}

"""

private const val EdgeMain = """
vec4 main(vec2 fragCoord) {
    float antiAliasing = u_commonArray[11];
    CommonDataRect rectData;
    rectData.halfResolution = vec2(u_commonArray[0], u_commonArray[1]) * 0.5;
    rectData.pos = vec2(fragCoord.x, u_commonArray[1] - fragCoord.y)
        - vec2(u_commonArray[2], u_commonArray[3])
        - rectData.halfResolution;
    rectData.halfSize = vec2(u_commonArray[4], u_commonArray[5]) * 0.5;
    vec2 s = step(vec2(0.0), rectData.pos);
    float rTop = mix(u_commonArray[6], u_commonArray[7], s.x);
    float rBot = mix(u_commonArray[9], u_commonArray[8], s.x);
    rectData.coner = mix(rTop, rBot, s.y);
    rectData.weight = u_commonArray[10];
    rectData.preCalcMinC = min(rectData.halfSize.x, rectData.halfSize.y);
    float aaFactor = 1.0;
    float d = smoothSDF_D(
        rectData.pos,
        rectData.halfSize,
        rectData.coner,
        rectData.weight,
        aaFactor
    );
    float aa = mix(EPS, 1.0, aaFactor);
    float shape = 1.0 - smoothstep(-aa, aa, d);
    if (shape < EFFECT_PARAM_THRESHOLD) return vec4(0.0);
"""

private const val EdgeGeometry = EdgeFunctions + ChromeDistance + EdgeCoverage

internal const val CouiOpen17ShadowEdgeShader = EdgeGeometry + """
vec4 blendShadowColor(CommonDataRect rectData, vec4 color, float d, vec2 fragCoord) {
    vec3 fadeColorRgb = vec3(u_shadowArray[0], u_shadowArray[1], u_shadowArray[2]);
    vec3 fadeAlphaParams = vec3(u_shadowArray[3], u_shadowArray[4], u_shadowArray[5]);
    float fadeIn = u_shadowArray[6];
    vec2 fadeOffset = vec2(u_shadowArray[7], u_shadowArray[8]);
    vec2 fadeScale = vec2(u_shadowArray[9], u_shadowArray[10]);
    float fadeInPara1 = u_shadowArray[11];
    float fadeInPara2 = u_shadowArray[12];
    float fadeAlpha = 0.0;
    if (any(greaterThan(fadeAlphaParams.xy, vec2(EFFECT_PARAM_THRESHOLD)))) {
        vec2 posNew = rectData.pos - fadeOffset;
        float fadeCorner = getQuadrantValue(
            posNew,
            vec4(u_commonArray[6], u_commonArray[7], u_commonArray[8], u_commonArray[9])
        );
        float fadeLine = -fadeIn;
        float fadeSdf = fadeLine;
        vec2 halfSizeFade = rectData.halfSize * fadeScale;
        fadeCorner = min(min(halfSizeFade.x, halfSizeFade.y), max(fadeIn * 1.2, fadeCorner));
        if (rectData.weight < 2.0 || any(greaterThan(abs(posNew), halfSizeFade - vec2(fadeCorner)))) {
            float shadowAaFactor = 1.0;
            fadeSdf = smoothSDF_D(posNew, halfSizeFade, fadeCorner, rectData.weight, shadowAaFactor);
            float alpha = smoothstep(fadeLine, 0.0, fadeSdf);
            if (fadeInPara2 > EFFECT_PARAM_THRESHOLD) {
                alpha = pow(alpha, fadeInPara1) * fadeInPara2 + (1.0 - fadeInPara2) * alpha;
            }
            fadeAlpha = alpha * (fadeAlphaParams.x - fadeAlphaParams.y) + fadeAlphaParams.y;
        } else {
            fadeAlpha = fadeAlphaParams.y;
        }
    }
    vec2 uvPos = fragCoord.xy * 0.013;
    float n = clamp((noise(uvPos) - 0.5) * 0.01 + 0.5, 0.0, 1.0);
    fadeAlpha = clamp(softLight(n, fadeAlpha), 0.0, 1.0);
    vec4 fadeColor = vec4(fadeColorRgb, fadeAlpha);
    fadeColor.rgb *= fadeColor.a;
    vec4 result = vec4(0.0);
    result.rgb = color.rgb * (1.0 - fadeColor.a) + fadeColor.rgb;
    result.a = color.a * (1.0 - fadeColor.a) + fadeColor.a;
    return result;
}

vec4 blendEdge(CommonDataRect rectData, vec4 color, float d) {
    vec3 lineColorRgb = vec3(u_edgeArray[0], u_edgeArray[1], u_edgeArray[2]);
    float lineAlpha = edgeCoverage(rectData, d);
    vec4 lineColor = vec4(lineColorRgb, lineAlpha);
    lineColor.rgb *= lineColor.a;
    vec4 result = vec4(0.0);
    result.rgb = color.rgb * (1.0 - lineColor.a) + lineColor.rgb;
    result.a = color.a * (1.0 - lineColor.a) + lineColor.a;
    return result;
}

""" + EdgeMain + """
    vec4 color = vec4(0.0);
    if (u_shadow > 0.5) color = blendShadowColor(rectData, color, d, fragCoord);
    if (u_edge > 0.5) color = blendEdge(rectData, color, d);
    return color * shape;
}
"""

// C17 framework type 1 (capsule) and type 2 (round). The two styles have
// white light, zero fade-out alpha and no constant overlay on the input.
private const val FrameworkEdge = """
uniform shader material;

float luminance709(vec3 c) {
    return dot(c, vec3(0.2126, 0.7152, 0.0722));
}

vec3 innerLight(CommonDataRect rect, vec3 base, float d, vec2 pixel) {
    float relief = 1.0 - clamp((luminance709(base) - 0.6) * 1.6, 0.0, 1.0);
    float strength = u_shadowArray[3] * relief * relief;
    float depth = u_shadowArray[6];
    if (strength <= EPS || d <= -depth) return base;
    vec2 p = rect.pos - vec2(u_shadowArray[7], u_shadowArray[8]);
    vec2 halfBox = rect.halfSize * vec2(u_shadowArray[9], u_shadowArray[10]);
    float r = min(min(halfBox.x, halfBox.y), max(1.2 * depth, rect.coner));
    float unused = 1.0;
    float inset = smoothSDF_D(p, halfBox, r, rect.weight, unused);
    float a = smoothstep(-depth, 0.0, inset) * smoothstep(-depth, 0.0, d);
    a = strength * mix(a, pow(a, u_shadowArray[11]), u_shadowArray[12]);
    // Folder glass also lights the unshifted edge. Chrome sets its alpha to zero.
    if (u_shadowArray[5] > EPS && u_shadowArray[13] > EPS) {
        float q = smoothstep(-u_shadowArray[13], 0.0, d);
        q *= q;
        q = mix(q, pow(q, u_shadowArray[14]), u_shadowArray[15]);
        a = mix(a, 1.0, u_shadowArray[5] * relief * relief * q);
    }
    if (a > EPS) {
        float grain = 0.5 + (noise(pixel * (u_shadowArray[5] > EPS ? 0.013 : 0.000925)) - 0.5) * 0.008;
        a = clamp(softLight(grain, a), 0.0, 1.0);
    }
    return min(base + vec3(a), vec3(1.0));
}
""" + EdgeMain + """
    vec4 texel = material.eval(fragCoord);
    if (texel.a <= EPS) return vec4(0.0);
    vec3 raw = clamp(texel.rgb / texel.a, 0.0, 1.0);
    vec3 color = u_shadow > 0.5 ? innerLight(rectData, raw, d, fragCoord) : raw;
    if (u_edge > 0.5) {
        float boost = 1.0 - clamp(1.2 * luminance709(raw), 0.0, 1.0);
        boost *= boost;
        vec3 target = 2.0 * min(raw + vec3(0.1 * boost * boost), vec3(1.0));
        color = mix(color, target, edgeCoverage(rectData, d));
    }
    return vec4(clamp(color, 0.0, 1.0), 1.0) * (texel.a * shape);
}
"""

internal const val ChromeFrameworkEdgeShader = EdgeGeometry + FrameworkEdge
internal const val FolderFrameworkEdgeShader = EdgeFunctions + FolderDistance + EdgeCoverage + FrameworkEdge
