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
/* drishti-math, linear algebra: the dot product, the matrix products, Cholesky, LU with partial pivoting and its solve, Householder QR and
   least squares, and the symmetric eigen-decomposition (cyclic Jacobi). The names, argument order, algorithms, summation orders and
   refusals of the server's maths (Reduce.dot, Blas.gemm and gemv, Decompose), checked against the shared vectors
   tests/elements/math-vectors/linalg.json by residual and invariant. Matrices are Matrix (row-major Float64Array); no input is changed;
   a structured result is a frozen plain object with the server's field names. */
import { MathError, f64, Matrix, asMatrix } from './drishti_math-core.js';

/* The block of the pairwise sum: products are summed left to right inside a block of 128, the block sums are then added pairwise (a binary
   counter), exactly as drishti-math's PairwiseSum. The error grows with log2(n / 128), not with n. */
const BLOCK = 128;

/** @private the pairwise dot product of x[xo + k * xs] and y[yo + k * ys] for k < n */
function pairwiseDot(x, xo, xs, y, yo, ys, n) {
  if (n <= BLOCK) {
    let s = 0.0;
    for (let k = 0; k < n; k++) { s += x[xo + k * xs] * y[yo + k * ys]; }
    return n === 0 ? 0.0 : s;
  }
  const stack = [], level = [];
  for (let i = 0; i < n; i += BLOCK) {
    const m = Math.min(BLOCK, n - i);
    let s = 0.0;
    for (let k = 0; k < m; k++) { s += x[xo + (i + k) * xs] * y[yo + (i + k) * ys]; }
    stack.push(s); level.push(0);
    while (stack.length >= 2 && level[level.length - 1] === level[level.length - 2]) {
      const newer = stack.pop(); level.pop();
      stack[stack.length - 1] = stack[stack.length - 1] + newer;
      level[level.length - 1]++;
    }
  }
  let out = stack[stack.length - 1];
  for (let i = stack.length - 2; i >= 0; i--) { out = stack[i] + out; }
  return out;
}

/** @private refuses a matrix that is not square */
function square(a, what) {
  if (a.rows !== a.cols) { throw new MathError(what + ' needs a square matrix, this one is ' + a.rows + ' by ' + a.cols); }
  return a.rows;
}

/** @private refuses NaN and infinite values, naming the first */
function finite(a, what) {
  const d = a.data;
  for (let i = 0; i < d.length; i++) {
    if (!Number.isFinite(d[i])) {
      throw new MathError(what + ': the matrix holds ' + d[i] + ' at (' + Math.floor(i / a.cols) + ', ' + (i % a.cols) + ')');
    }
  }
}

/** @private a right-hand side of length n */
function rhs(b, n) {
  const v = f64(b, 'b');
  if (v.length !== n) { throw new MathError('b has ' + v.length + ' values, the matrix has order ' + n); }
  return v;
}

/**
 * The dot product of two vectors of equal length, summed pairwise over blocks of 128 (relative error about (log2(n/128) + 130) eps times
 * the sum of |x y|). 0 for two empty vectors; NaN when any product is NaN.
 * @param {ArrayLike<number>} x
 * @param {ArrayLike<number>} y
 * @returns {number}
 */
export function dot(x, y) {
  x = f64(x, 'x'); y = f64(y, 'y');
  if (x.length !== y.length) { throw new MathError('the vectors differ in length: ' + x.length + ' and ' + y.length); }
  return pairwiseDot(x, 0, 1, y, 0, 1, x.length);
}

/**
 * The general matrix product alpha A B + beta C, in a new Matrix (C is read, never changed; it may be omitted when beta is 0). Each cell of
 * A B is the pairwise dot product of a row of A and a column of B (the server's gemm gives the same bits).
 * @param {number} alpha
 * @param {Matrix|ArrayLike<ArrayLike<number>>} a m by k
 * @param {Matrix|ArrayLike<ArrayLike<number>>} b k by n
 * @param {number} beta
 * @param {Matrix|ArrayLike<ArrayLike<number>>|null} [c] m by n; required unless beta is 0
 * @returns {Matrix} m by n
 */
