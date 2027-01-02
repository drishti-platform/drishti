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
/* drishti-math, distributions and the special functions under them: the error function, the log gamma function, the regularized incomplete
   gamma and beta functions, and the normal, Student t, chi-square and lognormal distributions (density, distribution function, survival,
   quantile, mean, variance). The definitions and parameterisations are drishti-math's; the algorithms are standard ones written for double
   precision (series and continued fractions, Lanczos, a rational first guess refined by Halley's step), checked against its values. */
import { MathError } from './drishti_math-core.js';

const SQRT2 = Math.SQRT2, SQRT2PI = Math.sqrt(2 * Math.PI), LN_SQRT2PI = 0.5 * Math.log(2 * Math.PI), TINY = 1e-300, EPS = 1e-16;
const LANCZOS = [0.99999999999980993, 676.5203681218851, -1259.1392167224028, 771.32342877765313, -176.61502916214059, 12.507343278686905,
  -0.13857109526572012, 9.9843695780195716e-6, 1.5056327351493116e-7];

/**
 * The natural logarithm of the absolute value of the gamma function (Lanczos, g = 7; the reflection formula below 1/2); NaN at zero, the
 * negative integers and NaN.
 * @param {number} x
 * @returns {number}
 */
export function lnGamma(x) {
  if (x !== x || (x <= 0 && Number.isInteger(x))) { return NaN; }
  if (x === Infinity) { return Infinity; }
  if (x < 0.5) { return Math.log(Math.PI / Math.abs(Math.sin(Math.PI * x))) - lnGamma(1 - x); }
  if (x >= 10) { return (x - 0.5) * Math.log(x) - x + LN_SQRT2PI + stirlingError(x); }
  const z = x - 1;
  let a = LANCZOS[0];
  const t = z + 7.5;
  for (let i = 1; i < 9; i++) { a += LANCZOS[i] / (z + i); }
  return LN_SQRT2PI + (z + 0.5) * Math.log(t) - t + Math.log(a);
}

/** @private lnGamma(x) - ((x - 1/2) ln x - x + ln sqrt(2 pi)): the Stirling series from 10 up, the difference below */
function stirlingError(x) {
  if (x < 10) { return lnGamma(x) - ((x - 0.5) * Math.log(x) - x + LN_SQRT2PI); }
  const r = 1 / x, r2 = r * r;
  return r * (1 / 12 - r2 * (1 / 360 - r2 * (1 / 1260 - r2 * (1 / 1680 - r2 * (1 / 1188 - r2 * (691 / 360360 - r2 / 156))))));
}

/** @private ln(1 + t) - t, without cancellation near zero */
function log1pmx(t) {
  if (Math.abs(t) > 0.25) { return Math.log1p(t) - t; }
  // -t^2/2 + t^3/3 - ... summed until the terms vanish
  let term = t, s = 0;
  for (let k = 2; k < 200; k++) { term *= -t; const d = term / k; s += d; if (Math.abs(d) < Math.abs(s) * EPS) { break; } }
  return s;
}

/** @private ln(x^a e^-x / Gamma(a)), the factor in front of both incomplete gamma forms, without the cancellation of large terms */
function gammaFront(a, x) {
  if (a < 10) { return -x + a * Math.log(x) - lnGamma(a); }
  const t = (x - a) / a, core = Math.abs(t) <= 0.25 ? a * log1pmx(t) : a * Math.log(x / a) + (a - x);
  return core + 0.5 * Math.log(a) - LN_SQRT2PI - stirlingError(a);
}

/**
 * The gamma function; for a positive integer n, (n - 1)!; NaN at zero and the negative integers.
 * @param {number} x
 * @returns {number}
 */
export function gamma(x) {
  if (x !== x || (x <= 0 && Number.isInteger(x))) { return NaN; }
  if (Number.isInteger(x) && x <= 171) { let f = 1; for (let i = 2; i < x; i++) { f *= i; } return f; }
  if (x < 0.5) { return Math.PI / (Math.sin(Math.PI * x) * gamma(1 - x)); }
  return Math.exp(lnGamma(x));
}

/**
 * The error function.
 * @param {number} x
 * @returns {number}
 */
