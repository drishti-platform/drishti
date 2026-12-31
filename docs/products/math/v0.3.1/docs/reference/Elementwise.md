<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->

# Elementwise

## `void add(double[] a, int ao, double[] b, int bo, double[] out, int oo, int n)`

`out[i] = a[i] + b[i]`.

- since: 0.1.0
- complexity: O(n) time, no allocation
- accuracy: exact IEEE addition, same bits as a scalar loop

## `void sub(double[] a, int ao, double[] b, int bo, double[] out, int oo, int n)`

`out[i] = a[i] - b[i]`.

- since: 0.1.0
- complexity: O(n) time, no allocation
- accuracy: exact IEEE subtraction, same bits as a scalar loop

## `void mul(double[] a, int ao, double[] b, int bo, double[] out, int oo, int n)`

`out[i] = a[i] * b[i]`, one rounding (never fused with a following addition).

- since: 0.1.0
- complexity: O(n) time, no allocation
- accuracy: exact IEEE multiplication, same bits as a scalar loop

## `void div(double[] a, int ao, double[] b, int bo, double[] out, int oo, int n)`

`out[i] = a[i] / b[i]`.

- since: 0.1.0
- complexity: O(n) time, no allocation
- accuracy: exact IEEE division, same bits as a scalar loop

## `void axpy(double alpha, double[] x, int xo, double[] y, int yo, int n)`

`y[i] = y[i] + alpha * x[i]`: the product is rounded, then the sum is rounded (no fused multiply-add), as in `Blas.axpy`.

- since: 0.1.0
- complexity: O(n) time, no allocation
- accuracy: two roundings per element, same bits as a scalar loop

## `void scale(double alpha, double[] a, int ao, double[] out, int oo, int n)`

`out[i] = alpha * a[i]`.

- since: 0.1.0
- complexity: O(n) time, no allocation
- accuracy: exact IEEE multiplication

## `void abs(double[] a, int ao, double[] out, int oo, int n)`

`out[i] = |a[i]|`.

- since: 0.1.0
- complexity: O(n) time, no allocation
- accuracy: exact

## `void sqrt(double[] a, int ao, double[] out, int oo, int n)`

`out[i] = sqrt(a[i])`, correctly rounded (NaN for a negative value).

- since: 0.1.0
- complexity: O(n) time, no allocation
- accuracy: correctly rounded (IEEE square root)

## `void clamp(double[] a, int ao, double lo, double hi, double[] out, int oo, int n)`

`out[i] = min(max(a[i], lo), hi)`; a NaN stays NaN. `lo <= hi` is required.

- since: 0.1.0
- complexity: O(n) time, no allocation
- accuracy: exact

## `void exp(double[] a, int ao, double[] out, int oo, int n)`

`out[i] = exp(a[i])` by `StrictMath#exp`: the same bits on every JVM, JIT level and CPU (the speed of a scalar call per element).

- since: 0.1.0
- complexity: O(n) time, no allocation
- accuracy: StrictMath.exp, error below 1 ulp; same bits everywhere

## `void log(double[] a, int ao, double[] out, int oo, int n)`

`out[i] = ln(a[i])` by `StrictMath#log`: the same bits on every JVM, JIT level and CPU.

- since: 0.1.0
- complexity: O(n) time, no allocation
- accuracy: StrictMath.log, error below 1 ulp; same bits everywhere
