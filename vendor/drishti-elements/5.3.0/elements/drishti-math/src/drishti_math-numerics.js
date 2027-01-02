/*
 * Drishti Elements
 *
 * Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
 * All rights reserved.
 *
 * PROPRIETARY.
 *
 * This file is the proprietary property of Ashutosh Sinha.
 * Copying, use, modification or distribution of this file, via any medium,
 * is not permitted except with the express prior written permission of the
 * copyright holder.
 *
 * See the LICENSE file in the root of this repository.
 */
/* drishti-math, numerics: Brent's root of one variable, Brent's minimum of one variable, the Nelder-Mead simplex with restarts, and integration
   (composite Simpson; adaptive Gauss-Kronrod 7-15).
   Operation for operation the algorithms of the Java library drishti-math (Optimise): the same inputs give the same root, minimum,
   iteration and evaluation counts (the shared vectors in tests/elements/math-vectors/callbacks/numerics.json); the server has no quadrature, so the integration
   vectors are closed-form integrals. */
import { MathError, f64 } from './drishti_math-core.js';

const EPS = Number.EPSILON;

/**
 * @typedef {Object} RootResult
 * @property {number} root the root found (NaN when the function gave NaN inside the bracket)
 * @property {number} value the function at the root
 * @property {number} iterations the iterations used
 * @property {boolean} converged true when the bracket shrank below the tolerance
 */

/**
 * @typedef {Object} MinResult
 * @property {Float64Array} x the minimiser
 * @property {number} value the function at x
 * @property {number} iterations the iterations used
 * @property {number} evaluations the function evaluations used
 * @property {boolean} converged true when the tolerance was met
 */

/**
 * @typedef {Object} NelderMeadOptions
 * @property {number} step the initial simplex step (0.1 in the defaults)
 * @property {number} restartStep the step of each restart (0.02)
 * @property {number} fTolerance the relative spread of the vertex values that ends a run (1e-12)
 * @property {number} xTolerance the largest coordinate distance of a vertex from the best that ends a run (1e-8)
 * @property {number} maxIterations the iteration limit of one run (5000)
 * @property {number} maxRuns the most runs, the first included (4)
 */

/** The Nelder-Mead defaults, the same as drishti-math's NelderMeadOptions.defaults(). */
export const NELDER_MEAD_DEFAULTS = Object.freeze({ step: 0.1, restartStep: 0.02, fTolerance: 1e-12, xTolerance: 1e-8, maxIterations: 5000, maxRuns: 4 });

/** @private checks the six Nelder-Mead options */
function nmOptions(o) {
  if (!o || typeof o !== 'object') { throw new MathError('nelderMead needs its options: pass NELDER_MEAD_DEFAULTS or a copy of it with changes'); }
  for (const k of Object.keys(NELDER_MEAD_DEFAULTS)) {
    if (typeof o[k] !== 'number' || o[k] !== o[k]) { throw new MathError('nelderMead option ' + k + ' must be a number: ' + o[k]); }
  }
  return o;
}

/** @private Java's Math.copySign */
function copySign(m, s) {
  return (s < 0 || Object.is(s, -0)) ? -Math.abs(m) : Math.abs(m);
}

/** @private Java's Double.compare: NaN after everything, -0 before +0 */
function javaCompare(a, b) {
  if (a < b) { return -1; }
  if (a > b) { return 1; }
  const an = a !== a, bn = b !== b;
  if (an || bn) { return an === bn ? 0 : an ? 1 : -1; }
  const na = Object.is(a, -0), nb = Object.is(b, -0);
  return na === nb ? 0 : na ? -1 : 1;
}

/** @private refuses a non-function */
function fn(f) {
  if (typeof f !== 'function') { throw new MathError('the objective must be a function'); }
  return f;
}

/**
 * A root of f in [a, b] by Brent's method (bisection, secant and inverse quadratic interpolation; never worse than bisection). f(a) and f(b)
 * must differ in sign, or one of them be zero; otherwise, and for a NaN at either end, a MathError. The root is within
 * 2 eps |x| + tolerance / 2 of an exact root of the bracket; at most 300 iterations (converged false after them, or when f gives NaN inside).
 * @param {function(number): number} f
 * @param {number} a
 * @param {number} b
 * @param {number} tolerance positive (required, as on the server)
 * @returns {RootResult}
 */
