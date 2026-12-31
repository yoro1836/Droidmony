#version 300 es
// The whole phone is one mesh: the right half lies still, the left one turns with the hinge, the inner screen and the spine are bent here.
precision highp float;
layout(location=0) in ivec3 a_pos; layout(location=1) in uvec2 a_kind; layout(location=2) in vec2 a_normal;
uniform mat4 phone, eye; uniform float fold, round_; uniform mat2 turn;
uniform vec3 at[30], light[30], away[30];
out vec3 where_, normal, body, sky; out vec2 flat_; out float free_; out vec3 pull; flat out int kind;
const float F = 2.25, AX = 2.5, SW = 71., SH = 77.3, C = 9.;
vec3 unfold(vec2 e) { vec3 n = vec3(e, 1. - abs(e.x) - abs(e.y)); if (n.z < 0.) n.xy = (1. - abs(n.yx)) * vec2(n.x >= 0. ? 1. : -1., n.y >= 0. ? 1. : -1.); return normalize(n); }
vec3 swing(vec3 p) { float c = cos(fold), s = sin(fold), a = p.z - AX; return vec3(p.x * c + a * s, p.y, -p.x * s + a * c + AX); }
void main() {
  int k = int(a_kind.x); bool left = k >= 128; kind = k & 127; free_ = float(a_kind.y) / 255.; vec3 p = vec3(a_pos) / 400., n = unfold(a_normal); body = p; flat_ = p.xy; int m = kind & 63;
  if (m == 19) { where_ = vec3(p.xy, 0.); normal = vec3(0, 0, 1); gl_Position = vec4(turn * p.xy, .99999, 1.); sky = pull = vec3(0); return; }
  if (m == 16) {
    float u = p.x, e = SW - abs(u), z = F + .06, r = round_, h = SH - (e < r ? r - sqrt(max(0., r * r - (r - e) * (r - e))) : 0.); p.y = p.y > 0. ? h : -h; flat_ = vec2(u, p.y);
    if (abs(u) < C) { float t = (u + C) / (2. * C), s = 1. - t, k_ = 2. * C / 3.; vec2 a = swing(vec3(-C, 0, z)).xz, b = vec2(C, z), c1 = a + vec2(cos(fold), -sin(fold)) * k_, c2 = b - vec2(k_, 0);
      p.xz = s * s * s * a + 3. * s * s * t * c1 + 3. * s * t * t * c2 + t * t * t * b; vec2 d = s * s * (c1 - a) + 2. * s * t * (c2 - c1) + t * t * (b - c2); n = normalize(vec3(-d.y, 0, d.x)); }
    else if (u < 0.) { p = swing(vec3(u, p.y, z)); n = vec3(sin(fold), 0, cos(fold)); } else { p.z = z; n = vec3(0, 0, 1); }
  } else if (m == 18) {
    float o = 1. - fold / 3.14159265, b = 1.75 + 2.6 * min(1., o * 4.), e = 1.3 * min(1., o * 3.), t = radians(p.x * 2.), g = fold / 2., u = 4.6 * sin(t), d = e + (b - e) * cos(t); vec2 out_ = vec2(-sin(g), -cos(g)), side = vec2(-out_.y, out_.x);
    vec2 q = side * sin(t) * .9 + out_ * cos(t); vec2 at_ = side * u + out_ * d - q * p.z; vec2 flank = normalize(side * sin(t) / 4.6 + out_ * cos(t) / b); p = vec3(at_.x, p.y, AX + at_.y); n = normalize(vec3(flank.x * abs(n.x), n.y, flank.y * abs(n.x)));
  } else if (left) { p = swing(p); n = swing(n + vec3(0, 0, AX)) - vec3(0, 0, AX); if (m == 15) flat_ = vec2(-(body.x + 36.05), body.y); }
  vec4 w = phone * vec4(p, 1.); where_ = w.xyz; normal = mat3(phone) * n; gl_Position = eye * w; sky = pull = vec3(0);
  if (m == 3 || m == 13 || m == 14 || m == 17 || m == 5) for (int i = 0; i < 30; i++) { vec3 l = at[i] - where_; float q = dot(l, l); l *= inversesqrt(q); float f = max(dot(l, normal), 0.) * max(-dot(l, away[i]), 0.) / q; sky += light[i] * f; pull += l * f * light[i].g; }
}