export function erf(x) {
  if (x !== x) { return NaN; }
  const ax = Math.abs(x);
  if (ax < 2.5) {
    // erf(x) = 2/sqrt(pi) exp(-x^2) sum 2^n x^(2n+1) / (1 3 5 ... (2n+1)): every term positive, no cancellation
    let term = ax, s = ax;
    const x2 = 2 * ax * ax;
    for (let n = 1; n < 200; n++) { term *= x2 / (2 * n + 1); s += term; if (term < s * EPS) { break; } }
    const r = 2 / Math.sqrt(Math.PI) * Math.exp(-ax * ax) * s;
    return x < 0 ? -r : r;
  }
  const r = 1 - erfcLarge(ax);
  return x < 0 ? -r : r;
}

/** @private erfc for x >= 2.5 by its continued fraction (modified Lentz) */
function erfcLarge(x) {
  if (x > 27.3) { return 0; }
  // erfc(x) = exp(-x^2)/sqrt(pi) * 1/(x + (1/2)/(x + 1/(x + (3/2)/(x + 2/(x + ...)))))
  let f = x, c = x, d = 0;
  for (let n = 1; n < 500; n++) {
    const an = n / 2;
    d = x + an * d; d = d === 0 ? TINY : d; d = 1 / d;
    c = x + an / c; c = c === 0 ? TINY : c;
    const delta = c * d; f *= delta;
    if (Math.abs(delta - 1) < EPS) { break; }
  }
  return Math.exp(-x * x) / Math.sqrt(Math.PI) / f;
}

/**
 * The complementary error function, 1 - erf(x), accurate in the far right tail.
 * @param {number} x
 * @returns {number}
 */
export function erfc(x) {
  if (x !== x) { return NaN; }
  if (x < 0) { return 2 - erfc(-x); }
  return x < 2.5 ? 1 - erf(x) : erfcLarge(x);
}

/**
 * The standard normal distribution function.
 * @param {number} x
 * @returns {number}
 */
export function normalCdf(x) { return 0.5 * erfc(-x / SQRT2); }

const QA = [-3.969683028665376e+01, 2.209460984245205e+02, -2.759285104469687e+02, 1.383577518672690e+02, -3.066479806614716e+01, 2.506628277459239e+00];
const QB = [-5.447609879822406e+01, 1.615858368580409e+02, -1.556989798598866e+02, 6.680131188771972e+01, -1.328068155288572e+01];
const QC = [-7.784894002430293e-03, -3.223964580411365e-01, -2.400758277161838e+00, -2.549732539343734e+00, 4.374664141464968e+00, 2.938163982698783e+00];
const QD = [7.784695709041462e-03, 3.224671290700398e-01, 2.445134137142996e+00, 3.754408661907416e+00];

/**
 * The standard normal quantile (the inverse of normalCdf): -Infinity at 0, Infinity at 1, NaN outside [0, 1] (as the server).
 * @param {number} p
 * @returns {number}
 */
export function normalQuantile(p) {
  if (!(p >= 0 && p <= 1)) { return NaN; }
  if (p === 0) { return -Infinity; }
  if (p === 1) { return Infinity; }
  let x;
  if (p < 0.02425 || p > 1 - 0.02425) {
    const q = Math.sqrt(-2 * Math.log(p < 0.5 ? p : 1 - p));
    x = (((((QC[0] * q + QC[1]) * q + QC[2]) * q + QC[3]) * q + QC[4]) * q + QC[5]) / ((((QD[0] * q + QD[1]) * q + QD[2]) * q + QD[3]) * q + 1);
    if (p > 0.5) { x = -x; }
  } else {
    const q = p - 0.5, r = q * q;
    x = (((((QA[0] * r + QA[1]) * r + QA[2]) * r + QA[3]) * r + QA[4]) * r + QA[5]) * q / (((((QB[0] * r + QB[1]) * r + QB[2]) * r + QB[3]) * r + QB[4]) * r + 1);
  }
  for (let i = 0; i < 2; i++) {   // Halley's step on the error, from the tail it lies in
    const e = p < 0.5 ? normalCdf(x) - p : (1 - p) - normalCdf(-x);
    const u = e * SQRT2PI * Math.exp(x * x / 2);
    x = x - u / (1 + x * u / 2);
  }
  return x;
}

/**
 * The regularized lower incomplete gamma function P(a, x) (a > 0, x >= 0); NaN outside.
 * @param {number} a
 * @param {number} x
 * @returns {number}
 */