export function findRoot(f, a, b, tolerance) {
  fn(f);
  const tol = tolerance;
  if (!(tol > 0) || !Number.isFinite(a) || !Number.isFinite(b)) { throw new MathError('the bracket must be finite and the tolerance positive'); }
  let fa = f(a), fb = f(b);
  if (fa === 0) { return Object.freeze({ root: a, value: 0, iterations: 0, converged: true }); }
  if (fb === 0) { return Object.freeze({ root: b, value: 0, iterations: 0, converged: true }); }
  if (fa * fb > 0 || Number.isNaN(fa * fb)) {
    throw new MathError('the function has the same sign at both ends of [' + a + ', ' + b + ']: ' + fa + ' and ' + fb);
  }
  let c = a, fc = fa, d = b - a, e = d;
  for (let it = 1; it <= 300; it++) {
    if (fb !== fb) { return Object.freeze({ root: NaN, value: NaN, iterations: it, converged: false }); }
    if (fb * fc > 0) { c = a; fc = fa; d = b - a; e = d; }
    if (Math.abs(fc) < Math.abs(fb)) { a = b; b = c; c = a; fa = fb; fb = fc; fc = fa; }
    const tol1 = 2 * EPS * Math.abs(b) + 0.5 * tol, xm = 0.5 * (c - b);
    if (Math.abs(xm) <= tol1 || fb === 0) { return Object.freeze({ root: b, value: fb, iterations: it, converged: true }); }
    if (Math.abs(e) >= tol1 && Math.abs(fa) > Math.abs(fb)) {
      const s = fb / fa;
      let p, q;
      if (a === c) {
        p = 2 * xm * s; q = 1 - s;
      } else {
        q = fa / fc;
        const r = fb / fc;
        p = s * (2 * xm * q * (q - r) - (b - a) * (r - 1));
        q = (q - 1) * (r - 1) * (s - 1);
      }
      if (p > 0) { q = -q; }
      p = Math.abs(p);
      if (2 * p < Math.min(3 * xm * q - Math.abs(tol1 * q), Math.abs(e * q))) { e = d; d = p / q; } else { d = xm; e = d; }
    } else {
      d = xm; e = d;
    }
    a = b; fa = fb;
    b += Math.abs(d) > tol1 ? d : copySign(tol1, xm);
    fb = f(b);
  }
  return Object.freeze({ root: b, value: fb, iterations: 300, converged: false });
}

/**
 * The minimiser of f in [a, b] by Brent's method (golden section with parabolic interpolation): a local minimum of a unimodal function,
 * the position accurate to about 1.5e-8 |x| + tolerance / 3 (the limit of any method that compares values). At most 500 iterations.
 * Refuses a > b or a tolerance that is not positive.
 * @param {function(number): number} f
 * @param {number} a
 * @param {number} b
 * @param {number} tolerance positive (required, as on the server)
 * @returns {MinResult}
 */
export function minimiseScalar(f, a, b, tolerance) {
  fn(f);
  const tol = tolerance;
  if (!(a < b) || !(tol > 0)) { throw new MathError('need a < b and a positive tolerance'); }
  const golden = 0.3819660112501051, sqrtEps = Math.sqrt(EPS);
  let x = a + golden * (b - a), w = x, v = x, fx = f(x), fw = fx, fv = fx, d = 0, e = 0, evals = 1;
  for (let it = 1; it <= 500; it++) {
    const xm = 0.5 * (a + b), tol1 = sqrtEps * Math.abs(x) + tol / 3, tol2 = 2 * tol1;
    if (Math.abs(x - xm) <= tol2 - 0.5 * (b - a)) { return Object.freeze({ x: Float64Array.of(x), value: fx, iterations: it, evaluations: evals, converged: true }); }
    let useGolden = true;
    if (Math.abs(e) > tol1) {
      const r = (x - w) * (fx - fv);
      let q = (x - v) * (fx - fw), p = (x - v) * q - (x - w) * r;
      q = 2 * (q - r);
      if (q > 0) { p = -p; }
      q = Math.abs(q);
      const etemp = e;
      e = d;
      if (!(Math.abs(p) >= Math.abs(0.5 * q * etemp) || p <= q * (a - x) || p >= q * (b - x))) {
        d = p / q;
        const u = x + d;
        if (u - a < tol2 || b - u < tol2) { d = copySign(tol1, xm - x); }
        useGolden = false;
      }
    }
    if (useGolden) { e = x >= xm ? a - x : b - x; d = golden * e; }
    const u = Math.abs(d) >= tol1 ? x + d : x + copySign(tol1, d);
    const fu = f(u);
    evals++;
    if (fu <= fx) {
      if (u >= x) { a = x; } else { b = x; }
      v = w; w = x; x = u; fv = fw; fw = fx; fx = fu;
    } else {
      if (u < x) { a = u; } else { b = u; }
      if (fu <= fw || w === x) { v = w; w = u; fv = fw; fw = fu; } else if (fu <= fv || v === x || v === w) { v = u; fv = fu; }
    }
  }
  return Object.freeze({ x: Float64Array.of(x), value: fx, iterations: 500, evaluations: evals, converged: false });
}

