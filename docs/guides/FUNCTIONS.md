<!--
  Project Drishti · Any data. Any domain. One grammar.

  Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
  All rights reserved.

  PROPRIETARY AND CONFIDENTIAL.

  This file is the confidential and proprietary property of Ashutosh Sinha.
  Unauthorised copying, use, modification, distribution or disclosure of this
  file, via any medium, is strictly prohibited except with the express prior
  written permission of the copyright holder.

  See the LICENSE file in the root of this repository for the full terms.
-->
# Functions

*Generated from the registries (Rachana's function table and the pivot engine's functions registered into it) by `FunctionCataloguePage`; do not edit by hand. 316 functions, each under its one name. Each function's example, its Excel and SAS equivalents and its rules are in [FUNCTION_CATALOGUE.md](../architecture/FUNCTION_CATALOGUE.md); the grammar is in [RACHANA_REFERENCE.md](RACHANA_REFERENCE.md#functions).*

**Runs:** **R** Rachana (a scalar, one value from values); **E** the pivot engine (`engine-analytics`), the same implementation a pivot cell runs. Where the engine is not on the class path an **E** function is refused with the reason, never computed another way. **Form:** *mergeable* (a total combines partial results exactly), *holistic* (it needs the values), *measure* (a figure from its own engine, never summed).

## Aggregates: the pivot engine's (many values to one; a pivot cell runs the same function)

