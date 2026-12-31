#version 300 es
precision highp float; precision highp sampler3D;
in vec3 where_, normal, body, sky; in vec2 flat_; in float free_; in vec3 pull; flat in int kind; out vec4 color;
uniform mat4 phone; uniform vec3 cam, camIn; uniform float fold, body_, back; uniform vec2 glow, view; uniform vec4 outer, inner; /* how large the picture is on the screen, mm; where its middle is */ uniform mat2 built; /* how the inner panel is built in */
uniform sampler2D leather, tables, outside, inside; uniform sampler3D tone;
uniform vec3 boxAt[5], boxX[5], boxY[5], boxZ[5], boxC[5]; uniform vec2 boxS[5]; /* X and Y: along the box, 1 from edge to edge; Z: where it shines to; S: 1 / its size */
const float F = 2.25, AX = 2.5, CX = 36.05, CY = 43.2, B = -2.485;
vec3 lit(vec3 v) { return texture(tone, (log2(max(v, vec3(1e-6)) / .18) + 10.) / 16.5 * (31. / 32.) + .5 / 32.).rgb; }
float step_(float a, float x) { x = clamp(x / (2. * a) + .5, 0., 1.); return x * x * x * (x * (6. * x - 15.) + 10.); }
float band(float u, float s) { float h = sqrt(.0441 + 4. * s * s); return step_(h, u - .21) - step_(h, u - .79); }
vec3 world(float y, float row) { return texture(tables, vec2(clamp(y, -1., 1.) * (127. / 256.) + .5, (row + .5) / 8.)).rgb; }
float row(float s) { return s < .02 ? s / .02 : s < .05 ? 1. + (s - .02) / .03 : s < .1 ? 2. + (s - .05) / .05 : s < .2 ? 3. + (s - .1) / .1 : s < .35 ? 4. + (s - .2) / .15 : min(6., 5. + (s - .35) / .2); }
/** What is seen from p in the direction d: the light all round, and the five soft boxes where they really stand. s: how far the look is spread, in radians. */
vec3 room(vec3 p, vec3 d, float s) { vec3 c = world(d.y, row(s));
  for (int i = 0; i < 5; i++) { float q = dot(d, boxZ[i]); if (q > -.02) continue; /* it shines the other way */ vec3 l = boxAt[i] - p; float t = dot(l, boxZ[i]) / q; if (t <= 0.) continue; vec3 h = d * t - l; vec2 uv = vec2(dot(h, boxX[i]), dot(h, boxY[i])), w = s * t * boxS[i], far = abs(uv) - .29 - sqrt(.0441 + 4. * w * w); if (max(far.x, far.y) > 0.) continue; uv += .5; c += boxC[i] * band(uv.x, w.x) * band(uv.y, w.y); }
  return c; }
float schlick(float f0, float c) { c = 1. - c; float q = c * c; return f0 + (1. - f0) * q * q * c; }
float near_(float v, float c, float w) { return step(abs(v - c), w); }
/** A picture on a screen, as Android would show it. */
vec4 shows(sampler2D s, vec2 p, vec4 z, mat2 b) { vec2 u = (p - z.zw) / z.xy + .5; vec4 c = texture(s, b * vec2(u.x - .5, .5 - u.y) + .5); vec2 e = fwidth(u), a = clamp(min(u, 1. - u) / e + .5, 0., 1.); return vec4(c.rgb, a.x * a.y); }
// The lenses: for each of the three its middle and the size of the first glass, then the curved faces from outside to inside: where the face lies, its curve (minus: hollow), its size, the colour of its coating
const vec3 LENS[3] = vec3[3](vec3(-9.8, 9., 3.75), vec3(9.8, 9., 3.35), vec3(9.8, -9., 3.05));
const vec4 FACE[18] = vec4[18](vec4(2.72, 11, 1, 0), vec4(1.92, 17, 1, 0), vec4(1.85, -30, .93, 1), vec4(1.3, 9, .93, 1), vec4(.85, 8, .84, 2), vec4(-.15, -12, .8, 3),
  vec4(2.85, 6.2, 1, 0), vec4(1.9, 5.4, 1, 0), vec4(1.5, -20, .8, 1), vec4(.9, 6, .8, 1), vec4(.5, 5, .62, 3), vec4(-.5, 7, .6, 2),
  vec4(2.6, 15, 1, 1), vec4(1.9, -40, 1, 1), vec4(1.7, -26, .88, 3), vec4(1.1, 16, .88, 3), vec4(.5, 9, .7, 0), vec4(-.7, -14, .66, 2));