/** @private the point c + t (c - worst) */
function along(c, worst, t) {
  const p = new Float64Array(c.length);
  for (let j = 0; j < c.length; j++) { p[j] = c[j] + t * (c[j] - worst[j]); }
  return p;
}

/** @private one simplex run from start; returns [best value, best point, iterations, converged] */
function simplex(f, start, step, o, counts) {
  const d = start.length;
  let v = new Array(d + 1), fv = new Float64Array(d + 1);
  v[0] = Float64Array.from(start);
  for (let i = 1; i <= d; i++) { v[i] = Float64Array.from(start); v[i][i - 1] += step; }
  for (let i = 0; i <= d; i++) { fv[i] = f(v[i]); }
  counts[0] += d + 1;
  let it = 0, done = false;
  for (; it < o.maxIterations && !done; it++) {
    const idx = Array.from({ length: d + 1 }, (_, i) => i), ff = fv;
    idx.sort((p, q) => javaCompare(ff[p], ff[q]));
    v = idx.map((i) => v[i]);
    fv = Float64Array.from(idx, (i) => ff[i]);
    let size = 0;
    for (let i = 1; i <= d; i++) { for (let j = 0; j < d; j++) { size = Math.max(size, Math.abs(v[i][j] - v[0][j])); } }
    if (fv[d] - fv[0] <= o.fTolerance * (1.0 + Math.abs(fv[0])) && size <= o.xTolerance) { done = true; break; }
    const c = new Float64Array(d);
    for (let i = 0; i < d; i++) { for (let j = 0; j < d; j++) { c[j] += v[i][j] / d; } }
    const xr = along(c, v[d], 1.0), fr = f(xr);
    counts[0]++;
    if (fr < fv[0]) {
      const xe = along(c, v[d], 2.0), fe = f(xe);
      counts[0]++;
      if (fe < fr) { v[d] = xe; fv[d] = fe; } else { v[d] = xr; fv[d] = fr; }
    } else if (fr < fv[d - 1]) {
      v[d] = xr; fv[d] = fr;
    } else {
      const xc = fr < fv[d] ? along(c, v[d], 0.5) : along(c, v[d], -0.5), fc = f(xc);
      counts[0]++;
      if (fc < Math.min(fr, fv[d])) {
        v[d] = xc; fv[d] = fc;
      } else {
        for (let i = 1; i <= d; i++) {
          for (let j = 0; j < d; j++) { v[i][j] = v[0][j] + 0.5 * (v[i][j] - v[0][j]); }
          fv[i] = f(v[i]);
        }
        counts[0] += d;
      }
    }
  }
  let best = 0;
  for (let i = 1; i <= d; i++) { if (fv[i] < fv[best]) { best = i; } }
  return [fv[best], Float64Array.from(v[best]), it, done];
}

/**
 * Minimises f from start by the Nelder-Mead simplex (reflection 1, expansion 2, contraction 1/2, shrink 1/2), restarted from the best point
 * while a restart still improves the value. Needs no derivatives; use it up to about ten variables. The objective receives a Float64Array
 * it must not keep. Refuses an empty start or a start holding NaN.
 * @param {function(Float64Array): number} f
 * @param {ArrayLike<number>} start
 * @param {NelderMeadOptions} options all six options (required, as on the server); start from NELDER_MEAD_DEFAULTS
 * @returns {MinResult}
 */
