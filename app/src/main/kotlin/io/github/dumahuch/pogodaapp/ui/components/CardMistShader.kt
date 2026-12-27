package io.github.dumahuch.pogodaapp.ui.components

/**
 * Шейдер запотевшего стекла карточки (по снимкам Димы 02.12.2026). Три слоя, как у настоящего конденсата: молочная
 * матовость с мелким зерном (тысячи мельчайших капель), капли средние и крупные, на нетронутом тумане очень редкие
 * (с 03.12.2026, раньше их было столько, что стекло выглядело прыщавым, как под дождём). Чем гуще туман [level], тем
 * дальше стадии: сначала только матовость, потом средние капли, потом крупные; у нижней кромки и боков воды больше.
 * Матовость берёт цвет неба за стеклом ([sky]): светлое (солнце, фонарь) светится сквозь неё пятном. Внутри капли
 * перевёрнутое небо, тёмная кромка и блик, как у дождевых. Карта [mask] от пальца: красный матовость (0 стёрто),
 * зелёный редкие капли, которыми стёртое запотевает раньше, синий валик сдвинутой воды (там капли крупнее и чаще).
 * Стекающие капли [heads]: центр, радиус в пикселях, вытянутость вверх. [ripe] зрелость тумана (0 только что появился,
 * 1 через пару минут): капли сливаются, их становится меньше, а сами они крупнее. На стёртом месте капли проступают
 * крошечными и растут вместе с зелёным каналом (Дима 02.12.2026: «капель слишком много, должно быть меньше и крупнее»,
 * «при стирании капли остаются»).
 */