const vec3 COAT[4] = vec3[4](vec3(.16, .34, 1.) * .074, vec3(.42, .2, 1.) * .096, vec3(.1, .55, .95) * .104, vec3(.95, .25, .65) * .089);
/** What the glass over the camera and its lenses throw back towards the eye, for whatever lies under them. Heights are counted outwards from the leather. */
vec3 glass(vec3 p, out vec3 through) { vec3 d = normalize(p - camIn), c; through = vec3(.93); float t = (B - 3.86 - camIn.z) / d.z; vec3 h = camIn + d * t; mat3 m = mat3(phone);
  c = room((phone * vec4(h, 1)).xyz, m * vec3(d.xy, -d.z), .008) * schlick(.034, abs(d.z)) * 1.85;
  for (int i = 0; i < 3; i++) { vec3 o = vec3(CX + LENS[i].x, CY + LENS[i].y, 0); float r0 = LENS[i].z; vec3 e = camIn + d * ((B - 2.6 - camIn.z) / d.z) - o; if (dot(e.xy, e.xy) > r0 * r0) continue; through *= vec3(.8, .83, .95);
    for (int k = 0; k < 6; k++) { vec4 f = FACE[i * 6 + k]; float R = f.y; bool back_ = (k & 1) == 1 && f.y > 0. && k < 4; float z = back_ ? f.x - f.y * -1. : f.x - R; R = abs(R); /* the middle of the ball */ vec3 q = camIn - vec3(o.xy, B - z); float b = dot(q, d), w = b * b - dot(q, q) + R * R; if (w < 0.) continue; w = sqrt(w); float t0 = -b - w, t1 = -b + w; vec3 a = q + d * t0; if (abs(length(a.xy) - 0.) > r0 * f.z || (z > f.x)) a = q + d * t1; if (length(a.xy) > r0 * f.z) continue;
      vec3 n = a / R; if (dot(n, d) > 0.) n = -n; vec3 g = reflect(d, n); /* on its way out it has to pass the first glass's edge */ float up = (2.7 - f.x) / max(-g.z, .05); vec2 x = a.xy + g.xy * up; float pass = smoothstep(r0 * 1.12, r0 * .92, length(x)); if (g.z >= 0. || pass <= 0.) continue; c += room((phone * vec4(a + vec3(o.xy, B - z), 1)).xyz, m * g, .012) * COAT[int(f.w)] * pass * (1. + 3. * pow(1. - abs(dot(n, d)), 5.)); } }
  return c; }
