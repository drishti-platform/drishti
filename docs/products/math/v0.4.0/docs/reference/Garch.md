<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->

# Garch

## `GarchFit fit(Vec returns)`

Fits GARCH(1,1) to zero-mean returns (subtract a mean first if the series has one): maximises `-1/2 sum (ln 2 pi + ln h_t + r_t^2 / h_t)` with `h_0` the mean square of the returns. At least 50 returns are needed. The likelihood is flat along the ridge of constant persistence, so the parameters are accurate to about the standard error of the estimator (0.01 for 2000 returns) rather than to the optimiser's tolerance; the log likelihood is accurate to 1e-9 relative (it is flat at the optimum).

- since: 0.1.0
- complexity: O(n) per likelihood evaluation, 300 to 1500 evaluations; O(n) memory
- accuracy: log likelihood within 1e-6 absolute of scipy's optimum on the table series; the parameters recover the generating ones within three standard errors on 50000 simulated returns