internal const val CARD_MIST_AGSL = """
uniform shader mask;
uniform shader sky;
uniform float px;
uniform float2 size;
uniform float level;
uniform float ripe;
uniform float3 tint;
uniform float refraction;
uniform float skyTexel;
uniform float4 heads[6];

const float FILM = 0.28;
const float MAX_H = 2.0;
// Капли на нетронутом тумане очень редки (Дима 03.12.2026: «прыщавое стекло», будто идёт дождь): средние в клетке 5 dp
// и крупные в клетке 12 dp. Стёртое пальцем место запотевает по-прежнему (зелёный канал и валик ниже).
const float MIST_MID = 0.003;
const float MIST_BIG = 0.003;
const float MIST_BIG_WET = 0.012;

float hash12(float2 p) {
    float3 p3 = fract(float3(p.x, p.y, p.x) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float2 hash22(float2 p) {
    float3 p3 = fract(float3(p.x, p.y, p.x) * float3(0.1031, 0.1030, 0.0973));
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.xx + p3.yz) * p3.zy);
}

// Капля одного размера в клетке [cellDp]: есть с долей [share], радиус [rMin]…[rMax] dp. Высота (доля MAX_H) и наклон.
float3 bead(float2 q, float cellDp, float share, float rMin, float rMax, float salt) {
    float2 c = floor(q / cellDp) + salt;
    if (hash12(c + 7.13) >= share) return float3(0.0);
    float2 h = hash22(c);
    float r = min(mix(rMin, rMax, h.x * h.x), cellDp * 0.45);
    float2 jitter = hash22(c + 31.7) - 0.5;
    float2 center = (floor(q / cellDp) + 0.5) * cellDp + jitter * (cellDp - 2.0 * r);
    float2 e = q - center;
    e.y *= (e.y > 0.0) ? 0.9 : 1.08;
    float len = length(e);
    float rr = len / r;
    if (rr >= 1.0) return float3(0.0);
    float top = min(MAX_H, 0.55 * r);
    float v = top / MAX_H * sqrt(1.0 - rr * rr);
    float2 dir = e / max(len, 0.0001);
    float2 g = -dir * (top / r) * rr / sqrt(max(1.0 - rr * rr, 0.04));
    return float3(v, g);
}

// Снимок неба маленький (клетка [skyTexel] пикселей экрана), и край холма шёл по матовости ступеньками. Девять точек с весами
// колокола через клетку дают ровный край.
float3 softSky(float2 p) {
    float t = skyTexel;
    float3 near = sky.eval(p + float2(t, 0.0)).rgb + sky.eval(p - float2(t, 0.0)).rgb
        + sky.eval(p + float2(0.0, t)).rgb + sky.eval(p - float2(0.0, t)).rgb;
    float3 far = sky.eval(p + float2(t, t)).rgb + sky.eval(p + float2(-t, t)).rgb
        + sky.eval(p + float2(t, -t)).rgb + sky.eval(p + float2(-t, -t)).rgb;
    return sky.eval(p).rgb * 0.25 + near * 0.125 + far * 0.0625;
}

half4 main(float2 p) {
    float2 q = p / px;
    float2 dims = size / px;
    half4 m = mask.eval(p);
    float film = m.r;
    float regrow = m.g;
    float rim = m.b;

    float filmStage = smoothstep(0.02, 0.45, level);
    float midStage = smoothstep(0.25, 0.7, level);
    float bigStage = smoothstep(0.55, 1.0, level);
    float bottom = smoothstep(0.45, 1.0, q.y / dims.y);
    float side = min(min(q.x, dims.x - q.x), dims.y - q.y);
    float edge = 1.0 - smoothstep(0.0, 16.0, side);
    float wetter = clamp(0.4 * bottom + 0.5 * edge, 0.0, 1.0);

    float3 fine = bead(q, 1.1, 0.9, 0.25, 0.5, 0.0);
    float grow = smoothstep(0.0, 1.0, ripe);
    // На стёртом месте капли растут с зелёным каналом: сразу после пальца их нет совсем.
    float sized = mix(1.0, 0.25 + 0.75 * regrow, 1.0 - film);
    float midShare = film * midStage * mix(MIST_MID, MIST_MID * 0.5, grow) * (1.0 + wetter) + (1.0 - film) * regrow * 0.12 + rim * 0.3;
    float3 a = bead(q, 5.0, midShare, mix(0.3, 0.9, grow) * sized, mix(0.7, 2.0, grow) * sized, 11.0);
    float bigShare = film * bigStage * grow * (MIST_BIG + MIST_BIG_WET * wetter) + rim * 0.35;
    float3 b = bead(q, 12.0, bigShare, 1.6, 2.8 + 0.6 * rim, 23.0);
    float3 d = a.x >= b.x ? a : b;

    for (int i = 0; i < 6; i++) {
        float4 head = heads[i];
        if (head.z <= 0.0) continue;
        float2 e = p - head.xy;
        if (e.y < 0.0) e.y /= (1.0 + head.w);
        float len = length(e);
        float rr = len / head.z;
        if (rr < 1.0) {
            float r = head.z / px;
            float top = min(MAX_H, 0.55 * r);
            float v = top / MAX_H * sqrt(1.0 - rr * rr);
            if (v > d.x) {
                float2 dir = e / max(len, 0.001);
                d = float3(v, -dir * (top / r) * rr / sqrt(max(1.0 - rr * rr, 0.04)));
            }
        }
    }

    float3 behind = softSky(p);
    float lum = dot(behind, float3(0.299, 0.587, 0.114));
    float3 base = mix(float3(0.945, 0.961, 0.976), tint, 0.3);
    float3 filmCol = mix(base, behind + 0.1, 0.3) + behind * smoothstep(0.55, 0.95, lum) * 0.3;
    // Край следа рваный по мельчайшим каплям, а не по клеткам карты.
    float torn = smoothstep(0.2, 0.8, film + 0.6 * fine.x - 0.15);
    float filmA = FILM * filmStage * torn * (0.85 + 0.35 * wetter) * (0.8 + 0.5 * fine.x);

    float dm = smoothstep(0.0, 0.04, d.x);
    if (dm <= 0.0) return half4(filmCol * filmA, filmA);
    float2 gd = float2(d.y, d.z);
    half4 seen = sky.eval(p + gd * refraction);
    float slope = length(gd);
    float dark = smoothstep(0.7, 2.4, slope);
    float3 n = normalize(float3(-gd, 1.0));
    float spec = pow(max(dot(n, normalize(float3(-0.35, -0.8, 0.5))), 0.0), 28.0);
    float under = clamp(n.y, 0.0, 1.0);
    // На светлом небе капля прозрачная с бликом: с тёмной кромкой она выглядела коричневым песком (доска 11). Ночью как была.
    float day = smoothstep(0.3, 0.6, lum);
    float3 dropCol = seen.rgb * (1.0 - 0.35 * dark) * (1.0 - 0.2 * under);
    dropCol = mix(dropCol, mix(behind, float3(1.0), 0.35 + 0.3 * clamp(-n.y, 0.0, 1.0)) * (1.0 - 0.12 * dark), day) + spec * 0.7;
    float dropA = mix(0.8, 0.55, day);
    float alpha = mix(filmA, dropA, dm);
    return half4(mix(filmCol * filmA, dropCol * dropA, dm), alpha);
}
"""