void main() {
  int m = kind & 63; bool under = kind >= 64; vec3 v = normalize(cam - where_), n = normalize(normal), c = vec3(0);
  if (m == 19) { vec2 p = vec2(where_.xy * view * (cam.z + 420.)); float r = 1. - length(vec2(p.x * .0019, p.y * .00145 + .05)); r = clamp(r, 0., 1.); r = r * r * (3. - 2. * r); c = mix(vec3(.0025, .0022, .003), vec3(.026, .019, .019), r) * back; color = vec4(lit(c) + (fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(.06711056, .00583715)))) - .5) / 255., 1); return; }
  if (dot(n, v) < 0.) n = reflect(n, v); float nv = max(dot(n, v), .001), s = .02; vec3 f0 = vec3(.04), dif = vec3(0), add = vec3(0); bool metal = true; float gloss = 1.;
  if (m == 0) { float x = abs(body.x), y = abs(body.y), b = max(step(77.5, y) * max(near_(x, 13.5, .45), near_(x, 59.5, .45)), step(71.2, x) * near_(y, 63.5, .45)); f0 = mix(vec3(.88, .70, .50), vec3(.04), b); dif = vec3(.50, .39, .28) * b; s = mix(.045, .3, b); metal = b < .5; }
  else if (m == 1) { f0 = vec3(.91, .74, .55); s = .026; } else if (m == 18 || m == 2) { f0 = vec3(.87, .69, .49); s = .065; }
  else if (m == 3) { vec3 t = texture(leather, flat_ / 13.714).rgb; mat3 o = mat3(phone); vec3 b = vec3(t.xy * 2. - 1., 0); n = normalize(n + o * vec3(b.x, b.y, 0) * .8); nv = max(dot(n, v), .001); dif = mix(vec3(.135, .0085, .0085), vec3(.172, .0115, .0112), t.z); f0 = vec3(.03); s = .38; metal = false; gloss = 1.1; }
  else if (m == 4) { f0 = vec3(.04); dif = vec3(.006); s = .28; metal = false; gloss = .6; } else if (m == 5) { dif = vec3(.004); s = .45; metal = false; gloss = .4; }
  else if (m == 6) { f0 = vec3(.055, .056, .062); s = .115; } else if (m == 7) { dif = vec3(.0045); s = .3; metal = false; gloss = 1.; } else if (m == 8) { f0 = vec3(.022); s = .21; }
  else if (m == 9) { f0 = vec3(.1, .1, .115); s = .097; } else if (m == 10) { f0 = vec3(.03, .03, .034); s = .18; } else if (m == 11) { f0 = vec3(.022, .036, .049); s = .03; } else if (m == 12) { dif = vec3(.02, .012, .02); s = .012; metal = false; }
  else if (m == 13) { dif = vec3(.86, .85, .80); add = vec3(1., .97, .9) * .3; s = .25; metal = false; } else if (m == 14) { dif = vec3(.8, .5, .22); add = vec3(1., .7, .35) * .3; s = .25; metal = false; }
  else if (m == 17) { bool up = body.y > CY; dif = up ? vec3(.3, .3, .29) : vec3(.26, .17, .08); add = (up ? vec3(1., .97, .9) : vec3(1., .7, .35)) * .08; s = .05; metal = false; n = normalize(n + mat3(phone) * vec3(0, .10 * sin(body.y * 32.), 0)); nv = max(dot(n, v), .001); }
  else { s = m == 15 ? .004 : .01; metal = false; dif = vec3(.003); }
  vec3 bend = fwidth(n); s = sqrt(s * s + min(.06, dot(bend, bend) * .5)); // a sharp edge smaller than a dot does not glitter
  vec3 d = reflect(-v, n), e = body_ > 0. ? room(where_, d, s) : vec3(0); vec4 pic = vec4(0);
  if (m == 15) { pic = shows(outside, flat_, outer, mat2(1.)); pic.a *= glow.x; }
  if (m == 16) { pic = shows(inside, flat_, inner, built); pic.a *= glow.y;
    // the other half stands in what the screen reflects: its picture is seen in place of the room
    vec3 lp = transpose(mat3(phone)) * (where_ - phone[3].xyz), ld = transpose(mat3(phone)) * d; bool l = flat_.x < 0.; float co = cos(fold), si = sin(fold); vec3 pn = l ? vec3(0, 0, 1) : vec3(si, 0, co), po = l ? vec3(0, 0, F) : vec3((F - AX) * si, 0, (F - AX) * co + AX); float q = dot(ld, pn), t = dot(po - lp, pn) / q;
    if (q < -.001 && t > .05) { vec3 h = lp + ld * t; vec2 u = vec2(l ? h.x : -length(vec2(h.x, h.z - AX)), h.y); float in_ = smoothstep(72.5, 71., abs(u.x)) * smoothstep(78.6, 77., abs(u.y)) * (l ? step(0., h.x) : step(h.x * co - (h.z - AX) * si, 0.)); vec4 o = shows(inside, u, inner, built); vec3 g = pow(o.rgb, vec3(2.2)) * 1.3 * o.a * glow.y; e = mix(e, g, in_); } }
  float occ = clamp(pow(nv + free_, exp2(-16. * s - 1.)) - 1. + free_, 0., 1.);
  if (metal) c = e * (f0 + (1. - f0) * pow(1. - nv, 5.) * (1. - s * 2.)) * occ;
  else { vec3 fall = sky * max(dot(pull, n), 0.) / max(dot(pull, normalize(normal)), 1e-4) + world(n.y, 7.); c = dif * fall / 3.14159265 * free_ + e * (f0.r + max(1. - f0.r - s * 1.4, 0.) * pow(1. - nv, 5.)) * gloss * occ + add; }
  if (under) { vec3 t; vec3 g = glass(body, t); c = c * t + g; }
  c = lit(c * body_); if (m == 15 || m == 16) { vec3 p = pic.rgb * pic.a; c = p + (1. - p) * c; }
  color = vec4(c + (fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(.06711056, .00583715)))) - .5) / 255., 1);
}