export function regularizedGammaP(a, x) {
  if (!(a > 0) || !(x >= 0)) { return NaN; }
  if (x === 0) { return 0; }
  if (x === Infinity) { return 1; }
  return x < a + 1 ? gammaSeries(a, x) : 1 - gammaFraction(a, x);
}

/**
 * The regularized upper incomplete gamma function Q(a, x) = 1 - P(a, x), accurate in the right tail.
 * @param {number} a
 * @param {number} x
 * @returns {number}
 */
export function regularizedGammaQ(a, x) {
  if (!(a > 0) || !(x >= 0)) { return NaN; }
  if (x === 0) { return 1; }
  if (x === Infinity) { return 0; }
  return x < a + 1 ? 1 - gammaSeries(a, x) : gammaFraction(a, x);
}

/** @private P(a, x) by its series */
function gammaSeries(a, x) {
  let ap = a, del = 1 / a, s = del;
  for (let n = 0; n < 10000; n++) { ap += 1; del *= x / ap; s += del; if (Math.abs(del) < Math.abs(s) * EPS) { break; } }
  return s * Math.exp(gammaFront(a, x));
}

/** @private Q(a, x) by its continued fraction (modified Lentz) */
function gammaFraction(a, x) {
  let b = x + 1 - a, c = 1 / TINY, d = 1 / b, h = d;
  for (let i = 1; i < 10000; i++) {
    const an = -i * (i - a);
    b += 2;
    d = an * d + b; if (Math.abs(d) < TINY) { d = TINY; }
    c = b + an / c; if (Math.abs(c) < TINY) { c = TINY; }
    d = 1 / d;
    const del = d * c; h *= del;
    if (Math.abs(del - 1) < EPS) { break; }
  }
  return Math.exp(gammaFront(a, x)) * h;
}

/**
 * The logarithm of the beta function, ln B(a, b) = lnGamma(a) + lnGamma(b) - lnGamma(a + b) (a, b > 0); NaN outside.
 * @param {number} a
 * @param {number} b
 * @returns {number}
 */
export function lnBeta(a, b) { return a > 0 && b > 0 ? lnGamma(a) + lnGamma(b) - lnGamma(a + b) : NaN; }

/**
 * The regularized incomplete beta function I_x(a, b) (0 <= x <= 1, a, b > 0); NaN outside.
 * @param {number} x
 * @param {number} a
 * @param {number} b
 * @returns {number}
 */
export function regularizedBeta(x, a, b) {
  if (!(a > 0) || !(b > 0) || !(x >= 0 && x <= 1)) { return NaN; }
  if (x === 0 || x === 1) { return x; }
  const front = Math.exp(betaFront(x, a, b));
  return x < (a + 1) / (a + b + 2) ? front * betaFraction(x, a, b) / a : 1 - front * betaFraction(1 - x, b, a) / b;
}

/** @private ln(x^a (1 - x)^b / B(a, b)) through the Stirling form, so large a and b cost no digits */
function betaFront(x, a, b) {
  const c = a + b;
  if (Math.min(a, b) < 1 && c < 10) { return lnGamma(c) - lnGamma(a) - lnGamma(b) + a * Math.log(x) + b * Math.log1p(-x); }
  const ta = (x * b - (1 - x) * a) / a, tb = ((1 - x) * a - x * b) / b;
  const la = Math.abs(ta) <= 0.5 ? a * Math.log1p(ta) : a * Math.log(x * c / a), lb = Math.abs(tb) <= 0.5 ? b * Math.log1p(tb) : b * Math.log((1 - x) * c / b);
  return la + lb + 0.5 * Math.log(a * b / c) - LN_SQRT2PI + stirlingError(c) - stirlingError(a) - stirlingError(b);
}

/** @private the continued fraction of the incomplete beta function (modified Lentz) */
function betaFraction(x, a, b) {
  const qab = a + b, qap = a + 1, qam = a - 1;
  let c = 1, d = 1 - qab * x / qap;
  if (Math.abs(d) < TINY) { d = TINY; }
  d = 1 / d;
  let h = d;
  for (let m = 1; m < 10000; m++) {
    const m2 = 2 * m;
    let aa = m * (b - m) * x / ((qam + m2) * (a + m2));
    d = 1 + aa * d; if (Math.abs(d) < TINY) { d = TINY; }
    c = 1 + aa / c; if (Math.abs(c) < TINY) { c = TINY; }
    d = 1 / d; h *= d * c;
    aa = -(a + m) * (qab + m) * x / ((a + m2) * (qap + m2));
    d = 1 + aa * d; if (Math.abs(d) < TINY) { d = TINY; }
    c = 1 + aa / c; if (Math.abs(c) < TINY) { c = TINY; }
    d = 1 / d;
    const del = d * c; h *= del;
    if (Math.abs(del - 1) < EPS) { break; }
  }
  return h;
}

