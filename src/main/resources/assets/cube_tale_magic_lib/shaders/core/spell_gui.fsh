#version 150

// Blue-purple GUI effects shared by the spell bar, the spell wheel and their highlights.
// GuiMode 0 FLOW: coord = GUI pixel position inside the spell bar; energy flowing through its bands and mullions,
//   pixel-quantised to keep the 16 px art feel. GuiParam = bar width in GUI pixels (for the slow sweep).
// GuiMode 1 SOFT_RECT: coord = offset from the rectangle centre in GUI pixels; GuiRect = (half width, half height,
//   corner radius, glow spread). Soft glow hugging the rounded rectangle edge, breathing, drifting violet <-> blue.
// GuiMode 2 WHEEL: coord.x = radial fraction 0..1 (inner to outer), coord.y = angular fraction 0..1 inside the band.
//   GuiParam = hover 0..1 (brighter, faster). Faint inside, bright rim, colour flowing along the arc, outward ripple.
// GuiMode 3 STARFIELD: coord = GUI pixel position + pan, GuiRect.xy = pan (for parallax). Observatory sky.
uniform sampler2D Sampler0;
uniform float GuiTime;
uniform float GuiMode;
uniform float GuiParam;
uniform vec4 GuiRect;

in vec4 vertexColor;
in vec2 coord;
out vec4 fragColor;

const vec3 DEEP = vec3(0.30, 0.12, 0.62);
const vec3 VIOLET = vec3(0.56, 0.36, 1.00);
const vec3 BLUE = vec3(0.30, 0.58, 1.00);
const vec3 CYAN = vec3(0.50, 0.88, 1.00);

vec3 palette(float t) {
    t = clamp(t, 0.0, 1.0);
    vec3 a = mix(DEEP, VIOLET, smoothstep(0.0, 0.4, t));
    vec3 b = mix(BLUE, CYAN, smoothstep(0.7, 1.0, t));
    return mix(a, b, smoothstep(0.35, 0.8, t));
}

float hash(vec2 p) {
    return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453);
}

float noise(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), u.x), mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), u.x), u.y);
}

float roundBox(vec2 p, vec2 halfSize, float r) {
    vec2 q = abs(p) - halfSize + vec2(r);
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

void main() {
    if (GuiMode > 3.5) {
        vec4 icon = texture(Sampler0, coord);
        if (GuiMode > 4.5) icon.rgb = 0.5 * mix(icon.rgb, vec3(dot(icon.rgb, vec3(0.2126, 0.7152, 0.0722))), 0.5);
        fragColor = vec4(mix(icon.rgb, vec3(1.0, 0.07, 0.04), GuiParam), icon.a);
        return;
    }
    vec3 color;
    float alpha;
    if (GuiMode < 0.5) {
        vec2 px = floor(coord);
        float wave = 0.5 + 0.5 * sin((px.x + px.y * 0.7) * 0.22 - GuiTime * 3.2);
        float slow = 0.5 + 0.5 * sin(px.x * 0.05 + px.y * 0.15 - GuiTime * 1.1);
        float width = max(GuiParam, 1.0);
        float head = fract(GuiTime * 0.18) * (width + 40.0) - 20.0;
        float sweep = px.x - head;
        float shine = exp(-sweep * sweep * 0.012);
        color = palette(0.25 + 0.55 * wave * slow + 0.35 * shine);
        alpha = vertexColor.a * (0.35 + 0.35 * wave + 0.45 * shine);
    } else if (GuiMode < 1.5) {
        float d = roundBox(coord, GuiRect.xy, GuiRect.z);
        float spread = max(GuiRect.w, 0.5);
        float pulse = 0.78 + 0.22 * sin(GuiTime * 3.0);
        float outside = exp(-max(d, 0.0) / spread * 2.2) * step(0.0, d);
        float inside = exp(min(d, 0.0) / spread * 3.0) * (1.0 - step(0.0, d));
        float glow = max(outside, inside * 0.8);
        float drift = 0.5 + 0.5 * sin(GuiTime * 1.3 + atan(coord.y, coord.x) * 2.0);
        // GuiParam 1 keeps the vertex colour pure (red lock glow); 0 drifts it towards the violet / blue palette.
        color = mix(vertexColor.rgb, mix(VIOLET, BLUE, drift), 0.35 * (1.0 - GuiParam));
        alpha = vertexColor.a * glow * pulse;
    } else if (GuiMode > 2.5) {
        // STARFIELD: coord = GUI pixel position plus pan. Two star layers with parallax, twinkling; violet / indigo
        // nebula clouds drifting slowly. Pixel-quantised like the rest of the GUI.
        vec2 p = floor(coord);
        vec2 far = floor((coord - GuiRect.xy * 0.6) / 1.0);
        vec3 sky = vec3(0.035, 0.02, 0.09);
        float n1 = noise(p * 0.018 + vec2(GuiTime * 0.02, 0.0));
        float n2 = noise(p * 0.035 - vec2(0.0, GuiTime * 0.015) + 7.3);
        float cloud = smoothstep(0.45, 0.95, n1 * 0.65 + n2 * 0.45);
        sky = mix(sky, vec3(0.20, 0.08, 0.36), cloud * 0.55);
        sky = mix(sky, vec3(0.10, 0.12, 0.40), smoothstep(0.6, 1.0, n2) * 0.35);
        float star = 0.0;
        float h1 = hash(far);
        if (h1 > 0.985) star = 0.5 + 0.5 * sin(GuiTime * (1.5 + h1 * 6.0) + h1 * 40.0);
        float h2 = hash(p + 91.0);
        if (h2 > 0.996) star = max(star, 0.75 + 0.25 * sin(GuiTime * 2.2 + h2 * 30.0));
        color = sky + star * mix(vec3(0.75, 0.80, 1.0), vec3(0.85, 0.70, 1.0), hash(p + 3.0));
        alpha = vertexColor.a;
    } else {
        float r = clamp(coord.x, 0.0, 1.0);
        float hover = clamp(GuiParam, 0.0, 1.0);
        float speed = 0.5 + 1.2 * hover;
        float flow = 0.5 + 0.5 * sin(coord.y * 6.2832 - GuiTime * speed * 2.0);
        float ripple = 0.5 + 0.5 * sin(r * 11.0 - GuiTime * (2.0 + hover * 2.0));
        float rim = smoothstep(0.55, 1.0, r);
        // Dark glass: the palette only tints the base colour, the rim lights up a little along the flow.
        color = mix(vertexColor.rgb, palette(0.3 + 0.5 * flow + 0.2 * rim) * 0.55, 0.22 + 0.22 * hover);
        alpha = vertexColor.a * (0.70 + 0.20 * r * r + 0.06 * ripple) * (0.92 + 0.12 * hover);
        color += palette(0.6 + 0.4 * flow) * rim * rim * (0.06 + 0.10 * hover) * (0.6 + 0.4 * ripple);
    }
    if (alpha < 0.004) discard;
    fragColor = vec4(min(color, vec3(1.0)), min(alpha, 1.0));
}