export function gemm(alpha, a, b, beta, c) {
  a = asMatrix(a, 'a'); b = asMatrix(b, 'b');
  const m = a.rows, k = a.cols, n = b.cols;
  const cm = c == null ? null : asMatrix(c, 'c');
  if (b.rows !== k || (cm && (cm.rows !== m || cm.cols !== n)) || (!cm && beta !== 0)) {
    throw new MathError('gemm shapes: A is ' + m + ' by ' + k + ', B is ' + b.rows + ' by ' + n + ', C is ' + (cm ? cm.rows + ' by ' + cm.cols : 'missing'));
  }
  const out = new Matrix(m, n);
  for (let i = 0; i < m; i++) {
    for (let j = 0; j < n; j++) {
      const s = alpha * pairwiseDot(a.data, i * k, 1, b.data, j, n, k);
      out.data[i * n + j] = beta === 0 ? s : s + beta * cm.data[i * n + j];
    }
  }
  return out;
}

/**
 * The matrix-vector product alpha A x + beta y, in a new Float64Array (y is read, never changed; it may be omitted when beta is 0). Each
 * value is alpha times the pairwise dot product of a row of A and x.
 * @param {number} alpha
 * @param {Matrix|ArrayLike<ArrayLike<number>>} a m by n
 * @param {ArrayLike<number>} x n values
 * @param {number} beta
 * @param {ArrayLike<number>|null} [y] m values; required unless beta is 0
 * @returns {Float64Array} m values
 */
export function gemv(alpha, a, x, beta, y) {
  a = asMatrix(a, 'a'); x = f64(x, 'x');
  const yv = y == null ? null : f64(y, 'y');
  if (a.cols !== x.length || (yv && yv.length !== a.rows) || (!yv && beta !== 0)) {
    throw new MathError('gemv shapes: A is ' + a.rows + ' by ' + a.cols + ', x has ' + x.length + ', y has ' + (yv ? yv.length : 'no') + ' values');
  }
  const out = new Float64Array(a.rows);
  for (let i = 0; i < a.rows; i++) {
    const s = alpha * pairwiseDot(a.data, i * a.cols, 1, x, 0, 1, a.cols);
    out[i] = beta === 0 ? s : s + beta * yv[i];
  }
  return out;
}

/**
 * @typedef {Object} Cholesky
 * @property {number} order the order n of the matrix
 * @property {Matrix} l the lower-triangular factor L, A = L L^T (the strict upper triangle is zero)
 * @property {number} logDeterminant the natural logarithm of the determinant of A, 2 sum log L[i][i]
 * @property {function(ArrayLike<number>): Float64Array} solve solves A x = b by a forward and a backward substitution
 */

/**
 * The Cholesky factorisation A = L L^T of a symmetric positive definite matrix (only the lower triangle is read); backward error
 * ||A - L L^T|| <= 8 n eps ||A||. Refuses, with a MathError naming the row, a matrix that is not positive definite (a pivot not above
 * zero), a matrix that is not square, and one holding NaN or an infinity.
 * @param {Matrix|ArrayLike<ArrayLike<number>>} a
 * @returns {Cholesky}
 */
export function cholesky(a) {
  a = asMatrix(a, 'a');
  const n = square(a, 'cholesky');
  finite(a, 'cholesky');
  const l = new Float64Array(n * n);
  for (let i = 0; i < n; i++) {
    for (let j = 0; j <= i; j++) {
      const v = a.data[i * n + j] - pairwiseDot(l, i * n, 1, l, j * n, 1, j);
      if (j < i) {
        l[i * n + j] = v / l[j * n + j];
      } else {
        if (!(v > 0.0)) { throw new MathError('the matrix is not positive definite: the pivot of row ' + i + ' is ' + v); }
        l[i * n + i] = Math.sqrt(v);
      }
    }
  }
  let logDet = 0.0;
  for (let i = 0; i < n; i++) { logDet += Math.log(l[i * n + i]); }
  const solve = (b) => {
    const y = Float64Array.from(rhs(b, n));
    for (let i = 0; i < n; i++) {
      let s = y[i];
      for (let k = 0; k < i; k++) { s -= l[i * n + k] * y[k]; }
      y[i] = s / l[i * n + i];
    }
    for (let i = n - 1; i >= 0; i--) {
      let s = y[i];
      for (let k = i + 1; k < n; k++) { s -= l[k * n + i] * y[k]; }
      y[i] = s / l[i * n + i];
    }
    return y;
  };
  return Object.freeze({ order: n, l: new Matrix(n, n, l.slice()), logDeterminant: 2.0 * logDet, solve: solve });
}

/**
 * @typedef {Object} Lu
 * @property {number} order the order n of the matrix
 * @property {Matrix} packed L (below the diagonal, unit diagonal implied) and U (on and above it) in one matrix
 * @property {Int32Array} permutation row i of P A is row permutation[i] of A
 * @property {boolean} singular true when a pivot was exactly zero (solve then refuses)
 * @property {number} determinant the sign of the permutation times the product of the diagonal of U (0 when singular)
 * @property {function(ArrayLike<number>): Float64Array} solve solves A x = b; refuses when singular
 */