/** @private a positive finite parameter */
function positive(v, name) {
  if (typeof v !== 'number' || !(v > 0) || !Number.isFinite(v)) { throw new MathError(name + ' must be positive and finite: ' + v); }
  return v;
}

/** @private whether p is not a probability (a quantile of it is NaN, as on the server) */
function bad(p) { return !(p >= 0 && p <= 1); }

/**
 * @private solves cdf(x) = p (or survival(x) = 1 - p in the upper half) by Newton's method kept inside a bracket, bisecting when a step leaves it
 */
function invert(d, p, guess, lower) {
  const upper = p > 0.5, target = upper ? 1 - p : p;
  const f = (x) => (upper ? target - d.survival(x) : d.cdf(x) - target);
  let lo = lower, hi = Math.max(guess, lower + 1), x = guess;
  if (lo === -Infinity) { lo = Math.min(guess, -1); while (f(lo) > 0) { lo *= 2; } }
  while (f(hi) < 0) { hi = hi <= 0 ? 1 : hi * 2; }
  if (!(x > lo && x < hi)) { x = lo === lower && lower === 0 ? hi / 2 : (lo + hi) / 2; }
  for (let i = 0; i < 300; i++) {
    const fx = f(x);
    if (fx === 0) { return x; }
    if (fx < 0) { lo = x; } else { hi = x; }
    const pd = d.pdf(x);
    let nx = pd > 0 ? x - fx / pd : NaN;
    if (!(nx > lo && nx < hi)) { nx = (lo + hi) / 2; }
    if (Math.abs(nx - x) <= 4e-16 * Math.abs(nx) || hi - lo <= 4e-16 * Math.abs(x)) { return nx; }
    x = nx;
  }
  return x;
}

/** @private freezes a distribution */
function make(name, params, o) {
  const d = Object.assign({ name, params: Object.freeze(params) }, o);
  if (!d.survival) { d.survival = (x) => 1 - d.cdf(x); }
  return Object.freeze(d);
}

/**
 * The normal distribution with mean mu and standard deviation sigma.
 * @param {number} mu
 * @param {number} sigma
 * @returns {Distribution}
 */
export function normal(mu, sigma) {
  positive(sigma, 'sigma');
  if (typeof mu !== 'number' || !Number.isFinite(mu)) { throw new MathError('mu must be finite: ' + mu); }
  return make('normal', { mu, sigma }, {
    pdf: (x) => { const z = (x - mu) / sigma; return Math.exp(-0.5 * z * z) / (sigma * SQRT2PI); },
    cdf: (x) => normalCdf((x - mu) / sigma),
    survival: (x) => normalCdf((mu - x) / sigma),
    quantile: (p) => mu + sigma * normalQuantile(p),
    mean: () => mu, variance: () => sigma * sigma
  });
}

/**
 * The lognormal distribution: ln X is normal with mean mu and standard deviation sigma.
 * @param {number} mu
 * @param {number} sigma
 * @returns {Distribution}
 */
export function lognormal(mu, sigma) {
  positive(sigma, 'sigma');
  if (typeof mu !== 'number' || !Number.isFinite(mu)) { throw new MathError('mu must be finite: ' + mu); }
  return make('lognormal', { mu, sigma }, {
    pdf: (x) => { if (!(x > 0)) { return x !== x ? NaN : 0; } const z = (Math.log(x) - mu) / sigma; return Math.exp(-0.5 * z * z) / (x * sigma * SQRT2PI); },
    cdf: (x) => (x > 0 ? normalCdf((Math.log(x) - mu) / sigma) : x !== x ? NaN : 0),
    survival: (x) => (x > 0 ? normalCdf((mu - Math.log(x)) / sigma) : x !== x ? NaN : 1),
    quantile: (p) => Math.exp(mu + sigma * normalQuantile(p)),
    mean: () => Math.exp(mu + sigma * sigma / 2),
    variance: () => Math.expm1(sigma * sigma) * Math.exp(2 * mu + sigma * sigma)
  });
}

