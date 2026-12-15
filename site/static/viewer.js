// RBI Terrain site: the 3D viewer, by Maddie/Matta (E_DX). MIT licence.
// Loads data/loch-lomond-web.json (heights in decimetres as int16, land cover as bytes, both base64) and draws it
// with WebGL 2: land cover colours, lit by the sun from the north-west, water level and glinting. Drag to turn,
// scroll or pinch to zoom, arrow keys too. Without WebGL 2 it shows the flat shaded map instead.
(function () {
  'use strict';
  var canvas = document.getElementById('terrain');
  var stats = document.getElementById('stats');
  var flat = document.getElementById('flat');
  var exag = document.getElementById('exag');
  var exagOut = document.getElementById('exag-out');
  if (!canvas) return;

  function showFlat(why) {
    canvas.hidden = true;
    flat.hidden = false;
    if (why) stats.textContent = why;
  }

  var gl = canvas.getContext('webgl2', { antialias: true });
  if (!gl) { showFlat('Your browser has no WebGL 2, so here is the flat shaded map instead.'); return; }

  var reduce = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  var view = { yaw: -0.5, pitch: 0.75, dist: 1.6, exag: 2 };
  var model = null, prog, vao, count = 0, waterLevel = 0;

  function b64(s) {
    var bin = atob(s), out = new Uint8Array(bin.length);
    for (var i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
    return out;
  }

  function hex(c) { return [parseInt(c.slice(1, 3), 16) / 255, parseInt(c.slice(3, 5), 16) / 255, parseInt(c.slice(5, 7), 16) / 255]; }

  var vs = '#version 300 es\n' +
    'in vec3 pos; in vec3 col; in vec3 nrm; in float water;\n' +
    'uniform mat4 mvp; uniform float exag;\n' +
    'out vec3 vcol; out vec3 vn; out float vwater; out vec3 vpos;\n' +
    'void main(){ vec3 p = vec3(pos.x, pos.y * exag, pos.z); vpos = p; vcol = col; vn = normalize(vec3(nrm.x, nrm.y / exag, nrm.z)); vwater = water; gl_Position = mvp * vec4(p, 1.0); }';
  var fs = '#version 300 es\nprecision highp float;\n' +
    'in vec3 vcol; in vec3 vn; in float vwater; in vec3 vpos; uniform vec3 eye; uniform float t; out vec4 o;\n' +
    'void main(){ vec3 L = normalize(vec3(-0.5, 0.75, -0.45)); vec3 n = normalize(vn);\n' +
    '  float d = max(dot(n, L), 0.0); vec3 c = vcol * (0.38 + 0.8 * d);\n' +
    '  if (vwater > 0.5) { vec3 v = normalize(eye - vpos); vec3 h = normalize(L + v);\n' +
    '    float ripple = sin(vpos.x * 900.0 + t) * sin(vpos.z * 700.0 - t * 0.8) * 0.5 + 0.5;\n' +
    '    c = vcol * 0.75 + vec3(0.9, 0.95, 1.0) * pow(max(dot(vec3(0.0, 1.0, 0.0), h), 0.0), 60.0) * (0.5 + 0.5 * ripple) + vec3(0.06, 0.1, 0.14) * pow(1.0 - max(v.y, 0.0), 3.0); }\n' +
    '  float fog = clamp((length(eye - vpos) - 1.2) / 2.5, 0.0, 0.6); o = vec4(mix(c, vec3(0.09, 0.05, 0.07), fog), 1.0); }';

  function shader(type, src) {
    var s = gl.createShader(type);
    gl.shaderSource(s, src);
    gl.compileShader(s);
    if (!gl.getShaderParameter(s, gl.COMPILE_STATUS)) throw new Error(gl.getShaderInfoLog(s));
    return s;
  }

  function build(d) {
    var w = d.width, h = d.height;
    var hb = b64(d.heights), dv = new DataView(hb.buffer), lc = b64(d.landcover);
    var colours = {};
    Object.keys(d.colours).forEach(function (k) { colours[k] = hex(d.colours[k]); });
    var span = Math.max(w, h) * d.cellMetres;            // metres across the longest side, mapped to 1 unit
    var sx = (w * d.cellMetres) / span, sz = (h * d.cellMetres) / span;
    var heights = new Float32Array(w * h), lowWater = Infinity;
    for (var i = 0; i < w * h; i++) {
      heights[i] = dv.getInt16(i * 2, true) / 10;
      if (lc[i] === 1) lowWater = Math.min(lowWater, heights[i]);
    }
    waterLevel = isFinite(lowWater) ? lowWater : 0;
    var pos = new Float32Array(w * h * 3), col = new Float32Array(w * h * 3), nrm = new Float32Array(w * h * 3), wat = new Float32Array(w * h);
    var cell = 1 / Math.max(w, h);
    for (var y = 0; y < h; y++)
      for (var x = 0; x < w; x++) {
        var k = y * w + x;
        pos[k * 3] = (x / (w - 1) - 0.5) * sx;
        pos[k * 3 + 1] = (heights[k] - d.min) / span;
        pos[k * 3 + 2] = (y / (h - 1) - 0.5) * sz;
        var c = colours[lc[k]] || colours[0];
        col[k * 3] = c[0]; col[k * 3 + 1] = c[1]; col[k * 3 + 2] = c[2];
        var hl = heights[y * w + Math.max(0, x - 1)], hr = heights[y * w + Math.min(w - 1, x + 1)];
        var hu = heights[Math.max(0, y - 1) * w + x], hd = heights[Math.min(h - 1, y + 1) * w + x];
        nrm[k * 3] = (hl - hr) / span; nrm[k * 3 + 1] = 2 * cell; nrm[k * 3 + 2] = (hu - hd) / span;
        wat[k] = lc[k] === 1 ? 1 : 0;
      }
    var idx = new Uint32Array((w - 1) * (h - 1) * 6), n = 0;
    for (y = 0; y < h - 1; y++)
      for (x = 0; x < w - 1; x++) {
        var a = y * w + x, b = a + 1, c2 = a + w, d2 = c2 + 1;
        idx[n++] = a; idx[n++] = c2; idx[n++] = b; idx[n++] = b; idx[n++] = c2; idx[n++] = d2;
      }
    count = n;
    prog = gl.createProgram();
    gl.attachShader(prog, shader(gl.VERTEX_SHADER, vs));
    gl.attachShader(prog, shader(gl.FRAGMENT_SHADER, fs));
    gl.linkProgram(prog);
    if (!gl.getProgramParameter(prog, gl.LINK_STATUS)) throw new Error(gl.getProgramInfoLog(prog));
    vao = gl.createVertexArray();
    gl.bindVertexArray(vao);
    function attr(name, data, size) {
      var buf = gl.createBuffer();
      gl.bindBuffer(gl.ARRAY_BUFFER, buf);
      gl.bufferData(gl.ARRAY_BUFFER, data, gl.STATIC_DRAW);
      var loc = gl.getAttribLocation(prog, name);
      gl.enableVertexAttribArray(loc);
      gl.vertexAttribPointer(loc, size, gl.FLOAT, false, 0, 0);
    }
    attr('pos', pos, 3); attr('col', col, 3); attr('nrm', nrm, 3); attr('water', wat, 1);
    var ib = gl.createBuffer();
    gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, ib);
    gl.bufferData(gl.ELEMENT_ARRAY_BUFFER, idx, gl.STATIC_DRAW);
    model = { span: span, relief: (d.max - d.min) / span };
  }

  function mul(a, b) {
    var o = new Float32Array(16);
    for (var i = 0; i < 4; i++) for (var j = 0; j < 4; j++) {
      var s = 0;
      for (var k = 0; k < 4; k++) s += a[k * 4 + j] * b[i * 4 + k];
      o[i * 4 + j] = s;
    }
    return o;
  }

  function perspective(fov, aspect, near, far) {
    var f = 1 / Math.tan(fov / 2), nf = 1 / (near - far);
    return new Float32Array([f / aspect, 0, 0, 0, 0, f, 0, 0, 0, 0, (far + near) * nf, -1, 0, 0, 2 * far * near * nf, 0]);
  }

  function lookAt(e, c) {
    var zx = e[0] - c[0], zy = e[1] - c[1], zz = e[2] - c[2], zl = Math.hypot(zx, zy, zz);
    zx /= zl; zy /= zl; zz /= zl;
    var xx = zz, xy = 0, xz = -zx, xl = Math.hypot(xx, xz) || 1;
    xx /= xl; xz /= xl;
    var yx = zy * xz - zz * xy, yy = zz * xx - zx * xz, yz = zx * xy - zy * xx;
    return new Float32Array([xx, yx, zx, 0, xy, yy, zy, 0, xz, yz, zz, 0,
      -(xx * e[0] + xy * e[1] + xz * e[2]), -(yx * e[0] + yy * e[1] + yz * e[2]), -(zx * e[0] + zy * e[1] + zz * e[2]), 1]);
  }

  var start = performance.now(), queued = false;
  function frame() {
    queued = false;
    if (!model) return;
    var dpr = Math.min(2, window.devicePixelRatio || 1);
    var cw = Math.round(canvas.clientWidth * dpr), ch = Math.round(canvas.clientHeight * dpr);
    if (canvas.width !== cw || canvas.height !== ch) { canvas.width = cw; canvas.height = ch; }
    gl.viewport(0, 0, cw, ch);
    gl.clearColor(0, 0, 0, 0);
    gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);
    gl.enable(gl.DEPTH_TEST);
    var target = [0, model.relief * view.exag * 0.25, 0];
    var eye = [target[0] + view.dist * Math.cos(view.pitch) * Math.sin(view.yaw), target[1] + view.dist * Math.sin(view.pitch),
      target[2] + view.dist * Math.cos(view.pitch) * Math.cos(view.yaw)];
    var mvp = mul(perspective(0.8, cw / ch, 0.01, 20), lookAt(eye, target));
    gl.useProgram(prog);
    gl.uniformMatrix4fv(gl.getUniformLocation(prog, 'mvp'), false, mvp);
    gl.uniform1f(gl.getUniformLocation(prog, 'exag'), view.exag);
    gl.uniform3fv(gl.getUniformLocation(prog, 'eye'), eye);
    gl.uniform1f(gl.getUniformLocation(prog, 't'), reduce ? 0 : (performance.now() - start) / 1000);
    gl.bindVertexArray(vao);
    gl.drawElements(gl.TRIANGLES, count, gl.UNSIGNED_INT, 0);
    if (!reduce) request();
  }
  function request() { if (!queued) { queued = true; requestAnimationFrame(frame); } }

  // Turning and zooming: mouse, touch (one finger turns, two pinch) and keys.
  var pointers = new Map(), pinch = 0;
  canvas.tabIndex = 0;
  canvas.addEventListener('pointerdown', function (e) { canvas.setPointerCapture(e.pointerId); pointers.set(e.pointerId, [e.clientX, e.clientY]); });
  canvas.addEventListener('pointerup', function (e) { pointers.delete(e.pointerId); pinch = 0; });
  canvas.addEventListener('pointercancel', function (e) { pointers.delete(e.pointerId); pinch = 0; });
  canvas.addEventListener('pointermove', function (e) {
    if (!pointers.has(e.pointerId)) return;
    var last = pointers.get(e.pointerId);
    pointers.set(e.pointerId, [e.clientX, e.clientY]);
    if (pointers.size === 2) {
      var p = Array.from(pointers.values()), d = Math.hypot(p[0][0] - p[1][0], p[0][1] - p[1][1]);
      if (pinch) zoom(pinch / d);
      pinch = d;
      return;
    }
    view.yaw -= (e.clientX - last[0]) * 0.008;
    view.pitch = Math.max(0.12, Math.min(1.45, view.pitch + (e.clientY - last[1]) * 0.006));
    request();
  });
  canvas.addEventListener('wheel', function (e) { e.preventDefault(); zoom(Math.exp(e.deltaY * 0.001)); }, { passive: false });
  canvas.addEventListener('keydown', function (e) {
    var k = e.key;
    if (k === 'ArrowLeft') view.yaw += 0.1; else if (k === 'ArrowRight') view.yaw -= 0.1;
    else if (k === 'ArrowUp') view.pitch = Math.min(1.45, view.pitch + 0.08); else if (k === 'ArrowDown') view.pitch = Math.max(0.12, view.pitch - 0.08);
    else if (k === '+' || k === '=') zoom(0.9); else if (k === '-') zoom(1.1); else return;
    e.preventDefault();
    request();
  });
  function zoom(f) { view.dist = Math.max(0.25, Math.min(4, view.dist * f)); request(); }
  exag.addEventListener('input', function () { view.exag = parseFloat(exag.value); exagOut.textContent = exag.value + '×'; request(); });
  document.getElementById('reset').addEventListener('click', function () {
    view.yaw = -0.5; view.pitch = 0.75; view.dist = 1.6; view.exag = 2; exag.value = 2; exagOut.textContent = '2×'; request();
  });
  window.addEventListener('resize', request);

  fetch('data/loch-lomond-web.json').then(function (r) {
    if (!r.ok) throw new Error('not built yet');
    return r.json();
  }).then(function (d) {
    build(d);
    stats.textContent = d.name + ': ' + Math.round(d.width * d.cellMetres / 100) / 10 + ' × ' + Math.round(d.height * d.cellMetres / 100) / 10 +
      ' km, ' + Math.round(d.min) + ' to ' + Math.round(d.max) + ' m above the sea, ' + d.buildings.toLocaleString('en-GB') + ' buildings from OpenStreetMap.';
    request();
  }).catch(function (e) {
    showFlat('The Loch Lomond model isn’t here yet (' + e.message + '). It’s built when the site is published.');
  });
})();