/**
 * The LU factorisation P A = L U with partial pivoting (the largest absolute value of the column, the first on a tie); backward error
 * ||P A - L U|| <= 8 n eps ||A|| on well-scaled matrices. An exactly singular matrix is factored and flagged (singular), not refused; a
 * matrix that is not square or holds NaN or an infinity is refused.
 * @param {Matrix|ArrayLike<ArrayLike<number>>} a
 * @returns {Lu}
 */
export function lu(a) {
  a = asMatrix(a, 'a');
  const n = square(a, 'lu');
  finite(a, 'lu');
  const m = a.data.slice(), perm = new Int32Array(n);
  for (let i = 0; i < n; i++) { perm[i] = i; }
  let sign = 1, singular = false;
  for (let k = 0; k < n; k++) {
    let p = k, best = Math.abs(m[k * n + k]);
    for (let i = k + 1; i < n; i++) { const v = Math.abs(m[i * n + k]); if (v > best) { best = v; p = i; } }
    if (p !== k) {
      for (let j = 0; j < n; j++) { const t = m[k * n + j]; m[k * n + j] = m[p * n + j]; m[p * n + j] = t; }
      const t = perm[k]; perm[k] = perm[p]; perm[p] = t;
      sign = -sign;
    }
    const pivot = m[k * n + k];
    if (pivot === 0.0) { singular = true; continue; }
    for (let i = k + 1; i < n; i++) {
      const f = m[i * n + k] / pivot;
      m[i * n + k] = f;
      for (let j = k + 1; j < n; j++) { m[i * n + j] -= f * m[k * n + j]; }
    }
  }
  let det = 0.0;
  if (!singular) { det = sign; for (let i = 0; i < n; i++) { det *= m[i * n + i]; } }
  const solve = (b) => {
    const v = rhs(b, n);
    if (singular) { throw new MathError('the matrix is singular: a pivot is exactly zero'); }
    const x = new Float64Array(n);
    for (let i = 0; i < n; i++) {
      let s = v[perm[i]];
      for (let k = 0; k < i; k++) { s -= m[i * n + k] * x[k]; }
      x[i] = s;
    }
    for (let i = n - 1; i >= 0; i--) {
      let s = x[i];
      for (let k = i + 1; k < n; k++) { s -= m[i * n + k] * x[k]; }
      x[i] = s / m[i * n + i];
    }
    return x;
  };
  return Object.freeze({ order: n, packed: new Matrix(n, n, m.slice()), permutation: perm.slice(), singular: singular, determinant: det, solve: solve });
}

/**
 * Solves A x = b by LU with partial pivoting (relative residual ||A x - b|| / (||A|| ||x||) <= 8 n eps on well-conditioned systems).
 * Refuses a singular matrix and a b of the wrong length.
 * @param {Matrix|ArrayLike<ArrayLike<number>>} a n by n
 * @param {ArrayLike<number>} b n values
 * @returns {Float64Array} x
 */
export function solve(a, b) {
  return lu(a).solve(b);
}

/** @private the scaled Euclidean norm of x[o + k * s], k < n, as the server's Reduce.norm2 (NaN for a NaN, the infinity for an infinity) */
function norm2(x, o, s, n) {
  let scale = 0.0;
  for (let k = 0; k < n; k++) {
    const a = Math.abs(x[o + k * s]);
    if (a !== a) { return NaN; }
    if (a > scale) { scale = a; }
  }
  if (scale === 0.0 || scale === Infinity) { return scale; }
  const stack = [], level = [];
  for (let i = 0; i < n; i += BLOCK) {
    const m = Math.min(BLOCK, n - i);
    let t = 0.0;
    for (let k = 0; k < m; k++) { const u = x[o + (i + k) * s] / scale; t += u * u; }
    stack.push(t); level.push(0);
    while (stack.length >= 2 && level[level.length - 1] === level[level.length - 2]) {
      const newer = stack.pop(); level.pop();
      stack[stack.length - 1] = stack[stack.length - 1] + newer;
      level[level.length - 1]++;
    }
  }
  let sum = stack[stack.length - 1];
  for (let i = stack.length - 2; i >= 0; i--) { sum = stack[i] + sum; }
  return scale * Math.sqrt(sum);
}

/**
 * @typedef {Object} LeastSquares
 * @property {Float64Array} x the coefficients that minimise ||A x - b||
 * @property {number} residualNorm ||A x - b||
 */

