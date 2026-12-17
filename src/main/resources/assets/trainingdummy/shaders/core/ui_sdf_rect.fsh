#version 150

uniform vec4 ColorModulator;
uniform vec2 RectSize;
uniform vec4 GeomParams;      // x: radius, y: borderWidth, z: shadowSoftness, w: timeSec
uniform vec4 BorderColor;     // base border RGBA
uniform vec4 BorderAccent;    // theme accentPrimary RGBA
uniform vec4 BorderSecondary; // theme borderSecondaryColor RGBA
uniform vec4 BorderMode;      // x: mode (-1 simple solid, 0..6 UiBorderStyle ordinal), y: animSpeed, z: fadeMinAlpha, w: unused
uniform vec4 ScanlineColor;   // rgb + alpha (0 disables scanlines)

in vec2 texCoord0; // Centered local pixel coordinates relative to box center
in vec4 vertexColor;

out vec4 fragColor;

const float TWO_PI = 6.28318530718;

float sdRoundedBox(vec2 p, vec2 b, float r) {
    vec2 q = abs(p) - b + vec2(r);
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
}

vec3 hsvToRgb(float h, float s, float v) {
    vec4 k = vec4(1.0, 2.0 / 3.0, 1.0 / 3.0, 3.0);
    vec3 p = abs(fract(vec3(h) + k.xyz) * 6.0 - k.www);
    return v * mix(k.xxx, clamp(p - k.xxx, 0.0, 1.0), s);
}

vec4 resolveBorderColor(vec2 localPos, vec2 halfSize, float timeSec) {
    if (BorderColor.a <= 0.001 || GeomParams.y <= 0.001) {
        return vec4(0.0);
    }
    int mode = int(floor(BorderMode.x + 0.5));
    if (mode <= 0) {
        return BorderColor;
    }

    float speed = clamp(BorderMode.y, 0.1, 5.0);
    float minFade = clamp(BorderMode.z, 0.05, 1.0);
    float yNorm = clamp((localPos.y + halfSize.y) / max(RectSize.y, 1.0), 0.0, 1.0);
    float fadeMult = (mode == 1 || mode == 3 || mode == 5) ? mix(1.0, minFade, yNorm) : 1.0;

    float angle = atan(localPos.y, localPos.x);
    float perimeterT = fract(angle / TWO_PI + 0.75);
    float pulseWave = 0.5 + 0.5 * sin(timeSec * 3.0 * speed + perimeterT * TWO_PI);

    vec3 rgb = BorderColor.rgb;
    if (mode == 2 || mode == 3) {
        float wave = 0.5 - 0.5 * cos(perimeterT * TWO_PI + timeSec * speed * 0.6);
        rgb = mix(BorderAccent.rgb, BorderSecondary.rgb, wave);
    } else if (mode == 4 || mode == 5) {
        float hue = fract(perimeterT + timeSec * 0.18 * speed);
        rgb = hsvToRgb(hue, 0.85, 1.0);
    } else if (mode == 6) {
        rgb = mix(BorderAccent.rgb, BorderSecondary.rgb, pulseWave);
    }

    float baseAlpha = BorderColor.a;
    if (mode == 6) {
        float minA = max(baseAlpha * 0.55, 85.0 / 255.0);
        float maxA = max(baseAlpha, 235.0 / 255.0);
        baseAlpha = mix(minA, maxA, pulseWave);
    }

    return vec4(rgb, clamp(baseAlpha * fadeMult, 0.0, 1.0));
}

void main() {
    vec2 halfSize = max(RectSize * 0.5, vec2(0.001));
    float radius = clamp(GeomParams.x, 0.0, min(halfSize.x, halfSize.y));
    float d = sdRoundedBox(texCoord0, halfSize, radius);

    // Isotropic gradient magnitude keeps diagonal corner AA identically crisp to straight edges
    float fw = length(vec2(dFdx(d), dFdy(d)));
    float aa = max(fw * 0.55, 0.001);

    float softness = GeomParams.z;
    if (softness > 0.001) {
        float edgeMask = clamp(1.0 - smoothstep(-aa, softness, d), 0.0, 1.0);
        float falloff = exp(-max(d, 0.0) / max(softness * 0.34, 0.5)) * edgeMask;
        float outA = vertexColor.a * falloff;
        if (outA <= 0.001) {
            discard;
        }
        fragColor = vec4(vertexColor.rgb, outA) * ColorModulator;
        return;
    }

    vec4 fill = vertexColor;
    if (ScanlineColor.a > 0.001) {
        float py = texCoord0.y + halfSize.y;
        float scan = step(fract(py * 0.25), 0.22);
        float scanAlpha = ScanlineColor.a * scan;
        fill.rgb = mix(fill.rgb, ScanlineColor.rgb, scanAlpha);
        fill.a = clamp(fill.a + scanAlpha * (1.0 - fill.a), 0.0, 1.0);
    }

    vec4 bdr = resolveBorderColor(texCoord0, halfSize, GeomParams.w);
    float borderW = GeomParams.y;
    float minPhysW = max(fw * 0.72, 0.001);
    float effBorderW = max(borderW, minPhysW);
    if (borderW < minPhysW && bdr.a > 0.001) {
        bdr.a *= clamp(borderW / minPhysW, 0.12, 1.0);
    }

    float outerCov = 1.0 - smoothstep(-aa, aa, d);
    float innerEdge = (bdr.a > 0.001 && borderW > 0.001)
        ? smoothstep(-effBorderW - aa, -effBorderW + aa, d)
        : 0.0;

    float bFactor = bdr.a * innerEdge;
    vec3 surfPremulRgb = bdr.rgb * bFactor + fill.rgb * fill.a * (1.0 - bFactor);
    float surfA = bFactor + fill.a * (1.0 - bFactor);
    float outA = surfA * outerCov;
    if (outA <= 0.001) {
        discard;
    }

    fragColor = vec4(surfPremulRgb * outerCov / outA, outA) * ColorModulator;
}