| Function | Arguments | Form | Means | Runs | Source |
|---|---|---|---|---|---|
| `autocorr` | xs, lag | holistic | the sample autocorrelation at the lag (a whole number from 1 to n - 1) | E | Drishti Math (engine-analytics) |
| `avedev` | list, [field] | holistic | the mean absolute deviation from the mean (Excel's AVEDEV) | R | Rachana Core |
| `avg` | list, [field] | mergeable | the mean, Σx / n from the list's own sum and count | R | Rachana Core |
| `avg_once` | list, field, parentField \| xs, parents | holistic | the mean over the parents, each once | E | the pivot engine (engine-analytics) |
| `cell` | view, [field, member] ... | measure | a cell of a saved pivot view, as the view computes it | E | the pivot engine (engine-analytics) |
| `chisq_test` | observed, expected | holistic | the p-value of a chi-squared goodness-of-fit test, k - 1 degrees of freedom (Excel's CHISQ.TEST on one row) | E | Drishti Math (engine-analytics) |
| `corr` | list, xField, yField \| xs, ys | mergeable | Pearson's correlation over the pairs where both are numbers | R | Rachana Core |
| `count` | [list, [field]] | mergeable | the elements (or the field's values) that are not empty; count() with no argument is the rows of a pivot cell (a pivot formula) or of a measure's table | R | Rachana Core |
| `count_once` | list, field, parentField \| xs, parents | holistic | the parents with a value, each once | E | the pivot engine (engine-analytics) |
| `covar` | list, xField, yField \| xs, ys | mergeable | the sample covariance (Excel's COVARIANCE.S) | R | Rachana Core |
| `covar_pop` | list, aField, bField \| as, bs | mergeable | the population covariance (Excel's COVARIANCE.P) | R | Rachana Core |
| `cv` | list, [field] | mergeable | the coefficient of variation, s / mean; empty under two numbers or a mean of 0 | R | Rachana Core |
| `devsq` | list, [field] | mergeable | Σ(x − mean)² (Excel's DEVSQ, SAS's CSS) | R | Rachana Core |
| `distinct` | list, [field] | holistic | how many different values (exact) | R | Rachana Core |
| `f_test` | xs, ys | holistic | the two-sided p-value of an F test of equal variances (Excel's F.TEST) | E | Drishti Math (engine-analytics) |
| `geomean` | list, [field] | mergeable | the geometric mean; empty when a number is 0 or less (Excel's #NUM!) | R | Rachana Core |
| `gev_dist` | x, mu, sigma, xi, cumulative | scalar | the generalised extreme value distribution at x: the cumulative probability or the density | E | Drishti Math (engine-analytics) |
| `gev_inv` | p, mu, sigma, xi | scalar | the generalised extreme value quantile of probability p | E | Drishti Math (engine-analytics) |
| `gpd_dist` | x, mu, sigma, xi, cumulative | scalar | the generalised Pareto distribution at x: the cumulative probability or the density | E | Drishti Math (engine-analytics) |
| `gpd_inv` | p, mu, sigma, xi | scalar | the generalised Pareto quantile of probability p | E | Drishti Math (engine-analytics) |
| `group` | list, key, [aggregate], [by] | the engine's grouping | one row {label, value, count} per key, the aggregate over each group (sum of a quoted field, or any aggregate over @) | R | Rachana Core |
| `harmean` | list, [field] | mergeable | the harmonic mean; empty when a number is 0 or less (Excel's #NUM!) | R | Rachana Core |
| `huber_location` | xs, [k=1.345] | holistic | Huber's robust location of the list, with tuning constant k | E | Drishti Math (engine-analytics) |
| `intercept` | list, yField, xField \| ys, xs | mergeable | the least-squares intercept of y on x (Excel's INTERCEPT) | R | Rachana Core |
| `iqr` | list, [field] | holistic | p75 − p25 (Excel's QUARTILE.INC) | R | Rachana Core |
| `jarque_bera_test` | xs | holistic | the p-value of the Jarque-Bera test of normality | E | Drishti Math (engine-analytics) |
| `ks_test` | xs, ys | holistic | the p-value of the two-sample Kolmogorov-Smirnov test | E | Drishti Math (engine-analytics) |
| `kth_largest` | list, [field], k | holistic | the k-th largest number (Excel's LARGE); empty when fewer than k | R | Rachana Core |
| `kth_smallest` | list, [field], k | holistic | the k-th smallest number (Excel's SMALL); empty when fewer than k | R | Rachana Core |
| `kurtosis` | list, [field] | mergeable | the sample excess kurtosis (Excel's KURT); empty under four numbers or no spread | R | Rachana Core |
| `mad` | xs, [scaled=false] | holistic | the median absolute deviation; scaled, it estimates the standard deviation of a normal sample | E | Drishti Math (engine-analytics) |
| `max` | list, [field] | mergeable | the largest number (several arguments: greatest) | R | Rachana Core |
| `measure` | name, [scope], [options] | measure | a compute engine's measure for one scope (a figure such as a quantile or a tail mean), exactly from its engine, never summed | E | the pivot engine (engine-analytics) |
| `median` | list, [field] | holistic | the exact middle value | R | Rachana Core |
| `min` | list, [field] | mergeable | the smallest number (several arguments: least) | R | Rachana Core |
| `mode` | list, [field] | holistic | the most frequent value, a number or a name; ties to the smallest; empty when no value repeats | R | Rachana Core |
| `mode_multi` | list, [field] | holistic | every most frequent value, ascending, as a list (Excel's MODE.MULT) | R | Rachana Core |
| `nmiss` | list, [field] | mergeable | how many values are missing (null or absent); 0 for an empty list | R | Rachana Core |
| `percent_rank_of` | list, [field], value, [digits] | holistic | the value's rank as a fraction 0..1, cut to 3 significant digits (Excel's PERCENTRANK.INC) | R | Rachana Core |
| `percentile` | list, [field], p | holistic | the exact p-quantile (linear interpolation), p in 0..1 | R | Rachana Core |
| `percentile_exc` | list, [field], p | holistic | the p-quantile at rank p·(n + 1) (Excel's PERCENTILE.EXC; QUARTILE.EXC at k/4); empty outside 1..n | R | Rachana Core |
| `product` | list, [field] | mergeable | Π x (Excel's PRODUCT); empty for no number | R | Rachana Core |
| `range` | list, [field] | mergeable | max − min; empty when there is no number | R | Rachana Core |
| `rank_avg` | list, [field], value, [ascending] | holistic | the value's rank among the list's, ties averaged, largest first unless ascending is 1 (Excel's RANK.AVG) | R | Rachana Core |
| `rsq` | list, yField, xField \| ys, xs | mergeable | r², the square of the correlation (Excel's RSQ) | R | Rachana Core |
| `skewness` | list, [field] | mergeable | the sample skewness (Excel's SKEW); empty under three numbers or no spread | R | Rachana Core |
| `skewness_pop` | list, [field] | mergeable | the population skewness (Excel's SKEW.P); empty without spread | R | Rachana Core |
| `slope` | list, yField, xField \| ys, xs | mergeable | the least-squares slope of y on x (Excel's SLOPE, y first) | R | Rachana Core |
| `spearman` | xs, ys | holistic | Spearman's rank correlation of two paired lists | E | Drishti Math (engine-analytics) |
| `stddev` | list, [field] | mergeable | the sample standard deviation | R | Rachana Core |
| `stddev_pop` | list, [field] | mergeable | the population standard deviation | R | Rachana Core |
| `stderr` | list, [field] | mergeable | the standard error of the mean, s / √n; empty under two numbers | R | Rachana Core |
| `steyx` | list, yField, xField \| ys, xs | mergeable | the standard error of y predicted from x (Excel's STEYX); empty under three pairs | R | Rachana Core |
| `string_agg` | list, [field], sep, [distinct] | holistic | the values joined by sep in text order (distinct true: each once); empty past 1,000 values | R | Rachana Core |
| `sum` | list, [field] | mergeable | the total (compensated); 0 when there is no number | R | Rachana Core |
| `sum_once` | list, field, parentField \| xs, parents | holistic | Σx counting each parent once | E | the pivot engine (engine-analytics) |
| `sumproduct` | list, aField, bField \| as, bs | mergeable | Σ a·b over the pairs both present (Excel's SUMPRODUCT) | R | Rachana Core |
| `sumsq` | list, [field] | mergeable | Σ x² (Excel's SUMSQ, SAS's USS) | R | Rachana Core |
| `t_test` | xs, ys, [tails=2], [type=2] | holistic | the p-value of a t test of two lists (Excel's T.TEST): type 1 paired, 2 equal variances, 3 unequal variances; tails 1 or 2 | E | Drishti Math (engine-analytics) |
| `theil_sen_intercept` | ys, xs | holistic | the Theil-Sen intercept of y on x, y first as intercept | E | Drishti Math (engine-analytics) |
| `theil_sen_slope` | ys, xs | holistic | the Theil-Sen (median of pairwise slopes) slope of y on x, y first as slope | E | Drishti Math (engine-analytics) |
| `trimmean` | list, [field], pct | holistic | the mean without ⌊n·pct/2⌋ values at each end (Excel's TRIMMEAN) | R | Rachana Core |
| `variance` | list, [field] | mergeable | the sample variance (Welford) | R | Rachana Core |
| `variance_pop` | list, [field] | mergeable | the population variance | R | Rachana Core |
| `wavg` | list, xField, wField \| xs, ws | mergeable | Σwx / Σw, the weighted mean | R | Rachana Core |
| `z_test` | xs, mu0, [sigma] | holistic | the one-sided p-value of a z test of the mean against mu0 (Excel's Z.TEST); sigma defaults to the sample's | E | Drishti Math (engine-analytics) |

## Measures: the pivot engine's functions of a measure (filter context, time, windows, balances, currency)

| Function | Arguments | Form | Means | Runs | Source |
|---|---|---|---|---|---|
| `as_of` | agg, date_expr | measure | The aggregate with every scan bound to another business date (the same fields, filters and security, that day's data), joined on the answer's fields: today against yesterday in one visual. The date is worked out before the query runs: date('...'), asof(), or shift_date(asof(), n, unit=). | E | the pivot engine (engine-analytics) |
| `avg_by` | agg, by = … | measure | A two-level aggregate: agg per value of by (within each group of the answer), then the average of those values (the explicit iteration DEL has instead of an implicit context transition). | E | the pivot engine (engine-analytics) |
| `avg_over` | agg, date | measure | The average over the dates of each group of the aggregate per date (an average daily balance): avg_by(agg, by=[date]). | E | the pivot engine (engine-analytics) |
| `calc` | agg, where = …, ignore = …, keep = …, via = …, filter = …, by = …, having = … | measure | The aggregate in an edited filter context: add conditions (where=, a row condition ANDed to the aggregate's), drop the query's and the group's filters on some fields or a whole table (ignore=[desks.NAME], ignore=[desks]) or on all (ignore=ALL), the group alone (ignore=GROUP, slicers stay), narrow what ignore drops (with ignore, keep=[...]), drop every filter except those on some fields (keep alone), follow an inactive relationship (via='r_5'), override a relationship's direction for this measure (via='name', filter='one_way'\|'both'), or keep only the groups of by that pass a condition (by=[...], having=...). Security is never in scope: ignore=ALL means everything you may see. | E | the pivot engine (engine-analytics) |
| `closing` | agg, date, period = … | measure | The aggregate over the rows dated on the last business day of each period (on the model's calendar: a month ending on a holiday or a weekend closes on the business day before), up to the as-of date (the as-of period closes on the as-of date); per group, so a monthly answer shows each month's close. | E | the pivot engine (engine-analytics) |
| `convert` | agg, to = …, at = … | measure | An aggregate of amounts in many currencies, converted to one: each amount inside is multiplied by the rate of its own currency (its column's unit: { currency: ... }) at the as-of date (at='as-of'), at each row's trade date (at='trade-date'; the business date when the row has none) or at another date column of the row (at='settleDate'). | E | the pivot engine (engine-analytics) |
| `dense_rank` | agg, desc = …, by = … | measure | Like rank, without gaps after ties. | E | the pivot engine (engine-analytics) |
| `earliest` | agg, date | measure | The aggregate over the rows of each group dated on the group's earliest date. | E | the pivot engine (engine-analytics) |
| `fiscal_ytd` | agg, date | measure | The aggregate from the start of the fiscal year that holds the as-of date to the as-of date; the fiscal year starts on the first of the model's calendars.fiscal-year-start month (January when the model names none). | E | the pivot engine (engine-analytics) |
| `fx` |  |  |  | E | none on the class path |
| `lag` | agg, n, order, by = … | measure | The aggregate n rows before, along order (a field of the answer), restarting for each value of by (default: every other field of the answer). | E | the pivot engine (engine-analytics) |
| `latest` | agg, date | measure | The aggregate over the rows of each group dated on the group's latest date (a balance's semi-additive total: the latest day's figure, never the sum of the days). | E | the pivot engine (engine-analytics) |
| `lead` | agg, n, order, by = … | measure | The aggregate n rows after, along order. | E | the pivot engine (engine-analytics) |
| `max_by` | agg, by = … | measure | A two-level aggregate: agg per value of by, then the largest of those values. Good for a measure that does not add, such as the largest desk VaR. | E | the pivot engine (engine-analytics) |
| `min_by` | agg, by = … | measure | A two-level aggregate: agg per value of by, then the smallest of those values. | E | the pivot engine (engine-analytics) |
| `moving_avg` | agg, n, order, by = … | measure | The average of the aggregate over the row and the n - 1 rows before it along order. | E | the pivot engine (engine-analytics) |
| `moving_max` | agg, n, order, by = … | measure | The largest value of the aggregate over the row and the n - 1 rows before it. | E | the pivot engine (engine-analytics) |
| `moving_min` | agg, n, order, by = … | measure | The smallest value of the aggregate over the row and the n - 1 rows before it. | E | the pivot engine (engine-analytics) |
| `moving_sum` | agg, n, order, by = … | measure | The sum of the aggregate over the row and the n - 1 rows before it. | E | the pivot engine (engine-analytics) |
| `mtd` | agg, date | measure | The aggregate over the rows dated from the start of the as-of month to the as-of date. | E | the pivot engine (engine-analytics) |
| `opening` | agg, date, period = … | measure | The balance at the close of the business day before the period starts (period: day, week, month, quarter, year): along the answer's date field it is the closing of the row before; without one, the aggregate on the business day before the as-of date's period (read at that business date when date is the snapshot's businessDate). | E | the pivot engine (engine-analytics) |
| `parent_of` | agg, hierarchy = … | measure | The aggregate as a share of its parent level in a hierarchy of the model: the deepest level of the hierarchy in the answer is ignored (with the levels below it), so each row is divided by its parent's total. | E | the pivot engine (engine-analytics) |
| `percent_rank` | agg, desc = …, by = … | measure | The relative rank from 0 to 1. | E | the pivot engine (engine-analytics) |
| `prior_period` | agg, date | measure | The aggregate over the period just before the query's dates, of the same number of business days. | E | the pivot engine (engine-analytics) |
| `qtd` | agg, date | measure | The aggregate over the rows dated from the start of the as-of quarter to the as-of date. | E | the pivot engine (engine-analytics) |
| `rank` | agg, desc = …, by = … | measure | The position of each row of the answer by the aggregate, 1 for the highest (desc=False: 1 for the lowest); ties share a rank and leave gaps. | E | the pivot engine (engine-analytics) |
| `ratio` | num, den | measure | num / den as a decimal, None when den is 0. The same as num / den in DEL, kept for readability. | E | the pivot engine (engine-analytics) |
| `related` |  |  |  | E | none on the class path |
| `related_rows` |  |  |  | E | none on the class path |
| `running` | agg, date | measure | A running total of a sum, count, min or max along the date field of the answer (the date must be a field of the visual). | E | the pivot engine (engine-analytics) |
| `same_period_last_year` | agg, date | measure | The aggregate over the query's dates moved back one year. | E | the pivot engine (engine-analytics) |
| `share_of` | agg, over = … | measure | The aggregate divided by itself with the fields of over ignored (the same as agg / calc(agg, ignore=over)): over=ALL is the share of the grand total you may see, over=[books.NAME] a book's share within the rest of its group. | E | the pivot engine (engine-analytics) |
| `sum_by` | agg, by = … | measure | A two-level aggregate: agg per value of by, then the sum of those values. The row-to-filter context transition, with its grain written: per value of by the inner aggregate is evaluated with that value as a filter. A measure that does not add (additive: false, such as VaR) is refused: use max_by, min_by or avg_by. | E | the pivot engine (engine-analytics) |
| `ytd` | agg, date | measure | The aggregate over the rows whose date falls between the start of the as-of date's year and the as-of date (the end of the query's dates), on the pack's business-day calendar. | E | the pivot engine (engine-analytics) |

## Math (scalars)

| Function | Runs | Source |
|---|---|---|
| `abs` | R | Rachana |
| `acos` | R | Rachana |
| `asin` | R | Rachana |
| `atan` | R | Rachana |
| `atan2` | R | Rachana |
| `base` | R | Rachana |
| `ceiling` | R | Rachana |
| `clamp` | R | Rachana |
| `combin` | R | Rachana |
| `cos` | R | Rachana |
| `cosh` | R | Rachana |
| `decimal` | R | Rachana |
| `degrees` | R | Rachana |
| `even` | R | Rachana |
| `exp` | R | Rachana |
| `fact` | R | Rachana |
| `floor` | R | Rachana |
| `gcd` | R | Rachana |
| `greatest` | R | Rachana |
| `lcm` | R | Rachana |
| `least` | R | Rachana |
| `ln` | R | Rachana |
| `log` | R | Rachana |
| `log10` | R | Rachana |
| `mod` | R | Rachana |
| `mround` | R | Rachana |
| `odd` | R | Rachana |
| `permut` | R | Rachana |
| `pi` | R | Rachana |
| `power` | R | Rachana |
| `radians` | R | Rachana |
| `round` | R | Rachana |
| `round_down` | R | Rachana |
| `round_sig` | R | Rachana |
| `round_up` | R | Rachana |
| `sign` | R | Rachana |
| `sin` | R | Rachana |
| `sinh` | R | Rachana |
| `sqrt` | R | Rachana |
| `tan` | R | Rachana |
| `tanh` | R | Rachana |

## Logic (scalars)

| Function | Runs | Source |
|---|---|---|
| `all_of` | R | Rachana |
| `any_of` | R | Rachana |
| `choose` | R | Rachana |
| `coalesce` | R | Rachana |
| `has` | R | Rachana |
| `if` | R | Rachana |
| `iferror` | R | Rachana |
| `ifs` | R | Rachana |
| `is_blank` | R | Rachana |
| `is_boolean` | R | Rachana |
| `is_date` | R | Rachana |
| `is_error` | R | Rachana |
| `is_number` | R | Rachana |
| `is_text` | R | Rachana |
| `let` | R | Rachana |
| `link` | R | Rachana |
| `nonblank` | R | Rachana |
| `one_of` | R | Rachana |
| `switch` | R | Rachana |
| `type_of` | R | Rachana |
| `within` | R | Rachana |

## Text (scalars)

| Function | Runs | Source |
|---|---|---|
| `char` | R | Rachana |
| `clean` | R | Rachana |
| `code` | R | Rachana |
| `concat` | R | Rachana |
| `contains` | R | Rachana |
| `ends_with` | R | Rachana |
| `exact` | R | Rachana |
| `find` | R | Rachana |
| `fmt` | R | Rachana |
| `join` | R | Rachana |
| `left` | R | Rachana |
| `len` | R | Rachana |
| `lower` | R | Rachana |
| `matches` | R | Rachana |
| `matches_case` | R | Rachana |
| `mid` | R | Rachana |
| `pad` | R | Rachana |
| `plural` | R | Rachana |
| `proper` | R | Rachana |
| `regex_extract` | R | Rachana |
| `regex_replace` | R | Rachana |
| `replace` | R | Rachana |
| `rept` | R | Rachana |
| `reverse` | R | Rachana |
| `right` | R | Rachana |
| `search` | R | Rachana |
| `split` | R | Rachana |
| `starts_with` | R | Rachana |
| `string` | R | Rachana |
| `text` | R | Rachana |
| `text_after` | R | Rachana |
| `text_before` | R | Rachana |
| `trim` | R | Rachana |
| `upper` | R | Rachana |
| `value` | R | Rachana |

## Dates, on the bank's calendars (scalars)

| Function | Runs | Source |
|---|---|---|
| `asof` | R | Rachana |
| `business_days_between` | R | Rachana |
| `date` | R | Rachana |
| `datedif` | R | Rachana |
| `day` | R | Rachana |
| `days360` | R | Rachana |
| `days_between` | R | Rachana |
| `edate` | R | Rachana |
| `eomonth` | R | Rachana |
| `hour` | R | Rachana |
| `intck` | R | Rachana |
| `is_business_day` | R | Rachana |
| `minute` | R | Rachana |
| `month` | R | Rachana |
| `quarter` | R | Rachana |
| `second` | R | Rachana |
| `shift_date` | R | Rachana |
| `timestamp` | R | Rachana |
| `week` | R | Rachana |
| `weekday` | R | Rachana |
| `year` | R | Rachana |
| `yearfrac` | R | Rachana |

## Lists (Excel's dynamic arrays and MATLAB's list functions, over [*])

| Function | Runs | Source |
|---|---|---|
| `bounds` | R | Rachana Core |
| `common` | E | the Home facts (drishti-rachana) |
| `cummax` | R | Rachana Core |
| `cummin` | R | Rachana Core |
| `cumprod` | R | Rachana Core |
| `cumsum` | R | Rachana Core |
| `cumtrapz` | R | Rachana |
| `difference` | R | Rachana |
| `drop` | R | Rachana |
| `ewma` | E | Drishti Math (engine-analytics) |
| `fillmissing` | R | Rachana |
| `first` | R | Rachana |
| `flatten` | R | Rachana |
| `interp1` | R | Rachana |
| `intersect` | R | Rachana |
| `is_member` | R | Rachana |
| `isoutlier` | R | Rachana Core |
| `last` | R | Rachana |
| `map` | R | Rachana |
| `maxk` | R | Rachana Core |
| `mink` | R | Rachana Core |
| `movmean` | R | Rachana Core |
| `movmedian` | R | Rachana Core |
| `movstd` | R | Rachana Core |
| `movsum` | R | Rachana Core |
| `overlap` | E | the Home facts (drishti-rachana) |
| `pairs` | E | the Home facts (drishti-rachana) |
| `polyfit` | R | Rachana Core |
| `polyval` | R | Rachana |
| `reduce` | R | Rachana |
| `rescale` | R | Rachana Core |
| `sequence` | R | Rachana |
| `size` | R | Rachana |
| `sort` | R | Rachana |
| `take` | R | Rachana |
| `trapz` | R | Rachana |
| `union` | R | Rachana |
| `unique` | R | Rachana |
| `winsorize` | E | Drishti Math (engine-analytics) |
| `zscore` | R | Rachana Core |

## Distributions and test statistics (scalars)

| Function | Runs | Source |
|---|---|---|
| `beta_dist` | R | Rachana |
| `beta_inv` | R | Rachana |
| `binom_dist` | R | Rachana |
| `binom_inv` | R | Rachana |
| `chisq_dist` | R | Rachana |
| `chisq_inv` | R | Rachana |
| `confidence_norm` | R | Rachana |
| `confidence_t` | R | Rachana |
| `erf` | R | Rachana |
| `erfc` | R | Rachana |
| `expon_dist` | R | Rachana |
| `f_dist` | R | Rachana |
| `f_inv` | R | Rachana |
| `fisher` | R | Rachana |
| `fisher_inv` | R | Rachana |
| `gamma` | R | Rachana |
| `gamma_dist` | R | Rachana |
| `gamma_inv` | R | Rachana |
| `gamma_ln` | R | Rachana |
| `hypgeom_dist` | R | Rachana |
| `lognorm_dist` | R | Rachana |
| `lognorm_inv` | R | Rachana |
| `negbinom_dist` | R | Rachana |
| `norm_dist` | R | Rachana |
| `norm_inv` | R | Rachana |
| `norm_s_dist` | R | Rachana |
| `norm_s_inv` | R | Rachana |
| `poisson_dist` | R | Rachana |
| `standardize` | R | Rachana |
| `t_dist` | R | Rachana |
| `t_inv` | R | Rachana |
| `weibull_dist` | R | Rachana |

## Finance on given flows (scalars)

| Function | Runs | Source |
|---|---|---|
| `accrued` | R | Rachana |
| `convexity` | R | Rachana |
| `cumipmt` | R | Rachana |
| `cumprinc` | R | Rachana |
| `dollarde` | R | Rachana |
| `dollarfr` | R | Rachana |
| `effect` | R | Rachana |
| `fv` | R | Rachana |
| `fvschedule` | R | Rachana |
| `ipmt` | R | Rachana |
| `irr` | R | Rachana |
| `macaulay_duration` | R | Rachana |
| `mirr` | R | Rachana |
| `modified_duration` | R | Rachana |
| `nominal` | R | Rachana |
| `nper` | R | Rachana |
| `npv` | R | Rachana |
| `pduration` | R | Rachana |
| `pmt` | R | Rachana |
| `ppmt` | R | Rachana |
| `pv` | R | Rachana |
| `rate` | R | Rachana |
| `rri` | R | Rachana |
| `xirr` | R | Rachana |
| `xnpv` | R | Rachana |

## Shares, ranks and windows: the pivot engine's, over an answer's cells

A pivot value written around an aggregate: the aggregate is computed as any other, then shown from the finished figures of the answer's cells (a total is never broken; no rows are read again). Pivot values only: a list in Rachana has no rows and columns.

| Function | Arguments | Means | Example | Excel | SAS | Runs | Source |
|---|---|---|---|---|---|---|---|
| `pct_of_total` | agg | the cell's share of the grand total; empty where the total is 0 or empty | `pct_of_total(sum(NOTIONAL))` | PivotTable: % of Grand Total | PROC TABULATE PCTSUM | E | the pivot engine (engine-analytics) |
| `pct_of_row` | agg | the cell's share of its row's total; empty where that total is 0 or empty | `pct_of_row(sum(NOTIONAL))` | PivotTable: % of Row Total | PROC TABULATE ROWPCTSUM | E | the pivot engine (engine-analytics) |
| `pct_of_column` | agg | the cell's share of its column's total; empty where that total is 0 or empty | `pct_of_column(sum(NOTIONAL))` | PivotTable: % of Column Total | PROC TABULATE COLPCTSUM | E | the pivot engine (engine-analytics) |
| `pct_of_parent` | agg | the cell's share of its parent on the rows (the level above); the grand total's is 1 | `pct_of_parent(sum(NOTIONAL))` | PivotTable: % of Parent Row Total | PROC TABULATE PCTSUM<parent> | E | the pivot engine (engine-analytics) |
| `ntile` | agg, n | the bucket 1..n of the cell among its siblings (the rows under the same parent, in the same column), ascending, ties at their mean rank: SAS's GROUPS=n plus one; empty for the grand total, Others and an empty figure | `ntile(sum(NOTIONAL), 4)` | none (QUARTILE as bounds) | PROC RANK GROUPS=n TIES=MEAN (0-based) | E | the pivot engine (engine-analytics) |
| `diff` | agg, [n], order | the cell's figure less the figure n members before along the order dimension (rows or columns, members in their natural order); empty for the first n and where either figure is empty | `diff(sum(PNL), 1, TRADE_DATE:month)` | =B3-B2 | DIF<n> | E | the pivot engine (engine-analytics) |
| `pct_change` | agg, [n], order | (figure − figure n members before) / figure n members before along the order dimension; empty for the first n, where either figure is empty and where the earlier is 0 | `pct_change(sum(NOTIONAL), 1, TRADE_DATE:month)` | =B3/B2-1 | DIF<n>(x)/LAG<n>(x) | E | the pivot engine (engine-analytics) |

## Old spellings (read for existing Sutras, never offered)

| Old | Write instead |
|---|---|
| `days` | `days_between` |
| `matchesCase` | `matches_case` |
| `oneOf` | `one_of` |
| `startsWith` | `starts_with` |
| `today` | `asof` |