/**
 * @typedef {Object} Qr
 * @property {number} rows m
 * @property {number} cols n
 * @property {Matrix} q the thin Q, m by min(m, n), orthonormal columns
 * @property {Matrix} r the upper-triangular R, min(m, n) by n
 * @property {function(ArrayLike<number>): Float64Array} applyQt Q^T b (all m values)
 * @property {function(ArrayLike<number>): LeastSquares} leastSquares the least-squares solution (m >= n; refuses a rank-deficient matrix)
 */

/**
 * The Householder QR factorisation A = Q R of an m by n matrix; ||A - Q R|| <= 8 m n eps ||A||. Refuses NaN or an infinity in a column.
 * @param {Matrix|ArrayLike<ArrayLike<number>>} a
 * @returns {Qr}
 */
export function qr(a) {
  a = asMatrix(a, 'a');
  const m = a.rows, n = a.cols, f = a.data.slice(), kk = Math.min(m, n), tau = new Float64Array(kk);
  for (let c = 0; c < kk; c++) {
    const norm = norm2(f, c * n + c, n, m - c);
    if (!Number.isFinite(norm)) { throw new MathError('the matrix holds a NaN or an infinite value in column ' + c); }
    if (norm === 0.0) { continue; }
    const alpha = f[c * n + c], beta = alpha >= 0 ? -norm : norm, v0 = alpha - beta;
    for (let i = c + 1; i < m; i++) { f[i * n + c] /= v0; }
    tau[c] = (beta - alpha) / beta;
    f[c * n + c] = beta;
    for (let j = c + 1; j < n; j++) {
      let s = f[c * n + j];
      for (let i = c + 1; i < m; i++) { s += f[i * n + c] * f[i * n + j]; }
      s *= tau[c];
      f[c * n + j] -= s;
      for (let i = c + 1; i < m; i++) { f[i * n + j] -= s * f[i * n + c]; }
    }
  }
  const reflect = (k, y) => {
    if (tau[k] === 0.0) { return; }
    let s = y[k];
    for (let i = k + 1; i < m; i++) { s += f[i * n + k] * y[i]; }
    s *= tau[k];
    y[k] -= s;
    for (let i = k + 1; i < m; i++) { y[i] -= s * f[i * n + k]; }
  };
  const applyQt = (b) => {
    const v = f64(b, 'b');
    if (v.length !== m) { throw new MathError('b has ' + v.length + ' values, the matrix has ' + m + ' rows'); }
    const y = Float64Array.from(v);
    for (let k = 0; k < kk; k++) { reflect(k, y); }
    return y;
  };
  const r = new Matrix(kk, n), q = new Matrix(m, kk);
  for (let i = 0; i < kk; i++) { for (let j = i; j < n; j++) { r.data[i * n + j] = f[i * n + j]; } }
  for (let j = 0; j < kk; j++) {
    const e = new Float64Array(m);
    e[j] = 1.0;
    for (let k = kk - 1; k >= 0; k--) { reflect(k, e); }
    for (let i = 0; i < m; i++) { q.data[i * kk + j] = e[i]; }
  }
  const leastSquares = (b) => {
    if (m < n) { throw new MathError('least squares needs at least as many rows as columns, the matrix is ' + m + ' by ' + n); }
    const c = applyQt(b);
    let big = 0.0;
    for (let i = 0; i < n; i++) { for (let j = i; j < n; j++) { big += f[i * n + j] * f[i * n + j]; } }
    big = Math.sqrt(big);
    const x = new Float64Array(n);
    for (let i = n - 1; i >= 0; i--) {
      const d = f[i * n + i];
      if (!(Math.abs(d) > m * Number.EPSILON * big)) {
        throw new MathError('the matrix is rank deficient: the diagonal element R[' + i + '][' + i + '] is ' + d + ' against ||R||_F = ' + big);
      }
      let s = c[i];
      for (let j = i + 1; j < n; j++) { s -= f[i * n + j] * x[j]; }
      x[i] = s / d;
    }
    return Object.freeze({ x: x, residualNorm: m > n ? norm2(c, n, 1, m - n) : 0.0 });
  };
  return Object.freeze({ rows: m, cols: n, q: q, r: r, applyQt: applyQt, leastSquares: leastSquares });
}

/**
 * The least-squares solution of A x = b (m >= n) by Householder QR: the residual is orthogonal to the columns of A to 8 m n eps.
 * Refuses a rank-deficient matrix, fewer rows than columns and a b of the wrong length.
 * @param {Matrix|ArrayLike<ArrayLike<number>>} a m by n
 * @param {ArrayLike<number>} b m values
 * @returns {LeastSquares}
 */
