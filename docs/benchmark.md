# HoldIt reservation benchmark

**Date:** 2026-12-18
**Java:** 21.0.13.1
**Machine:** AMD Ryzen 7 7730U with Radeon Graphics; 16 logical processors; 13.84 GB RAM
**Database:** PostgreSQL 16 via Testcontainers
**Connection pool:** 50 Hikari connections for every strategy. The shared size keeps the comparison fair and provides bounded database concurrency even for the 500-thread cases.
**Runs:** 1 warm-up (discarded), 5 measured runs per strategy and scenario. Values below are medians of the measured runs; latency percentiles use nearest-rank per run.

## Results

| Strategy | Scenario | Threads | Requests/s | p50 ms | p95 ms | p99 ms | Successful holds | Sold-out rejections | Optimistic gave up | Errors | Oversold | Invariant |
|---|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---|
| NAIVE | A: hot item, stock 100 | 50 | 388.20 | 97.57 | 116.58 | 121.11 | 50 | 0 | 0 | 0 | 0 | PASS |
| NAIVE | A: hot item, stock 100 | 200 | 578.17 | 246.38 | 310.49 | 313.86 | 118 | 82 | 0 | 0 | 18 | FAIL (0/5) |
| NAIVE | A: hot item, stock 100 | 500 | 722.55 | 344.42 | 540.65 | 589.30 | 131 | 369 | 0 | 0 | 31 | FAIL (0/5) |
| NAIVE | A: hot item, stock 1000 | 50 | 574.22 | 76.54 | 83.83 | 85.07 | 50 | 0 | 0 | 0 | 0 | PASS |
| NAIVE | A: hot item, stock 1000 | 200 | 538.49 | 176.66 | 321.98 | 326.87 | 200 | 0 | 0 | 0 | 0 | PASS |
| NAIVE | A: hot item, stock 1000 | 500 | 504.70 | 513.89 | 838.67 | 866.97 | 500 | 0 | 0 | 0 | 0 | PASS |
| NAIVE | B: spread, 20 items x 50 | 500 | 511.01 | 448.63 | 874.16 | 889.02 | 500 | 0 | 0 | 0 | 0 | PASS |
| PESSIMISTIC_LOCK | A: hot item, stock 100 | 50 | 58.11 | 440.00 | 822.48 | 853.32 | 50 | 0 | 0 | 0 | 0 | PASS |
| PESSIMISTIC_LOCK | A: hot item, stock 100 | 200 | 82.86 | 1441.86 | 2294.30 | 2376.07 | 100 | 100 | 0 | 0 | 0 | PASS |
| PESSIMISTIC_LOCK | A: hot item, stock 100 | 500 | 94.29 | 2832.02 | 5028.40 | 5231.15 | 100 | 400 | 0 | 0 | 0 | PASS |
| PESSIMISTIC_LOCK | A: hot item, stock 1000 | 50 | 69.03 | 358.75 | 679.83 | 711.81 | 50 | 0 | 0 | 0 | 0 | PASS |
| PESSIMISTIC_LOCK | A: hot item, stock 1000 | 200 | 69.33 | 1427.80 | 2715.52 | 2837.32 | 200 | 0 | 0 | 0 | 0 | PASS |
| PESSIMISTIC_LOCK | A: hot item, stock 1000 | 500 | 67.55 | 3762.51 | 7011.24 | 7309.60 | 500 | 0 | 0 | 0 | 0 | PASS |
| PESSIMISTIC_LOCK | B: spread, 20 items x 50 | 500 | 548.90 | 410.97 | 717.53 | 809.22 | 500 | 0 | 0 | 0 | 0 | PASS |
| OPTIMISTIC_VERSION | A: hot item, stock 100 | 50 | 27.61 | 1471.51 | 1756.42 | 1810.68 | 35 | 0 | 15 | 0 | 0 | PASS |
| OPTIMISTIC_VERSION | A: hot item, stock 100 | 200 | 27.59 | 6716.20 | 7128.26 | 7187.14 | 98 | 0 | 102 | 0 | 0 | PASS |
| OPTIMISTIC_VERSION | A: hot item, stock 100 | 500 | 56.78 | 8530.29 | 8762.86 | 8775.95 | 100 | 400 | 0 | 0 | 0 | PASS |
| OPTIMISTIC_VERSION | A: hot item, stock 1000 | 50 | 42.85 | 870.44 | 1152.33 | 1165.34 | 37 | 0 | 13 | 0 | 0 | PASS |
| OPTIMISTIC_VERSION | A: hot item, stock 1000 | 200 | 24.46 | 7454.21 | 8085.64 | 8151.19 | 101 | 0 | 99 | 0 | 0 | PASS |
| OPTIMISTIC_VERSION | A: hot item, stock 1000 | 500 | 25.31 | 17868.88 | 19549.91 | 19636.61 | 248 | 0 | 252 | 0 | 0 | PASS |
| OPTIMISTIC_VERSION | B: spread, 20 items x 50 | 500 | 279.07 | 825.62 | 1621.51 | 1702.49 | 500 | 0 | 0 | 0 | 0 | PASS |

## How to read this

These results are relative comparisons between strategies using the same workload, database image, and connection-pool size. They were run on a laptop, not a production server, and will vary with machine load, database timing, and run-to-run scheduling. A higher requests-per-second number means more completed requests per second; latency percentiles show how long requests took, including time waiting for a database connection. Sold-out requests are expected when capacity is reached. Optimistic retries that give up are reported separately from unexpected errors. Oversold is calculated from persisted reserved quantities, and the invariant column reports whether all checked rules passed.
