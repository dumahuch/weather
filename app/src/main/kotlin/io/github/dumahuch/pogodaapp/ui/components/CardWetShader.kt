package io.github.dumahuch.pogodaapp.ui.components

/**
 * Шейдер мокрого стекла карточки. Неподвижные капли из карты толщины [water]: по разности соседних клеток наклон
 * поверхности, по наклону преломление (внутри капли перевёрнутое небо из снимка [sky]), тёмная кромка и блик сверху
 * слева; ключ жизни [keys] решает, когда капля появляется и высыхает, порядок [order] сравнивается с намоканием [soak]
 * (0…1 за полторы минуты дождя): стекло мокнет по одной капле, а не сразу. Стекающие капли и их следы приходят массивами:
 * голова, ломаная следа, рамка. Под следом мелкие капли смыты. Вспышка молнии [flash] (0…1) высвечивает капли вместе с
 * небом: иначе они на миг становились чёрными кляксами (доска 11). Вне капель прозрачно: заливка стекла видна как есть.
 */
internal const val CARD_WET_AGSL = """
uniform shader water;
uniform shader keys;
uniform shader order;
uniform shader sky;
uniform float texel;
uniform float slopeScale;
uniform float time;
uniform float refraction;
uniform float amount;
uniform float soak;
uniform float clearing;
uniform float px;
uniform float opacity;
uniform float flash;
uniform float4 heads[10];
uniform float4 boxes[10];
uniform float4 points[120];

const float MAX_H = 2.0;
const float TRAIL_H = 0.6;
const float3 LIGHT = float3(0.62, 0.73, 1.0);

float life(float key, float t) {
    if (key < 0.002 || key > 0.998) return 1.0;
    float k = floor(key * 255.0 + 0.5);
    float period = 9.0 + 15.0 * fract(k * 0.381966);
    float u = fract(t / period + fract(k * 0.618034));
    return smoothstep(0.0, 0.03, u) * (1.0 - smoothstep(0.86, 1.0, u));
}

half4 main(float2 p) {
    float h = water.eval(p).a;
    float hx = water.eval(p + float2(texel, 0.0)).a - water.eval(p - float2(texel, 0.0)).a;
    float hy = water.eval(p + float2(0.0, texel)).a - water.eval(p - float2(0.0, texel)).a;
    float2 g = float2(hx, hy) * slopeScale;
    float ord = order.eval(p).a;
    float hs = h - (1.0 - life(keys.eval(p).a, time)) - (1.0 - smoothstep(ord, ord + 0.04, soak));

    float hd = 0.0;
    float2 gd = float2(0.0);
    float wash = 0.0;
    for (int i = 0; i < 10; i++) {
        float4 b = boxes[i];
        if (p.x < b.x || p.x > b.y || p.y < b.z || p.y > b.w) continue;
        float4 head = heads[i];
        if (head.z > 0.0) {
            float2 e = p - head.xy;
            if (e.y < 0.0) e.y /= (1.0 + head.w);
            float len = length(e);
            float rr = len / head.z;
            if (rr < 1.0) {
                float r = head.z / px;
                float top = min(MAX_H, 0.55 * r);
                float v = top / MAX_H * sqrt(1.0 - rr * rr) * amount;
                if (v > hd) {
                    hd = v;
                    float2 dir = e / max(len, 0.001);
                    gd = -dir * (top / r) * rr / sqrt(max(1.0 - rr * rr, 0.04));
                }
            }
        }
        for (int j = 0; j < 11; j++) {
            float4 a = points[i * 12 + j];
            float4 c = points[i * 12 + j + 1];
            if (a.w < 0.5 || c.w < 0.5) continue;
            float2 v = c.xy - a.xy;
            float2 q = p - a.xy;
            float vv = max(dot(v, v), 0.0001);
            float t = clamp(dot(q, v) / vv, 0.0, 1.0);
            float2 near = a.xy + v * t;
            float w = mix(a.z, c.z, t);
            if (w <= 0.0) continue;
            float d = length(p - near);
            float rho = d / w;
            if (rho < 1.0) {
                float film = TRAIL_H * w / px;
                float vt = film / MAX_H * (1.0 - rho * rho) * amount;
                wash = max(wash, 1.0 - smoothstep(0.3, 1.0, rho));
                if (vt > hd) {
                    hd = vt;
                    float2 dir = (p - near) / max(d, 0.001);
                    gd = -dir * 2.0 * film * rho / (w / px);
                }
            }
        }
    }
    hs -= wash * clearing;

    float hsel = hs;
    float2 gsel = g;
    if (hd > hs) {
        hsel = hd;
        gsel = gd;
    }
    float m = smoothstep(0.0, 0.015, hsel);
    if (m <= 0.0) return half4(0.0);
    half4 seen = sky.eval(p + gsel * refraction);
    float slope = length(gsel);
    float rim = smoothstep(0.7, 2.4, slope);
    float3 n = normalize(float3(-gsel, 1.0));
    float3 light = normalize(float3(-0.35, -0.8, 0.5));
    float spec = pow(max(dot(n, light), 0.0), 28.0);
    float under = clamp(n.y, 0.0, 1.0);
    half3 col = seen.rgb * (1.0 - 0.5 * rim) * (1.0 - 0.25 * under) + half3(spec * 0.7);
    float lit = flash * 0.5 * (1.0 - 0.6 * rim) * (1.0 - 0.7 * under);
    col = half3(1.0 - (1.0 - col) * (1.0 - LIGHT * lit));
    float a = m * opacity;
    return half4(col * a, a);
}
"""