export function leastSquares(a, b) {
  return qr(a).leastSquares(b);
}

/** @private Java's Double.compare for finite values: -0 sorts before +0 */
function totalCompare(a, b) {
  if (a < b) { return -1; }
  if (a > b) { return 1; }
  const na = Object.is(a, -0), nb = Object.is(b, -0);
  return na === nb ? 0 : na ? -1 : 1;
}

/** @private one Jacobi rotation that zeroes s[p][q], applied to S on both sides and accumulated in V; false when s[p][q] is negligible */
function rotate(s, v, n, p, q, eps) {
  const apq = s[p * n + q];
  if (Math.abs(apq) <= eps * Math.sqrt(Math.abs(s[p * n + p]) * Math.abs(s[q * n + q]))) {
    s[p * n + q] = 0.0; s[q * n + p] = 0.0;
    return false;
  }
  const theta = (s[q * n + q] - s[p * n + p]) / (2.0 * apq);
  let t = Math.sign(theta === 0.0 ? 1.0 : theta) / (Math.abs(theta) + Math.sqrt(theta * theta + 1.0));
  if (!Number.isFinite(theta)) { t = 0.0; }
  const c = 1.0 / Math.sqrt(t * t + 1.0), sn = t * c;
  for (let k = 0; k < n; k++) {
    const skp = s[k * n + p], skq = s[k * n + q];
    s[k * n + p] = c * skp - sn * skq; s[k * n + q] = sn * skp + c * skq;
  }
  for (let k = 0; k < n; k++) {
    const spk = s[p * n + k], sqk = s[q * n + k];
    s[p * n + k] = c * spk - sn * sqk; s[q * n + k] = sn * spk + c * sqk;
  }
  s[p * n + q] = 0.0; s[q * n + p] = 0.0;
  for (let k = 0; k < n; k++) {
    const vkp = v[k * n + p], vkq = v[k * n + q];
    v[k * n + p] = c * vkp - sn * vkq; v[k * n + q] = sn * vkp + c * vkq;
  }
  return true;
}

/**
 * @typedef {Object} SymmetricEigen
 * @property {number} order the order n of the matrix
 * @property {Float64Array} values the eigenvalues in ascending order
 * @property {Matrix} vectors the eigenvectors as the columns of an n by n matrix, in the order of values
 * @property {number} sweeps the sweeps the iteration needed (a diagnostic; typically 6 to 10)
 */

/**
 * The eigenvalues (ascending) and eigenvectors of a symmetric matrix by the cyclic Jacobi method (only the lower triangle is read):
 * ||A V - V diag(w)|| <= 30 n eps ||A|| and ||V^T V - I|| <= 30 n eps. Refuses a matrix that is not square, holds NaN or an infinity,
 * or has not converged in 60 sweeps.
 * @param {Matrix|ArrayLike<ArrayLike<number>>} a
 * @returns {SymmetricEigen}
 */
export function symmetricEigen(a) {
  a = asMatrix(a, 'a');
  const n = square(a, 'symmetricEigen');
  const s = new Float64Array(n * n);
  for (let i = 0; i < n; i++) {
    for (let j = 0; j <= i; j++) {
      const x = a.data[i * n + j];
      if (!Number.isFinite(x)) { throw new MathError('the matrix holds a NaN or an infinite value at (' + i + ', ' + j + ')'); }
      s[i * n + j] = x; s[j * n + i] = x;
    }
  }
  const v = new Float64Array(n * n);
  for (let i = 0; i < n; i++) { v[i * n + i] = 1.0; }
  const eps = Number.EPSILON / 2;
  let sweep = 0;
  for (; sweep < 60; sweep++) {
    let rotated = false;
    for (let p = 0; p < n - 1; p++) {
      for (let q = p + 1; q < n; q++) { if (rotate(s, v, n, p, q, eps)) { rotated = true; } }
    }
    if (!rotated) { break; }
  }
  if (sweep === 60) { throw new MathError('the Jacobi iteration did not converge in 60 sweeps'); }
  const order = Array.from({ length: n }, (_, i) => i);
  order.sort((x, y) => totalCompare(s[x * n + x], s[y * n + y]) || (x - y));
  const w = new Float64Array(n), vs = new Matrix(n, n);
  for (let k = 0; k < n; k++) {
    const src = order[k];
    w[k] = s[src * n + src];
    for (let i = 0; i < n; i++) { vs.data[i * n + k] = v[i * n + src]; }
  }
  return Object.freeze({ order: n, values: w, vectors: vs, sweeps: sweep });
}