export function nelderMead(f, start, options) {
  fn(f);
  let x = Float64Array.from(f64(start, 'start'));
  if (x.length === 0) { throw new MathError('no variables'); }
  if (x.some((t) => t !== t)) { throw new MathError('the start holds NaN'); }
  const o = nmOptions(options);
  const counts = [0];
  let best = f(x);
  counts[0]++;
  let iterations = 0, converged = false;
  for (let run = 0; run < Math.max(1, o.maxRuns); run++) {
    const [fv, result, its, done] = simplex(f, x, run === 0 ? o.step : o.restartStep, o, counts);
    iterations += its;
    converged = done;
    const improved = best - fv > 1e-12 * (1.0 + Math.abs(best));
    if (fv <= best) { best = fv; x = result; }
    if (!improved && run > 0) { break; }
  }
  return Object.freeze({ x: x, value: best, iterations: iterations, evaluations: counts[0], converged: converged });
}

/* ---- integration (no server twin: the server's maths has no quadrature; the references are closed-form integrals) ---- */

/**
 * @typedef {Object} IntegralResult
 * @property {number} value the integral
 * @property {number} error the estimated absolute error (the sum over the intervals of |Kronrod 15 - Gauss 7|)
 * @property {number} evaluations the function evaluations used
 * @property {number} intervals the intervals of the final partition
 * @property {boolean} converged true when the error estimate met the tolerance within maxIntervals
 */

/**
 * @typedef {Object} IntegrateOptions
 * @property {number} tolerance the absolute tolerance (0 for none)
 * @property {number} relTolerance the relative tolerance (0 for none); the run stops when error <= max(tolerance, relTolerance |value|)
 * @property {number} maxIntervals the most intervals of the partition (200 is a good start)
 */

/**
 * The composite Simpson rule on n equal intervals (n even, at least 2): (h / 3) (f0 + 4 f1 + 2 f2 + ... + 4 f(n-1) + fn). The error is
 * -(b - a) h^4 f''''(xi) / 180, so cubics are exact. a > b gives the negative of the integral over [b, a]; a = b gives 0. Finite bounds
 * only; a NaN from f gives NaN. No server twin.
 * @example simpson((x) => x * x * x, 0, 2, 2)   // → 4 (a cubic is exact)
 * @param {function(number): number} f
 * @param {number} a
 * @param {number} b
 * @param {number} n the number of intervals, even
 * @returns {number}
 */
export function simpson(f, a, b, n) {
  fn(f);
  if (!Number.isInteger(n) || n < 2 || n % 2 !== 0) { throw new MathError('simpson needs an even number of intervals of at least 2: ' + n); }
  if (!Number.isFinite(a) || !Number.isFinite(b)) { throw new MathError('simpson needs finite bounds; integrate takes an infinite one'); }
  if (a === b) { return 0; }
  const h = (b - a) / n;
  let odd = 0, even = 0;
  for (let i = 1; i < n; i++) {
    const y = f(a + i * h);
    if (i % 2 === 1) { odd += y; } else { even += y; }
  }
  return (h / 3) * (f(a) + 4 * odd + 2 * even + f(b));
}

/* Gauss-Kronrod 15-point nodes on [-1, 1] (the positive half, descending; the last is the centre), the Kronrod weights, and the weights of
   the embedded 7-point Gauss rule (nodes 1, 3, 5 and the centre); the published values of the rule. */
const XGK = [0.991455371120812639206854697526329, 0.949107912342758524526189684047851, 0.864864423359769072789712788640926,
  0.741531185599394439863864773280788, 0.586087235467691130294144845693013, 0.405845151377397166906606412076961,
  0.207784955007898467600689403773245, 0.0];
const WGK = [0.022935322010529224963732008058970, 0.063092092629978553290700663189204, 0.104790010322250183839876322541518,
  0.140653259715525918745189590510238, 0.169004726639267902826583426598550, 0.190350578064785409913256402421014,
  0.204432940075298892414161999234649, 0.209482141084727828012999174891714];
const WG = [0.129484966168869693270611432679082, 0.279705391489276667901467771423780, 0.381830050505118944950369775488975,
  0.417959183673469387755102040816327];

/** @private the Kronrod and Gauss estimates on [a, b] */
function gk15(g, a, b) {
  const c = 0.5 * (a + b), h = 0.5 * (b - a), fc = g(c);
  let k = WGK[7] * fc, gs = WG[3] * fc;
  for (let j = 0; j < 7; j++) {
    const dx = h * XGK[j], s = g(c - dx) + g(c + dx);
    k += WGK[j] * s;
    if (j % 2 === 1) { gs += WG[(j - 1) / 2] * s; }
  }
  return { a: a, b: b, value: k * h, error: Math.abs((k - gs) * h) };
}