/**
 * Student's t distribution with nu degrees of freedom (nu > 0, not necessarily whole).
 * @param {number} nu
 * @returns {Distribution}
 */
export function studentT(nu) {
  positive(nu, 'nu');
  const lnC = lnGamma((nu + 1) / 2) - lnGamma(nu / 2) - 0.5 * Math.log(nu * Math.PI);
  const lowerTail = (t) => 0.5 * regularizedBeta(nu / (nu + t * t), nu / 2, 0.5);   // P(T <= t) for t <= 0
  const d = make('studentT', { nu }, {
    pdf: (t) => Math.exp(lnC - (nu + 1) / 2 * Math.log1p(t * t / nu)),
    cdf: (t) => (t !== t ? NaN : t <= 0 ? lowerTail(t) : 1 - lowerTail(-t)),
    survival: (t) => (t !== t ? NaN : t >= 0 ? lowerTail(-t) : 1 - lowerTail(t)),
    quantile: (p) => {
      if (bad(p)) { return NaN; }
      if (p === 0) { return -Infinity; }
      if (p === 1) { return Infinity; }
      if (p === 0.5) { return 0; }
      if (nu === 1) { return p < 0.5 ? -1 / Math.tan(Math.PI * p) : 1 / Math.tan(Math.PI * (1 - p)); }
      if (nu === 2) { const a = 4 * p * (1 - p); return (2 * p - 1) * Math.sqrt(2 / a); }
      if (p > 0.5) { return -d.quantile(1 - p); }
      return invert(d, p, normalQuantile(p), -Infinity);
    },
    mean: () => (nu > 1 ? 0 : NaN),
    variance: () => (nu > 2 ? nu / (nu - 2) : nu > 1 ? Infinity : NaN)
  });
  return d;
}

/**
 * The chi-square distribution with k degrees of freedom (k > 0).
 * @param {number} k
 * @returns {Distribution}
 */
export function chiSquared(k) {
  positive(k, 'k');
  const h = k / 2, lnC = -h * Math.LN2 - lnGamma(h);
  const d = make('chiSquared', { k }, {
    pdf: (x) => {
      if (x !== x) { return NaN; }
      if (x < 0) { return 0; }
      if (x === 0) { return h < 1 ? Infinity : h === 1 ? 0.5 : 0; }
      return Math.exp(lnC + (h - 1) * Math.log(x) - x / 2);
    },
    cdf: (x) => (x !== x ? NaN : x <= 0 ? 0 : regularizedGammaP(h, x / 2)),
    survival: (x) => (x !== x ? NaN : x <= 0 ? 1 : regularizedGammaQ(h, x / 2)),
    quantile: (p) => {
      if (bad(p)) { return NaN; }
      if (p === 0) { return 0; }
      if (p === 1) { return Infinity; }
      const z = normalQuantile(p), a = 2 / (9 * k);
      const g = k * Math.pow(Math.max(1 - a + z * Math.sqrt(a), 0.01), 3);
      return invert(d, p, g, 0);
    },
    mean: () => k, variance: () => 2 * k
  });
  return d;
}

/**
 * The exponential distribution with the given rate (mean 1 / rate).
 * @param {number} rate
 * @returns {Distribution}
 */
export function exponential(rate) {
  positive(rate, 'rate');
  return make('exponential', { rate }, {
    pdf: (x) => (x !== x ? NaN : x < 0 ? 0 : rate * Math.exp(-rate * x)),
    cdf: (x) => (x !== x ? NaN : x <= 0 ? 0 : -Math.expm1(-rate * x)),
    survival: (x) => (x !== x ? NaN : x <= 0 ? 1 : Math.exp(-rate * x)),
    quantile: (p) => (bad(p) ? NaN : p === 1 ? Infinity : -Math.log1p(-p) / rate),
    mean: () => 1 / rate, variance: () => 1 / (rate * rate)
  });
}

/**
 * @typedef {Object} Distribution
 * @property {string} name
 * @property {Object} params
 * @property {function(number): number} pdf the density
 * @property {function(number): number} cdf P(X <= x)
 * @property {function(number): number} survival P(X > x), accurate in the right tail
 * @property {function(number): number} quantile the inverse of cdf; NaN outside [0, 1]
 * @property {function(): number} mean
 * @property {function(): number} variance
 */