/** @private the Neumaier sum of one field of the intervals */
function total(parts, key) {
  let s = 0, c = 0;
  for (const p of parts) {
    const v = p[key], t = s + v;
    c += Math.abs(s) >= Math.abs(v) ? (s - t) + v : (v - t) + s;
    s = t;
  }
  return s + c;
}

/**
 * The integral of f over [a, b] by the adaptive Gauss-Kronrod 7-15 rule: the interval of largest error estimate (the first on a tie) is
 * halved until the total error estimate is at most max(tolerance, relTolerance |value|), or the partition reaches maxIntervals (converged
 * false). Either bound may be infinite: [a, inf) is mapped by x = a + t / (1 - t), (-inf, b] by x = b - (1 - t) / t, (-inf, inf) by
 * x = t / (1 - t^2). The rule never evaluates an end point, so an integrable end-point singularity is handled by the bisection. A NaN
 * from f gives value NaN and converged false. a > b gives the negative of the integral over [b, a]. Deterministic. No server twin.
 * @example integrate((x) => Math.exp(-x * x), -Infinity, Infinity, { tolerance: 1e-12, relTolerance: 1e-12, maxIntervals: 200 })   // → {value: 1.7724538509055159, converged: true} (√π; error, evaluations and intervals also)
 * @param {function(number): number} f
 * @param {number} a
 * @param {number} b
 * @param {IntegrateOptions} options
 * @returns {IntegralResult}
 */
export function integrate(f, a, b, options) {
  fn(f);
  const o = options;
  if (!o || typeof o !== 'object') { throw new MathError('integrate needs its options: { tolerance, relTolerance, maxIntervals }'); }
  if (a !== a || b !== b) { throw new MathError('the bounds must not be NaN'); }
  if (!(o.tolerance >= 0) || !(o.relTolerance >= 0) || !(o.tolerance > 0 || o.relTolerance > 0)) { throw new MathError('a tolerance must be positive and neither negative'); }
  if (!Number.isInteger(o.maxIntervals) || o.maxIntervals < 1) { throw new MathError('maxIntervals must be a positive integer: ' + o.maxIntervals); }
  const done = (value, error, evaluations, intervals, converged) => Object.freeze({ value, error, evaluations, intervals, converged });
  if (a === b) { return done(0, 0, 0, 0, true); }
  if (a > b) { const r = integrate(f, b, a, o); return done(-r.value, r.error, r.evaluations, r.intervals, r.converged); }
  let evaluations = 0;
  const count = (x) => { evaluations++; return f(x); };
  let g, lo, hi;
  if (Number.isFinite(a) && Number.isFinite(b)) {
    g = count; lo = a; hi = b;
  } else if (Number.isFinite(a)) {
    g = (t) => { const u = 1 - t; return count(a + t / u) / (u * u); }; lo = 0; hi = 1;
  } else if (Number.isFinite(b)) {
    g = (t) => count(b - (1 - t) / t) / (t * t); lo = 0; hi = 1;
  } else {
    g = (t) => { const u = 1 - t * t; return count(t / u) * (1 + t * t) / (u * u); }; lo = -1; hi = 1;
  }
  const parts = [gk15(g, lo, hi)];
  let value = parts[0].value, error = parts[0].error;
  for (;;) {
    if (value !== value || error !== error) { return done(NaN, NaN, evaluations, parts.length, false); }
    if (error <= Math.max(o.tolerance, o.relTolerance * Math.abs(value))) { return done(value, error, evaluations, parts.length, true); }
    if (parts.length >= o.maxIntervals) { return done(value, error, evaluations, parts.length, false); }
    let worst = 0;
    for (let i = 1; i < parts.length; i++) { if (parts[i].error > parts[worst].error) { worst = i; } }
    const p = parts[worst], mid = 0.5 * (p.a + p.b);
    if (!(mid > p.a && mid < p.b)) { return done(value, error, evaluations, parts.length, false); }
    parts.splice(worst, 1, gk15(g, p.a, mid), gk15(g, mid, p.b));
    value = total(parts, 'value'); error = total(parts, 'error');
  }
}
