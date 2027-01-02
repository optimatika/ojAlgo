# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

Added / Changed / Deprecated / Fixed / Removed / Security

## [Unreleased]

> Corresponds to changes in the `develop` branch since the last release

### Added

#### org.ojalgo.function

- `ErrorFunction.erfci(double)`, the inverse of the complementary error function.

#### org.ojalgo.random

- `ScedasticityModel.copy()`, implemented by `ARCH`, `GARCH` and `Homoscedastic`. `StationaryNormalProcess.simulate(int, int, double)` needs it. If you have your own implementation of `ScedasticityModel` you need to override it – the default throws an `UnsupportedOperationException`.

### Changed

#### org.ojalgo.function

- `PolynomialR032` adds up the products in double precision when multiplying, and calculating powers, which makes the result more accurate when the degree is high.

#### org.ojalgo.matrix

- The pure Java implementations of `LU`, `Cholesky`, `QR`, `SingularValue` and the symmetric `Eigenvalue`, for dense `double` matrices, are much faster for larger matrices. They now work with blocks of columns, rather than one column at a time. Compared to 58.2.0, on an Apple M5 Pro: `LU` is 2.4x faster at 200x200 and 6x at 1000x1000, `Cholesky` 2.2x and 8x, and inverting with `Cholesky` 2x and 7.7x. `QR` is faster for small matrices too: 1.4x at 32x32, 2.5x at 200x200 and 6x at 1000x1000. `SingularValue` is 2.5x faster at 500x500 and 4.2x at 2000x2000, and the symmetric `Eigenvalue` 3.5x and 10x. The results can differ from before in the last digits.
- Computing only the singular values is 1.5–2x faster in pure Java, from 50x50, and computing only the eigenvalues of a symmetric matrix 1.4x at 500x500 and 4.8x at 2000x2000.
- In pure Java, multiplying a matrix with its own transpose makes use of the symmetry of the product, and is about twice as fast from 100x100. Multiplying the transpose of a matrix with a vector is up to 1.3x faster.
- `SingularValue`: once the matrix is decomposed, the inverse and the solution with several right-hand sides are calculated faster – mostly 1.2–2x in pure Java, and 3–10x with Accelerate.
- With a native library: `LU` calls `dgemm` and `dtrsm` rather than `dgetrf2`, and so does inverting with `Cholesky`, rather than `dpotrs`. The `LU` inverse of small matrices, from 8x8, is now also calculated natively. `dpotrf` works directly on the Java array, without copying it to native memory, up to 1442x1442. With Accelerate, decomposing with `LU` is 10–28% faster at most sizes and with `Cholesky` up to 1.4x. Inverting with `Cholesky` is 1.3–1.8x faster.
- The matrix sizes where native code is used have been adjusted, since the Java implementations are faster than before. `Eigenvalue` no longer calls `dsyevd` for more than 3000 columns, or 2000 when computing only the eigenvalues.
- `Eigenvalue.R064` and `LU.R064` return the dense implementations from smaller sizes. Without a native library that is from 71 columns for Hermitian matrices, 176 with `makeValuesOnly(..)` and 101 with `make(..)` without the hermitian flag – it used to be from 8193 – and from 41 columns, rather than 61, for `LU`. `QR.R064` now always returns the dense implementation, unless the matrix has too many elements for one array – without a native library that used to be up to 64 columns only. Solving with many right-hand sides is then also faster, 1.7x at 100x100 and 5x or more from 1000 rows.

#### org.ojalgo.random

- `FrequencyMap.elements()` returns an unmodifiable view. Removing elements through the returned set did not update the population size, and now throws an `UnsupportedOperationException` – use `retainIf(..)` instead.
- `GaussianProcess.getDistribution(double)` returns the distribution at the last key plus the argument, which is how `RandomProcess` defines it. Previously the argument was the key itself. The same goes for `getExpected()`, `getVariance()`, `getStandardDeviation()` and the confidence quantiles, which are for 1.0 after the last key. Results are different unless the last key is 0. To get the distribution at specific keys use `getDistribution(Double...)`, which has not changed – with an array if there is only one key.

### Fixed

#### org.ojalgo.array

- `Array1D.indexOfLargest()` searched the wrong elements when the instance is a part of another array, like a row or column of an `Array2D` – e.g. for the elements 1 to 3 of `[9, 1, 5, 2, 3, 7]` it gave 0 rather than 1. It could also fail with an `ArrayIndexOutOfBoundsException`.

#### org.ojalgo.data

- `GeneralisedKMeans`, and with that `FeatureBasedClusterer.newKMeans(..)`, `newAutomatic(..)` and `newSpectral(..)`, stopped as soon as the centroids moved less than a fixed distance, regardless of the scale of the data. With small distances between the points, like daily returns, that could be after the first iteration – e.g. 0.000 to 0.003 and 0.010 to 0.013 were not separated. It now continues until no point changes cluster, or the maximum number of iterations is reached.

#### org.ojalgo.function

- `LOGIT` calculated `log(1 / (1 - x))` rather than `log(x / (1 - x))`, for all number types – e.g. `PrimitiveMath.LOGIT.invoke(0.5)` gave 0.69 rather than 0. `ComplexMath.EXPM1` and `ComplexMath.LOG1P` were wrong for arguments with an imaginary part, and `LOG1P` for negative ones too – e.g. `LOG1P` of -0.5 gave 0.41 + 3.14i rather than -0.69.
- `ErrorFunction.erfi(double)` summed the first 500 terms of a series that converges slowly when the argument is close to -1 or 1 – e.g. `erfi(0.9999)` gave 2.43 rather than 2.75. `erf(double)` returned exactly -1 or 1 for arguments beyond -4 and 4, and `erfc(double)` lost all its digits before that – e.g. `erfc(5.0)` gave 0.0 rather than 1.5e-12.
- `BetaFunction.Incomplete.beta(double, double, double)`, and the regularized function, summed the first 100 terms of a series that converges slowly when the limit is close to 1 – e.g. `Regularized.beta(1.0, 5.0, 0.5)` gave 0.86 rather than 1.0. They now use a continued fraction.
- `GammaFunction.gamma(double)` returned infinity for arguments between about 142.4 and 171.6, where the result fits in a double – e.g. `gamma(150.0)` gave infinity rather than 3.8e260. That also made `BetaFunction.beta(double, double)`, and the regularized incomplete beta function, fail when a + b is in that range.
- `GammaFunction.Incomplete.lower(double, double)` returned 0 rather than nearly `gamma(x)` when the limit was large, and was inaccurate before that, since it summed only the first 100 terms of a series – e.g. `Regularized.lower(0.5, 40.0)` gave 0.0 rather than 1.0. `Incomplete.upper(double, double)` and the regularized functions were wrong in the same way. The `int` variants were correct for limits up to about 700, but could return 0 or NaN for larger ones – e.g. `Incomplete.upper(171, 800.0)` gave 0.0 rather than 1.6e146, and `Regularized.lower(2, Double.POSITIVE_INFINITY)` gave NaN rather than 1.0.
- `GammaFunction.Regularized.lower` and `upper` returned NaN when the first argument was larger than about 171, where `gamma` does not fit in a double – e.g. `Regularized.lower(200, 200.0)` gave NaN rather than 0.51. `Incomplete.lower` and `upper` could also return NaN or infinity there, when the result does fit – e.g. `Incomplete.upper(172, 500.0)` gave infinity rather than 3.6e244.
- `PolynomialFunction.degree()` treated coefficients smaller than about 5e-17 as zero, so small leading ones were ignored when evaluating, adding, multiplying and negating polynomials – e.g. `1 + 1e-17x^2` was 1 rather than 1001 at x = 1e10.
- `PolynomialQ128`, `PolynomialR128` and `PolynomialR256` estimated the coefficients in no more than double precision. `PolynomialR128` and `PolynomialR256` now get at least 27 correct digits in typical cases, and `PolynomialQ128` what fits in a `RationalNumber`. `PolynomialQ128` and `PolynomialR256` could also fail with an exception, when the x-values and the degree were large.
- `PolynomialR256.estimate` on a new instance, where all coefficients are zero, estimated only the constant term – e.g. points on `1 + 2x` gave `3` rather than `1 + 2x`.
- `PolynomialFunction.power(int)` used a discrete Fourier transform, in double precision, for powers of 5 and higher, which lost the smaller coefficients when they differ much in magnitude – e.g. the leading coefficient of `(x + 100)^8` was -3 rather than 1. `PolynomialQ128`, `PolynomialR128` and `PolynomialR256` lost their extra precision the same way.
- `FourierSeries.estimate(..)` left out the highest frequency that the samples can determine – e.g. `sin(3x)` with 8 samples per period gave 0. With only 1 or 2 samples it failed with an exception, now it returns the constant term.

#### org.ojalgo.matrix

- `LDL.getDeterminant()` had the wrong sign when the pivoting did an odd number of interchanges. Rows and columns are interchanged together, so that does not change the determinant – e.g. that of `[[1, 0.5], [0.5, 2]]` was -1.75 rather than 1.75.
- `MatrixStore.offsets(..)` looked for the nonzero elements in the wrong rows and columns when the matrix was sparse, or had some other structure – e.g. the identity matrix, and triangular, tridiagonal and Hessenberg matrices. Multiplying with the result could leave out some of the elements.
- `SparseStore.reduceRows(..)` reduced the columns for all aggregators but `SUM`, and `aggregateRow(row, col, ..)` included the elements before `col` – e.g. the sum of `[[1, 2, 3]]` from column 1 was 6 rather than 5.
- `SparseStore`: the `AVERAGE` of a row or a column counted all the zeros as one – e.g. the average of `[[-4, 0, 0, 5]]` was 0.33 rather than 0.25. With `SUM`, `reduceRows(..)` and `reduceColumns(..)` added to what was already in the receiver rather than replace it, and threw a `ClassCastException` if the receiver was an array.
- `Eigenvalue.R064.make(..)` without the hermitian flag: an instance used for a symmetric matrix, and then for another of the same size that isn't, treated that too as symmetric – e.g. the eigenvalues of `[[0, 2], [8, 0]]` were 8 and -8 rather than 4 and -4. Calling `decompose(..)` after `computeValuesOnly(..)`, with a matrix that is not symmetric, threw a `NullPointerException`. Only matrices small enough for `RawEigenvalue` were affected.
- `LU`: decomposing another matrix, with the same instance, after `updateColumn(..)` gave the wrong inverse and solutions. If that matrix was larger it threw an `ArrayIndexOutOfBoundsException`. Also, `getDeterminant()` after `updateColumn(..)` could have the wrong sign. The sparse implementation was not affected by either.
- `QR.R128`, `Bidiagonal.R128`, `Tridiagonal.R128` and `Hessenberg.R128` were only accurate to double precision. That also made `QR.R128` and `SingularValue.R128` report too high a rank for rank deficient matrices, since the rank threshold assumes the precision of `Quadruple`. Solving with `SingularValue.R128` then gave huge, meaningless, solutions.
- `SingularValue.R128` and `Eigenvalue.R128` were only accurate to double precision for another reason as well, and `Eigenvalue.R128` reported too high a rank for rank deficient matrices – solving then gave huge, meaningless, solutions. Now everything they return as `Quadruple` has that precision – the vectors, `getS()` and `getD()`, the determinant, inverses and solutions. Decomposing takes about 40% longer. `getSingularValues()` and `getEigenvalues()` still return `double` based values.
- `SingularValue`: decomposing a matrix with NaN or infinite elements never returned. With a native library it could also fail, depending on the size. Now the singular values, and what is calculated from them, are NaN.
- `SparseLU.factor(R064CSC, int[])` dropped values smaller than 1e-14 regardless of the scale of the matrix. If all the elements were very small the solutions were wrong, although `isSolvable()` returned true – e.g. scaling a matrix with elements up to 5 by 1e-13 gave a solution that was wrong in the first digit. The limit is now 1e-14 times the largest magnitude in the selected columns, but never more than 1e-14. `decompose` only drops exact zeros, and was not affected.

#### org.ojalgo.random

- `Normal.getQuantile(double)` was wrong in the tails, and gave nothing between 3.47 standard deviations from the mean and infinity – e.g. `Normal.standard().getQuantile(1E-6)` gave -3.47 rather than -4.75. `Normal.getDistribution(double)` returned 0 or 1 when more than 5.66 standard deviations from the mean. Also affected were `LogNormal`, `TDistribution.ofInfinity()` and the confidence quantiles of the random processes.
- `TDistribution.getQuantile(double)` never returned for probabilities less than 0.5, unless the degrees of freedom were 1, 2, 4 or infinite. Neither did `getLowerConfidenceQuantile(double)`, nor, about every other time, the generation of a random number.
- `TDistribution.getQuantile(double)` stopped when the probability was within 0.0001, which made it wrong in the tails unless the degrees of freedom were 1, 2, 4 or infinite – e.g. `TDistribution.of(10).getQuantile(0.9999)` gave 5.970 rather than 5.694.
- `TDistribution.getDistribution(double)` was wrong for values close to 0 with 6 or more degrees of freedom – e.g. `TDistribution.of(10).getDistribution(0.0)` gave 0.57 rather than 0.5.
- `TDistribution.getDistribution(double)` lost its digits in the lower tail with 1 to 5 degrees of freedom – e.g. `TDistribution.of(5).getDistribution(-1E5)` gave -1.1e-16 rather than 9.5e-25. For infinite values it returned NaN with 2 to 5 degrees of freedom. `Cauchy.getDistribution(double)` was inaccurate in the lower tail in the same way.
- `Cauchy.getQuantile(double)`, also used by `TDistribution` with 1 degree of freedom, was inaccurate for very small probabilities – e.g. `Cauchy.standard().getQuantile(1E-20)` gave -1.6e16 rather than -3.2e19. For the probabilities 0 and 1 it now returns negative and positive infinity.
- `ChiSquareDistribution.getDistribution(double)` returned 0 rather than 1 for large values – e.g. `ChiSquareDistribution.of(1).getDistribution(80.0)`. For negative values it returned NaN or something other than 0 – e.g. `ChiSquareDistribution.of(4).getDistribution(-1.0)` gave 0.18. For positive infinity it returned NaN rather than 1.
- `ChiSquareDistribution.of(int)` returned a normal approximation when there were more than 50 degrees of freedom – e.g. `ChiSquareDistribution.of(51).getDistribution(51.0)` gave 0.5 rather than 0.526. It is now exact for any degrees of freedom.
- `ChiSquareDistribution.getQuantile(double)` stopped when the probability was within 0.0001, which made it wrong in the tails – e.g. `ChiSquareDistribution.of(50).getQuantile(0.9999)` gave 133.9 rather than 96.0. For the probability 0 it returned infinity rather than 0.
- `GaussianProcess` and `GaussianField` ordered the observations by value rather than by key, and only kept the first of several observations with equal values – so the distributions ignored the others. Also, `GaussianProcess.getValue()` returned the largest value rather than the one at the last key, and `setValue(double)` replaced the wrong observation.
- `GaussianProcess.step(double, double)` and `simulate(int, int, double)` drew the new value from the distribution at the key equal to the step size, rather than at the last key plus the step size. Starting from key 0, every step after the first repeated the first value, or was NaN.
- `GaussianField` and `GaussianProcess` could return NaN, rather than 0, for the variance and standard deviation at a key with an observation.
- `Normal1D.doubleValue()` returned NaN for other variables when one of them had zero variance.
- `StationaryNormalProcess.simulate(int, int, double)` started each realisation with the variance the previous one ended with, rather than the current variance of the ARCH or GARCH model, and left the model changed. With a current variance of 0.74, and a long term variance of 0.1, the first step had the variance 0.1.
- `FrequencyMap.retainIf(..)` did not subtract the removed elements from the population size – e.g. after removing an element with frequency 1 of 10 in total, `populationSize()` was still 10, and the relative frequencies did not sum up to 1.
- `SampleSet.calculateVariance(double, double, int)` overflowed for more than 46341 values – e.g. the variance of 50000 zeros and 50000 ones was 1.77 rather than 0.25.

#### org.ojalgo.scalar

- `Quadruple` lost about 8 of its 32 digits when an operand was a `double`, or had been created from one with `valueOf(double)` – unless it was a small whole number. `valueOf(double)` also returned NaN for values larger than about 1E300.
- `RationalNumber.valueOf(double)` lost digits with numbers smaller than about 1E-3, more the smaller the number – e.g. only 9 digits were correct with 2E-10. Now `doubleValue()` returns exactly the same number, down to about 1.1E-19 – anything smaller is still zero.
- `RationalNumber.valueOf(double)` returned a finite number, rather than infinity, for some numbers too large for a `long` – e.g. `valueOf(1E35)` gave 5.4E15.
- `RationalNumber`: when the exact result of `add`, `subtract`, `multiply` or `divide` didn't fit, digits were lost – more the further from 1 the result was – and results close to the largest and smallest possible became infinity or zero. Now at least 18 digits are correct. The same goes for `valueOf(..)` with a `BigDecimal`, and `parse(..)`. Operations where the result has to be rounded take 20–60% longer.
- `RationalNumber`: calculations with `MIN_VALUE`, or any other instance with `Long.MIN_VALUE` as the numerator, could overflow or get the wrong sign – e.g. `MIN_VALUE.multiply(TWO)` gave 0 rather than negative infinity – and `invert()` created an invalid instance. So could `of(long, long)` when one of the arguments was `Long.MIN_VALUE`. `valueOf(double)` with -2^63 now returns `MIN_VALUE`, rather than negative infinity.

#### org.ojalgo.series

- `SeriesInterpolator.getCombination(Comparable)` interpolated between the closest key below and the largest of all keys above, rather than the closest above – e.g. with the keys 1, 2, 5 and 10, and the values 1, 4, 25 and 100, the key 1.5 gave 6.5 rather than 2.5.

## [58.2.0] – 2026-12-17

### Added

#### org.ojalgo.matrix

- `SparseLU`: `getMaxMultiplierMagnitude()` returns the largest multiplier of the updates since the last factorisation.

### Changed

#### org.ojalgo.optimisation

- The flow cover cuts of the `IntegerSolver` now also tighten the limits of several arcs into the same node jointly, not just one arc at a time. That matters when the demand of a node is brought by more than one arc.

### Fixed

#### org.ojalgo.netio

- `BasicLogger`: two threads that for the first time used `BasicLogger` and created a `BasicLogger.BasicWriter` at the same time could deadlock in class initialisation. `BasicLogger.DEBUG` and `BasicLogger.ERROR` are no longer instances of `BasicWriter`. They print the same way, and `asWriter()` still returns a `Writer`.

#### org.ojalgo.optimisation

- The flow cover cuts of the `IntegerSolver` were not generated for most arcs of a network where the nodes at both ends have a flow-conservation constraint. The separator used the first of the two it found, and gave up on the arc if that was the wrong one – now it uses every one that can give a cut. MIPLIB's `fixnet3`, `fixnet4`, `fixnet6` and `beavma` are solved in about a second, instead of not at all.
- A node problem that the LP solver could not solve left its part of the search tree unexplored, so the `IntegerSolver` could only return `FEASIBLE`, even when the solution was optimal. Now such a node is branched anyway, unless there are too many of them. MIPLIB's `neos-1430701`, where this happened to a few of about 700,000 nodes, is now solved to optimality.
- The simplex solvers could end with state `OPTIMAL` and a singular basis, when recomputing the solution at the end refactorised the basis and that revealed it. The reduced costs, and the Gomory cuts generated by the `IntegerSolver`, were then not reliable. Now the basis is repaired and the iterations continue. No cuts are generated from a singular basis.
- The primal simplex iterations failed if the basis became singular. Now it is repaired, and the iterations continue, as was already the case with the dual iterations. It is also less likely to happen: the basis is refactorised, rather than updated, when the multipliers of an update get so large that the rounding errors matter.
- Numerical problems in the LP solver could stop the `IntegerSolver` with a `NumberFormatException`, when generating Gomory cuts. Cut candidates with NaN or infinite elements are now skipped. A NaN coefficient, rather than right-hand side, gave no exception but was taken to be 0.

#### org.ojalgo.scalar

- Two threads that used `Array2D` and `Array1D` for the first time at the same time could deadlock in class initialisation. Initialising `Array2D` initialises `ArrayH256`, and so `Quaternion`, but `Quaternion.INFINITY` was made with `vector()`, an `R064Store`, which needs `Array2D`. `Quaternion.INFINITY` is now made directly, and has the same value. (Issue [#722](https://github.com/optimatika/ojAlgo/issues/722))
- `RationalNumber`: `valueOf(Comparable)` and `parse(CharSequence)` threw an `ArithmeticException` for numbers outside the range of a `long`, such as 1e21. They now return `POSITIVE_INFINITY` or `NEGATIVE_INFINITY`, as `valueOf(double)` and the arithmetic operations already did. Negative numbers too close to zero gave roughly -1e-19 rather than zero, also as the result of an arithmetic operation – e.g. -1e-18 times 1e-3. Negative results are now rounded the same way as positive, so the last digit can differ from before.

### Removed

#### org.ojalgo.function

- `YOCTO`, `ZEPTO`, `ZETTA` and `YOTTA` in `RationalMath.Prefix`. A `RationalNumber` can not represent them, and any use of `RationalMath.Prefix` threw an `ExceptionInInitializerError` because of them. The remaining prefixes, `ATTO` to `EXA`, can now be used.

## [58.1.1] – 2026-12-14

### Fixed

#### org.ojalgo.matrix

- Multiplying an `R064CSC` or `R064CSR` with a dense matrix, on either side – `multiply(MatrixStore)` – gave wrong results. Their `limitOfColumn(int)` and `limitOfRow(int)` returned the index of the last non-zero element, rather than that index + 1, so the multiplication could leave out the last non-zero element of a row or column.
- The iterative solvers – all `IterativeSolverTask` subclasses, such as `ConjugateGradientSolver` – made a dense row of each equation when the body was an `R064CSC` or an `R064CSR`, and ran out of memory on large sparse systems. Any `SparseStructure2D` body now gives sparse rows, as a `SparseStore` body already did – also a `RowsSupplier.Selection` or a `ColumnsSupplier.Selection`.

## [58.1.0] – 2026-12-13

### Added

#### org.ojalgo.netio

- `NumPy`: reads and writes NumPy's binary array files – `.npy` with one array, and `.npz` with named arrays as the `.npy` entries of a ZIP archive. Arrays are read as `ArrayAnyD`, with the file's shape, or as matrices (`PhysicalStore`) when they have at most 2 dimensions – a 1-dimensional array is then a column. Both byte orders, C and Fortran element order, format versions 1.0–3.0 and the float, integer and boolean element types are read; values are always `double`. Any array or matrix can be written, as `f8` – an `ArrayAnyD` keeps its shape, and a matrix with a single row or column is written as a 1-dimensional array. An absent array, saved as Python's `None`, is read as `null`, and `null` is written that way. `DataInterpreter.newNPY(..)` and `DataInterpreter.newNPZ(..)` do the same with `DataReader` and `DataWriter`.

#### org.ojalgo.optimisation

- FlatZinc, what the MiniZinc compiler gives a solver, as a file format: `ExpressionsBasedModel.FileFormat.FZN` (files ending `.fzn`), reading only. It reads the linear constraints that MiniZinc's linear library (`-Glinear`, the one MiniZinc uses for MIP solvers) leaves in a model. Any other constraint is an error, with its line number – never skipped. A satisfaction problem has no optimisation sense: `getOptimisationSense()` is null until the model is solved.
- `NodeKey.BEST_BOUND_SEARCH`: the node priority that takes the node with the best bound first. The `IntegerSolver` uses `NodeKey.MIN_OBJECTIVE` or `NodeKey.MAX_OBJECTIVE` in its place, depending on the optimisation sense. It is the first of the default priorities, `IntegerStrategy.DEFAULT`, instead of `MIN_OBJECTIVE`.
- `IntegerStrategy.ConfigurableStrategy.withIncumbentListener(Consumer<Optimisation.Result>)`: to be told about each new best solution (the incumbent) the `IntegerSolver` finds, as it finds it. It is `ModelStrategy.markInteger(..)` that calls the listener.
- `Optimisation.Options.equilibration`: the number of Ruiz-style equilibration (scaling) iterations, for all solvers. `null`, the default, leaves it to each solver – ojAlgo's `LinearSolver` does not equilibrate and the ADMM algorithm of its `ConvexSolver` does 5 iterations, as before. `0` turns equilibration off, and a positive number sets the number of iterations. `getConfiguredEquilibration()` returns it only if it is set – external/3rd-party solvers are passed it only then, and otherwise keep their own defaults – and `getEquilibration(int)` returns it or a solver's own default.

### Changed

#### org.ojalgo.optimisation

- `NodeKey.MIN_OBJECTIVE` and `NodeKey.MAX_OBJECTIVE` are used as given. The `IntegerSolver` used to replace either one with the one that matched the optimisation sense – the best bound first. For that, use `NodeKey.BEST_BOUND_SEARCH`. The one that does not match the sense takes the worst bound first, and then no worker orders the nodes by their bound: optimality within the gap tolerance can not be proven, and the search continues until all nodes are processed or pruned.
- `NodeKey.MIN_OBJECTIVE` and `NodeKey.MAX_OBJECTIVE` break the remaining ties – nodes with the same objective function value, depth and displacement – by sequence number, the smallest (the node created first) first. The order among such nodes used to be arbitrary.
- The `IntegerSolver` no longer stops generating cuts at the nodes for good after 3 attempts in a row without cuts, for all worker threads. Instead it backs off: the interval between attempts is doubled after each attempt that isn't useful, up to 1024 opportunities, and back to every opportunity after one that is. An attempt is useful if it moves the LP bound of the node (by more than 1e-4, relative), not just if any cut is added.
- The `IntegerSolver` no longer builds and solves the node LP twice after the last of the cut rounds at a node.
- The `IntegerSolver` rebuilds the LP solver less often within a dive. It did so whenever an integer variable was limited to only negative values or no longer was, and when the bounds of a variable that presolve had fixed were enforced once more, with nothing changed – then also for every other node of that dive. Now the solver is updated in place.
- The cut rounds at the root go on as long as they improve the bound, up to 3 times `CutConfiguration.iterations`. (At other nodes there are `iterations` rounds at most, as before.)
- Bound propagation is now part of branching in the `IntegerSolver`. What the new bound of one variable means for the others is derived from the linear constraints, and the objective function limit, when the two branches are created. A branch that turns out to have no solution is not evaluated, or deferred, but is reported to the `ModelStrategy` as any other infeasible node. If that's one of them there's nothing to branch on, and the search continues with the other. The bounds derived from the reduced costs of a node are propagated too. If that excludes the solution of the node problem it is solved again, with the tighter bounds, before it's branched. The reduced costs of a node are also a constraint of their own, propagated together with the others when its branches are created: in a solution better than the incumbent, whatever moves one variable away from its value in the node's solution leaves less room for the others. All constraints are propagated before the root problem is solved, and what the strong-branching probes at the root fix is propagated too.
- The `IntegerSolver` generates implied bound cuts at the root only. At the other nodes they are derived from the bounds that propagation has tightened, and made the search trees 2–3 times larger on some models.
- Faster presolve of an `ExpressionsBasedModel`. It no longer starts over from the first constraint each time a variable is fixed, but uses what was found directly, and stops when the model has turned out to be infeasible. For constraints with 2 variables it no longer recalculates the limits that don't change. The `IntegerSolver` presolves each node model it builds from scratch – often a substantial part of the total time.
- `ModelStrategy.markInteger(..)` is called only with each new incumbent – an integer solution better than any found before – not with every integer solution found. It is no longer abstract: by default it passes the solution on to the incumbent listener, if there is one, so a custom strategy that overrides it should call `super`.
- `ExpressionsBasedModel.getObjective()` now names its expression `obj`, not `OBJECTIVE`. `obj` is the name CPLEX gives an objective function that has none, and the LP and MPS formats now use it for such an objective too – so the objective function of a model written and read back is again the expression `getObjective()` returns.
- Clearer errors from the LP reader for quadratic terms written the wrong way: a number in front of the brackets (`0.010 [ x ^2 ]`) is told to go inside them, and two numbers multiplied (`2 * 0.002 x * y`) are given as the one number to write instead (`0.004`).
- The `ConvexSolver` uses the active set solver, rather than ADMM, also for a model with both equality and inequality constraints (variable limits not counted) where the active set solver eliminates the equality constraints with a null space projection – unless that is turned off with `options.convex().projection(false)`. Before, ADMM was used for all but small models and those with many more constraints than variables. Some models with this structure, such as those of qpbenchmark's model predictive control test set, can be solved considerably faster.
- The ADMM algorithm of the `ConvexSolver` does as many equilibration iterations as `Optimisation.Options.equilibration` says, if it is set. It always did 5.
- The `LinearSolver` presolves an LP with no integer variables: column singletons are substituted out. A continuous variable y that appears in only one constraint – a one-sided inequality that its cost pushes to its limit, or an equality (then with any cost) – where the constraint implies the bound the cost pushes y towards (both bounds, in an equality), is y = (T − s)/a, with T the constraint's limit or right-hand side and s the rest of it. Then y and the constraint are removed, and the costs of the other variables in it shifted. (If y, in an inequality, also has a finite bound on the side its cost pushes it away from, that is done only when the constraint has one other variable, and the constraint becomes a bound on that variable.) The solution, and the dual multipliers and reduced costs, are recovered for the original LP. This is not done in the `IntegerSolver`, nor when the solver is given bounds that the model does not have. The variables of a removed constraint can not be updated in place – the solver is rebuilt instead. On the LP relaxations of MIPLIB it applies to 109 of 489 models: brasil is solved in 4 ms rather than 109 ms, and neos-850681 in 91 ms rather than 667 ms. A few are slower – bc and bc1 3 times, rococoC11-011100 1.6 times. On Netlib, MAROS-R7 is solved 3.5 times faster.
- The dual simplex `LinearSolver` (the default) starts phase 1 differently for a variable with one finite bound and a cost that points to the other, infinite, one. It used to start at its finite bound with a modified cost, and phase 2 then needed many primal iterations to undo that: 60,000 on lrn (MIPLIB, relaxed). Now it starts at a provisional bound on the other side, far out (1e8 · max(1, |finite bound|) away), and keeps its own cost. When the iterations are done the provisional bounds are removed. A variable that is still at its provisional bound, with a reduced cost that wants it further out, may go further out with primal iterations – they may show that the LP is unbounded. If the LP looks infeasible or unbounded because of a provisional bound, phase 1 is redone the old way for those variables. Free variables, and those whose cost times the provisional bound would overflow, are handled as before. lrn is solved in 0.77 s rather than 6.0 s, PILOT (Netlib) in 0.58 s rather than 1.1 s, and GREENBEA 1.6 times faster. 36 of the 489 MIPLIB LP relaxations and 34 of the 97 Netlib models have such variables; those are solved about 10% faster (geometric mean).

### Deprecated

#### org.ojalgo.optimisation

- `LinearSolver.Configuration.equilibration(int)` – use `Optimisation.Options.equilibration`, that applies to all solvers. If it is set it still takes precedence, for the `LinearSolver`.

### Fixed

#### org.ojalgo.array

- Sparse arrays of 2^31 elements or more – from `newSparseBuilder(..)` of `Array1D`, `Array2D` or `ArrayAnyD`, a 50,000 × 50,000 `Array2D` say – threw `ArithmeticException: integer overflow`. Only arrays of more than 2^46 elements were segmented, while a `SparseArray` has `int` indices. Now arrays of more than 2^30 elements are segmented. The segment size set with `segment(..)` of `SparseArray.SparseFactory`, `NumberList.ListFactory` or `LongToNumberMap.MapFactory` is now at most 2^30 as well.

#### org.ojalgo.matrix

- `MatrixStore.select(long[], long[])` threw a `NullPointerException` when the rows or the columns were null, which is to select all of them – as with `select(int[], int[])`.

#### org.ojalgo.netio

- Lines printed with a `BasicLogger` from several threads at once could be mixed up, as each line was printed in parts. Now a line is printed in one go. With `columns(..)` a value as wide as the column, or wider, ran into the next column. Now it's cut, so there is always a space between the columns.
- Reading a file given by its name only, with no directory part – `new File("data.csv")` – threw a `NullPointerException`. So did writing one, with a `TextLineWriter` or `ExpressionsBasedModel.writeTo(..)` say. (With `./data.csv` it worked.) Reading a file also created its directory, if it was missing. Now it doesn't, and a missing file is a `FileNotFoundException`, wrapped in a `RuntimeException` as before.

#### org.ojalgo.optimisation

- With more worker threads than node priorities – the default `parallelism`, the number of cores, and the 3 default priorities on a machine with more than 3 cores – the `IntegerSolver` kept a node queue for each worker thread, but the workers with the same priority all took their nodes from the same one. The others were never taken from, and grew with every deferred node until the solve ended. Now there is one queue for each priority.
- Changing the objective after solving a model had no effect on the next solve. The `LINEAR_OBJECTIVE` presolver moved a linear objective expression's weights onto the variables, in the model itself, so the expression – the one `getObjective()` returns, say – was no longer part of the objective function. It is no longer one of the default presolvers, and solving leaves the objective expressions as they are.
- The objective function's name disappeared when a model was read from one file format and written to another (or the same): it always came out as `obj`. An objective function that has its own name – `profit` in an LP file's `Maximize profit: …`, or an MPS file's objective row – now keeps it (in MPS where it fits the 8-character field). A constraint may no longer take the objective function's name in an LP file.
- Writing a model in a file format could give a file that is read back as a different model, or not read at all. Names in an `ExpressionsBasedModel` can be just about anything, but each format has its own rules for names, and the writers did not follow them. In MPS, variables with the same name were given the same column, and so became one variable. In LP, names were written that its own reader refuses – `1x`, `x(2)`, `end`, or `x#1..3` as read from FlatZinc. In EBM, a line break in a name broke the line. Now each writer replaces a name the format does not have with one it has. LP replaces each character other than an ASCII letter or digit, `_` or `.` with `_`, puts `_` in front of a name that would not be read as one, adds `_2`, `_3` … to a name already used, and keeps names to 255 characters. MPS uses its 8-character aliases also for a name with a space, a character outside printable ASCII, or `MARKER` in it. EBM replaces line breaks, as it did tabs, with a no-break space. Names may change; the model does not.
- Reading EBM failed with an `ArrayIndexOutOfBoundsException` on an expression with an empty name and no limits or weight.
- The `IntegerSolver` search depended on what had been solved before in the same JVM: the same model, solved again with one worker, could take a different path – a different number of nodes, or a different outcome at a time limit. Cuts were numbered (for their names) and nodes given sequence numbers by static counters, and the cut names decide the order of the LP rows. Both counters now start over with each solve. With several workers the search still depends on thread timing.
- The clique cut separator could stop finding cuts, for good. Its limit on the number of conflict pairs (4 million) was meant for one model, but the count was never reset. The separators are kept, one per thread, so it added up over every node of every solve – and once the limit was reached no clique cuts were found on that thread again. It also made the search depend on what had been solved before in the same JVM.
- One node the `IntegerSolver` could not solve stopped the whole search: a node LP that ended neither optimal nor infeasible (a numerical failure, say), or a node with a value outside the int range to branch on. The result was the best solution found so far, as FEASIBLE, or FAILED if there was none – on neos-1430701 after 8 s, with the optimum not yet found. Now such a node LP is first solved again from scratch, and if that fails too, the node's subtree is left unexplored and the search continues. The result is OPTIMAL only if that subtree could not contain a better solution.
- Updating the range of a variable in place, `UpdatableSolver.updateRange(..)`, gave wrong results with infinite limits (`LinearSolver`). When a variable lost the limit it was at, the next solve was OPTIMAL with the value NaN, and when a variable without limits got some, it could be left outside of them. The `IntegerSolver` loosens limits at the root, when it restores the bounds after a strong-branching probe, so a model with integer variables without lower or upper limits could be reported UNBOUNDED when it isn't.
- With presolve, a model whose constraints require a value outside the range of `double` (a lower limit of 1e372, say) could be reported OPTIMAL, with an infinite value. Presolve now concludes that it's infeasible.
- The `IntegerSolver` did not work with all solvers it can delegate the node problems to. With CPLEX or OR-Tools the reduced cost fixing threw an exception, as it got the reduced gradient from a solver that had been updated since it was solved – and with SCIP since it doesn't provide the reduced gradient. Cuts were generated at the root, and an unbounded relaxation was checked for an integer solution, also when the solver had not returned any solution at all. `UpdatableSolver.getReducedGradient(..)` is now documented to be that of the latest solve, not necessarily available after an update, and to throw `UnsupportedOperationException` if it's not provided.
- Generated cuts could cut off integer solutions, by a rounding error (1e-11 or so). The coefficients of the GMI cuts were rounded up, which is only safe for variables that are not negative, and those of the MIR cuts to the nearest. Now nothing is cut off by the rounding: the limit of the cut is adjusted when needed. With a cut like that, and everything else fixed by presolve, the result of the `IntegerSolver` could be FAILED.
- When a node problem could not be solved with the cuts just generated for it, the node was given up – if it was the root the result was FAILED. Now those cuts are removed.
- With the primal `LinearSolver` a variable that can be both negative and positive is two variables in the solver. When such a variable was fixed in place, only one of them was, and the solution could have another value for it. The solver is now rebuilt instead.
- The strong-branching probes at the root ignored the time limit.
- The final progress log of the `IntegerSolver` always said `dualBound=n/a`: the bound was read when the waiting nodes had already been cleared. It's now the best bound of all that was left when the search ended – nodes waiting, those being worked on when it stopped, and those that could not be solved – rounded to the next attainable objective value if the objective is integral. When the search was completed it's the optimal value.
- The `IntegerSolver` could fail with a `StackOverflowError`. A dive – from a node to one of its branches, and on – was recursive, and overflowed the stack somewhere between 4,000 and 10,000 nodes deep (with the default stack size). It's now a loop. It also ignored the time and iteration limits: these were checked between dives only, now before each node.
- A variable that is in no constraint, with its lower limit above its upper, did not make the model infeasible. The `UNREFERENCED` presolver fixed it at one of its limits, and the model was solved as if the other was not there.
- The dual simplex (`LinearSolver`) with the sparse (revised) store could end FAILED on an infeasible LP, rather than INFEASIBLE. A basic variable outside its bound, with a pivot row of zeros, proves the infeasibility – but refactorising the basis can turn those zeros into rounding errors (1e-14 or so). If some of them were in columns with no lower or no upper limit, they were thought to reach the bound, and one of them entered the basis: a singular basis. Now elements of the dual pivot row smaller than 1e-11 count as zero. With the `IntegerSolver`, using the sparse dual simplex for the node LPs, misc07 (MIPLIB) had a node like that in about 1 run of 30, and the result was FEASIBLE instead of OPTIMAL.
- The MPS reader ignored an INDICATORS section, so each indicator constraint was read as an ordinary constraint – one that always holds, not only when its binary variable has the value given. Such a model could be infeasible when it isn't: 6 of the MIPLIB models, amaze22012-06-28i and supportcase28i say. Now an indicator constraint is read as constraints with a big-M, derived from the limits of the variables – 2 for an equality. If a variable in it has no limit, so that there is no big-M, that's an error. The indicator variables are made binary.
- The `LinearSolver` with the sparse (revised) store could return a solution that doesn't satisfy the constraints, on badly scaled models. The LP relaxations of neos-3703351-marne and neos-3761878-oglio (MIPLIB) had rows off by up to 0.36. The final basic solution was computed with a basis factorisation that had been updated many times since it was last refactorised. Now the residual of that solution is checked: if it's too large the solution is refined once, and if that's not enough the basis is refactorised and the solution computed again. On MIPLIBTheEasySet about 7% of the final solutions are refined, and none needed refactorising.
- The `LinearSolver` could also return a solution that doesn't satisfy the constraints when a row has coefficients of very different magnitudes – a big-M constraint like x ≤ 1e18 y, say. The rows are scaled for their largest coefficients, so a violation that is large in the model can be very small in the solver. The final check of the solution accepted basic variables outside their bounds by up to `options.feasibility` (5e-9 by default), while the dual iterations only accept 5e-11. Now the final check uses the same tolerance as the dual iterations, and if it fails they continue. The LP relaxation of neos-3734794-moppy (MIPLIB) had a row off by 98,076, with the right objective value.
- The `LinearSolver` could report OPTIMAL with a value a little off the optimum. Reduced costs of the wrong sign, up to 5e-8 (scaled), counted as zero, and with large variable values that adds up: the LP relaxation of umts (MIPLIB) came out 2.84 above the optimum of 29,129,565 (1e-7 relative). Now the limit is 5e-9. umts then gets the optimum, in a third of the iterations.
- The `LinearSolver` could report an LP with a finite optimum UNBOUNDED, when its feasible set is unbounded in a direction along which the objective does not change – two variables whose columns cancel each other, say. Between refactorisations of the basis the reduced costs are updated with each iteration, and in the primal iterations the reduced cost of such a direction could drift to -3e-7, rather than 0. Then nothing bounded the step. Now the basis is refactorised, and the reduced costs recomputed, before an LP is concluded UNBOUNDED.
- Presolve could report a feasible model INFEASIBLE. A variable whose lower and upper limits were equal at `options.feasibility` was fixed at the midpoint of its range, also when the range was within the absolute part of that tolerance (5e-9) only, not small relative to the variable's values – 2.9e-10 wide at 4.4e-5, say. Constraints not yet applied could limit the variable further, and then the midpoint broke them. Now a variable is fixed within the tolerance only if its range is small relative to its limits, or all of it is zero at the tolerance.
- The primal (tableau) `LinearSolver`, used with `options.linear().primal()`, could report a feasible LP INFEASIBLE. After a very small pivot the phase-1 objective, the sum of the artificial variables, can be dominated by rounding errors, and phase 1 then ended with a negative sum or with no row to pivot on – neither of which can happen in exact arithmetic. Now that is FAILED. With this solver, umts (MIPLIB, relaxed) and WOOD1P, PEROLD, PILOT-JA and PILOTNOV (Netlib) were INFEASIBLE.

#### org.ojalgo.structure

- `Access2D.rows(int...)` and `columns(int...)` threw a `NullPointerException` – with an `Array2D`, or a matrix of an `ArrayAnyD` (`matrices()`), say. So did `select(int[], int[])` when the rows or the columns were null, which is to select all of them. The `long` variants worked.

### Removed

#### org.ojalgo.optimisation

- `ExpressionsBasedModel.addSpecialOrderedSet(...)` (both variants) and the presolver behind them. They never enforced the SOS ordering – the presolver bailed out whenever any set member was fixed, and presolvers are not run at branch-and-bound nodes – so special ordered sets were never actually supported. To limit how many binary variables are "ON", add the corresponding constraint (an expression summing the variables) instead.

## [58.0.0] – 2026-11-11

### Added

#### org.ojalgo

- `OjAlgoUtils.getNativeLibrary()`: the native BLAS library that ojAlgo uses, if any.

#### org.ojalgo.array

- `OffHeapArray.Factory.newMapped(File, long)`: a memory mapped file as an off-heap array. The file is created if it does not exist, and grown if it holds fewer elements. Close the array to unmap the file.

#### org.ojalgo.matrix

- Optional native BLAS and LAPACK, through Java's Foreign Function & Memory API. When the JVM grants ojAlgo native access (`--enable-native-access=ojalgo` on the module path, `--enable-native-access=ALL-UNNAMED` on the class path) and a working library is found, large enough matrix multiplications, matrix-vector products, triangular solves and vector operations call it. ojAlgo looks for Accelerate on macOS; OpenBLAS, FlexiBLAS, MKL, BLIS or the reference BLAS on Linux; OpenBLAS or MKL on Windows. The system property `ojalgo.native.library` names the library file(s) to use instead, or switches native code off with `none`. Every operation still has a pure Java implementation, and without native access no native code is used. See the README.
- The dense `double` decompositions call the native LAPACK routines, for large enough matrices: `LU` (`dgetrf2`, `dgetrs`), `Cholesky` (`dpotrf`, `dpotrs`), `QR` (`dgeqrf`, `dorgqr`, `dtrtrs`), `Tridiagonal` (`dsytrd`, `dorgtr`), `Hessenberg` (`dgehrd`, `dorghr`), `Bidiagonal` (`dgebrd`, `dorgbr`), `SingularValue` (`dgesdd`), and `Eigenvalue` – Hermitian (`dsyevd`) and general (`dgeev`) matrices, and the generalised problem (`dtrsm`, `dtrmm`, `dpotrf` and `dsyevd`). Routines the library does not have use the Java implementation. The other number types, the `Raw*` implementations and the sparse decompositions are pure Java. For example, with Accelerate the eigenvalue decomposition of a 1000x1000 symmetric matrix is about 10x faster than in pure Java.

### Changed

ojAlgo now requires Java 22 or later. The Foreign Function & Memory API, used for the optional native BLAS and for off-heap arrays, is final from Java 22. ojAlgo no longer requires the `jdk.unsupported` module.

#### org.ojalgo.array

- `OffHeapArray` is backed by a `MemorySegment` (the Foreign Function & Memory API) rather than `sun.misc.Unsafe`. Allocated memory is zero initialised – previously it was uninitialised until `reset()` – and released by the garbage collector. It is `AutoCloseable`: closing a memory mapped array unmaps the file, and accessing a closed array throws `IllegalStateException`.

#### org.ojalgo.matrix

- `Eigenvalue.R064` for general (non-Hermitian) matrices: with a native library, `computeValuesOnly(..)` may give the eigenvalues in a different order than `decompose(..)`.
- `Eigenvalue.R064` for Hermitian matrices, and `Eigenvalue.R064.make(..)` without the hermitian flag, return the dense implementations also at sizes where they call the native library – from 91 columns. Below that, and without a native library, `RawEigenvalue` is used up to 8192 columns, as before.
- `LU.R064` and `QR.R064` return the dense implementations also at sizes where they call the native library.
- `Eigenvalue.R064.makeGeneralised(..)`: the reduction to a standard eigenvalue problem, and the recovery of the eigenvectors, call the native `dtrsm` and `dtrmm` when available.
- Matrix products where an operand is the transpose of an `R064Store` – `transpose()` or `conjugate()` – call the native BLAS for large enough products, as products of the stores themselves do.

### Removed

#### org.ojalgo.array

- `BufferArray` and its subclasses `BufferR032`, `BufferR064`, `BufferZ008`, `BufferZ016`, `BufferZ032` and `BufferZ064`. Use `OffHeapArray` instead, and `OffHeapArray.Factory.newMapped(File, long)` for memory mapped files.

#### org.ojalgo.type

- `NativeMemory`. `OffHeapArray` uses the Foreign Function & Memory API directly.

## [57.7.0] – 2026-11-11

### Added

#### org.ojalgo.optimisation

- `ExpressionsBasedModel.newRealVariable(String)`, `newIntegerVariable(String)` and `newBinaryVariable(String)`: the same as `newVariable(String)`, `newVariable(String).integer()` and `newVariable(String).binary()`. And `newConstraint(String)`, the same as `newExpression(String)`. They are named as in the Optimisation Service client's `OptModel`, so a model reads the same in both.
- `ExpressionsBasedModel.getObjective()`: the expression named "OBJECTIVE", created with weight 1 if there is none – a way to write the objective function in one place, `model.getObjective().set(x, 3).set(y, 5)`. It complements the weights on variables and expressions, which work as before and add to it. Not to be confused with `objective()`, which still generates the complete objective function from all the weights.
- `Optimisation.Result` implements `AccessScalar<Double>` for the objective function's value – `doubleValue()`, `get()`, `intValue()` and so on – alongside `Access1D<BigDecimal>` for the variables' values, `doubleValue(i)` and `get(i)`. And `isOptimal()` and `isFeasible()`, the same as `getState().isOptimal()` and `getState().isFeasible()`.
- `Variable.doubleValue()`, `floatValue()`, `longValue()`, `intValue()`, `shortValue()` and `booleanValue()`: the value, 0 (or `false`) when there is none, rounded half to even to whole numbers, and `true` above 0.5.

#### org.ojalgo.type

- `CalendarDate.Resolution`, implemented by `CalendarDateUnit` and `CalendarDateDuration`: `truncate(long)`, the start of the epoch-aligned interval that contains an epoch millisecond value, `addTo(long, long)`, a number of lengths added, and `between(long, long)`, the number of complete lengths. `count(long, long)`, the number of interval boundaries crossed, moved here from `CalendarDateUnit`. And `Resolution.of(TemporalUnit)` – the matching `CalendarDateUnit` for a `ChronoUnit` or `IsoFields.QUARTER_YEARS`, otherwise intervals of the unit's duration – and `Resolution.of(Duration)`.
- `CalendarDateDuration.valueOf(Duration)` and `toDuration()`: conversion from and to a `java.time.Duration`. `valueOf(..)` uses the longest unit, from `DAY` down to `MICROS`, in which the duration is a whole number, otherwise `NANOS`.
- `CalendarDate` supports `ChronoField.MICRO_OF_SECOND`, and `query(TemporalQueries.precision())` gives `ChronoUnit.MILLIS` – it was `null`.

### Changed

#### org.ojalgo.matrix

- `Cholesky.R064`: the inverse, `getInverse(..)`, of a matrix of order up to 75 is calculated by inverting the factor in place and multiplying it by its transpose, as LAPACK `?potri` does, rather than by solving for each column of the identity matrix. It is single-threaded, and 1.5 times faster for order 16. Larger matrices are inverted as before, with the columns solved for in parallel. Results can differ in the last digits.
- `SingularValue.R064`: `getSolution(..)` with a single right-hand side, when it and the preallocated solution are `R064Store` columns and the inverse has not been calculated, works directly on the arrays of the factors – no intermediate matrices are created. So does `ftran(..)` with an `R064Store`. It is the same minimum norm solution, but results can differ in the last digits.

#### org.ojalgo.optimisation

- `ExpressionsBasedModel.submit(Sense)` writes the solution into the variables when the solve is done, as `minimise()` and `maximise()` do, and its result carries the objective function's value as the model has it. A solve that ended without a result – aborted on the Optimisation Service, say – completes the `Future` with a `FAILED` result, instead of failing it with a `NullPointerException`.
- `ExpressionsBasedModel`: presolve prints a warning to standard error, at most once per model, when it fixes a variable whose range is within the feasibility tolerance, but not when multiplied by the variable's largest constraint or objective coefficient – e.g. max 2e20 x + z subject to 1e20 x + z <= 2, x in [0, 3e-20] and z in [0, 1], where x is fixed at 1e-20 and 3 is reported, while the optimum is 4. Such a model is badly scaled. The result is unchanged. (Issue [#709](https://github.com/optimatika/ojAlgo/issues/709))
- `NodeKey`: `MIN_OBJECTIVE` and `MAX_OBJECTIVE` break ties in the objective function value by depth, the smallest first, before displacement. Ties are common, as both children of a node have its objective function value. Ordered by displacement only, the nodes of some deep branches always came first, and with a single worker, `parallelism(1)`, the search could continue until the time limit, never reaching the nodes that would have ended it.

### Fixed

#### org.ojalgo.optimisation

- `ExpressionsBasedModel`: presolve could fix an integer variable at a value that is an integer only within the feasibility precision, such as 5e-12, and the subsequent rounding of its bounds gave [1, 0] – a feasible model was reported `INFEASIBLE`. Such a variable is now fixed at the integer value. Integer values and derived integer bounds were also rounded to the feasibility precision, 12 significant digits, so integers of 1e12 and above could move – e.g. max x subject to x <= 123456789012600 gave 123456789013000, and min x subject to x >= 123456789012345 gave 123456789012000. They are now rounded without losing digits. (Issue [#710](https://github.com/optimatika/ojAlgo/issues/710))
- `ExpressionsBasedModel`: integer variable values beyond the range of `long`, about 9.2e18, were never considered integers – `validate(..)` returned false, and the integer solver discarded such solutions, so e.g. max x with integer x in [0, 1e19] was reported `INFEASIBLE`. Integrality is now checked without that limit.
- `ExpressionsBasedModel`: the limits of a constraint with only integer variables, apart from fixed ones, were rounded exactly to multiples of the integer step. A limit equal to a multiple only within the feasibility precision could be rounded to the wrong side, and a feasible model, or branch-and-bound node, was reported infeasible – e.g. 0.0625 y - 0.625 a - 1.25 b - 2.5 c = 0 with binary a, b, c and y fixed at 60.0000000001. In the issue's model the node with the optimum was pruned, and a worse solution reported `OPTIMAL`, depending on the names of the constraints. Such a limit is now rounded to the nearest multiple. (Issue [#712](https://github.com/optimatika/ojAlgo/issues/712))
- `ExpressionsBasedModel.parse(..)` with `FileFormat.LP`: the reader skipped what it did not recognise, and so could read a different model, or never return. A token it did not expect in an expression – `3*x`, `x / 2`, a variable on the right-hand side – made it loop for ever. `=<` lost the constraint, a constant in the objective function was dropped, a bound before a constraint's expression was always a lower bound (`20 >= x + y` became `x + y >= 20`), a variable named twice in an expression kept only its last coefficient, a section heading that is not LP format (`Integers`) became a variable, and text that is not LP at all was read as an empty model. Reading is now strict: anything that is not LP format is an `IllegalArgumentException` with the line number and what was expected. `=<` and `=>` are read as `<=` and `>=`, and a constant in the objective function is the objective constant, which the LP writer now writes too.
- `IntegerSolver`: an integer solution with an objective value that overflows a double threw a `NumberFormatException` – e.g. max 1e200 x with x - 1e200 y <= 1e200 and integer y in [0, 3], where the value is 4e400. The result is now `OPTIMAL` with an infinite value, the same as for a continuous model. (Issue [#711](https://github.com/optimatika/ojAlgo/issues/711))
- `IntegerSolver`: integer variable bounds outside the `int` range were truncated to their low 32 bits in the branch-and-bound node bounds, and a different model was solved – e.g. min x with integer x in [3e9, 4e9] was reported `INFEASIBLE`. Strong branching restricted integer variables without bounds to the `int` range, which gave wrong `OPTIMAL` and `INFEASIBLE` results, and branching on a value outside the `int` range made no progress and ended with a `StackOverflowError`. Such bounds are now enforced on the variable only, and a model that needs branching on a value outside the `int` range ends `FAILED`, or `FEASIBLE` if a solution was found. (Issue [#708](https://github.com/optimatika/ojAlgo/issues/708))
- `IntegerSolver`: Gomory mixed-integer cuts could cut off feasible solutions, and small, well-scaled models were reported `INFEASIBLE`, or `OPTIMAL` at a worse value. With the dense tableau, a cut was converted back to the model's variables only for variables with a finite range, so the bound of e.g. an integer x in [-5, inf) was left out of the cut, and only for non-zero bounds, so a variable at an upper bound of 0 kept the wrong sign. A tableau row with a free non-basic variable gave an invalid cut, and with the revised simplex a `NumberFormatException`. Now every model variable is converted, and such rows give no cut.
- `IntegerSolver` with the primal simplex, `options.linear().primal()`: Gomory mixed-integer cuts could cut off feasible solutions, and small, well-scaled models were reported `INFEASIBLE`, or `OPTIMAL` when they are unbounded. A variable that can be negative is split in two non-negative parts, x = x+ - x-, and with both parts non-basic the cut terms c+ x+ + c- x- were converted to (c+ - c-) x, which is not the same cut. Such tableau rows now give no cut.
- `IntegerSolver` with the primal simplex, `options.linear().primal()`: reduced cost fixing could cut off the optimum, and a worse solution was reported `OPTIMAL`, varying from run to run. Bounds are tightened one at a time, and the primal simplex is rebuilt after each change, so the reduced costs of the following variables were read from a solver that was not solved. Those now count as 0, and no further bounds are tightened at that node.
- `IntegerSolver`: a worker that found the queue of nodes empty stopped, even while other workers were still processing nodes and could add more. In a narrow tree the search could be left to a single worker, and with variables without bounds, outside the objective function, the nodes that would have ended the search were never processed – the search continued until the time limit. Idle workers now wait while any worker is processing a node.
- `IntegerSolver`: with an `IntegerStrategy` whose node priorities did not include `NodeKey.MIN_OBJECTIVE` or `NodeKey.MAX_OBJECTIVE`, e.g. `withPriorityDefinitions(NodeKey.BREADTH_FIRST_SEARCH)`, the search threw `NullPointerException` once there was an integer solution. Optimality within the gap tolerance is proven against the best bound of the open nodes, and that requires a worker that orders the nodes by objective value. Without one the search now continues until all nodes are processed or pruned.
- `IntegerSolver`: every model with an unbounded LP relaxation was reported `INFEASIBLE`, even max x with integer x >= 0 – the unbounded root node was treated as an infeasible node. Such a model is either infeasible or unbounded. The result is now `UNBOUNDED`, with an integer solution, if there is one, otherwise `INFEASIBLE`. When the LP solution is not an integer solution, a copy of the model without objective function is solved to find one, and if that can not be determined the result is `FAILED`. (Issue [#714](https://github.com/optimatika/ojAlgo/issues/714))
- `IntegerSolver`: since v57.0.0, start values set with `Variable.setValue(..)` were ignored, also when they were a feasible integer solution, and the search started without an incumbent – e.g. MIPLIB p0548, given its optimal solution as start, found no integer solution in 60 s. A start that is a feasible integer solution, with a finite objective function value, is again the first incumbent.
- `LinearSolver`: the dual simplex never returned when a ratio of its ratio test overflowed – e.g. min 1e306 x subject to 1e-4 x >= 1 and x >= 0, where the solution is x = 1e4 and the value 1e310. Neither did it when the ratios were not a number, and interrupting the thread had no effect. Ratios that overflow are now considered last, and the example is `OPTIMAL` at x = 1e4 with an infinite value. When no candidate has a ratio that is a number, as when the dense tableau is left with reduced costs that are not a number, the result is `FAILED`. (Issue [#707](https://github.com/optimatika/ojAlgo/issues/707))
- `LinearSolver`: a bound flip of the entering variable, in the primal simplex, could take a basic variable outside its bounds when its element was too small to limit the step but not over the entering variable's range. The dual simplex then restored feasibility, the primal simplex flipped again, and so on – the revised simplex never returned, and the dense tableau reported `OPTIMAL` with a solution outside the bounds. Primal iterations now follow dual iterations at most 10 times, after which the result is `FEASIBLE`, and also with the dense tableau the solution is checked against the bounds before it is reported `OPTIMAL`.
- `LinearSolver`: with coefficients and bounds near the limits of `double`, products overflow, and the simplex iterations could go round in a cycle of a few bases, with values that are infinite or not a number. The iterations were counted, but with the default iteration limit, `Integer.MAX_VALUE`, a solve took about 15 minutes. Now the dual and primal iterations end with state `FAILED` when more than 100 of them return to a state – the basis and the bounds of the non-basic variables – among the 32 most recent ones, the dual iterations only after they have perturbed the costs.
- `LinearSolver`: since v57.4.0, the dual simplex could report a feasible LP `INFEASIBLE` when the variables that could enter had row elements much smaller than that of a variable that could not – e.g. min x subject to x - k y = 0, y - k z = 0 and z >= 1000, with x, y and z free, for k >= 1e5. The leaving row had the element 1 for x, the only variable that could enter, and -k<sup>2</sup> for a slack at its bound, and relative to that x was too small to pivot on. Elements are now judged relative to the largest element among the variables that can enter, and the example is `OPTIMAL` at x = 1000 k<sup>2</sup>. Elements below the absolute pivot tolerance, considered only when no other variable can enter, are still judged relative to the whole row. (Issue [#713](https://github.com/optimatika/ojAlgo/issues/713))
- `LinearSolver`: the primal simplex reported `UNBOUNDED` when the only rows that bound the step had elements below its absolute pivot tolerance, 5e-7 – e.g. min x subject to -2^-21 x <= 0 with x free, where the solution is x = 0. When no other row bounds the step, such a row now does, provided the step is zero within the ratio test tolerance, and the element is at least 1e-11 and not negligible relative to the largest element of the column. The example is now `OPTIMAL`. Through `ExpressionsBasedModel`, with its presolve and row scaling, this needed rows with coefficients some 11 orders of magnitude apart. (Issue [#715](https://github.com/optimatika/ojAlgo/issues/715))
- `LinearSolver`: when all elements of the entering column were small, the primal simplex ignored the rows with elements below its absolute pivot tolerance, 5e-7, even when the step the other rows allowed took their basic variables far past their bounds. The dual simplex restored feasibility at the same basis, the primal simplex repeated the step, and so on – the issue's LP, 17 variables and 379 rows, ended `APPROXIMATE` at the iteration limit, 0.7 above the optimum. Such a row now bounds the step when the step would take its basic variable past its bound by more than the feasibility tolerance, provided its element is at least 1e-11 and 1e-8 relative to the largest element of the column. The issue's LP is now `OPTIMAL` in 14 iterations. (Issue [#716](https://github.com/optimatika/ojAlgo/issues/716))
- `LinearSolver`: a bounded, badly scaled LP could be reported `UNBOUNDED`, and in a MIP such a node LP aborted the search – the result was `FEASIBLE`, or `UNBOUNDED`. When every row that bounds the step of the primal simplex had an element below the absolute pivot tolerance, and no other row bounded it, the step was taken to be unbounded. Such a row now bounds the step also then, with the same conditions as above, unless that step would take a row with an even smaller element past its bound.

#### org.ojalgo.type

- `CalendarDateUnit.NANOS` and `MICROS`, shorter than a millisecond, had a length of 0 milliseconds: adding them to a `CalendarDate` changed nothing, `until(..)` and `adjustInto(..)` with them threw `ArithmeticException`, and a `CalendarDateDuration` in either unit – as returned by `Stopwatch.stop()` and `restart()` – had `toDurationInMillis()` 0, so `Optimisation.Options.abort(stopwatch.stop())` set a time limit of 0. They are now added in nanoseconds, rounded down to whole milliseconds, `adjustInto(..)` leaves the instant unchanged, and durations in these units have their length in milliseconds.
- `CalendarDateUnit.adjustInto(..)` with a `java.time` temporal: `QUARTER` gave the wrong date – January and February became the end of February, March to May the end of May, and so on – and threw for December. `DECADE`, `CENTURY` and `MILLENIUM` were wrong for negative years. A `LocalDate` threw for `SECOND` and longer, and an `Instant` for `MINUTE` and longer. Now `QUARTER` gives the last day of the quarter, the periods are found by floor division, a `LocalDate` is adjusted by its date only, and an `Instant` as a `CalendarDate` is – to the middle of the epoch-aligned interval, also for `SECOND`, which set the milliseconds to 0.
- `CalendarDate.until(end, unit)` with a `CalendarDateUnit` counted the interval boundaries crossed, not complete units – 11:30 to 13:29 was 2 `HOUR`s, where `ChronoUnit.HOURS` gives 1 – and `CalendarDateUnit.between(..)` with `CalendarDate` arguments threw for `WEEK` and longer. Both now count complete units of the unit's fixed length. `count(..)` still counts boundaries.
- `CalendarDateDuration`: `subtractFrom(..)` subtracted the average length in milliseconds, while `addTo(..)` adds in the duration's unit – 2026-01-31T00:00 plus 1 `MONTH` minus 1 `MONTH` was 2026-01-28T13:30:54 – and threw for a `LocalDate`. It now does the opposite of `addTo(..)`. `get(unit)` truncated a fractional measure, which `addTo(..)` rounds, and returned 0 for any other unit. It now rounds, and other units throw `UnsupportedTemporalTypeException`. `adjustInto(..)` returned any temporal but a `CalendarDate` unchanged, and threw `ArithmeticException` for a duration shorter than a millisecond. Now an `Instant` is adjusted as a `CalendarDate` is, other temporals throw `UnsupportedTemporalTypeException`, and a duration shorter than a millisecond leaves the instant unchanged.
- `CalendarDateUnit.MILLENIUM`: its length in nanoseconds overflowed `long` – `toDurationInNanos()` was negative, `YEAR.convert(1, MILLENIUM)` gave -169, and a `CalendarDateDuration` of 1 millennium compared as shorter than 1 year. `toDurationInNanos()` now saturates at `Long.MAX_VALUE`, about 292 years, and conversions and comparisons do not overflow.

## [57.6.2] – 2026-10-31

### Added

#### org.ojalgo.optimisation

- `GenericSolver.countTime(CalendarDateUnit)` – the time spent in the latest, or ongoing, call to `solve(..)`.

### Changed

#### org.ojalgo.matrix

- The `QR` decompositions compute `getQ()` once per decomposition, and return the same instance on later calls. Previously it was recomputed on every call.
- The symmetric `Eigenvalue.R064` decompositions diagonalise a 2×2 block that splits off the tridiagonal matrix in closed form, rather than iterating on it, and compute the plane rotations without scaling when nothing can overflow or underflow. The results can differ in the last digits.

#### org.ojalgo.optimisation

- `GenericSolver.countIterations()` is public. The iterations count and the time refer to the latest, or ongoing, call to `solve(..)`, and are reset when it starts. `solve(Optimisation.Result)` is final and calls `doSolve(Optimisation.Result)`, which subclasses implement instead. `resetIterationsCount()` is removed.
- `ConvexSolver` with the ADMM algorithm returns state `INVALID`, without iterating, when the first factorisation of the KKT system does not have the inertia of a convex problem: n positive and m negative eigenvalues, which means P + σI + A<sup>T</sup>WA is not positive definite. Previously it iterated, and could report a stationary point of a non-convex problem as `OPTIMAL` – e.g. minimising -x<sup>2</sup> - y<sup>2</sup> + 0.1x + 0.1y subject to x + y <= 1.5 and 0 <= x, y <= 1 gave `OPTIMAL` 0.005 at (0.05, 0.05), while the minimum is about -1.1. Not every non-convex problem is detected: negative curvature that the constraints compensate for is not.

### Fixed

#### org.ojalgo.matrix

- `SparseStore`, and its `Builder`, throw `IllegalArgumentException` when the number of rows times the number of columns exceeds `Integer.MAX_VALUE`. Previously the element positions overflowed and the matrix was corrupt – e.g. `SparseLU` threw `ArrayIndexOutOfBoundsException` for a 46341x46341 tridiagonal matrix.

#### org.ojalgo.optimisation

- `IntegerSolver`: the implied bound cuts could throw `NullPointerException` when a non-binary variable in the constraint had only a lower or only an upper limit. Such variables are now skipped.

## [57.6.1] – 2026-10-28

### Added

#### org.ojalgo.matrix

- `BasicMatrix.getEigenvalues()` – the eigenvalues, in descending order, as `ComplexNumber`s. Uses the matrix' cached eigenvalue decomposition if there is one, otherwise calculates the eigenvalues only (no eigenvectors). Only defined for square matrices.
- `BasicMatrix.getSingularValues()` – the singular values, in descending order. The singular value decomposition is cached, and reused by for instance `getRank()` and `getCondition()`.
- `Provider2D.Eigenvalues` and `Provider2D.SingularValues`, implemented by `BasicMatrix` and by the `Eigenvalue` and `SingularValue` decompositions.
- `SparseQDLDL.countPositive()` – the number of positive entries in D, and so (Sylvester's law of inertia) the number of positive eigenvalues of the factorised matrix. A quasi-definite matrix [[H, A<sup>T</sup>], [A, -G]], with H n×n and G positive definite, has exactly n.

#### org.ojalgo.scalar

- `Scalar.Factory.epsilon()` – the relative precision of a number type: 2<sup>-52</sup> by default, as for `double`, and 2<sup>-104</sup> for `Quadruple`.

### Changed

#### org.ojalgo.matrix

- `BasicMatrix.getRank()` uses the matrix' cached decomposition if that reveals the rank, otherwise it calculates (and caches) a singular value decomposition. Previously it used `QR` for tall matrices and `LU` (or `LDL`, `Cholesky`) for square ones, and the rank was wrong for about 5–9% of random rank deficient matrices.
- The rank and solvability thresholds of the decompositions – `getRank()`, `isFullRank()` and `isSolvable()` – scale with the precision of the number type, `Scalar.Factory.epsilon()`. For `R128` that is 2<sup>-104</sup>; previously all types used 2<sup>-52</sup>, as for `double`. The other types are unchanged. E.g. `LU.R128` of the 14×14 Hilbert matrix reported it singular, and `MatrixR128.invert()` fell back to the singular value decomposition with a residual H<sup>-1</sup>·H - I of order 1. Now `LU` is used, and the residual is of order 1E-12.
- `SparseQDLDL.isSolvable()` is true if the factorisation completed and all |D[i]| are larger than `getRankThreshold()`, the same test as `isFullRank()`. Previously it also required all D[i] to be positive – a positive definite matrix – and was false for the quasi-definite (indefinite) matrices it is designed to solve.

#### org.ojalgo.structure

- `Factory2D.TwoStep.rows(double[][])` and `columns(double[][])` are no longer deprecated.

#### org.ojalgo.tensor

- `conjugate()` of `AnyTensor`, `MatrixTensor` and `VectorTensor` conjugates the elements, and reverses the order of the indices: the conjugate transpose of a matrix, the conjugate of each element of a vector. Previously the elements were not conjugated. `VectorTensor.conjugate()` returns a new tensor; previously it returned itself.

### Fixed

#### org.ojalgo.function

- `first(double)` and `second(double)` of `ComplexFunction.Binary`, `QuaternionFunction.Binary`, `RationalFunction.Binary`, `QuadrupleFunction.Binary` and `BigFunction.Binary` passed the argument on as a `Double`, and the resulting function threw `ClassCastException` when invoked. E.g. `MatrixC128.onAll(ComplexMath.MULTIPLY, 2.0)`, `MatrixQ128.onAll(RationalMath.MULTIPLY, 2.0)`, and `multiply(double)` of complex, quaternion and rational tensors.

#### org.ojalgo.matrix

- `BasicMatrix.calculateFrobeniusNorm(..)` returned `norm()`, which for matrices that are not vectors is the Frobenius norm divided by the square root of min(m, n). E.g. 3.87 rather than 5.48 for [[1, -2], [3, 4]].
- `Cholesky` (dense and `RawCholesky`): when the decomposition stopped at a non-positive pivot, `getRank()` and `countSignificant(..)` also counted the diagonal elements after it, which had not been factorised.

#### org.ojalgo.optimisation

- `ConvexSolver` with the ADMM algorithm (`AlternatingDirectionSolver`) ignored a failed initial factorisation of the KKT system, and iterated with it. It now returns state `FAILED`. Failures when the factorisation is updated during the iterations were already handled.

#### org.ojalgo.tensor

- The tensor factories calculated with `double` values: `TensorFactory1D.sum(..)`, `TensorFactory2D.kronecker(..)`, `product(..)` and `power2(..)`, and `TensorFactoryAnyD.blocks(..)`, `product(..)`, `power(..)` and `sum(..)`. Complex and quaternion elements lost all but their real parts, and rational and quad precision values were rounded to `double`. So did `AnyTensor.conjugate()`. This also applied to the tensor factories of the matrix factories, e.g. `MatrixC128.FACTORY.tensor2D().kronecker(A, B)`. Elements are now multiplied in the number type of the factory, in the order of the arguments.

## [57.6.0] – 2026-10-26

### Added

#### org.ojalgo.concurrent

- `ProcessingService.newDivider(IntSupplier)` and `ParallelismSupplier.newDivider()` (e.g. `Parallelism.CORES.newDivider()`) create a `DivideAndConquer.Divider` with the given parallelism, fixed for the lifetime of the divider.

#### org.ojalgo.function

- `CombinatorialFunctions.Logarithmic` – the natural logarithms of the counts, also where the counts do not fit in a `long`.

#### org.ojalgo.matrix

- `MatrixDecomposition.Ordered.getOrder()`: the order of a decomposition's values – the diagonal of D or S – and of the corresponding columns of its other factors, as delivered by the algorithm. What it is measured on is defined by each kind of decomposition: by absolute value for `RankRevealing` decompositions (`LU`, `Cholesky`, `LDL`, `QR`, `SingularValue`), by modulus for `Eigenvalue`. Replaces `isOrdered()`.

#### org.ojalgo.type

- `SortOrder` – `ASCENDING`, `DESCENDING` or `UNSORTED`.

### Changed

#### org.ojalgo.concurrent

- `DivideAndConquer`, and its `Divider`, divide a range into as many parts as there are workers, of almost equal size, unless the threshold stops it. The number of workers is the parallelism, but at most the number of indices. Previously the range was halved recursively, with half the workers for each half, so there could be fewer parts than workers – 4 parts with 6 workers, 8 with 12.

#### org.ojalgo.data

- `DataProcessors.covariances(Factory2D, SingularValue, ..)` accepts a decomposition in any order. Previously it threw `ProgrammingError` unless the singular values were ordered.

#### org.ojalgo.function

- `CombinatorialFunctions`: `partitions(..)`, `permutations(..)`, `subsets(..)` and `variations(..)` throw `ArithmeticException` when the count does not fit in a `long`. Previously they returned `Long.MAX_VALUE` or 0. Where there is no way to form the subsets, tuples or partitions – `k < 0` or `k > n`, or subset sizes that are negative or do not sum to `n` – the count is 0. Previously that threw `IllegalArgumentException`, or for `partitions(..)` gave a non-zero count.

#### org.ojalgo.matrix

- The dense `QR`, `Bidiagonal`, `Hessenberg` and `Tridiagonal` decompositions: a Householder reflection is generated whenever the part of the column (or row) after its first element is not exactly 0. Previously there was none when that part was negligible compared to the first element (relative size below about 3E-8), and those elements were dropped.
- The same decompositions: when the first element is 0, the element after the reflection is -norm, as when it is positive (for example `R(k,k)` of `QR`). Previously it was +norm. `RawQR` already did this.
- `Cholesky.R064` returns the dense implementation also for matrices with up to 32 columns. `RawCholesky` is used only for an empty template (to be grown with `appendColumn`) and for matrices too large for a single array.
- Dense `double` matrix multiplication is faster: new kernels, using fused multiply-add when the hardware has it, cache blocking for large matrices, and multi-threading decided by the amount of work rather than by fixed sizes. Results can differ from earlier versions in the last digits.
- Multi-threading of the other matrix multiplications – `float` (`R032Store`), the generic number types (`GenericStore`), and products where an operand is not a physical store – is also decided by the amount of work. Previously it required both dimensions of the product to be larger than 32 (8 when neither operand was a physical store).
- The dense `LU`, `Cholesky` and `QR` decompositions, for all number types, and `Tridiagonal` are reimplemented on new LAPACK-style kernels. They are multi-threaded according to the amount of work rather than the number of columns. Results, in particular solutions (`getSolution(..)`, `solve(..)`) and inverses (`getInverse(..)`, `invert(..)`), can differ from earlier versions in the last digits. So can the factors of `QR.Q128` and `QR.R128`, which had their Householder coefficients rounded to `double`.
- The dense `Bidiagonal`, `Hessenberg`, Hermitian (symmetric) `Eigenvalue` and `SingularValue` decompositions, for all number types, are also reimplemented on the new kernels. So are the iterations that diagonalise the tridiagonal matrix in `RawEigenvalue` (symmetric matrices) and the bidiagonal matrix in `RawSingularValue`. Results can differ from earlier versions in the last digits, and eigenvectors and singular vectors can have the opposite signs.
- `LU.R064` returns the dense implementation for matrices with more than 60 columns. Previously that required more than 512 columns, and `RawLU` was used up to that. `RawLU` is still used up to 60 columns, and for matrices too large for a single array.
- `Eigenvalue.getEigenvalues()`, and `getEigenvalues(double[], Optional)`, always give the eigenvalues in descending order, as defined by `Eigenvalue.DESCENDING_NORM`, whatever the order of D and V. `getEigenpair(int)` gives the eigenpair of the eigenvalue at that index, and `getEigenpairs()` is in the same order. Previously the eigenvalues, and `getEigenpair(int)`, followed the columns of D and V, which are in no particular order for general (non-Hermitian) matrices.
- The Hermitian (symmetric) `Eigenvalue` decompositions – from `make(.., true)` and `makeSpectral(..)` for all number types, and the generalised ones – no longer sort D and V. `getOrder()` is `UNSORTED`; previously `isOrdered()` was true, with the eigenvalues in descending order of their absolute values. As an `Eigenvalue.Spectral` (singular value) decomposition the same goes for S, U and V; `getSingularValues()` is still in descending order. Code that takes the leading columns of V as the eigenvectors of the largest eigenvalues should use `getEigenpairs()`, or pick the columns by the diagonal of D.
- `Eigenvalue.R064.make(.., false)`, for general (non-Hermitian) matrices, returns the dense implementation, for any size that fits in a single array. Previously `RawEigenvalue` was used up to 8192 columns. `make(..)`, without the flag, still returns `RawEigenvalue` up to 8192 columns. The eigenvectors are normalised as by LAPACK's `dgeev`: unit 2-norm, with the largest component real. The eigenvalues are still in no particular order, but in a different one than before. A non-square matrix throws `ProgrammingError`; `RawEigenvalue` decomposed its leading square block.
- `SingularValue.R064` returns the dense implementation for any size that fits in a single array. Previously `RawSingularValue` was used up to 1024 columns, unless full size was requested. Results can differ in the last digits, and corresponding columns of U and V can have the opposite signs.
- `Eigenvalue.R064.makeGeneralised(..)`: the reduction to a standard eigenvalue problem, and the recovery of the eigenvectors, use blocked and multi-threaded triangular solves and products. It is 1.05–1.3x faster.
- Matrix products where an operand is the transpose of an `R064Store`, `R032Store` or `GenericStore` – `transpose()`, or `conjugate()` of a real matrix – use the same kernels as products of the stores themselves. They are many times faster than before, and the results can differ in the last digits.

#### org.ojalgo.optimisation

- `Optimisation.Options.solution` no longer rounds the variable values of a result from `ExpressionsBasedModel` by default; they are the solver's values. Previously they were rounded to 14 decimals, and a tiny value of a variable with very large coefficients could be rounded enough to violate constraints – by up to 494 in the LP relaxation of MIPLIB neos-3421095-cinca, with coefficients of -1E17. Set a precision or scale on `options.solution` to get rounded values.
- The `LinearSolver` dual simplex uses a bound flipping ratio test: variables with finite ranges that would limit the dual step switch to their other bound rather than enter the basis, so a single iteration can pass several of them. This cuts the number of iterations, in particular on models with many bounded variables – by about 10% on the Netlib models, and 3–4x on some of the Issue [#700](https://github.com/optimatika/ojAlgo/issues/700) recordings.
- `LinearSolver`: before a solve ends `OPTIMAL`, the values of the basic variables are recomputed if primal iterations or bound switches have updated them since they were last computed. If they then violate their bounds, the iterations continue. The incrementally updated values could drift, and the returned point violate constraints beyond the feasibility tolerance.

#### org.ojalgo.structure

- `Access1D.equals(Access1D, Access1D, NumberContext)` compares all components of complex and quaternion elements, by the norm of each element difference relative to the largest element norm. Previously only the real parts (`doubleValue`) were compared. This applies to everything that delegates to it: `Access2D.equals(..)`, `MatrixStore.equals(..)`, `BasicMatrix.equals(..)` and `BasicMatrix.isHermitian()`, and the decompositions' static `equals(..)` checks. E.g. a `MatrixC128` [[i]] was equal to [[2i]], and [[1, i], [i, 1]] was Hermitian.

### Deprecated

#### org.ojalgo.concurrent

- `DivideAndConquer.Divider.parallelism(IntSupplier)` – a divider's parallelism is set when it is created, with `ProcessingService.newDivider(IntSupplier)` or `ParallelismSupplier.newDivider()`. Calling it no longer changes anything.
- `ProcessingService.newDivider()` – use `newDivider(IntSupplier)`. It still gives `Parallelism.THREADS`.
- `ParallelismSupplier.newDivider(int)` – use `newDivider()` and then `Divider.threshold(int)`.

#### org.ojalgo.matrix

- `MatrixDecomposition.Ordered.isOrdered()` – use `getOrder()`.
- `Eigenvalue.sort(double[], ExchangeColumns)` – no longer used internally. `getEigenpairs()` gives the eigenvalues and eigenvectors in descending order.
- `HouseholderReference.isZero()` – whether there is a reflector is known when it is generated; record it, together with its beta, then.

### Fixed

#### org.ojalgo.function

- `CombinatorialFunctions` counts are exact. They were computed from `double` factorials, and could be off once those were not exact, e.g. `subsets(55, 24)` was 1 too high.
- `GammaFunction.Logarithmic.gamma(int)` returned `Infinity` for arguments greater than 171, e.g. for 200 rather than `857.93`.

#### org.ojalgo.matrix

- `QR.R064` for tall or square matrices with more than 64 columns (`RawQR`): a column that was 0 on and below the diagonal, from the start or after the previous reflections, ended the decomposition. The columns after it were not factorised, `getQ()` and `getR()` were wrong, and solving gave NaN. Such a column now gets no reflector, and the decomposition continues.
- Quaternion (`H256`) matrix multiplication formed the element products in the wrong order, b·a rather than a·b, and quaternion multiplication does not commute. This affected `multiply(..)` and `fillByMultiplying(..)` of `GenericStore.H256` in most cases, the product of two transposed matrices (computed as (B·A)<sup>T</sup>), and `SparseStore.multiply(N)` (s·a rather than a·s).
- The quaternion (`H256`) decompositions – `LU`, `Cholesky`, `LDL`, `QR`, `Hessenberg`, `Bidiagonal`, `SingularValue`, `Tridiagonal` and the Hermitian `Eigenvalue` – gave wrong results for matrices with general quaternion elements. Products and divisions of elements in the elimination updates, the Householder reflections and the triangular solves had their factors in the wrong order, so `Tridiagonal.getQ()` and the eigenvectors were wrong too. `SingularValue.H256` computed the singular values from the real parts of a bidiagonal matrix that had not been made real. `PhysicalStore.substituteForwards(..)` and `substituteBackwards(..)` of `GenericStore.H256` divided by the diagonal from the right.
- `MatrixStore.isHermitian()` of quaternion matrices compared only the real parts of the elements, so e.g. [[1, j], [j, 1]] was Hermitian, and `Cholesky.H256.checkAndDecompose(..)` accepted it.
- `LU` of complex (`C128`) and quaternion (`H256`) matrices chose pivots by the real parts of the elements only, and a pivot with a zero real part was taken to be zero and replaced by 0. E.g. `LU.C128` of i·[[1, 2], [3, 4]] gave a `U` with zeros on the diagonal. Pivots are now chosen by norm. `LU` and `QR` also counted the rank (`getRank()`, `isFullRank()`, `isSolvable()`) from the real parts of the diagonal of U or R only – that matrix had rank 0.
- `LU` and `LDL` of `C128`, `H256`, `Q128` and `R128` matrices: when the decomposition had exchanged rows, solving for a single right-hand side column – `getSolution(..)`, `solve(..)`, `ftran(PhysicalStore)` and `btran(PhysicalStore)` – permuted it as `double` values. The moved elements lost their imaginary (or i, j, k) parts, and rational and quad precision values were rounded to `double`.
- `LU.updateColumn(..)` of `C128`, `H256`, `Q128` and `R128` matrices calculated with `double` values: only the real parts of complex and quaternion elements were used, and rational and quad precision values were rounded.
- `LDL` of complex (`C128`) and quaternion (`H256`) matrices: when the decomposition pivoted, the element between the two exchanged rows/columns was not conjugated, and the factors were wrong if that element was not real. `getInverse()` and `invert(..)` threw `ClassCastException` for all number types other than `double`.
- `SingularValue.getCovariance()` of complex and quaternion matrices used the transpose rather than the conjugate transpose of V: V·S<sup>-2</sup>·V<sup>T</sup> rather than V·S<sup>-2</sup>·V<sup>H</sup>. Likewise `Hessenberg.reconstruct()` gave Q·H·Q<sup>T</sup> rather than Q·H·Q<sup>H</sup>.
- `Eigenvalue.getEigenvectors()` of complex (`C128`) Hermitian matrices, and of the generalised `C128` problem, returned only the real parts of the eigenvectors. `getEigenpair(int)` was correct.
- `MatrixStore.multiplyBoth(Access1D)` (x<sup>H</sup>·A·x) of complex and quaternion matrices that are not a `GenericStore` themselves – transposed, sliced and other logical views – conjugated x twice and gave x<sup>T</sup>·A·x. E.g. -1 rather than 1 for x = [i] and A = [1].
- `doubleValue(..)` of a complex or quaternion matrix from `onAll(UnaryFunction)` applied the function to the real part only. That matrix is also what the default `add(N)`, `subtract(N)`, `multiply(N)`, `divide(N)` and `negate()` return. E.g. `GenericStore.C128` [[1 + 2i]] `.multiply(ComplexNumber.I).doubleValue(0, 0)` was 0.0 rather than -2.0. `get(..)` was correct.
- `RawEigenvalue`, which `Eigenvalue.R064.make(.., false)` returned up to 8192 columns, never returned from decomposing a 0 matrix with 3 or more rows.

#### org.ojalgo.optimisation

- `LinearSolver`: a warm re-solve, after tightening variable ranges with `updateRange(..)`, could return `INFEASIBLE` for a feasible problem, with a certificate that had negative multipliers for inequalities. The dual simplex ratio test discarded small pivot elements of variables without a finite range, such as slack variables, even when only those could remove the infeasibility. `INFEASIBLE` is now concluded only when the infeasibility can not be removed even by moving every candidate across its whole range, so the certificate holds within the variable bounds. (Issue [#704](https://github.com/optimatika/ojAlgo/issues/704))
- `LinearSolver`: a warm re-solve could end `FAILED`: a pivot whose element differed when computed from the pivot row and from the entering column was made anyway, and the basis became singular. The basis is now refactorised and the iteration repeated. (Issue [#704](https://github.com/optimatika/ojAlgo/issues/704))
- `LinearSolver`: an infeasible problem could be reported `OPTIMAL`, with constraints violated, in warm re-solves as well as when solving from scratch. A basic variable's violation was judged against the largest basic value, and taken as rounding error when that was large – a violation of 1.0 next to values around 1E9. The violation is now recomputed from the original problem data and judged against the size of the terms it is computed from. (Issue [#704](https://github.com/optimatika/ojAlgo/issues/704))

#### org.ojalgo.random

- `Binomial.getProbability(int)` returned wrong values when the binomial coefficient exceeded `Long.MAX_VALUE` – for the most likely outcomes that is from 67 trials. E.g. `new Binomial(100, 0.5).getProbability(50)` gave `7.3E-12` rather than `0.0796`. Values outside `[0, count]` now give 0 rather than throwing an exception. Found and fixed by ChipLab (@vera-rubin). (PR [#703](https://github.com/optimatika/ojAlgo/pull/703))
- `Poisson.getProbability(int)` overflowed for large values, e.g. `new Poisson(150).getProbability(150)` gave `Infinity` rather than `0.0326`, and `new Poisson(200).getProbability(200)` gave `NaN`. Negative values now give 0 rather than throwing an exception.
- `Geometric.getProbability(int)` returned non-zero values outside its support 1, 2, 3, …, e.g. `new Geometric(0.5).getProbability(0)` gave 1.0. Values less than 1 now give 0.

## [57.5.0] – 2026-10-16

### Added

#### org.ojalgo.optimisation

- An `INFEASIBLE` result from `ExpressionsBasedModel` may have an infeasibility certificate (a Farkas ray) as its dual values, together with that certificate's reduced gradient. This works with `LinearSolver`, and with the 3rd party solver integrations that provide one. The dual values are non-negative where a constraint's lower limit is used and non-positive where its upper limit is, whether the model was minimised or maximised. See `Optimisation.Result.getDualSolution()`. Without a certificate there are neither dual values nor a reduced gradient. (Discussion [#702](https://github.com/optimatika/ojAlgo/discussions/702))
- For solver integrations: `ExpressionsBasedModel.Integration.toModelDuals(...)` converts the multipliers of ojAlgo's own solvers to the model's dual values, and `toInfeasibilityCertificate(...)` verifies a certificate and adds its reduced gradient.

#### org.ojalgo.optimisation.linear

- When the dual simplex concludes `INFEASIBLE`, `getDualMultiplier(int)` and `getReducedGradient(int)` – and the result's `getDualSolution()` and `getReducedGradient()` – are an infeasibility certificate, the dual ray. The multipliers `y` are non-negative for the inequalities, and `g = A'y` is such that the minimum of `g'x` within the variable bounds is greater than `b'y`. `g_j` is positive if the proof uses the lower bound of `x_j`, negative if it uses the upper bound, and 0 if it uses neither. Without a certificate (crossing bounds, or the primal tableau solver) they are `NaN`, and the result has neither. Previously they were the values at the basis where the solver stopped. (Discussion [#702](https://github.com/optimatika/ojAlgo/discussions/702))

### Changed

#### org.ojalgo.optimisation

- The dual values of a result from `ExpressionsBasedModel` are shadow prices: the rate of change of the optimal objective function value per unit increase of a constraint's active limit, in the model's optimisation sense. When minimising they are non-negative at a lower limit and non-positive at an upper limit; when maximising, the reverse. With the reduced gradient `d` they satisfy `∇f(x) - Σ y ∇g(x) = d`. Previously they were the non-negative multipliers of the minimisation form of the problem, so constraints at an upper limit, and maximisations, now give the opposite sign. The reduced gradient is unchanged, and so are solvers used directly (built with their builders).
- `ExpressionsBasedModel.Integration.computeReducedCostFromMultipliers(...)` and `expandFreeToFull(...)` expect the model's dual values, see `toModelDuals(...)`.

### Fixed

#### org.ojalgo.matrix.decomposition

- `LU.R064` (up to 512 columns): `getInverse(PhysicalStore)` and `invert(Access2D, PhysicalStore)` returned a wrong inverse when the decomposition pivoted and the preallocated store was not all zeros, e.g. when reused. This also affected `InverterTask.R064.make(dim, false)` from dim 6.
- `SingularValue` and symmetric/Hermitian `Eigenvalue`: `getInverse(PhysicalStore)` no longer caches the caller's preallocated store as the decomposition's inverse. Later `getInverse(..)` and `getSolution(..)` calls used whatever had since been written to that store.

#### org.ojalgo.matrix.store

- Multiplying an m-by-0 matrix by a 0-by-n matrix (an empty inner dimension) threw `ArithmeticException` (division by zero) in most cases. The product is now an m-by-n matrix of zeros, from `multiply(MatrixStore)` as well as `fillByMultiplying(..)`, for `R064Store`, `R032Store`, `GenericStore` and `RawStore`.

#### org.ojalgo.optimisation.convex

- The active set solvers' initial LP (finding a feasible start) is solved as the primal problem with the revised simplex solver. The dense tableau dual simplex previously used could cycle on degenerate problems and run until the time limit.
- Active set step length: a constraint is regarded as being at its boundary only if its slack is also negligible compared to the constraint's size. With very long steps, constraints far from their boundary could be added to the active set, and the solver ended up cycling to its iteration limit, returning `FEASIBLE` rather than `OPTIMAL`.
- An `INFEASIBLE`, `UNBOUNDED` or failed result from the convex solvers had dual values and a reduced gradient – whatever the iterations left. They now come only with a (possibly approximate) solution.

#### org.ojalgo.optimisation.linear

- A warm re-solve, after relaxing variable ranges with `updateRange(..)`, could return `INFEASIBLE` for a feasible problem. The dual simplex ratio test discarded a small pivot element even when it was the only candidate and the variable's range made it significant. (Issue [#699](https://github.com/optimatika/ojAlgo/issues/699))
- A warm re-solve, after fixing or tightening variable ranges with `updateRange(..)`, could run until the time or iteration limit, or need many times more iterations than solving from scratch. Cold solves of problems with many fixed variables were slow too. The dual simplex ratio test let fixed variables enter the basis. They can not move, so each such pivot was degenerate, and the iterations could cycle. Fixed variables are no longer entering candidates. With all reduced costs but one zero (a single-variable objective), a warm re-solve could still cycle. If the dual iterations stall, of a warm start or in phase 1 of a cold solve, the costs are now perturbed until they are done, and a cost is shifted rather than letting the dual step go backwards. This also affects MIP node solves, where branching fixes variables. (Issue [#700](https://github.com/optimatika/ojAlgo/issues/700))
- `LinearSolver` built with `newBuilder(...)` without variable bounds (solved by the primal tableau solver): the dual multipliers were in the solver's internal row order, with inequalities that have a negative right-hand side after the others. They are now in the order the constraints were added.

## [57.4.0] – 2026-10-08

### Added

#### org.ojalgo.array

- `DensityTrackingArray` has `supplyTo(DensityTrackingArray)`, `axpy(double, double[])`, `dot(double[])`, `tighten(double)`, `reindex()`, `invalidateIndex()` and `setNonzeroCount(int)`, for code that works directly with the values and the index of nonzeros.

#### org.ojalgo.data.domain.finance

- `FinanceUtils` conversions between the expected values and covariances of returns and of growth rates (logarithmic returns), assuming log-normal growth factors: `toExpectedReturnsFromGrowthRates`, `toCovariancesFromGrowthRates`, `toExpectedGrowthRatesFromReturns` and `toGrowthRateCovariancesFromReturns`.

#### org.ojalgo.data.domain.finance.portfolio

- `BlackLittermanModel.Mode`: `RETURNS` (as before, the default), `FULL` (He & Litterman, posterior covariances) and `MARKET` (Meucci, conditional covariances). Each mode has a default confidence (tau).
- `BlackLittermanModel.addViewWithConfidenceLevel(...)`: Idzorek's percentage confidence.
- Static factory methods, `of(...)` (and `SimpleAsset.ofWeight`, `SimplePortfolio.ofWeights`), replacing the public constructors.

#### org.ojalgo.matrix.decomposition

- `SparseLU.ftranColumn(R064CSC, int, DensityTrackingArray)` and `btranUnit(int, DensityTrackingArray)`: sparse solves for a column of a sparse matrix and for a unit vector. They keep partial results that a following `updateColumn(int, R064CSC, int)` reuses.
- `MatrixDecomposition.Resizable`, implemented by `Cholesky`: updates the decomposition of a symmetric/Hermitian matrix when a row/column is appended (`appendColumn`) or removed (`removeColumn`), in O(n²) rather than recalculating it.

#### org.ojalgo.matrix.store

- `R064CSC.of(...)` and `R064CSR.of(...)` convert any matrix to compressed sparse form by the cheapest route, optionally keeping only the elements whose position a `Structure2D.IntRowColPredicate` accepts.
- `R064CSR.premultiply(DensityTrackingArray, DensityTrackingArray)`: a sparse vector times the matrix, visiting only the rows where the vector is nonzero.
- `R064CSC.supplyTo(int, DensityTrackingArray)` and `R064CSR.supplyTo(int, DensityTrackingArray)` copy one column or row into a `DensityTrackingArray`.

#### org.ojalgo.optimisation

- Degenerate coefficient detection in presolving. A new `DEGENERATE` analyser scans expression coefficients for near-zero values and filters them from presolver logic, preventing false infeasibility from floating-point noise. Controlled by `Options.degeneracy`. (Discussion [#691](https://github.com/optimatika/ojAlgo/discussions/691))
- `Options.getConfiguredGapTolerance()`: the MIP gap, but only when it is configured to something other than the default. 3rd party solver integrations pass it on to their solvers.
- For solver integrations: `ExpressionsBasedModel.Integration.getObjectiveConstant(ExpressionsBasedModel)`, `expandFreeToFull(...)` with the solver's `Optimisation.Sense`, and `ConstraintsMetaData` support for signed (two-sided) row multipliers, rows built from unadjusted parameters, and `withLimits(int, double, double)`.

#### org.ojalgo.structure

- `Structure2D.IntRowColPredicate`, a predicate on (row, column) positions.

### Changed

#### org.ojalgo.array

- `DensityTrackingArray.countNonzeros()` and `density()` count the listed positions, which may include values that have become zero (set to zero, or cancelled when adding), until the next `reset()`, `reindex()` or `tighten(double)`. Previously setting a value to zero made the next call rescan, so the count was exact.
- Element-wise operations on primitive arrays (and the dense matrix stores built on them) are faster for contiguous ranges. The internal kernels take a step parameter, and a step that is only known at runtime stops the JIT compiler from unrolling and vectorising the loop – they now have a separate loop for step 1. Results are unchanged.
- `ArrayR064.axpy` into another `ArrayR064` (incl. `R064Store`) runs the primitive array kernel rather than adding element by element through the interface, and element-wise `MAX`/`MIN` (e.g. `MAX.second(0.0)`) have primitive kernels like `ADD`, `DIVIDE`, `MULTIPLY` and `SUBTRACT`. Results are unchanged.

#### org.ojalgo.data.domain.finance

- `FinanceUtils.calculateValueAtRisk(...)` uses a geometric Brownian motion (log-normal), not a normal distribution.

#### org.ojalgo.data.domain.finance.portfolio

- Value at Risk uses the same geometric Brownian motion model as `forecast()` and `getLossProbability()`, not a normal distribution.
- `MarkowitzModel` target return is solved as one QP (minimum variance with return at least the target), and the target variance search no longer depends on the initial risk aversion. Targets outside the attainable range give the minimum variance or maximum return portfolio.
- The risk aversion, and the Black-Litterman confidence, must be positive (`IllegalArgumentException`, previously silently changed). `calibrate(...)` returns `boolean`, and leaves the risk aversion unchanged if the implied one is not positive.
- The new `PortfolioOptimiser` is now the return type of `optimiser()` (was the nested `OptimisedPortfolio.Optimiser`, which could not be named outside the package).
- `MarkowitzModel.addConstraint` and `PortfolioMixer.add*Constraint` return `void`, and a constraint on the same set of indices replaces the previous one.
- An unbounded optimisation gives zero weights, as other failures do.
- `CharacteristicLine` is reimplemented – an instance is the line of one asset against the market, created with `assumingCAPM(...)`, `of(...)` or `estimate(...)`. The previous, unfinished, API is removed.

#### org.ojalgo.function.aggregator

- `MAXIMUM`, `MINIMUM`, `LARGEST` and `SMALLEST` give 0 when nothing was aggregated, for all number types. Previously `MAXIMUM` gave negative infinity (`BigDecimal`: -9223372036854775808). `MINIMUM` and `SMALLEST` gave 0 also when the actual result was infinite – now that infinity is returned. Other results are unchanged.

#### org.ojalgo.matrix.decomposition

- `SparseLU` is rewritten. Simplex bases are factorised with a triangular (singleton) pass followed by Markowitz pivoting, the sparse solves are hyper-sparse when the right hand side and the result are sparse enough, and Forrest-Tomlin updates reuse the partial results of the preceding solves.
- `MinimumDegree` computes the same ordering as before, by a counting sort on the degrees, in linear instead of quadratic time.
- `MatrixDecomposition.Updatable.updateColumn(...)` is an optional operation – a default method that returns false.
- The non-symmetric eigenvalue decomposition (`RawEigenvalue`) and `RawQR.getQ()` work row by row instead of down the columns of their row-major arrays, so the inner loops are contiguous and vectorised. Results are unchanged.
- `RawSingularValue` (the default SVD up to 1024 columns) computes its Householder column/row norms by scaling with the largest element (as `RawQR` does) rather than by repeated `hypot` – almost 2x faster for tall, skinny matrices. Results change in the last bits.
- The single-column backward triangular solves used by `ftran`/`btran` (dense LU, Cholesky, LDL and QR) are faster: a column sweep for upper triangular bodies, and for the transposed case each dot product is summed from the far end, so that consecutive rows no longer wait for each other. Per backward solve from about the same speed (n = 10) to 2x (transposed) or 4x (upper) at n = 100. Results change in the last bits.
- The dense decompositions no longer need their in-place store to implement `DecompositionStore` (removed). Each one declares the in-place operations it needs as functional interfaces, implemented by the matrix operations (static methods) rather than by the stores. Same kernels in the same order – results are unchanged.

#### org.ojalgo.matrix.store

- `R064Store.aggregateAll` computes `LARGEST`, `MAXIMUM`, `MINIMUM`, `NORM1`, `NORM2`, `SUM` and `SUM2` directly on the array, without a function call per element. Results are unchanged.

#### org.ojalgo.matrix.task.iterative

- `ConjugateGradientSolver`, `MINRESSolver`, `JacobiSolver`, `GaussSeidelSolver` and `ParallelGaussSeidelSolver` compute residual norms as a sum of squares rather than by repeated `hypot`. Per solve up to 1.8x faster (CG, MINRES), with the same number of iterations on the test problems.
- `QMRSolver` computes its transposed product (A<sup>T</sup>q) from the nonzeros of each (sparse) row rather than by scanning every element – on a sparse 2500x2500 system a solve went from about 0.9s to 7ms. Results are unchanged.

#### org.ojalgo.optimisation

- `ExpressionsBasedModel.newExpression` (and `addExpression`) now throws an `IllegalArgumentException` if the model already contains an expression with that name. Previously the new expression silently replaced the first – a constraint was lost without notice. `addExpression()` generates a name that does not clash with existing ones.
- `Expression` now allocates the quadratic coefficient map lazily — only when quadratic terms are actually added. Models with only linear expressions use less memory.
- The dual values and the reduced gradient of a `Result` follow one documented convention, whatever the solver: multipliers of the minimisation form Lagrangian (non-negative for inequalities), and reduced costs at the variables' bounds, in model units and relative to the (presolve tightened) bounds.
- Model parameters are scaled by the adjustment exponent using `BigDecimal.scaleByPowerOfTen` instead of `movePointLeft`/`movePointRight`, so no digits are expanded when the scale becomes negative. `ModelEntity.adjust(BigDecimal)`, `reverseAdjustment(BigDecimal)`, `getLowerLimit(boolean, BigDecimal)`, `getUpperLimit(boolean, BigDecimal)` and `Expression.get(..., boolean)` may therefore return numbers with a negative scale (the values are the same).

#### org.ojalgo.optimisation.convex

- The active set solver is faster and more robust. The direct variant maintains a Cholesky decomposition of the Schur complement (updated, not recalculated, as constraints are included/excluded), linearly dependent constraints no longer make it cycle, and there is an iteration limit.
- Default solver choice: the direct active set solver unless `Options.sparse` is `TRUE`, the null space variant for more problems (when there are no more than 64 variables per equality constraint), and ADMM when m + n ≥ 826 (was 750).
- The iterative active set solver's default accuracy is `NumberContext.of(16, 12)` (was `of(10, 16)`, with which the iterative solutions were practically never used). The precision and scale are used differently – see `ConvexSolver.Configuration.iterative(NumberContext)`.
- ADMM: at most 10 000 iterations (was 20 000), extended to twice that while predicted to converge, with convergence accuracy `NumberContext.of(9, 8)`.

#### org.ojalgo.optimisation.linear

- The revised (sparse) dual simplex is considerably faster, using the new `SparseLU`, and is used much more often. Unless `Options.sparse` says otherwise, the dual simplex (MIP node solves, or when asked for) uses it when m·n is at least 150 000, n/m at least 5, or m·n at least 40 000 with n/m at least 3, and the dense tableau otherwise (m constraints, n variables including slacks). Previously the revised simplex was only used for very large problems, or ones with at least 11 times as many variables as constraints.

#### org.ojalgo.type.context

- `NumberContext.isLessThan(BigDecimal, BigDecimal)` and `isMoreThan(BigDecimal, BigDecimal)` now use full `BigDecimal` tolerance comparison instead of converting to `double`. Added corresponding `double` overloads.
- `NumberContext.isDifferent(BigDecimal, BigDecimal)` added: tolerance-aware comparison that uses the larger absolute value of the two as the reference, as the `double` version does.
- The `BigDecimal` versions of `NumberContext.isSmall`, `isDifferent`, `isLessThan` and `isMoreThan` now use the same relative tolerance as the `double` versions, `|value| < |reference| · relative error`, so with the default rounding mode the two agree. Previously they checked whether rounding to the context changed the reference, which depended on where the reference was between two rounding steps, and also applied the scale to non-zero references. Comparisons with a reference that is zero (to the context's scale) are still decided by rounding.
- `NumberContext.isZero(BigDecimal)` rounds to the scale only, using the context's rounding mode. It no longer rounds to the precision first, which could make a number slightly larger than half a unit in the last decimal count as zero.
- `NumberContext.enforce(BigDecimal)` and `toBigDecimal(double)` no longer strip trailing zeros, and only round to the scale when the number has more decimals than the scale allows. Trailing zeros are neither added nor removed, as the class documentation describes (for example, 3.0 stays 3.0 rather than becoming 3). `enforce(double)` returns the same values as before, faster.
- Minor performance: `NumberContext` caches its `MathContext.getPrecision()` value and uses multiplication instead of division in the `double` version of `isSmall`.

### Deprecated

#### org.ojalgo.data.domain.finance.portfolio

- The public constructors of `BlackLittermanModel`, `EfficientFrontier`, `FixedReturnsPortfolio`, `FixedWeightsPortfolio`, `MarketEquilibrium`, `MarkowitzModel`, `PortfolioContext`, `PortfolioMixer`, `PortfolioSimulator`, `SimpleAsset` and `SimplePortfolio`. Use the static factory methods.

#### org.ojalgo.matrix.decomposition

- `SparseLU.getMaxPivotMagnitude()`, `getFactorMaxPivotMagnitude()` and `getFactorMinPivotMagnitude()` are no longer used internally. `getMinPivotMagnitude()` remains.

#### org.ojalgo.optimisation

- `ExpressionsBasedModel.Integration.expandFreeToFull(...)` without an `Optimisation.Sense` (assumes the solver minimises), and `computeReducedCostFromMultipliers(ExpressionsBasedModel, int, Result)` (ignores quadratic objective terms).

### Fixed

#### org.ojalgo.array

- `SparseArray`, when accessed through a wrapping `Array1D` (or other stepped access): `indexOfLargest()` returned the position among the stored nonzeros rather than the index, and visiting/aggregating included elements already removed or cleared by `reset()`.

#### org.ojalgo.data.domain.finance.portfolio

- `getAssetVolatilities()` of the equilibrium models (including Markowitz and Black-Litterman) returned the correlations.
- Black-Litterman views and confidence, and Markowitz constraints, added after a calculation were ignored.
- `EfficientFrontier` gave wrong weights after `setShortingAllowed(true)`.
- `MarkowitzModel` target return/variance could miss the target, silently, when the risk aversion was not 1.
- `PortfolioMixer` applied asset and component constraints to the wrong variables.
- `BlackLittermanModel` without views threw an exception, `NormalisedPortfolio` could have a negative volatility, and the `SimplePortfolio` simulator's covariances were slightly off.

#### org.ojalgo.function.special

- `MissingMath.norm(double...)` (the varargs version) ignored negative values, returning a too small max-abs norm – 0 if the first value was 0 and the others negative.

#### org.ojalgo.matrix

- `MatrixR064` and `MatrixR032`: `solve(...)` and `invert()` of a singular matrix, up to 5x5, returned NaN, Infinity or huge (finite) values. They now fall back to the SVD, giving "one possible solution" and the "best possible inverse" as documented.

#### org.ojalgo.matrix.decomposition

- `SparseQDLDL.getSolution(...)` for a 1x1 matrix solved only the first of several right hand sides.
- The R064 Hermitian eigenvalue decomposition (`SimultaneousTridiagonal`) reallocated its diagonal arrays when the matrix size was unchanged, and kept arrays of the wrong length when it changed – re-using an instance on a matrix of a different size could fail.

#### org.ojalgo.matrix.store

- In a region from `regionByTransposing()`, `fillRow(...)` (with a value or a supplier) filled a diagonal of the underlying matrix, and `fillDiagonal(...)` with a supplier filled a row, instead of the transposed column and diagonal.
- `RawStore.transformLeft(Householder, int)` and `transformRight(Householder, int)` left the first column/row untransformed.
- `R032Store.substituteForwards(boolean, boolean, double[])` and `substituteBackwards(boolean, boolean, double[])` ignored `conjugated` – they solved with the body as stored, not transposed. The `R064Store` versions were correct.

#### org.ojalgo.matrix.task

- The closed-form R064 `InverterTask` and `SolverTask` implementations, used for matrices up to 5x5, never threw `RecoverableCondition` – a singular matrix gave NaN, Infinity or huge values. Now they check the determinant (of the matrix scaled to max-abs 1). The solvers also returned NaN for a zero right hand side.

#### org.ojalgo.matrix.task.iterative

- `MINRESSolver` threw a `ClassCastException` when the (preallocated) solution was not an `R064Store`.

#### org.ojalgo.optimisation

- Presolver infeasibility checks (`REDUNDANT_CONSTRAINT`) now use tolerance-aware `isMoreThan`/`isLessThan` instead of raw `compareTo`, consistent with the model's feasibility context. (Discussion [#691](https://github.com/optimatika/ojAlgo/discussions/691))
- `SpecialOrderedSet` loop always read `mySequence[1]` instead of `mySequence[i]` — the loop variable was never used as the array index.
- Integrations with interface-based configurators could not find the registered configurator. Added `ExpressionsBasedModel.getConfigurator(Class)` to look up by declared type. (Issue [#692](https://github.com/optimatika/ojAlgo/issues/692))
- `ModelEntity.toAdjusted(BigDecimal)` and `reverseAdjustment(BigDecimal)` used the adjustment exponent without making sure it had been derived.
- Dual values, reduced gradients and objective function values could be wrong – not unscaled, of the wrong sign, or missing the objective constant – mostly with scaled (adjusted) model parameters, maximisation or presolve fixed variables. The wrong objective function values could make the `IntegerSolver` return non-optimal MIQP solutions.

#### org.ojalgo.optimisation.convex

- `AlternatingDirectionSolver.updateRange(...)` updated the wrong row, and the extended precision (iterative refinement) variant returned wrong dual values. The null space solver computed wrong multipliers and a `NaN` objective function value.
- The direct active set solver could return a non-optimal solution as optimal, and cycle (not terminate) when active constraints became linearly dependent.
- Unbounded problems with a singular [Q] were reported as optimal, with huge solutions, and ADMM reported them as infeasible.
- With a singular [Q] the solutions, multipliers and reduced gradients had an error proportional to the size of the solution (from the small constant added to the diagonal of [Q]).
- The null space (projection) variant gave meaningless solutions when the projected [Q] was zero apart from rounding errors.
- The active set solver could stop at a non-optimal solution when variables differed much in magnitude.
- Extended precision failed with problems without constraints.

#### org.ojalgo.optimisation.integer

- A node LP that failed (`FAILED`, such as on a singular basis) was treated as infeasible, and its branch pruned. Now the search stops without claiming optimality. Strong branching no longer takes a probe that fails, or stops short of optimality, as proof that the branch direction is infeasible.

#### org.ojalgo.optimisation.linear

- The LP solver could report an optimal solution that violated a constraint (netlib PILOT-JA). If the primal simplex iterations leave basic variables outside their bounds, by more than `Options.feasibility` allows, dual simplex iterations now restore feasibility.
- The primal ratio test no longer pivots on elements that are tiny relative to the rest of the entering column, unless nothing else limits the step. Such pivots could make the basis nearly singular, and the solve wrongly end as unbounded.
- A numerically singular basis in the revised simplex ends the solve as `FAILED`, rather than continuing with meaningless solves.

#### org.ojalgo.random.process

- `GeometricBrownianMotion.convert(double)` reset the current value to 1.0.

#### org.ojalgo.type

- `CalendarDate.valueOf(OffsetDateTime)` and `CalendarDate.valueOf(ZonedDateTime)` retain millisecond precision, matching the `Instant` overload. (Issue [#694](https://github.com/optimatika/ojAlgo/issues/694))
- `CalendarDate.toLocalDateTime(...)`, `toOffsetDateTime(...)` and `toZonedDateTime(...)` turned the milliseconds into nanoseconds (123 ms became 123 ns), and `toLocalTime(...)` returned an arbitrary time (`int` overflow).
- `CalendarDate` and `CalendarDateUnit` truncated instead of rounding down for instants before 1970: `getLong(INSTANT_SECONDS)`, `with(...)` and `adjustInto(Temporal)` (which threw an exception), and `adjustInto(long)`/`filter(...)`, which mapped pre-1970 instants to the next period (day, hour…).
- `CalendarDate.getLong(MILLI_OF_SECOND)` threw although `isSupported(MILLI_OF_SECOND)` returned `true`. `NANO_OF_SECOND` is now supported as well, so `Instant.from(CalendarDate)` and `until(CalendarDate, ChronoUnit)` work. `with(MILLI_OF_SECOND, ...)` and `with(NANO_OF_SECOND, ...)` reject out of range values, as `Instant` does.
- `CalendarDate.plus(long, ChronoUnit)` returned an `Instant` (now a `CalendarDate`), and `plus(long, CalendarDateUnit)` cast the amount to `int`, so `minus(CalendarDateDuration)` of more than about 25 days in milliseconds was wrong. `CalendarDateUnit.addTo(CalendarDate, long)` ignored the amount.
- `CalendarDate.compareTo(...)` could overflow.

#### org.ojalgo.type.context

- `NumberContext.equals(Object)` and `hashCode()` compared object identity. They now compare precision, rounding mode and scale (not the format).
- `NumberContext.isZero(BigDecimal)` treated any number smaller than a tenth of the last decimal as zero, although with the rounding modes `UP`, `CEILING` and `FLOOR` it may round to a non-zero value. With a negative scale, numbers that round to zero (such as 49 with scale -2) were reported as non-zero.

### Removed

#### org.ojalgo.matrix.decomposition

- `DecompositionStore`. It existed only for the dense decompositions, which no longer use it.

#### org.ojalgo.matrix.store

- The `DecompositionStore` methods of `R064Store` and `GenericStore`: `applyCholesky`, `applyLDL`, `applyLU`, `computeInPlaceSchur`, `divideAndCopyColumn`, `exchangeHermitian`, `generateApplyAndCopyHouseholderColumn`, `generateApplyAndCopyHouseholderRow`, `negateColumn`, `rotateRight`, `setToIdentity`, `transformSymmetric` and `tred2`.

## [57.3.1] – 2026-09-21

### Fixed

#### org.ojalgo.optimisation

- `Optimisation.Result.parse(String)` handles empty solution vectors without throwing.

## [57.3.0] – 2026-09-11

### Added

#### org.ojalgo.optimisation

- New cut separators in the `IntegerSolver`: mixed integer rounding (MIR), knapsack cover, clique and implied bounds cuts, in addition to the GMI and flow cover cuts. All are on by default. `IntegerStrategy.CutType` enumerates the cut types.
- Integral-objective pruning: when all objective coefficients are integers the solver computes the GCD lattice step and uses it to widen the incumbent cutoff, pruning nodes that cannot improve by a full lattice unit.
- `ExpressionsBasedModel.findSimilar(Expression)` and `Presolvers.findSimilar(Collection, Expression)`: the similarity test behind `checkSimilarity`, without its side effects. Returns the similar constraint and the factor between the coefficients, or null.

#### org.ojalgo.concurrent

- `InterruptForwarder`: forwards `Thread.interrupt()` of the calling thread as a repeated invocation of a stop action. Useful when the calling thread is blocked inside code that cannot observe Java's interrupt flag on its own. Use it in a try-with-resources block around the blocking call.

### Changed

#### org.ojalgo.optimisation

- `IntegerStrategy.GMICutConfiguration` is replaced by `IntegerStrategy.CutConfiguration`, a single configuration shared by all cut types: the quality filters (efficacy, dynamism, density, count) and the number of separation rounds (`withIterations()`) apply to every separator, while `fractionality`, `violation` and the new `mirRelaxation` flag only affect the GMI and MIR cuts. `withTypes(CutType...)` selects which cut types to use and the order in which they are attempted within a round; with no arguments cut generation is turned off. The default order is implied bounds, clique, knapsack cover, flow cover, MIR, GMI. `IntegerStrategy` has the single accessor `getCutConfiguration()` and `ConfigurableStrategy` the single `withCutConfiguration()`.
- `UpdatableSolver.generateCutCandidates(boolean[], CutConfiguration)` replaces the `GMICutConfiguration` overload.

### Deprecated

#### org.ojalgo.optimisation

- `UpdatableSolver.generateCutCandidates(double, boolean[])`: use `generateCutCandidates(boolean[], CutConfiguration)` instead.

### Fixed

#### org.ojalgo.optimisation

- The presolver rounds bounds it derives for integer variables to the feasibility precision before taking the ceiling or floor. Exact rounding amplified sub-tolerance noise in a constraint (a cut row generated by the `IntegerSolver`, or an objective cutoff) into a wrong fixing, which could cut off the optimal solution.
- GMI/MIR cut coefficients for non-basic variables at their upper bound: the generator now queries the simplex basis state instead of using the sign of the upper bound as a proxy, which was wrong for variables with a positive upper bound at that bound.
- MIR cuts no longer drop tiny coefficients without compensating the right-hand side.
- A cut candidate similar to an existing constraint no longer tightens that constraint in place (the LP solver may have been built from it, and GMI cuts expand its slack variable from its limits); it is added beside it if tighter, or replaces it if it is a cut of the same node.
- Reduced-cost bound tightening no longer overflows when `gap / reducedCost` exceeds the `int` range.

## [57.2.0] – 2026-08-31

### Added

#### org.ojalgo.optimisation

- Flow cover cut separator for models with variable upper bound (VUB) structure. Detects `x <= M*y` constraints paired with flow-conservation equalities and generates tightened cuts that replace big-M capacities with local demands. Runs automatically at the root node before branching begins.
- GMI cut quality filters: efficacy, dynamism, density, and violation thresholds control which Gomory cuts are accepted. Cuts are ranked by efficacy and capped proportionally to problem size. Configurable via `GMICutConfiguration`.

### Changed

#### org.ojalgo.optimisation

- `NodeKey` is now (completely) immutable. The `tightenLower`/`tightenUpper` mutators have been replaced with `withTightenedLower`/`withTightenedUpper` factory methods that return new instances.
- `GMICutConfiguration` now exposes `dynanism` and `efficacy` as `NumberContext` fields, with builder methods `withDynanism()`/`withEfficacy()`. Cut count and density limits scale with problem size via `getMaxCuts(int)` and `getMaxElements(int)`, configurable through `withMaxCuts(floor, divisor, ceiling)` and `withMaxElements(floor, divisor, ceiling)`.

### Fixed

#### org.ojalgo.optimisation

- Fixed integer rounding of constraints whose coefficients share a non-integer GCD. The expression is now marked "integer" only when all coefficients are themselves integers; non-integer GCD cases still tighten bounds but no longer incorrectly flag the expression as integer. (Issue [#682](https://github.com/optimatika/ojAlgo/issues/682))
- Fixed model-solver desync in the B&B solver. Permanent bound tightenings from reduced-cost fixing and root probing now update both the model and the solver via `enforceBounds`, preventing "obviously infeasible value" warnings after solver regeneration.

## [57.1.1] – 2026-08-19

### Added

#### org.ojalgo.optimisation

- Added a general parallelism setting in `Optimisation.Options` and then removed the same thing from the `IntegerStrategy` implementations.

### Changed

#### org.ojalgo.netio

- `BasicJson` parsing is now strict — malformed input throws `IllegalArgumentException`.

#### org.ojalgo.optimisation

- The `IntegerStrategy#getWorkerPriorities` now takes an int parallelism parameter as input.

### Fixed

#### org.ojalgo.netio

- Various `BasicJson` parsing and writing bugs.

#### org.ojalgo.optimisation

- Reworked Devex pricing and the feasibility/ratio-test tolerances in the dual simplex — the default `LinearSolver` path. Models that previously returned an incorrect `OPTIMAL` now solve correctly, and most solve faster.

### Removed

#### org.ojalgo.netio

- `BasicJson.toStringList(String)` and `BasicJson.toStringListMap(String)`.

## [57.1.0] – 2026-07-29

### Added

#### org.ojalgo.netio

- New `BasicJson` — minimal JSON parser and writer with no external dependencies. Supports objects, arrays, strings, numbers, booleans, and null. Convenience methods `toStringList(String)` and `toStringListMap(String)` for common patterns.

#### org.ojalgo.optimisation

- `ExpressionsBasedModel.FileFormat.LP` — CPLEX LP format, supporting linear, quadratic, integer, and binary models. Full reader and writer for the CPLEX LP format, including quadratic objectives (`[ ... ] / 2` syntax), named constraints, bounds, generals/binaries sections, and comment stripping. 
- `ExpressionsBasedModel.FileFormat.MPS` — Now also supports writing MPS files.
- `Optimisation.ModelSubmitter` and `Optimisation.ResultPoller` functional interfaces for asynchronous remote solving.
- `Optimisation.Environment.setRemoteSolver(ModelSubmitter, ResultPoller)` to configure a remote solver.
- `ExpressionsBasedModel.submit(Sense)` — submits a model for solving asynchronously and returns a `Future<Result>`. Uses the environment's `ModelSubmitter` and `ResultPoller`; defaults to solving locally.
- `Optimisation.Environment` gained `parse(File)` and `parse(InputStream, FileFormat)` methods — model parsing now goes through the environment, so parsed models inherit the environment's solver integrations, presolvers, and configurators.
- `IntegerSolver` now performs reduced-cost fixing at every B&B node: after solving the LP relaxation and when an incumbent exists, each non-fixed integer variable's reduced gradient is compared against the incumbent gap to derive tighter bounds — variables whose reduced cost exceeds the gap are fixed, potentially pruning large subtrees.
- `IntegerSolver` gained a rounding heuristic that fires at nodes where no incumbent has been found yet. If all integer variables in the LP solution are within a quarter-unit of an integer value, the rounded candidate is validated against the original model and registered as an incumbent when feasible.

### Changed

- Removed everything related to JMH from this repository. All benchmarks remain, but are now in the ojAlgo-linear-algebra-benchmark repository.

#### org.ojalgo.optimisation

- `ExpressionsBasedModel.parse(File)` and `parse(InputStream, FileFormat)` now delegate to the default environment, so parsed models use its configuration.
- `ExpressionsBasedModel.writeTo(File)` and `writeTo(InMemoryFile)` now auto-detect the output format from the file name ending (previously always wrote EBM). Supported formats: `.ebm`, `.mps`/`.sif`/`.qps`, and `.lp`.
- `ExpressionsBasedModel.FileFormat` now recognises `.qps` as an alias for MPS.

### Removed

- Removed the `org.ojalgo.optimisation.service` package (`OptimisationService`, `ServiceIntegration`, `ServiceSolver`).
- Removed `exports org.ojalgo.optimisation.service` from `module-info.java`.
- Removed `Optimisation.ENVIRONMENT` — the default environment is now internal to `ExpressionsBasedModel`. Use the existing static convenience methods or create a separate `Optimisation.Environment`.
- Removed deprecated `Optimisation.Options.getConfigurator(Class)` and `Options.setConfigurator(Object)` — use the corresponding methods on `ExpressionsBasedModel` or `Optimisation.Environment` instead.

#### org.ojalgo.matrix

- `MatrixStore.isHermitian()` now uses element-magnitude-relative comparison instead of absolute-`ONE`-relative, avoiding false negatives on matrices with large entries.

#### org.ojalgo.optimisation

- Changed the cut generation strategy: dedicated root cut loop runs up to 10 rounds of GMI cut generation before branching begins, with tailing-off detection. Non-root cut generation is deferred until an incumbent exists.
- Reduced-cost fixing and the rounding heuristic now also run at non-root B&B nodes (previously only at the root during the probing phase).

## [57.0.0] – 2026-06-20

### Added

#### org.ojalgo.optimisation

- New ADMM (OSQP-style) QP-solver named `AlternatingDirectionSolver`. The `ConvexSolver.Configuration` now lets you specify either the `ACTIVE_SET` or `ADMM` algorithm. If you don't specify which, simple logic will select for you. The new solver also works with iterative-refinement.
- New `Optimisation.Environment` class that holds solver integrations, presolvers, variable/expression factories, and 3rd-party configurators. Use `Optimisation.newEnvironment()` to create isolated configurations and `Environment.newModel()` as the model factory.
- New `FactorKKT` – a dedicated KKT factorisation helper used by the convex solvers.
- New `RuizScaling` – Ruiz equilibration for KKT/constraint systems in the convex solver pipeline.
- New `Equilibrator` abstract class for matrix equilibration (row and column scaling). Provides utility methods for clamping scaling factors to safe bounds and is used by scaling implementations across the optimisation pipeline.
- `UpdatableSolver` gained `getDualMultiplier(int)` and `getReducedGradient(int)` for querying dual variables and reduced gradients after a solve.
- `Optimisation.Result` now carries an optional reduced gradient via `getReducedGradient()` / `withReducedGradient(Supplier)`.
- `Optimisation.Result` gained `getDualSolution()` returning `Optional<Supplier<Access1D<?>>>` (lazy dual variables), `getDualValues()` returning the dual values matched to their respective constraints, and the corresponding builder methods `withDualSolution(Supplier)` / `withDualValues(ConstraintsMetaData, Supplier)`. These replace the previous `getMultipliers()` / `getMatchedMultipliers()` / `multipliers(...)` API.
- `ExpressionsBasedModel.Simplifier`, `ExpressionAnalyser`, and `VariableAnalyser` are now `public`, enabling custom presolver-like hooks that plug into the standard presolve pipeline.
- New `ExpressionsBasedModel.getVariableValuesValidated()` – the validated/state-resolving counterpart of `getVariableValues()` (see the corresponding behaviour change below).
- New `Optimisation.Integration.prepareSolverCandidate(Result, Model)` – maps an optional kick-starter from model state to solver state, and may return `null`. Integrations whose solver ignores the kick-starter (e.g. the linear/simplex solver) return `null`, letting callers skip candidate extraction and conversion entirely.
- New `LinearSolver.Builder.equalities(double[])` and `inequalities(double[])` overloads — supply the RHS as a `double[]` and get back a `Mutate2D` to fill in the constraint body matrix.
- New `LinearSolver.Builder.lower(int...)` and `upper(int...)` convenience overloads for setting variable bounds from int arrays.
- New `LinearSolver.Configuration.equilibration(int)` — configure the number of Ruiz-style equilibration iterations for the LP solver (default 0; enable only when measured beneficial).
- New `ExpressionsBasedModel.prepare(Optimisation.Sense, Function)` — explicitly specifies the optimisation sense when preparing an `IntermediateSolver`.
- New `Optimisation.Sense.solve(ExpressionsBasedModel, Integration)` overload — solve with a specific integration.
- New `ExpressionsBasedModel.isAnyVariableDeclaredInteger()` — checks whether any variable is declared integer regardless of the model's relaxation flag.
- New `Expression.Factory` and `Variable.Factory` functional interfaces, and corresponding `ExpressionsBasedModel.newExpression(String, Expression.Factory)` / `newVariable(String, Variable.Factory)` overloads enabling custom expression/variable subtypes in combination with `Optimisation.Environment`.
- New `ExpressionsBasedModel.setConfigurator(Object)` static convenience and `getConfigurator(T defaultValue)` instance method — delegates to the model's `Optimisation.Environment`.
- `ConstraintType` gained `isLower()` and `isUpper()` convenience methods that return `true` for any type that implies a lower or upper bound (including `RANGE` and `EQUALITY`).
- `IntegerSolver` gained an explicit root-processing phase that solves the root LP and runs a one-shot strong-branching probe pass over the most fractional candidates — seeding pseudo-costs, accepting integer-feasible probe results as free incumbents, detecting root infeasibility from both-direction-infeasible probes, and applying single-direction probing fixings (permanent root-bound tightening when one branch direction is LP-infeasible).
- `IntegerSolver` now computes a true global dual bound across the deferred frontier, terminating early when the gap to the incumbent closes within tolerance. A `logProgress` override prints incumbent / dual bound / absolute gap / relative gap / tolerance for diagnostics.
- New `IntermediateSolver.update(int globalIndex, double lowerBound, double upperBound)` — primitive bound-update path that doesn't allocate `Variable`/`BigDecimal` and doesn't mutate the model. Suitable for transient probe-style updates.
- `NodeKey` gained primitive bound accessors `getLower(int)` / `getUpper(int)` (returning `double` with `Integer.MIN/MAX_VALUE` sentinels mapped to `±Infinity`) and tightening mutators `tightenLower(int, int)` / `tightenUpper(int, int)` for root-phase probing fixings.
- New `MultiviewSet.PrioritisedView.peek()` — O(1) head accessor on the shared concurrent set of deferred nodes.
- `ModelStrategy.observeBranch(int idx, boolean upper, double observation)` — hook for injecting strong-branching probe observations into pseudo-cost arrays. Default no-op; `DefaultStrategy` overrides to feed its pseudo-cost weight arrays.

#### org.ojalgo.matrix

- Decompositions now expose individual factors via `MatrixDecomposition.Solver.getFactors()` returning `List<InvertibleFactor>`. Each factor supports `ftran`/`btran` operations on both `PhysicalStore` and raw `double[]` arrays.
- New `MatrixDecomposition.Factor` interface extending `InvertibleFactor` with a `get()` method returning the factor as a `MatrixStore`.
- Enhanced `SubstituteBackwards`/`SubstituteForwards` with `double[]`-based overloads, supporting the new ftran/btran machinery.
- `InvertibleFactor` gained static helper methods for composing ftran/btran over a list of factors.
- `SparseArray.firstIndex()` and `lastIndex()` are now `public` (were package-private) and return `int` instead of `long`, with safe `-1` on empty arrays.
- New `SortAll.sort(long[], int[])` overload for co-sorting a long key array with an int permutation array.

#### org.ojalgo.array

- New `DensityTrackingArray` – a primitive 1D array that incrementally tracks its nonzero pattern alongside stored values. Backed by a plain `double[]` with an explicit index list for nonzero positions, enabling efficient traversal of sparse arrays while supporting direct indexed access to all elements.

#### org.ojalgo.scalar

- `RationalNumber.getNumerator()` and `RationalNumber.getDenominator()` are now `public`.

#### org.ojalgo.type

- `NumberContext.common(BigDecimal, BigDecimal)` returns the average of two values if they are within precision, otherwise null.

### Changed

#### org.ojalgo.matrix

- `SparseLU` gained `factor(R064CSC, int[])` for direct CSC-based basis factorisation, and `updateColumn(int, R064CSC, int)` for Forrest-Tomlin updates reading from CSC — avoiding intermediate wrapping.
- `R064CSC` and `R064CSR` gained `axpy(int, double, double[])`, `dot(int, double[])`, `supplyTo(int, double[])`, and `capacity(int)` methods for efficient row/column-level operations on compressed sparse matrices.

#### org.ojalgo.optimisation

- Internal refactoring of variable-bound shifting in the simplex solvers — shifting logic moved from `SimplexSolver` into `SimplexStore` for better separation of concerns.
- Revised simplex (`RevisedStore`) now freezes the constraint matrix to `R064CSC` before solving and uses raw `double[]` working vectors, reducing per-iteration allocations and improving cache locality.
- Cleaned up the `UpdatableSolver` interface – everything is now optional with default implementations that do nothing. All the quirky stuff is moved to `ExpressionsBasedModel.EntityMap`. This also required `ConstraintsMetaData` to be somewhat refactored, and the `Optimisation.ConstraintType` enum gained another instance `RANGE`.
- Deprecated `Constraint.isLowerConstraint()` and `Constraint.isUpperConstraint()` in favour of `Constraint.getConstraintType()`.
- `LinearSolver.Builder` now auto-selects the revised simplex (dual) solver when variable bounds have been modified; tableau (primal) remains the default for unchanged bounds. An explicit `Configuration` override still takes precedence.
- `RevisedStore.updateDualsAndReducedCosts()` rewritten to use raw `double[]` operations instead of logical row/column selections, avoiding intermediate store allocations on every simplex iteration.
- `Optimisation.Environment.addPresolver()`/`removePresolver()` now accept any `Simplifier` — not just `Presolver` — so `VariableAnalyser` and `ExpressionAnalyser` instances can be registered.
- The default presolver set (via `resetPresolvers()`) now includes `LINEAR_OBJECTIVE` and `UNREFERENCED`; execution order among built-in presolvers has been revised.
- `VariableAnalyser.simplify()` return type changed from `boolean` to `void`.
- The presolve pipeline in `ExpressionsBasedModel` now dispatches through the unified `Simplifier` hierarchy, making the scan/simplify phase extensible.
- Simplex solver pivot selection now uses Harris ratio test in both passes for more numerically stable entry and exit pivots. Tuned thresholds for dense versus sparse tableau selection based on problem dimensions to optimise performance.
- `ExpressionsBasedModel.getVariableValues()` is now a cheap value extraction only — it no longer validates the solution or evaluates the objective, and returns `State.UNEXPLORED`. Code that relied on the previous validated state/objective behaviour must call the new `getVariableValuesValidated()` instead. (The `getVariableValues(NumberContext)` overload is unchanged.)
- `IntermediateSolver.solve(...)` now has a cold/warm split: only the first solve (or one after `reset()`) runs presolve and the degenerate-model pre-checks; warm re-solves after bound-only `update(...)` calls skip those scans and, for solvers that ignore the kick-starter (LP/simplex), skip candidate extraction and `toSolverState` conversion as well. Substantially reduces per-solve overhead for `IntegerSolver` and other solvers that iteratively modify a model.
- The `LinearSolver` model integration maps the solver reduced gradient back to model space, reconstructing reduced costs for variables eliminated by presolve so they are available in the returned `Optimisation.Result`.
- `IntegerSolver.markInteger`'s LP cutoff is now always strict-improvement (one ULP), decoupled from the gap tolerance. The previous gap-sized cutoff could excise the true optimum when an early incumbent landed within gap of it (e.g. `P20140819#testOriginalFullModel`). Gap tolerance still drives `isOptimalityProven` (early termination) and per-node `isGoodEnough` (bound-fathoming) — only the LP-cutoff portion is decoupled.
- `IntegerStrategy.DEFAULT` gap tolerance loosened from `NumberContext.of(7, 8)` (relative 1e-6) to `NumberContext.of(5, 7)` (relative 1e-4), to the industry-standard 1e-4.
- `DefaultStrategy.scoreBranch` — pre-reliability, pre-incumbent fallback switched from "closest-to-integer" (`max(distanceDown, distanceUp)`) to the gradient-seeded `productScore`, letting initial pseudo-cost seeds drive branching immediately.

#### org.ojalgo.matrix

- Major internal refactoring of dense decompositions (`DenseCholesky`, `DenseLDL`, `DenseLU`, `DenseQR`, `DenseSingularValue`) and raw decompositions (`RawLU`, `RawQR`, `RawSingularValue`, `RawCholesky`, `RawEigenvalue`) to use the new factor-based infrastructure.
- Reworked `SparseLU` and `SparseQDLDL` for better performance and integration with `InvertibleFactor`.
- `SparseLU` is now `public` and accepts `ColumnsSupplier.Selection` directly via a new `factor(...)` method that applies column-ordering by sparsity/last-index to reduce fill-in.
- `SparseLU` gained `countFactorNonzeros()` and `countEtaNonzeros()` for querying L+U and eta-chain fill-in, used by the adaptive refactorisation heuristic in `SparseDecomposition`.
- New internal `DualSparse` structure for sparse matrix decompositions that maintains both row and column views alongside a diagonal, supporting efficient dual representation of sparse matrices.
- Refined `MatrixStore.norm()` calculation and added a default `normalised()` implementation.
- `LogicalStore` hierarchy: exposed `base` as a direct field reference, eliminating the `base()` accessor call in all logical store subclasses. `ColumnsStore` and `RowsStore` simplified — removed the negative-index-as-zeros indirection and opened for subclassing.
- New `ColumnsSupplier.Selection` and `RowsSupplier.Selection` inner classes that provide sparse-aware `supplyTo` and `sliceColumn`/`sliceRow` implementations, iterating nonzeros directly instead of delegating to the dense path.
- `ColumnsSupplier.selectColumns(int[])` and `RowsSupplier.selectRows(int[])` now pre-size the internal `ArrayList` and avoid a redundant copy.
- The `columns(int...)` and `rows(int...)` contracts no longer accept negative indices as "zero row/column" placeholders.

#### org.ojalgo.optimisation

- Replaced `DecomposedInverse` with two focused implementations: `SparseDecomposition` (backed by `SparseLU`, the new default) and `DenseDecomposition` (dense LU baseline).
- `SparseDecomposition` now uses adaptive refactorisation: a fill-in heuristic triggers re-decomposition when eta-chain nonzeros exceed 1.5× the L+U factor nonzeros, with a dimension-scaled ceiling (`min(300, 3×m)`) as a safety net. Benchmarked across the Netlib LP suite — ~9% median speedup with 50 models improved vs 22 regressed.
- `RevisedStore` now uses `SparseDecomposition` by default; dimension parameter removed from the factory method.
- `UpdatableSolver.getEntityMap()` now returns `Optional<EntityMap>` instead of a bare `EntityMap`. Callers that accessed the entity map directly must now unwrap the `Optional`.
- `ExpressionsBasedModel.isAnyVariableInteger()` now returns `false` when the model is relaxed; use `isAnyVariableDeclaredInteger()` to check the underlying declaration regardless of relaxation.
- `IntermediateSolver.getIntegration()` changed from package-private to `protected`, allowing subclasses outside the package to access the integration.
- `Expression.compensate(...)` now stashes the model's objective adjustment when applied to the (aggregated) objective expression — any solver integration that compensates the objective automatically gets the additive offset (objective constant + presolve-fixed-variable contribution) captured for `toModelState` to apply.
- `SimplexSolver` / `SimplexTableauSolver` now un-scale the reported objective value and reduced costs by the objective adjustment factor in result extraction, mirroring the existing un-scaling of dual multipliers — the LP solver reports value and reduced costs in model space directly.
- `IntegerSolver` no longer holds an internal `MultiaryFunction` reference and no longer re-evaluates the objective per node; it reads the (now correct) model-space `getValue()` from each node result directly. Dead `buildResult()` / `extractSolution()` removed from both `IntegerSolver` and `GomorySolver`.
- `ModelStrategy.initialise(...)` signature simplified to no-arg — pseudo-cost seeds are now derived once at construction from each integer variable's own `Variable.getContributionWeight()` rather than from a per-solve objective-gradient evaluation. **Breaking change** for any third-party `ModelStrategy` subclass.

#### org.ojalgo.algebra

- Renamed `NormedVectorSpace.signum()` to `normalised()`. The old `signum()` method is retained as a deprecated default that delegates to `normalised()`.

#### org.ojalgo.scalar

- The new method `Scalar.normalised()` behaves the way `Scalar.signum()` used to (always return something of unit magnitude) and `Scalar.signum()` has been redefined to mirror `Math.signum`/`BigDecimal.signum` behaviour (returns zero for zero input). All scalar implementations updated accordingly. 

### Fixed

#### org.ojalgo.scalar

- Improved `Quadruple` division accuracy.

#### org.ojalgo.matrix

- Fixed potential infinite loop in `DenseSingularValue` decomposition for certain matrices (GitHub [#661](https://github.com/optimatika/ojAlgo/issues/661)). The problem was with the Householder transformations and related to the `Scalar.normalised()`/`Scalar.signum()` changes.

#### org.ojalgo.optimisation

- Branch-and-bound performance: the `NodeKey` variable sign-change condition was over-broad and fired on routine branching (e.g. every binary `[0,1]→[0,0]` branch), forcing a spurious full solver rebuild at each node instead of a cheap in-place bound update — badly degrading MIP solve times. It now triggers only on an actual column-negation sign change.
- Quadratic models are no longer subjected to in-place bound updates during branch-and-bound (which could yield wrong results); `NodeSolver` forces a solver reset for any model with a quadratic expression.
- Simplex warm-start: after bound-only changes from an optimal basis the solver restarts from the retained basis via dual iterations instead of re-solving cold.
- Fixed objective function value sign: when the solver's internal sense (e.g. always-minimise) differs from the model's optimisation sense, the returned objective value is now correctly negated.
- `LinearSolver.Builder.newSimplexStore` no longer materialises the inequality matrix as a dense `m × n` block — it walks the source rows sparsely (matching `newSimplexTableau`). Avoids `ArrayIndexOutOfBoundsException` / `NegativeArraySizeException` on large LPs where `m · n` overflows a Java `int`.
- The LP solver's reported objective value now includes the model's objective constant and the contribution of any presolve-fixed variables — both were previously silently dropped because the compensated objective only fed its linear part into the simplex's cost row. Affected direct consumers of `Optimisation.Result.getValue()` reached through `IntermediateSolver` / `Integration.toModelState(...)`; `IntegerSolver` and `ExpressionsBasedModel.optimise(...)` were unaffected because they re-evaluate the objective from the solution vector.
- The LP solver's reported objective value and reduced costs are now in model space — the objective's numerical-stability adjustment factor is un-applied at the result boundary (matching the existing dual-multiplier un-scaling). Fixes a latent `value ÷ 10^exponent` bug for any direct reader through `LinearSolver.ModelIntegration` whenever the objective coefficients triggered scaling.

### Deprecated

#### org.ojalgo.algebra

- `NormedVectorSpace.signum()` – use `normalised()` instead (scheduled for removal in v57).

#### org.ojalgo.optimisation

- `ExpressionsBasedModel.prepare(Function)` – use `prepare(Optimisation.Sense, Function)` instead.
- `Optimisation.Options.getConfigurator(Class)` and `Options.setConfigurator(Object)` – use `Optimisation.Environment.getConfigurator(Class)` or the model-level `getConfigurator(T)` / `setConfigurator(Object)` instead.
- `Optimisation.Integration.extractSolverState(M)` – no longer needed internally.
- `Optimisation.Result.getMultipliers()`, `getMatchedMultipliers()`, and the `multipliers(...)` builder overloads – use `getDualSolution()`, `getDualValues()`, `withDualSolution(Supplier)` and `withDualValues(ConstraintsMetaData, Supplier)` instead (scheduled for removal in v57).

### Removed

#### org.ojalgo.optimisation

- The `ExpressionsBasedModel.Validator` class and all functionality related to it. The related `ExpressionsBasedModel.setKnownSolution(...)` methods are also removed.
- `Presolvers.checkFeasibility(...)` static method removed.
- `UpdatableSolver.integers(ExpressionsBasedModel)` and `isMapped()` – removed (integer mask logic moved to `ExpressionsBasedModel.EntityMap`).

## [56.2.1] – 2026-01-21

### Added

#### org.ojalgo.matrix

- More `R064CSC` utilities

### Fixed

#### org.ojalgo.optimisation

- Fixed problems related to simplifying/reducing `ExpressionsBasedModel`

## [56.2.0] – 2025-12-29

### Added

#### org.ojalgo.optimisation

- New `NullSpaceProjection` and `NullSpaceASS`. Modifies the problem before delegating to `ActiveSetSolver` eliminating equality constraints and reducing the number of variables. Turn this feature On/Off via configuration option. The default is to use when the model is big enough and has a significant number equality constraints.
- It is now possible to call `maximise` or `minimise` on an `ExpressionsBasedModel` explicitly supplying the `ExpressionsBasedModel.Integration` to use, bypassing the usual mechanism of selecting this.
- `Expression`:s can now be constructed as weigthed combinations of other `Expression`:s –  a convenience that makes it much easier to reason about how to construct certain types of constraints.

#### org.ojalgo.matrix

- New sparse LDL decomposition `SparseQDLDL` based on the QDLDL factorisation algorithm. Designed for large, sparse KKT systems in convex QP problems and integrates with the existing decomposition/factorisation APIs.
- Improved sparse matrix infrastructure for R064 CSC/CSR stores and suppliers: `RowsSupplier`/`ColumnsSupplier` and compressed sparse stores (`R064CSC`, `R064CSR`, `CompressedSparseR064`) now support more efficient copying and supply operations, reducing temporary allocations when building or transforming sparse matrices.
- An approximate Minimum Degree calculator – not quite a full/correct Approximate Minimum Degree (AMD) implementation, but a simplified alternative.
- `InvertibleFactor` now has overloaded `ftran` and `btran` methods with `double[]` arguments.

### Changed

#### org.ojalgo.optimisation

- Modified to the active set in `ActiveSetSolver` is initialised – limited the number of inequalities that can be set to active.
- Tweaked the default behaviour when selecting either dense/direct or sparse/iterative `ActiveSetSolver` – now favour dense/direct in some cases. Previously always chose sparse/iterative.
- Slight change to how quadratic expressions are scaled when constructing solver data. Now primarily uses the diagonal elements.
- The default preconditioner is now SSORPreconditioner rather than JacobiPreconditioner.

#### org.ojalgo.structure

- `ColumnView` and `RowView` now support directly updating the underlying data structure (provided that implements `Mutate2D`).

### Fixed

#### org.ojalgo.optimisation

- Presolving could in some cases incorrectly mark models, with quadratic constraints, as `INFEASIBLE`.

## [56.1.1] – 2025-11-09

### Added

#### org.ojalgo.matrix

- There was a problem with `GenericStore` factory type declarations and usage.

## [56.1.0] – 2025-11-04

### Added

#### org.ojalgo.data

- New package `org.ojalgo.data.proximity` containing various distance and similarity calculation utilities.
- Spectral clustering: New `org.ojalgo.data.cluster.SpectralClusterer` implementing spectral clustering over feature vectors using an RBF similarity graph and the symmetric normalised Laplacian. Factory methods `FeatureBasedClusterer.newSpectral(int)` and `newSpectral(DistanceMeasure,int)` create instances.
- Clustering facade: New `org.ojalgo.data.cluster.FeatureBasedClusterer` facade with factory methods `newAutomatic(...)`, `newGreedy(...)`, `newKMeans(...)`, and `newSpectral(...)`. Adds a generic `cluster(Collection<T>, Function<T,float[]>)` that maps arbitrary items to feature vectors and returns clusters as `List<Map<T,float[]>>`.
- Automatic k selection: New `org.ojalgo.data.cluster.AutomaticClusterer` that derives thresholds from distance statistics to seed/refine clusters (k-means under the hood).

#### org.ojalgo.matrix

- Spectral decomposition: New `Eigenvalue.Spectral` interface (extends both `Eigenvalue` and `SingularValue`) and factory convenience `Eigenvalue.Factory#makeSpectral(int)` for normal (in particular symmetric / Hermitian) matrices, exposing a decomposition that can simultaneously be treated as an eigenvalue- and singular value decomposition. Includes `isSPD()` convenience check.
- Static utility helpers: `Eigenvalue.reconstruct(Eigenvalue)` plus `SingularValue.invert(...)`, `SingularValue.solve(...)` and `SingularValue.reconstruct(...)` centralise pseudoinverse / solve / reconstruction logic.
- New Quasi-Minimal Residual (QMR) and Minimal Residual (MINRES) iterative solvers for general nonsymmetric square and symmetric (possibly indefinite) systems, respectively. Contributed by @Programmer-Magnus.

#### org.ojalgo.concurrent

- Execute tasks in a separate JVM: New `ExternalProcessExecutor` that runs a specified static method or a `Serializable` `Callable`/`Runnable` in an external OS process (child JVM). Provides:
  - Hard cancellation and timeouts by killing the process tree.
  - Binary IPC framing (MAGIC/VER/LEN/CRC32) over stdio; stdout is reserved for protocol frames to avoid corruption.
  - Configurable `ProcessOptions` builder for heap (`-Xmx`), additional JVM args, system properties, environment and classpath; sensible defaults for Maven/Gradle test/main classpaths.
  - Overloads `execute(...)`, `call(...)` and `run(...)` to target methods by `Method`, `MethodDescriptor` or owner/name/parameter types.
  - `ProcessWorker` main class (child entrypoint) and `MethodDescriptor` describing methods across classloaders.
  - `ProcessAwareThread` and a process-aware thread factory used so that interrupting an owner thread forcibly tears down the child process.
- Thread factory: `DaemonPoolExecutor` exposes an internal process-aware `ThreadFactory` used by `ExternalProcessExecutor` (threads remain daemon and identifiably named).
- Collections: `MultiviewSet` adds `isAnyContents()` to cheaply detect if any backed priority view still has queued entries.

#### org.ojalgo.machine

- `JavaType` adds utilities `box(Class<?>)`, `unbox(Class<?>)` and `resolveType(String)` to convert between primitive/wrapper types and resolve primitive/array/class names (e.g. "int[]", "java.lang.String[]").

### Changed

#### org.ojalgo.data

- Clustering refactor and performance: Greedy and k-means implementations now share a `PointDistanceCache` for pairwise distances, centroids and initialisation (median-based threshold), reducing allocations and repeated work.
- Consistent factories and results: All clusterers are constructed via `FeatureBasedClusterer` factories and return clusters sorted by decreasing size when using the generic `cluster(Collection<T>, Function<T,float[]>)` entry point.

- Singular Value Decomposition API now uses standard nomenclature: diagonal singular value matrix accessor changed from `getD()` to `getS()` (see Deprecated). Internal implementations (`DenseSingularValue`, `RawSingularValue`) updated accordingly.
- Performance & allocation improvements in `DenseSingularValue` and `RawSingularValue`: direct use of internal singular value array (`s[]`), deferred/cached construction of `S` and inverse, centralised solve/invert logic reducing temporary object creation.
- Eigenvalue decomposition updated to integrate spectral variant; minor javadoc clarifications and shared reconstruction via new static helper.

#### org.ojalgo.matrix

- Internal refactoring in the `org.ojalgo.matrix.task.iterative` package. If you only used what was there these changes shouldn't affect you, but if you have implemented your own solver it does.
- Created a `Preconditioner` interface. Factored the Jacobi-presolving out of the `ConjugateGradientSolver` and additionally implemented a Symmetric Successive Over-Relaxation (SSOR) preconditioner.

#### org.ojalgo.optimisation

- In `ConvexSolver`, the iterative Schur complement solver used in the active set solver, is now configurable (which implementation to use). Use either the `ConjugateGradientSolver` or `QMRSolver`, or some other implementation.

#### org.ojalgo.concurrent

- `DivideAndConquer` now uses a safer split-and-join: sibling tasks are cancelled on failure, causes are propagated, and interruption is preserved. The configurable `Divider` exposes `threshold(int)` and `parallelism(IntSupplier)`; `ProcessingService#newDivider()` returns one bound to its executor. Default worker count uses `OjAlgoUtils.ENVIRONMENT.threads` consistently.
- `ProcessingService#divider()` is deprecated in favour of `newDivider()` (same behaviour); javadocs clarified for `compute/map/reduce*` regarding uniqueness and hashing requirements.
- `DaemonPoolExecutor`: internal addition of a process-aware thread factory; no behavioural change for existing `new*ThreadPool(...)` helpers.

### Deprecated

#### org.ojalgo.matrix

- `SingularValue#getD()` deprecated; use `getS()` instead. (Existing code continues to work; plan to remove in a future major release.)

#### org.ojalgo.concurrent

- `ProcessingService#divider()` in favour of `newDivider()`.

### Fixed

#### org.ojalgo.optimisation

- Fixed a couple of presolve issues with `ExpressionsBasedModel` and quadratic constraints.

## [56.0.0] – 2025-08-23

ojAlgo is now modularised into a JPMS named module, and that module is named "ojalgo".

### Added

#### org.ojalgo.matrix

- New `MatrixStore`:s compressed sparse column (CSC) and compressed sparse row (CSR) implementations named `R064CSC` and `R064CSR` (primitive double, R064, only). Any/all of the previously existing sparse `MatrixStore` implementations `SparseStore`, `RowsSupplier` and `ColumnsSupplier` can be converted to either of these new formats.
- New utility `Eigenvalue#sort` function that allow to sort eigenvalue-vector pairs in descending order. This existed before as a private method, and was used internally. Now it's publicly available.
- New sparse `LU` decomposition, and it's updatable using Forrest-Tomlin.

#### org.ojalgo.optimisation

- Many improvements to the LP solvers (improved basis representation, candidate selection and more).

#### org.ojalgo.scalar

- The `Scalar` interface now defines a `isZero()` method.

### Changed

#### org.ojalgo.array

- Refactored the constructors, factories and builders for the classes in the `org.ojalgo.array` package. Most things should work as before, but the generics signature of `DenseArray.Factory` has changed. Instead of `DenseArray.Factory<ELEMENT_TYPE>` it is now `DenseArray.Factory<ELEMENT_TYPE, ARRAY_TYPE>`. What you may want to do is to instead use a subclass like `PrimitiveArray.Factory`.
- `SparseArray` is now restricted to `Integer#MAX_VALUE` size (used to be `Long#MAX_VALUE`). There's been a number of changes internally in order to make it perform better at smaller sizes. Also added a bunch of new stuff to support sparse functionality in the `org.ojalgo.matrix` package.

#### org.ojalgo.machine

- The (use of the) system property "shut.up.ojAlgo" is removed. Users will no longer be warned about missing hardware profiles. Instead this is now always estimated. The previous fallback estimation logic has been improved and promoted to be the primary solution. Users are still encouraged to provide hardware profile instances, but these are now instead used as test cases for the estimation logic.

#### org.ojalgo.matrix

- For symmetric matrices the Eigenvalue decompositions are now always sorted. Previously it varied depending which implementation the factory returned. You should still always check `Eigenvalue.isOrdered()` – that a general rule for both eigenvalue and singular value decompositions.
- Cleaned up the `InvertibleFactor` interface. The 2-arg ftran/btran alternatives are removed.

#### org.ojalgo.optimisation

- Tweaking to various parts of `ConvexSolver`.
- Multiple changes and improvements to the `LinearSolver`. The number of industry standard netlib models that are solved (fast enough to be included) as junit tests cases increased from 45 to 78. The `LinearSolver` has actually been improved over several versions, but with this version we see a lot of that coming together and working quite well.
- Reworked the `IntegerSolver`'s branching strategy. It now uses pseudo-costs when selecting which variable to branch on. The `NodeKey` now keeps track of the branch depth. This is used to implement proper depth-first and breadth-first strategies for the deferred nodes. The default set of node worker priorities have changed.
- Reworked the `IntegerSolver`'s cut generation strategy. 

#### org.ojalgo.type

- The relative error (epsilon) derived from the precision of a `NumberContext` was previously never smaller than the machine epsilon. Now it can be arbitrarily small depending only on the specified precision.

### Fixed

#### org.ojalgo.matrix

- Matrix multiplication performance using `RawStore` has been much improved.

#### org.ojalgo.optimisation

- When using extended precision with the `ConvexSolver` there was a problem when extracting the solution. The solver uses `Quadruple` and in the end the solution is using `BigDecimal` but at an intermediate step it was converted to `double`.

## [55.2.0] – 2025-04-25

### Added

#### org.ojalgo.optimisation

- The EBM file format parser now handles comments and empty lines in the model file (contributed by Magnus Jansson).

### Changed

#### org.ojalgo.array

- Better implementation of `SparseArray.supplyTo(Mutate1D)`.

#### org.ojalgo.matrix

- General `refactoring` in the decomposition package. Shouldn't be any api-breaking changes.
- New interface `MatrixDecomposition.Updatable` for partial updates to decompositions. The existing LU decomposition implementations implement this.

#### org.ojalgo.optimisation

- Refactoring to SimplexSolver (significant performance improvements with larger/sparse instances).
- Improved feasibility check for the QP `ActiveSetSolver`.
- Removed some unnecessary work, and garbage creation, when validation models (contributed by @hallstromsamuel)

#### org.ojalgo.scalar

- When creating rotation `Quaternion`s the angle is now halved in the factory method as is standard elsewhere. (contributed by @twistedtwin)

## [55.1.2] – 2025-02-08

### Changed

#### org.ojalgo.matrix

- Minor change to progress logging of the `ConjugateGradientSolver` – sparse iterative equation system solver.

#### org.ojalgo.optimisation

- Minor change to method signature of `ExpressionsBasedModel#addIntegration`.

## [55.1.1] – 2025-01-18

### Added

#### org.ojalgo.type

- The `ForgetfulMap` gained support for disposer-hooks – code that is called when objects are invalidated and removed from the cache. Also streamlined the code to create single `ForgetfulMap.ValueCache<T>` instances.

### Changed

#### org.ojalgo.optimisation

- The configuration option `options.experimental` is no longer used to switch between the old/classic and new/dual simplex solvers. Instead there are specific configurations for this – `options.linear().dual()` and `options.linear().primal()`. If you don't specify which to use, there is internal logic that switches implementation based on problem size.
- Various internal refactoring and numerical tuning to the LP solvers.

#### org.ojalgo.type

- `NumberContext` now explicitly exposes the relative and absolute errors as `getRelativeError()` and `getAbsoluteError()`, and the `epsilon()` method has been redefined to return the maximum of those two values.

## [55.1.0] – 2024-12-22

### Added

#### org.ojalgo.data

- New package `org.ojalgo.data.cluster` with k-means and greedy clustering algorithms implemented, as well as generalisations, specialisations and combinations of those.
- `DataProcessors` now has a method `Transformation2D newRowsTransformer(Function<SampleSet, UnaryFunction>)` to complement the existing `newColumnsTransformer`.

#### org.ojalgo.random

- `SampleSet` gained a couple of methods; `getMidrange()` and `getRange()`.

### Changed

#### org.ojalgo.array

- Sorting is no longer parallel/multi-threaded. The previous implementations made use of the common `ForkJoinPool`.

#### org.ojalgo.data

- Creating a JMX bean (to monitor throughput) with `BatchNode` is now optional, and the default is to not create them. (Used to always create them.)

#### org.ojalgo.netio

- The `FromFileReader` and `ToFileWriter` interfaces and their implementations used to extend and delegate to code in the `org.ojalgo.type.function` package. Much of what was in that package has been moved to and merged with stuff in the `org.ojalgo.netio` package.
- The `FromFileReader.Builder` and `ToFileWriter.Builder` builders now use generic "file" types. They used to be implemented in terms of Java's `File`, but can now be anything like `Path` or ojAlgo's own `SegmentedFile`, `ShardedFile` or `InMemoryFile`.
- The `DataInterpreter` gained some additional standard interpreters, as well as utilities to convert back and forth between `byte[]`.

#### org.ojalgo.random

- `SamleSet` no longer makes use of parallel/multi-threaded sorting – to avoid making use of the common `ForkJoinPool`.

#### org.ojalgo.type

- The `AutoSupplier` and `AutoConsumer` interfaces are removed. They used to provide abstract/generalised functionality for `FromFileReader` and `ToFileWriter` in the `org.ojalgo.netio` package. All features and functionality still exists, but in terms of the more specific/concrete `FromFileReader` and `ToFileWriter`. If you directly referenced any of the various utility methods in `AutoSupplier` or `AutoConsumer` they're now gone. They primarily existed so that `FromFileReader` and `ToFileWriter` could access them (from another package). The features and functionality they provided are now available through other classes in the `org.ojalgo.netio` package – like `FromFileReader.Builder` and `ToFileWriter.Builder`.

### Fixed

#### org.ojalgo.data

- In `DataProcessors`, the `CENTER_AND_SCALE` transformation didn't do exactly what the documentation said it. That's been fixed.

## [55.0.2] – 2024-11-30

### Added

#### org.ojalgo.type

- A new cache implementation named `ForgetfulMap`. To save you adding a dependency on Caffeine or similar.

#### org.ojalgo.optimisation

- There is a new `OptimisationService` implementation with which you can queue up optimisation problems to have them solved. This service is (will be) configurable regarding how many problems to work on concurrently, and how many threads the solvers can use, among other things.

### Changed

#### org.ojalgo.optimisation

- Refactoring and additions to what's in the `org.ojalgo.optimisation.service` package. They're breaking changes, but most likely no one outside Optimatika used this.
- Minor internal changes to how the `IntegerSolver` works. There's now an equal number of worker threads per worker-strategy.

### Deprecated

#### org.ojalgo.type

- `TypeCache` is replaced by `ForgetfulMap.ValueCache`.

## [55.0.1] – 2024-11-17

### Added

#### org.ojalgo.concurrent

- Addition to `ProcessingService` that simplify concurrently taking items from a `BlockingQueue`.

### Changed

#### org.ojalgo.random

- Refactored `SampleSet` (internally) to be better aligned with recent changes to other parts of the library. Primarily the class now uses `int` indices for all internal calculations. Also added a new `java.util.stream.Collector` implementation to simplify `SampleSet` creation from streams.

### Fixed

#### org.ojalgo.optimisation

- Fixed a bug where the (new) LP solver would fail to recognise unbounded problems and instead return a solution with infinite values, stating it to be optimal.

## [55.0.0] – 2024-09-28

### Changed

#### org.ojalgo.function

- The `BigDecimal` valued constants in `BigMath` for `E`, `PI` and `GOLDEN_RATIO` are redefined with more decimal digits.
- The `BigDecimal` valued functions in `BigMath` for `EXP`, `LOG`, `SIN` and `COS` are re-implemented to produce much more accurate results.

#### org.ojalgo.optimisation

- The new LP solver implementation is now the default alternative.
- The two classes `LinearSolver.GeneralBuilder` and `LinearSolver.StandardBuilder` are replaced by a common `LinearSolver.Builder`. Consequently the methods `newGeneralBuilder()` and `newStandardBuilder()` are deprecated and replaced by `newBuilder()`.

#### org.ojalgo.scalar

- Re-implemented `Quadruple`'s divide method using primitives only. (Previously delegated to `BigDecimal`.)

### Deprecated

#### org.ojalgo.data

- Everything related to downloading (historical) financial data is deprecated. It's already broken (due to changes in the external "service") and we're not going to try fix it.

### Removed

#### org.ojalgo.structure

- Removed a bunch of stuff that was deprecated in `Factory1D`, `Factory2D` and `FactoryAnyD` and/or some of their sub-interfaces.

## [54.0.0] – 2024-06-06

### Added

#### org.ojalgo.matrix

- Added the ability to specify the initial capacity of a `SparseStore`.
- More efficient sparse to sparse copying of `SparseStore`.
- New option to use a builder when initially setting the elements of a `SparseStore`.
- When setting (or adding to) elements there used to be internally synchronized code. This is no longer the case. Instead you must call `synchronised()` to get a synchronized mutating wrapper. This should make common single threaded usage faster.
- The sparse `BasicMatrix` builder no longer has all the methods that really only made sense with dense implementation. The sparse builder implementation changed to use that new `SparseStore.Builder`.

#### org.ojalgo.structure

- There are new methods fillCompatile(...), modifyCompatile(...) and onCompatile(...) to complement the already existing "fill", "modify" and "on" methods. (Inspired by MATLAB's concept of compatible array sizes for binary operation.)
- The factory interfaces got methods to construct instances of compatible sizes/shapes. (Inspired by MATLAB's concept of compatible array sizes for binary operation.)

### Changed

#### org.ojalgo.matrix

- The classes `Primitive64Store` and `Primitive32Store` have been renamed `R064Store` and `R032Store`. These classes are central to ojAlgo. The effect of this name change is widespread. ojAlgo has been transitioning to a new naming scheme over several versions now, but these classes were left untouched so far (in part because of how central they are). Now, to complete the work, it's done! No deprecations, just did it. Apart from the name change the classes are identical.
- Vector space method like "add" and "subtract" have been redefined to no longer throw exceptions if dimensions are not equal, but instead broadcast/repeat rows or columns. (Inspired by MATLAB's concept of compatible array sizes for binary operation.)

#### org.ojalgo.optimisation

- Refactored, cleaned up deprecations, primarily regarding how model variables are created. They can no longer be instantiated independent of a model. You have to first create the model, and then use that as the variable (and expression) factory.

#### org.ojalgo.structure

- Refactored the builder/factory interfaces to better support creating immutable 1D, 2D or AnyD structures. This has implications for most ojAlgo data structures. There are deprecations in all factory classes, but everything that worked before still works (I believe).
- The `Structure*D`, `Access*D`, `Mutate*D` and `Factory*D` interfaces have all been refactored to make working with `int` indices (rather than `long`) the primary alternative. Huge data structures, that require `long` indices, are still suported – no change in this regard. In reality only a few implementations actually allowed to create such large instances. This change is to allow all the other classes to be implemented using `int` and not bother (so much) with `long`. Users of the various classes in ojAlgo should see no difference. If you have created your own classes implementing some of ojAlgo's interfaces you will probably need to implement some additional methods in those classes.

## [53.3.0] – 2024-02-04

### Added

#### org.ojalgo.function

- Some additional `PowerOf2` utilities.

#### org.ojalgo.netio

- `SegmentedFile` that divides a large file in segments to enable reading those in parallel using memory mapped files (memory mapped file segments).

#### org.ojalgo.type

- New primitive number parsers in `NumberDefinition`. They take `CharSequence` rather than `String` as input and do not create any intermediate objects. In particular the `parseDouble` performs much better than its counterpart in `Double`. The downside is that it only handles a limited plain format.

### Changed

#### org.ojalgo.concurrent

- The `reduce(...)` methods of `ProcessingService` are renamed (deprecated) `reduceMergeable(...)`. In addition there are now also `reduceCombineable(...)`.

#### org.ojalgo.data

- The `processMapped(...)` method of `BatchNode` is renamed (deprecated) `processMergeable(...)`. In addition there is now also `processCombineable(...)`.
- The `reduceMapped(...)` method of `BatchNode` is renamed (deprecated) `reduceByMerging(...)`. In addition there is now also `reduceByCombining(...)`.

#### org.ojalgo.type

- The `merge(Object)` method of `TwoStepMapper` has been removed. Instead there are two new sub-interfaces `TwoStepMapper.Mergeable` and `TwoStepMapper.Combineable`.

## [53.2.0] – 2023-12-29

### Added

#### org.ojalgo.data

- There is a new package `org.ojalgo.data.transform` that (so far) contain implementations of the `ZTransform` and the `DiscreteFourierTransform`. Most notably ojAlgo now contains an implementation of the FFT algorithm.
- `ImageData` has been extended with features to work with Fourier transforms of images, as well as a Gaussian blur function.

#### org.ojalgo.function

- The `PolynomialFunction` interface now extends `org.ojalgo.algebra.Ring` which means it is now possible to `add` and `multiply` polynomials. There's also been some refactoring of the internals of the polynomial implementations.
- Two new `PrimitiveFunction.Unary` implementations `PeriodicFunction` and `FourierSeries`. It is now possible to take any (periodic) function and, via FFT, get a Fourier series approximation of it (1 method call).

#### org.ojalgo.scalar

- Some minor additions to `ComplexNumber`. It is now possible to do complex number multiplication without creating new instances (calculate the real and imaginary parts separately). Added utilities to get the unit roots.

## [53.1.1] – 2023-10-16

### Added

#### org.ojalgo.data

- New `ImageData` class that wraps a `java.awt.image.BufferedImage` and implements `MatrixStore`. Further, it adds a few utility methods to simplify working with image data - convert to grey scale, re-sample (change size), separate the colour channels...

#### org.ojalgo.matrix

- It is now possible to create a matrix decomposition instance and calculate the decomposition with 1 method call. Previously you had to first call `make` on the factory instance and then `decompose` on the decomposition instance. Now it is possible to call `decomposed` directly on the factory instance.
- The `SingularValue` interface now defines a method to reconstruct a matrix using a specified number of singular values. 

## [53.1.0] – 2023-09-17

### Added

#### org.ojalgo.optimisation

- New solver validation mechanism - a tool for solver debugging.
- When using `ExpressionsBasesModel` the dual variables or Lagrange multipliers are now present in the `Optimisation.Result`. It's a map of `ModelEntity` and `Optimisation.ConstraintType` pairs to the dual variable value for that pair.
- New optimisation option "experimental", `Optimisation.Options#experimental`, that turns on experimental features (if there are any). Currently this will switch the LP solver to a new implementation that scales better. This new LP solver will become the default, and it already works quite well, but will remain a configuration option for a while.

### Fixed

#### org.ojalgo.optimisation

- There was a case when the `IntegerSolver` returned an incorrect solution (constraint breaking) but reported it to be optimal. It was actually the `LinearSolver` that malfunctioned, but behaviour in the `IntegerSolver` that generated the problematic node model. Fixed this problem by 1) making sure the `LinearSolver` handles that case, and 2) altered the problematic behaviour in the `IntegerSolver` to be "safer".

### Changed

#### org.ojalgo.array

- More efficient implementation of `reduce(int,int,Aggregator)` in `ArrayAnyD` (reduce to a 2D structure).

#### org.ojalgo.equation

- Changed the internal (equation body) delegate type from `BasicArray<Double>` to `BasicArray<?>`. The only resulting (breaking) API change is the return type of the `getBody()` method.

#### org.ojalgo.matrix

- More efficient setup of the `IterativeSolverTask.SparseDelegate` solvers when the equation system body is any kind of sparse `MatrixStore`.

#### org.ojalgo.optimisation

- Tweaked how the MIP cut generation works.
- Moved the nested `EntityMap` interface from `UpdatableSolver` to `ExpressionsBasedModel`.
- When invoking `solve()` directly on a `GenericSolver.Builder` the solution now has the slack variables removed from the results.

### Removed

#### org.ojalgo.optimisation

- Cleaned up among classes and interfaces for optimisation data modelling. `OptimisationData` and `Optimisation.SolverData` are both gone. Making `ConvexData` public covers whatever those interfaces where used for.

#### org.ojalgo.structure

- Deprecated `loop(Predicate<long[]>,IndexCallback)` in favour of the new `loopReferences(Predicate<long[]>,ReferenceCallback)` method in `StructureAnyD`.

## [53.0.0] – 2023-04-16

### Added

#### org.ojalgo.array

- Implementations to support the new `Quadruple` element type.

#### org.ojalgo.equation

- It is now possible to wrap an existing `BasicArray` instance in an `Equation`, as the equation body, and then later retrieve that instance to be recycled/reused.

#### org.ojalgo.function

- Implementations to support the new `Quadruple` type. In most cases these delegate to BigDecimal implementations. Proper `Quadruple` implementations can be done later.
- New `BigMath` constants `SMALLEST_POSITIVE_INFINITY` and `SMALLEST_NEGATIVE_INFINITY`.

#### org.ojalgo.machine

- Support for AARCH64 and Apple M1 Pro

#### org.ojalgo.matrix

- All sorts of additions – many many – to fully support the new `Quadruple` element type.
- New names for the top-level (immutable) BasicMatrix classes. The old ones are still there, but deprecated. The new ones are purely renamed copies of the old.
- Modified LDL (Cholesky) decomposition – set a threshold value on the diagonal elements while decomposing.
- New interface `InvertibleFactor` that represent chainable and reversible in-place (equation system) solvers. Suitable for product form representation. The `MatrixDecomposition.Solver` interface now extends this new interface. That means it is now also possible to solve the transposed system (or solve from the left).
- `RowsSupplier` and `ColumnsSupplier` now implements `MatrixStore` and `Mutate2D` rather than just `Access2D` and `ElementsSupplier`.

#### org.ojalgo.optimisation

- New alternatives for the various solver builders to simplify building small test case models - just cleaner api. Now also possible to specify matrices of any element type.
- New structure in `Optimisation.Options`. Options for the LP- and QP-solvers are now clearly separated. Some important parts/parameters of the ConvexSolver (QP) are now configurable.
- `OptimisationData`: This class existed before but was package private. It is used as the underlying data of the solver builders, and as a solver data interchange format.
- New set of `LinearSolver` implementations meant to replace the existing ones. This already works better than the old/existing ones in many ways, but does not yet have all the features required to replace them. For now add the `LinearSolver#NEW_INTEGRATION` if yo want o to use this. (For pure LP this new solver scales better, but as a subsolver for MIP it lacks necessary features.)
- New experimental extended precision `ConvexSolver`. It's implemented using the `Quadruple` and iteratively solves a sequence of refined (zoomed and scaled) QP problems. This enables to correctly/exactly solve problems with very detailed/accurate constraints. This new solver is contributed by Magnus Jansson (@Programmer-Magnus).

#### org.ojalgo.scalar

- New `Scalar` type `Quadruple` emulating quadruple precision using 2 `double`s.

#### org.ojalgo.structure

- `Factory1D`, `Factory2D` and `FactoryAnyD` instances now have to declare what MathType the structures they create contains. The factory implementations now have a `getMathType` method.
- Added the ability to get/set values of 1D- and 2D-data structure using `Keyed1D` and `Keyed2D`. Using `IndexMapper` to map back and forth between an index and a key of any type.

### Changed

#### org.ojalgo.array

- The `ArrayR128` class changed from being `BigDecimal` based to `Quadruple` based. Instead there is a new `ArrayR256` class that is `BigDecimal` based.

#### org.ojalgo.function

- New set of factory methods for `MultiaryFunction`:s. The old ones are deprecated.
- Renamed the existing `PolynomialFunction` implementations. The old classes are still there, but deprecated. Also added a few new subclasses/element types.

#### org.ojalgo.matrix

- New names for the top-level (immutable) BasicMatrix classes. The old ones are still there, but deprecated. The new ones are purely renamed copies of the old.
- Various factories have been renamed to match the `MathType` enum constants, and the old one deprecetd. This relates to matrices, matrix "stores", decompositions, tasks...

#### org.ojalgo.optimisation

- Changes to how parameter scaling is done.
- When constructing convex (QP) solver, simple variable bounds are no longer scaled.
- It is now possible to extract both adjusted and unadjusted model parameters as `BigDecimal`. This is to allow individual solver integrations to do type conversion to different types without intermediate loss of precision.
- Modified the EBM file format to also include known variable values. Format (reader/writer) compatible with both old and new variants.
- Refactoring of the `ConvexSolver` class hierarchy. In particular with the `ActiveSetSolver` there should now be a lot less copying of data.
- There used to be 2 different `NumberContext`:s used for print/display/toString formatting in `ExpressionsBasesModel`. Now there is only one. The configurable `Optimisation.Options.print` value, and the default value is `NumberContext.of(8)`.
- Usage of the `Optimisation.Options.print` configurable value is any solver has been removed. This option still remains but is only used in `ExpressionsBasesModel`. The various solvers that made use of it now have their own definitions, that may or may not be configurable.
- The `IntegerStrategy` interface gained a new method – `getIntegralityTolerance()`. It returns a `NumberContext` used to check variable integrality.

#### org.ojalgo.type

- The definition of `MathType.R128` changed. It used to refer to a `BigDecimal` based Real number. Now `MathType.R128` refers to implementations using the new `Quadruple` class, and the `BigDecimal` based stuff is referred to as `R256`.

### Deprecated

#### org.ojalgo.array

- The `limit` and `fixed` methods of `ListFactory`, `MapFactory` and `SparseFactory` is deprecated. There's been, primarily internal, refactoring of how these factories work. This is the only change to the public API.

#### org.ojalgo.optimisation

- Any/all ways to create `Variable` or `Expression` instances separate from (and then add them to) an `ExpressionsBasedModel` is deprecated. You should first create the model, and then use that as a factory for the variables and expressions.

#### org.ojalgo.type

- `IntCount`
- A few methods in `Hardware` and `VirtualMachine` (actually in `CommonMachine`)

#### org.ojalgo.structure

- All the various "loop" methods in `Structure1D`, `Structure2D` and `StructureAnyD` are deprecated. They performed terribly bad. Everything in ojAlgo that made use of them have already been refactored to perform better.

### Fixed

#### org.ojalgo.matrix

- Ordering of eigenvalues. Sometimes, with real negative eigenvalues, the eigenvalues/vectors where not ordered (correctly) although the decomposition instance reported they should be.
- The `reconstruct()` methods of the `LU` and `LDL` decompositions did not correctly handle pivoting, resulting in incorrect reconstructed matrices.

## [52.0.1] – 2022-10-20

### Added

#### org.ojalgo.optimisation

- New method `describe()` in `ExpressionsBasedModel` that returns an object with various descriptive counts (number of variables, constraints, integers...)

#### org.ojalgo.type

- New utility `EnumPartition` which is a generalised alternative to `IndexSelector`.

### Changed

#### org.ojalgo.matrix

- Slight modification to how the preconditioning in `ConjugateGradientSolver` works, this is a revert of a change in the last release.

#### org.ojalgo.type

- The `getIncluded()` and `getExcluded()` methods of `IndexSelector` now return cached/reused int[]:s when possible.

### Fixed

#### org.ojalgo.array

- Optimised implementation of `indexOfLargest` in `SparseArray`.

#### org.ojalgo.matrix

- Optimised implementation of `indexOfLargest` in `SparseStore`.

## [52.0.0] – 2022-09-27

### Added

#### org.ojalgo.algebra

- New enum `NumberSet` outlining the number sets used within ojAlgo.

#### org.ojalgo.array

- Restored support for native/off-heap memory based array implementations, `OffHeapArray`. For a while now this was supported via an extension artifact, ojAlgo-unsafe.That artifact is now deprecated and will not be updated further.
- New primitives based array classes for `long`, `int`, `short` and `byte` elements. This includes native off-heap and buffer based variants - even the memory mapped file-backed variants.
- New naming scheme for the various "array" classes and the factories. Most (if not all) the old/previous classes, factories and factory methods sill exist but are deprecated. The new names are based on the members of the `org.ojalgo.type.math.MathType` enum.

#### org.ojalgo.data

- New `DatePriceParser` parser that will analyse the contents (first header line) to determine the file format, and then choose an appropriate parser to use.

#### org.ojalgo.matrix

- Experimental `ParallelGaussSeidelSolver`. The name says what it is. Seems to work and improve performance.

#### org.ojalgo.netio

- New class `InMemoryFile` to be used when writing to and/or reading from "files" that never actually exist on disk – for dynamically creating files for downloading or parsing uploaded "files". The `TextLineWriter` and `TextLineReader`, in particular, gained support for this.
- The `TextLineReader` now support filtered parsing – text lines that do not match the filter are skipped.
- New abstract class `DetectingParser`. It's a single parser that can switch between a collection of internal delegate parsers. Create a subclass to specify which parsers are avalable, as well as logic to choose between them. The new `org.ojalgo.data.domain.finance.series.DatePriceParser` makes use of this.
- New `ServiceClient`. It's an http client based on Java 11's `HttpClient` designed to replace `ResourceLocator`.

#### org.ojalgo.structure

- Support for getting/setting elements of all (numeric) primitive types.

#### org.ojalgo.type

- The `MappedSupplier` now supports an optional filter. Items that don't pass this filter are not mapped, instead the `MappedSupplier` moves on to the next item.
- New enum `MathType` outlining the types used in ojAlgo. It's the mathematical number set paired with info about how it is implemented (ComplexNumber = 2 * double)
- `NativeMemory` now support initialising and filling off-heap arrays.

### Changed

#### org.ojalgo.array

- New generalised way to create memory-mapped file-based array classes
- Quite a bit of refactory to support everything that's new - better support for any/all primitive type, off-heap arrays and more.

#### org.ojalgo.data

- The `DataFetcher` interface had some additions and deprecations, and all the implementations are refactored to use the new `ServiceClient` rather than `ResourceLocator`.

#### org.ojalgo.equation

- The RHS property of `Equation` is now mutable – there is both get- and a set-method.
- Bunch of new factory methods for `Equation` (variants of the previously existing ones with the array factory set to `Primitive64Array.FACTORY`).

#### org.ojalgo.matrix

- New method in `IterativeSolverTask.SparseDelegate` that lets you (re)solve with a supplied RHS.
- Slight modification to how the preconditioning in `ConjugateGradientSolver` works.

#### org.ojalgo.optimisation

- Some refactoring regarding how parameters are extracted from `ExpressionsBasedModel`, `Expression` and `variable`.

#### org.ojalgo.structure

- The `Mutate*D.Fillable` interfaces now extend their respective `Mutate*D` interface.
- The method `StructureAnyD.loopAll(ReferenceCallback)` has been renamed `StructureAnyD.loopAllReferences(ReferenceCallback)` to better differentiate it from `Structure1D.loopAll(IndexCallback)`. (It also got a more efficient default implementation.)

#### org.ojalgo.type

- If a `QueuedConsumer` delegates to a `Consumer` that is also an `AutoConsumer` the `QueuedConsumer` will call the `AutoConsumer`'s `writeBatch(Iterable)` method rather than the `write(Object)` method – it will push batches, rather than individual items, to the delegate.
- The `KeyValue` interface was deprecated, but is no longer. Instead `EntryPair` now extends `KeyValue`, and `KeyValue` gained a collection of factory mehods to create pairs. Further the definition of `Dual` moved from `EntryPair` to `KeyValue`.

### Deprecated

#### org.ojalgo.structure

- All the various `fillOne(...)` methods in the `Mutate*D.Fillable` interfaces are deprecated. Just use `set(...)` instead.

### Fixed

#### org.ojalgo.data

- Downloading historical financial data from Yahoo Finance works again!

#### org.ojalgo.optimisation

- Fixed rare case of inconsistencies between branches in the IntegerSolver. (Could result in wrong solutions!)

### Removed

#### org.ojalgo.type

- A bunch of stuff in `org.ojalgo.type.keyvalue` that has been deprecated for a while is now actually removed.
- Some old code in `org.ojalgo.netio` that was deprecated is now removed.

## [51.4.1] – 2022-08-26

### Fixed

#### org.ojalgo.optimisation

- Fixed a problem with the `IntegerSolver` where you could get an `ArrayIndexOutOfBoundsException` when concurrently solving multiple problem instances sharing the same `IntegerStrategy`.

#### org.ojalgo.random

- Fixed a regression with `RandomNumber` where it was no longer possible to set a seed for the underlying `java.util.Random` instance.

## [51.4.0] – 2022-07-05

Last version to target Java 8!

### Added

#### org.ojalgo.data

- New class `org.ojalgo.data.domain.finance.series.FinanceDataReader` that implements both `FinanceData` and `DataFetcher`. Instead of fetching data from some (web) service it reads and and parses files. Already had some parsers, and since it implements both `FinanceData` and `DataFetcher`, it can be used with much of the existing code. In particular `DataSource` has been updated to include this reader option.
- New alternatives to calculate correlations and covariance matrices in `DataProcessors`. 

#### org.ojalgo.function

- `AggregatorFunction` gained a new method `filter(PredicateFunction)` that allows to define a filter for which values will be considered in the aggregation.

#### org.ojalgo.netio

- New methods in `BasicLogger` to handle logging of exceptions with stacktrace.
- With a `TextLineWriter` it is now possible to instantiate a CSV line/row builder to help create "text lines" that are delimited data.

#### org.ojalgo.random

- New package `org.ojalgo.random.scedasticity` containing `ARCH` and `GARCH` models as well as stochatstic processes based on those. 

#### org.ojalgo.series

- New class `SimpleSeries` that is the simplest possible `BasicSeries` implementation.
- Added capabilities to do things like `quotients`, `log` and `differences` on a `CoordinatedSet` (of `PrimitiveSeries`) as well as possibility to get a correlations or cocariance matrix directly.

### Changed

#### org.ojalgo.data

- Refactoring of the `org.ojalgo.data.domain.finance.series` package. This package very much depends on `org.ojalgo.series` which is extensively refactored.
- `FinanceData` is now generic and the `getHistoricalPrices()` method is now declared to contain a specified subclass of `DatePrice`.
- `DatePrice` now implements `EntryPair.KeyedPrimitive` rather than the deprecated `KeyValue` interface. The public `key` field has been renamed `date` (the date is the key). All `DatePrice` subclasses are now immutable.
- The `getPriceSeries()` method of `FinanceData` changed the return type from `BasicSeries<LocalDate, Double>` to `BasicSeries<LocalDate, PrimitiveNumber>` and the `BasicSeries` implementation used is also changed.

#### org.ojalgo.random

- The `Process1D` class is now final. It used to have some subclasses that had been depreceted for a while, they're now removed.

#### org.ojalgo.series

- Extensive refactoring of all `BasicSeries` subinterfaces and implementations, including some breaking name changes. The `BasicSeries.NaturallySequenced` interface still exists, but is not really used for anything. All the useful stuff is in `BasicSeries`. All methods that used `long` keys to interact with entries are removed.

#### org.ojalgo.type

- The interface `CalendarDate.Resolution` now also extends `Structure1D.IndexMapper` and defines a method to `adjustInto` for `CalendarDate`.

### Fixed

#### org.ojalgo.matrix

- Fixed problems related to extracting eigenpairs and calculating generalised `Eigenvalue` decompositions for complex matrices (`ComplexNumber` elements).

## [51.3.0] – 2022-05-15

### Added

#### org.ojalgo.data

- New batch processising tool `BatchNode` to do processing of huge data sets on a single machine.

#### org.ojalgo.netio

- New interfaces `FromFileReader` and `ToFileWriter` paired with a wide range of implementations, builders, parsers, interpreters... There is also a new class `ShardedFile` that describes a set of shards and allow creations of readers and writers of the total set of files.

#### org.ojalgo.structure

- `Access1D`, `Access2D` and `AccessAnyD` each gained additional features to `select` (view) subsets of the elements and/or to iterate over elements/rows/columns/vectors/matruces...

#### org.ojalgo.type

- New utilities `CloseableList` and `CloseableMap` to simplify handing (closing) multiple readers/writers.
- Whole new package, `org.ojalgo.type.function`, with lots of utlities for consumers/suppliers (or readers/writers). A lot of the new stuff in `org.ojalgo.netio` build on this.
- Additions to EntryPair. Primarily to allow creation of key-value "pairs" with dual keys.

### Changed

#### org.ojalgo.concurrent

- The `ParallelismSupplier` interface had the `min` and `max` methods renamed `limit` and `require` to better dscribe what they do.
- Refactoring and additions to `ProcessingService`.

#### org.ojalgo.netio

- Reimplemented the IDX file parser in terms of `DataInterpreter` and `DataReader`.
- Refactored the `BasicParser` interface to make use of the new `FromFileReader` and `ToFileWriter`.
- Refactored `BasicLogger` and everything associated with it. There are API-breaking changes, but with stuff mostly used internally.

#### org.ojalgo.optimisation

- The default value of the (MIP) gap property in `IntegerStrategy` changed from `NumberContext.of(6,8)` to `NumberContext.of(7,8)`. This is to match what the recently deprecated mip_gap option used to be. The default MIP gap used to 1E-6, and that corresponfs to 7 digits precision (not 6).

#### org.ojalgo.random

- Refactoring and additions to `FrequencyMap`.

#### org.ojalgo.structure

- The various `row`, `rows`, `column` and `columns` methods in `Structure2D.Logical` have been signature-refactored to be more logical. If you used the `row` or `column` alternatives to reference more than 1 row/column you need to change your code to instead use `rows` or `columns`.
- The previously existing `Access2D.RowView`, `Access2D.ColumnView`, `AccessAnyD.VectorView` and `AccessAnyD.MatrixView` gained support to "goTo" directly to a specified row/column/vector/matrix

### Deprecated

#### org.ojalgo.netio

- A bunch of old useless stuff... will be removed eventually.

### Fixed

#### org.ojalgo.matrix

- Calling `indexOfLargest()` on a `Primitive64Store`, `Primitive32Store` or `GenericStore` would result in a StackOverflowError.

#### org.ojalgo.optimisation

- There was a problem with integer rounding of lower/upper bounds of integer expressions - since it was applied too late the presolver would sometimes fail to detect infeasible nodes as such, and instead generate an incorrect problem for the main solver. This was not a very common problem, but did happen sometimes, and the fix made the presolver generally more efficient.

## [51.2.0] – 2022-04-20

### Added

#### org.ojalgo.function

- `MissingMath` can now find the greatest common denominator of multiple int:s or long:s.

#### org.ojalgo.matrix

- Added support for creating diagonal matrices in `MatrixFactory`.

#### org.ojalgo.optimisation

- There is now a new solver, `GomorySolver`, for (mixed) integer models. It implements Gomory's cutting plane method. This solver is primarily used to test the cut generation feature used in `IntegerSolver`, which is the solver to use for (mixed) integer problems. The real news here is that `IntegerSolver` now generates GMI cuts as part of the solve process.
- Utilities in `Expression` (actually in `ModelEntity`) to simplify creating `Expression`:s from combinations of other `Expression`:s (`ModelEntity`.s).

#### org.ojalgo.type

- Additional utilities in `NumberContext` like `isInteger(double)`, `isSmall(BigDecimal,BigDecimal)` and more.

### Changed

#### org.ojalgo.optimisation

- The `IntegerSolver` is no longer a pure branch-and-bound algorithm. It now also generates GMI cuts.
- A whole lot of refactoring to enable cut generation for the `IntegerSolver`. This touches almost everything in the optimisation package, but the public API:s for normal/recommended usage should be unchanged.

### Deprecated

#### org.ojalgo.optimisation

- Deprecated the separation between preferred and fallback solver integrations in `ExpressionsBasedModel`. Instead, if you want add a solver integration, you simply call `addIntegration(Integration<?>)`.

### Fixed

#### org.ojalgo.optimisation

- The MPS file parser of `ExpressionsBasedModel` has been refactored and can now handle more format variants. In particular some instances from MIPLIB2017 had problems.

### Removed

- The methods `isMinimisation()` and `isMaximisation()` from `ExpressionsBasedModel`. They've been deprecated for a while and are replaced by `getOptimisationSense()`. There is no way to set the optimisation sense – you simply call `minimise()` or `maximise()`;

## [51.1.0] – 2022-03-17

### Added

#### org.ojalgo.optimisation

- `Expression` gained `add` methods corresponding to each of the existing `set` methods.

### Deprecated

#### org.ojalgo.optimisation

- The `IntIndex` and `IntRowColumn` variants of the `Expression` `add` and `set` methods are deprecated. You should use the alternatives taking a `Variable` or simply an `int` instead.

#### org.ojalgo.concurrent

- New class `MultiviewSet` that combines a `Set` with multiple `PriorityQueue`:s. This allows to have multiple task queues, with different priorities, all backed by a common set of tasks.

### Changed

#### org.ojalgo.optimisation

Big changes for the `IntegerSolver`!

- New way to multi-thread the `IntegerSolver`. It no longer does fork-join, but instead makes use of ojAlgo's `ProcessingService`.
- The `Optimisation.Options.mip_defer` and `Optimisation.Options.mip_gap` configurations are no longer used. Instead there is a whole new framework for how to control the `IntegerSolver`. This framework will be a work in progress for quite some time. Please use it, and give feedback, but don't expect it to be a stable API.

### Fixed

#### org.ojalgo.optimisation

- Calling `model.simplify()` no longer discards constraints flagged both redundant and infeasible – info about the model being infeasible is no longer lost.

### Removed

- A bunch of stuff that's been deprecated for a while is now removed. Only some of which is specifically mentioned below.

#### org.ojalgo.structure

- The interfaces `Access*D.Elements` and `Access*D.IndexOf` have been removed. Some parts of what they defined are still available via other interfaces. Like for instance the `Access1D.Aggregatable` interface took over the `indexOfLargest()` method.

## [51.0.0] – 2022-02-21

### Added

#### org.ojalgo.data

- ojAlgo-finance is no longer maintained as a separate repository. Most of its contents have been moved here:

- ojAlgo-finance:org.ojalgo.finance -> org.ojalgo.data.domain.finance
- ojAlgo-finance:org.ojalgo.finance.portfolio -> org.ojalgo.data.domain.finance.portfolio
- ojAlgo-finance:org.ojalgo.finance.portfolio.simulator -> org.ojalgo.data.domain.finance.portfolio.simulator
- ojAlgo-finance:org.ojalgo.finance.data -> org.ojalgo.data.domain.finance.
- ojAlgo-finance:org.ojalgo.finance.data.fetcher -> org.ojalgo.data.domain.finance.
- ojAlgo-finance:org.ojalgo.finance.data.parser -> org.ojalgo.data.domain.finance.
- ojAlgo-finance:org.ojalgo.finance.scalar -> org.ojalgo.scalar
- ojAlgo-finance:org.ojalgo.finance.business -> *not moved, wont be maintained*

#### org.ojalgo.optimisation

- Now possible to save and reload optimisation models from files - new `ExpressionsBasedModel` specific file format.

### Changed

#### org.ojalgo.optimisation

- Cleanup and refactoring of `LinearSolver` and related classes.
- Improved numerical stability of `ConvexSolver`.

## [50.0.2] – 2022-01-26

### Changed

#### org.ojalgo.matrix

- Refactoring and re-tuning of Householder related code. The QR decomposition in particular.

#### org.ojalgo.structure

- Modified the behaviour of the `Access1D.equals(Access1D<?>,Access1D<?>,NumberContext)` utility method. It's used to determine if two 1D data structures are numerically similar/equal. This change also affects the behaviour of corresponding functionality in `Access2D` and `AccessAnyD` as well as various `TestUtils` methods.

## [50.0.1] – 2022-01-09

### Fixed

#### org.ojalgo.matrix

- Matrix multiplication performance regression introduced with v49.0.0.

## [50.0.0] – 2022-01-02

### Added

#### org.ojalgo.matrix

- New interface `Provider2D` with a set of nested functional interfaces defining matrix properties and operations.

#### org.ojalgo.optimisation

- Possibility to read the QPS file format (QP related extensions to the MPS file format). More precisely added the ability to parse QUADOBJ and QMATRIX sections in "MPS" files.
- A bunch of convex test cases from https://www.cuter.rl.ac.uk/Problems/marmes.shtml

#### org.ojalgo.random

- New `FrequencyMap` class as well as a factory method in `SampleSet` that counts occurrences of different values.

#### org.ojalgo.structure

- Added a `nonzeros()` method to `Access2D` that returns a `ElementView2D<N, ?>`.

### Changed

#### org.ojalgo.function

- The `MIN` and `MAX` `BinaryFunction` constants of `ComplexMath` and `QuaternionMath` are changed to align with the scalar's compareTo methods (that are also changed).

#### org.ojalgo.matrix

- `MatrixStore` now implements `Structure2D.Logical` directly. No need to call `logical()` to get a `LogicalBuilder`.
- `BasicMatrix` now implements `Structure2D.Logical` as well as `Operate2D` directly. No need to call `logical()` to get a `LogicalBuilder`.
- A lot of refactoring among the package private code.

#### org.ojalgo.optimisation

- Minor change regarding `LinearSolver` pivot point selection.

#### org.ojalgo.scalar

- `ComplexNumber` and `Quaternion` had their `compareTo` methods changed to first just compare then real part and only if they're equal compare the imaginary parts.

### Deprecated

#### org.ojalgo.matrix

- The `logical()` method in `MatrixStore` is deprecated. No need for it as `MatrixStore`:s are now "logical".
- The `logical()` method in `BasicMatrix` is deprecated. No need for it as `BasicMatrix`:s are now "logical".

### Fixed

#### org.ojalgo.matrix

- Fixed rare multiplication problem when all involved matrices were `RawStore` instances and the left multiplcation matrix was a vector, but a column vector when a row vector was expected; in that case the multiplication code would fail.

### Removed

#### org.ojalgo.matrix

- The `MatrixStore.Factory` interface has been removed. Corresponding functionality have instead been added to `PhysicalStore.Factory`. This also mean that the various static factory instances in `MatrixStore` have been removed. Instead use the instances available in each of the `PhysicalStore` instances.
- The `MatrixStore.LogicalBuilder` class has been removed. Instead `MatrixStore` now implements `Structure2D.Logical` directly. No need to call `logical()` to get a `LogicalBuilder`.
- The `BasicMatrix.LogicalBuilder` class has been removed...

#### org.ojalgo.structure

- The `Factory*D` interfaces had their `makeZero` methods removed. These had been deprecated for while, and are now removed.
- The `Structure*D.Logical` interfaces had their `get` methods removed. Most implementors still have a `get` method. This is just to make it more flexible regarding what type is returned.

## [49.2.1] – 2021-10-26

### Changed

#### org.ojalgo.optimisation

- The LinearSolver (simplex) pivot selection code has been refined.

## [49.2.0] – 2021-10-05

### Changed

#### org.ojalgo.optimisation

- Changed what alternatives (method signatures) are available to copy and/or relax optimisation models. These are API (behaviour) breaking changes, but of features primarily used within ojAlgo (when writing test cases and such). If you've used methods named `copy`, `relax`, `snapshot` or `simplify` in `ExpressionsBasedModel` then be aware. Even if your code still compiles it may not do exactly what it did before.
- Refactoring of `ExpressionsBasedModel` primarily affecting how presolving deals with integer variables - increased the number of cases when integer rounding will actually occur.

### Fixed

#### org.ojalgo.optimisation

- Fixed problem with progress/debug logging of `IntegerSolver`. The node id and count were not correct. (Only an issue with log output.)

## [49.1.0] – 2021-09-19

### Changed

#### org.ojalgo.matrix

- Slight change in how shifting is done when calculating the EvD for non-symmetric. Not strictly a bug fix but this solved GitHub issue 366 (there is a chance this may introduce problems for other cases).

#### org.ojalgo.optimisation

- The hierarchy of solver builders have been refactored. The most important change is that there are now 2 different `LinearSolver` builders – `StandardBuilder` and `GeneralBuilder`.
- Some very very small inequality parameters used to be removed (rounded to 0.0) when instantiating `ConvexSolver`. This is no longer done.
- The `ActiveSetSolver` (`ConvexSolver`) no longer makes use of Lagrange multipliers obtained when finding an initial feasible solution (they're mostly 0.0 anyway).
- Refactoring to reduce copying (memory garbage) when initialising solvers
- Changed the default behaviour when `Optimisation.Options.sparse` is not set. If you don't set this the dense LinearSolver and the iterative ConvexSolver will be used.

### Deprecated

#### org.ojalgo.optimisation

- The solver builders have been refactored. All previous public constructors and factory methods are now deprecated. What you should do now is call `ConvexSolver.newBuilder`, `LinearSolver.newStandardBuilder` or `LinearSolver.newGeneralBuilder`. The only thing you absolutely have to change now is if you explicitly/directly called the `LinearSolver.Builder` constructor. That needs to be replaced by `LinearSolver.StandardBuilder`. Don't forget! The recommendation is to use `ExpressionsBasedModel` and let it instantiate the solvers for you. In that case you do not need to worry about any of these changes.

## [49.0.3] – 2021-09-05

### Changed

#### org.ojalgo.optimisation

- Changed how the ConvexSolver (with inequality constraints) finds a first feasible solution. It should be both faster and more resilient now.

## [49.0.2] – 2021-08-24

### Changed

#### org.ojalgo.tensor

- Changed the TensorFactory API a bit. (This package contains new functionality that may see more changes before the API stabilizes.)

### Fixed

#### org.ojalgo.matrix

- Continued operations on a transposed `ElementsSupplier` in some cases reversed the transposition.

## [49.0.1] – 2021-08-11

### Fixed

#### org.ojalgo.matrix

- Sparse-sparse matrix multiplication didn't work for non-primitive matrixes: https://github.com/optimatika/ojAlgo/issues/360

## [49.0.0] – 2021-08-07

- Many things that have been deprecated for a while are now actually removed. Not all are mentioned specifically below.

### Added

#### org.ojalgo.ann

- Now possible to train and invoke/evaluate neural networks in batches.

#### org.ojalgo.array

- `Array2D` and `ArrayAnyD` are now reshapable

#### org.ojalgo.concurrent

- Additions to `DaemonPoolExecutor`: A `ThreadFactory` factory method, as well as a set of `ExecutorService` factory methods that makes use of that.
- New utility `ProcessingService` standardise/simplify some `ExecutorService` usage.

#### org.ojalgo.data

- New `DataBatch` class. It's a resuable component to help collect 1D data in a 2D structure. Can be used with neural networks (and other things) to batch data.

#### org.ojalgo.matrix

- New interface `Matrix2D` common to both `BasicMatrix` (implements it) and `MatrixStore` (extends it).
- Additional matrix multiplication variants implemented.

#### org.ojalgo.structure

- A few additions to `Structure2D.Logical` like `symmetric(...)` and `superimpose(...)`
- New interface `Structure2D.Reshapable` and `StructureAnyD.Reshapable`
- `AccessAnyD` is now vector-terable in the same way it was already matrix-iterable – it now has a method `vectors()` and there is a new utility class `VectorView`.
- `Structure2D` now directlty define the `int` valued `getRowDim()`, `getColDim()`, `getMinDim()` and `getMaxDim()` methods.

#### org.ojalgo.tensor

- This package existed before but didn't really contain anything functional/useful – now it does. Now it contains 1D, 2D, and AnyD tensor implementations. These are not just (multi dimensional) arrays, but mathematical tensors as used by physicists and engineers. They are instatiated via special factories that implement various tensor products and direct sums. Further these factories are implemented as wrappers of (they delegate to) other 1D, 2D or AnyD factories. This means that just about any other data structure in ojAlgo can be created using the tensor product or direct sum implemenatations of these factories.

### Changed

#### org.ojalgo.ann

- Internal refactoring to `ArtificialNeuralNetwork` primarily to improve performance.
- The activator RECTIFIER has been deprecated/renamed RELU which is more in line with what users expect.

#### org.ojalgo.concurrent

- Changed the `Parallelism` enum. Changed which instances are available but increased flexibility by implemention the new `ParallelismSupplier` interface. 

#### org.ojalgo.matrix

- `ElementsSupplier` no longer extends `Supplier<MatrixStore<N>>` and no longer defines the method `PhysicalStore.Factory<N, ?> physical()`. Instead subinterfaces/implementors define corresponding functionality as needed.
- According to the docs `ShadingStore`:s (`LogicalStore`:s that shade some elements) are not allowed to alter the size/shape of the matrix they shade, but several implementations did that anyway. This is now corrected. Some matrix decomposition implementations relied on that faulty behaviour when constructing various component matrices. That had to be changed as well.
- Changed, re-tuned, the matrix multiplication concurrency thresholds. 

#### org.ojalgo.structure

- The nested interfaces `Mutate1D.ModifiableReceiver`, `Mutate2D.ModifiableReceiver` and `MutateAnyD.ModifiableReceiver` now also extend `Access*D` which makes them aligned with the requirements of the `Transformation*D` interfaces.

### Fixed

#### org.ojalgo.ann

- Some `ArtificialNeuralNetwork` input would cause matrix calculation problems. The input is typed as `Access1D<Double>` which essentially means any ojAlgo data structure. In the case where the actual/specific type used mached the internal types, but with wrong shape (transposed), there would be matrix multiplication problems. This no longer happens. 

### Removed

#### org.ojalgo.function

- `FunctionUtils`, that only contained deprecated (moved) utility functions, has been deleted.

#### org.ojalgo.matrix

- The entire package `org.ojalgo.matrix.geometry` has been removed. Not deprecated, removed directly. It was never finished, not tested, and now it was in the way of refactoring other matrix stuff. Anything it did can just as well be done with the normal matrix classes.
- `MatrixUtils`, that only contained deprecated (moved) utility functions, has been deleted.

#### org.ojalgo.random

- `RandomUtils`, that only contained deprecated (moved) utility functions, has been deleted.

#### org.ojalgo.structure

- The interfaces `Stream*D` have been removed – they were redundant. The `Operate*D` interfaces replace them.

## [48.4.2] – 2021-04-22

### Added

#### org.ojalgo.function

- Additional default methods for primitive arguments

### Deprecated

#### org.ojalgo.structure

- The various `operateOn*(...)` methods have been deprecated and replaced by simply `on*(...)`

### Fixed

#### org.ojalgo.matrix

- Fixed bug in LowerTriangularStore and UpperTriangularStore regarding shape/range information: https://github.com/optimatika/ojAlgo/issues/330
- Fixed problem regarding extraction of the Q and R matrices from QR decomposition for fat matrices. (One of the QR decomposition implementations had this problem.)


## [48.4.1] – 2021-03-18

### Added

- Added (moved here) JMH benchmarks

### Changed

- Project layout change to match standard Maven
- Update copyright statement to cover 2021

### Fixed

#### org.ojalgo.optimisation

- ExpressionsBasedModel now calls `dispose` on solvers it created, when done
- Optimisation model on file, for test, are now loaded using `getResourceAsStream` which makes it easier to access these from the ojAlgo-test jar


## [48.4.0] – 2020-12-27

### Added

#### org.ojalgo.optimisation

- Better support for building optimisation model with primitive valued parameters - overloaded methods for `long` and `double` values.
- Various minor additions and changes.

### Changed

#### org.ojalgo.optimisation

- Changed the default mip_gap from 1E-4 to 1E-6
- Major rewrite/update to the presolver functionality of `ExpressionsBasedModel` which greatly affects the `IntegerSolver`.

#### org.ojalgo.structure

- The `add` methods of the `Mutate1D`, `Mutate2D` and `MutateAnyD` interfaces have been moved to `Mutate1D.Modifiable`, `Mutate2D.Modifiable` and `MutateAnyD.Modifiable` respectively. With most hgher level interfaces or implemenattions this makes no difference as they typically extend or implement both these interfaces.
- In `Access1D` the `axpy` method had an element of its signture (one of the input parameters) changed from `Mutate1D` to `Mutate1D.Modifiable<?>`.

### Deprecated

#### org.ojalgo.equation

- The public constructors of `Equation` are replaced by various factory methods.

### Removed

#### org.ojalgo.array

- The `NumberList` class had the `add` methods (the ones with a `long` index parameter) previously specified in the `Mutate1D` removed.

#### org.ojalgo.type

- The `IndexedMap` class had the `add` methods previously specified in the `Mutate1D` removed.


## [48.3.2] – 2020-12-05

### Added

#### org.ojalgo.concurrent

- New set of standard levels of parallelism defined in enum Parallelism.

#### org.ojalgo.function

- Additions to PowerOf2 utilities

### Changed

#### org.ojalgo.matrix

- Improved the copying to internal representation for iterative equation system solvers (IterativeSolverTask).

#### org.ojalgo.netio

- Password now encrypts using SHA-512 rather than MD5 (existing passwords need to be reset)

#### org.ojalgo.optimisation

- Slight changes to parameter scaling (presolver functionality in ExpressionsBasedModel)
- Minor numerical tweaks to both LinearSolver and ConvexSolver

### Deprecated

#### org.ojalgo.optimisation

- MathProgSysModel is deprecated - direct usage of that class. Instead there is a `parse(File)` method in ExpressionsBasedModel

#### org.ojalgo.type.context

- Clean up of constructors and factories in NumberContext. Almost all of them are deprecated and replaced by new alternatives.

### Fixed

#### org.ojalgo.optimisation

- GitHUb Issue 300: https://github.com/optimatika/ojAlgo/issues/300


## [48.3.1] – 2020-10-01

### Changed

#### org.ojalgo.optimisation

- Minor internal change to SimplexSolver regarding when phase 1 is regarded done.

### Fixed

#### org.ojalgo.function

- Aggregator.MAXIMUM was initialised/reset incorrectly which caused wrong results with negative numbers

#### org.ojalgo.optimisation

- ConvexSolver results now include the Lagrange multipliers.


## [48.3.0] – 2020-09-03

### Added

#### org.ojalgo.ann

- Support for `float`.
- Possible to "get" all individual parameters of the network
- Possibility to save trained networks to disk (and then later read them back)
- Separate between building, training and invoking the network - 3 different classes to do that.
- Possible to have several network invokers used in different threads.
- Support for `dropouts` as well as `L1` and `L2` regularisation when training the network.

### Changed

#### org.ojalgo.ann

- The NetworkBuilder has been split into a NetworkBuilder and a NetworkTrainer. Most of the previous API is still in place, but deprecated, and in many of those cases old code referencing NetworkBuilder needs to instead use the new NetworkTrainer. The new NetworkBuilder primarily enables a better way to construct the network. Most of the previously existing stuff is in the new NetworkTrainer;

### Deprecated

#### org.ojalgo.ann

- Several things regarding how to build/train and invoke a neural network has been redesigned resulting in deprecations of specific methods.


## [48.2.0] – 2020-06-22

### Added

#### org.ojalgo.function

- New atan2 approximation that is about 10x faster than the ordinary Math.atan2
- The lower/upper incomplete Gamma functions

#### org.ojalgo.random

- Implemented the ChiSquare distribution
- Implemented the T distribution

#### org.ojalgo.structure

- New method repeat(int,int) in Structure2D.Logical implemented in MatrixStore.LogicalBuilder and BasicMatrix.LogicalBuilder.

#### org.ojalgo.type

- New array builder and (type) converter class named FloatingPointReceptacle.
- PrimitiveNumber implementations for all primitive number types.
- New classes EntryPair, EntryList, EntrySet and IndexedMap to deal with key-value pairs in various ways.

### Changed

#### org.ojalgo.optimisation

- Changed how the IntegerSolver instantiates its ForkJoinPool; using Java 9's more expressive constructor if it's available.
- Modifications to the parameter scaling functionality of ExpressionsBasedModel

### Deprecated

#### org.ojalgo.type

- Everything, previously existing, in the org.ojalgo.type.keyvalue package has been deprecated. Instead there is a new interface EntryPair, as well as a collection of implementations, that replace it. The functionality of the old and new stuff only partially overlap. There are also matching classes EntryList, EntrySet and others.

### Fixed

#### org.ojalgo.matrix

- Fixed a problem in SparseStore when concurrently adding different elements
- Reviewed and potentially fixed various problems regarding matrix multiplication with more Than `Integer.MAX_VALUE` elements.

#### org.ojalgo.optimisation

- Fixed a problem where `time_abort` would be ignored if the solver had found a feasible solution. (In that case it would only check `time_suffice`.)

### Removed

#### org.ojalgo.structure

- The all `int` version of the `Structure2D.index(...)` method. With larger 2D structures this would overflow.


## [48.1.0] – 2020-01-15

### Changed

- A number of minor changes to improve interoperability with other JVM languages. Essentially tried to remove all cases with public methods declared in non-public abstract classes.

#### org.ojalgo.array

- Reviewed equals() and hashCode() implementations for most classes
- Explicitly/correctly implemented doubleValue(long) and floatValue(long) methods in more classes

#### org.ojalgo.type

- It is now possible to "stop" and "reset" the Stopwatch with a single method call.

### Fixed

#### org.ojalgo.array

- A case of infinitite loop with (some) fillOne(...) methods


## [48.0.0] – 2019-11-24

### Added

- Improved support for float throughout the library, and specifically added matrices with float elements.

#### org.ojalgo.algebra

- ScalarOperation has been extended with support for float arguments.

#### org.ojalgo.function

- New special functions: beta (complete, incomplete and regularized), gamma (logarithmic), Hypergeometric and Pochhammer symbol. Inluding complex valued variants where applicable. The complete gamma function existed previously, and the upper/lower incomplete gamma functions are only implemented for the integer case.
- All the function interaces now have float specific methods.

#### org.ojalgo.matrix

- There is a new float based matrix store implementation, Primitive32Store.

#### org.ojalgo.random

- The `getDistribution()` method in the TDistribution is now implemented for the general case. Previously it was only implemented for a few distinct degrees of freedom.

### Changed

- Generic declarations in interfaces and abstract classes (everywhere) that used to be `<N extends Number>` are now `<N extends Comparable<N>>`. Code that extends/implements ojAlgo classes and interaces will most likely need to be updated. Simple usage may not require any changes at all. Please note that `java.lang.Number` is NOT `Comparable` but all the speciic subclasses are.
- Everything (classes/interfaces, constants...) named "Primitive" -something now separates between "Primitive32" and "Primitive64".

#### org.ojalgo.matrix

- PrimitiveDenseStore has been renamed Primitive64Store (and there is now also a Primitive32Store). GenericDenseStore was also renamed GenericStore. Likewise PrimitiveMatrix is repalced by Primitive64Matrix and Primitive32Matrix.

#### org.ojalgo.scalar

- ComplexNumber and Quaternion are now final. That means there are no longer special normalised subclasses (no Versor).

#### org.ojalgo.structure

- The methods in the Mutate*D.Fillable interaces that take a NullaryFunction as input has changed the generic declaration from `NullaryFunction<N>` to `NullaryFunction<?>`.
- Reftactoring of the Factory*D interfaces.


## [47.3.1] – 2019-09-29

### Added

#### org.ojalgo.function

- New special function utility class PowerOf2. It replaces what was in PrimitiveMath, made some improvements and addition and added support or 'int' (used to be only 'long').

### Changed

#### org.ojalgo.matrix

- The multithreaded implementations of aggregateAll in PrimkitiveDenseStoree and GenericDenseStore are removed.

#### org.ojalgo.optimisation

- The iterative version of the ActiveSetSolver now enforce an iterations limit on its internal subsolver.

#### org.ojalgo.structure

- The stream(boolean) methods of ElementView, RowView and ColumnView are deprecated and replaced with a simple stream() method. You no longer have the option to use parallel streams.

### Deprecated

#### org.ojalgo.function

- The merge functionality of AggregatorFunction is deprecated.
- Everything related to "power of 2" has been deprecetd in PrimitiveMath. 
- FunctionUtils has been deprecated. Everything in it has been moved elsewhere – mostly to MissingMath.

### Fixed

- The compareTo method of CalendarDateDuration didn't work when the unit of either instances was "nanos".


## [47.3.0] – 2019-08-08

### Changed

#### org.ojalgo

* The `OjAlgoUtils.ENVIRONMENT` can now be modified to limit the parallelism of ojAlgo.

#### org.ojalgo.algebra

* Added a power(int) method to the Operation.Multiplication interface.

#### org.ojalgo.array

* The package org.ojalgo.array.blas has been renamed org.ojalgo.array.operation
* The utility classes Raw1D, Raw2D and RawAnyD have been removed and their contents moved to various classes in the new package org.ojalgo.array.operation
* Everything in org.ojalgo.matrix.store.operation has been moved to org.ojalgo.array.operation

#### org.ojalgo.data

* Added a variant of the covariances method in DataProcessors that take `double[]...` as input.

#### org.ojalgo.function

* Refactoring in the org.ojalgo.function.multiary package including (api-breaking) name changes to some interfaces and classes. The previous QuadraticFunction has been renamed PureQuadraticFunction, and CompoundFunction renamed QuadraticFunction. Further there is now both a LinearFunction and an AffineFunction.

#### org.ojalgo.matrix

* Various deprecations in MatrixStore.LogicalBuilder and the corresponding LogicalBuilder:s of PrimitiveMatrix, ComplexMatrix & RationalMatrix. Everything in the LogicalBuilder:s are now either defined in org.ojalgo.structure.Structure2D.Logical or deprecated.
* Tweaked the isSolvable() method implementations of the Cholesky decompositions to return `true` slightly less often.
* The debug logging of the iterative solvers now output the relative error at each iteration.
* Implemented the power(int) method defined in Operation.Multiplication.
* New method getCovariance in the SingularValue interface
* Q1 and Q2 in the SingularValue decomposition have been renamed U and V to match denominations commonly used elsewhere. In Bidiagonal Q1 and Q2 have been renamed LQ and RQ.
* New MatrixStore implementation DiagonalStore to be used for diagonal, bidiagonal and tridiagonal matrices. Replaces two different previous (package private) implementations.
* MatrixStore.Factory has a new method makeDiagonal(...)
* MatrixStore.LogicalBuilder has new implementations for the diagonal(), bidiagonal(boolean) and tridiagonal() methods.
* Some improvements to TransposedStore – more efficient use of the underlying store. Particular in the case when it is a RawStore.
* Some general cleanup/refactoring among the Eigenvalue related code.
* Added support for generalised eigenvalue problems.
* Fixed a bug in RawStore - visitRow/Column were interchanged
* Everything in org.ojalgo.matrix.store.operation has been moved to org.ojalgo.array.operation

#### org.ojalgo.optimisation

* Minor rounding/precision related change to how ExpressionsBasedModel receives the solution from the solver and then returns it. The `options.solution` property is now enforced.
* Internal refactoring of ConvexSolver and its subclasses. This includes changes in behaviour (handling of not-so-convex or otherwise difficult problems).
* The IntegerSolver now uses its own ForkJoinPool instance rather than the default `commonPool()`. The parallelism is derived from `OjAlgoUtils.ENVIRONMENT`.
* Internal refactoring related to the LinearSolver.Builder as well as the ConvexSolver.Builder.

#### org.ojalgo.random

* SampleSet can now swap in a `double[]`

#### org.ojalgo.scalar

* Implemented the power(int) method defined in Operation.Multiplication.

#### org.ojalgo.structure

* Additions to Structure2D.Logical (Moved definitions from MatrixStore.LogicalBuilder to here).
* Refactoring to Factory1D, Factory2D and FactoryAnyD – makeZero(...) is renamed make(...) and everything else is moved to a nested subinterface Dense.


## [47.2.0] – 2019-05-03

### Changed

#### org.ojalgo.data

* Renamed DataPreprocessors to DataProcessors, and added methods to create a covariance matrix from an SVD.

#### org.ojalgo.function

* Added a couple more utilities to MissingMath

#### org.ojalgo.matrix

* New LU decomposition implementation that is faster for small matrices.
* Fixed a bug related to solving equation systems and inverting matrices using SingularValue at certain matrix sizes.
* Renamed checkAndCompute to checkAndDecompose in the MatrixDecomposition.Hermitian interface
* Extended the MatrixStore.LogicalBuilder rows() and columns() methods to allow for negative indexes that refer to all zero rows/columns.
* New more efficient implementation of MatrixStore.LogicalBuilder.diagonal() data structure.
* The MatrixDecomposition interface now extends Structure2D so that you can get the size/shape of the original matrix.
* Additions to the MatrixDecomposition.RankRevealing interface. It is now possible to estimate the rank using a custom threshold. Also reworked all code related to estimating rank (in all implementations of that interface).

#### org.ojalgo.netio

* New funcion to generate random strings of ASCII characters, of specified length.

#### org.ojalgo.optimisation

* The optimisation model parameter scaling functionality has been tweaked to be more in line with the improved "rank revealing" of matrices.
* Minor improvements to ConvexSolver

#### org.ojalgo.structure

* The Stream2D interface now has methods operateOnColumns(...) and operateOnRows(...)


## [47.1.2] – 2019-04-23

### Changed

#### org.ojalgo.matrix

* Fixed bug related to LDL – stackoverflow if you called isSolvable() on some LDL instances.
* Various tweaks and cleanup with MatrixDecompostion:s


## [47.1.1] – 2019-04-12

### Changed

#### org.ojalgo.constant

* The stuff that was deprecated with v47.1.0 are now removed. (Keeping it around may cause problems with some IDE:s) Just update your import statements to org.ojalgo.function.constant rather than org.ojalgo.constant.

#### org.ojalgo.data

* Additions and improvements to DataPreprocessors, but they're now column oriented only.

#### org.ojalgo.matrix

* The ElementsConsumer interface has been renamed TransformableRegion. This is an intermediate definitions interface - subinterfaces and concrete implementations are not affected other than with their implements and extends declarations.

#### org.ojalgo.structure

* The interfaces Mutate1D.Transformable, Mutate2D.Transformable and MutateAnyD.Transformable introduced with v47.1.0 are removed again – bad idea.
* The Stream1D, Stream2D and StreamAnyD each got a new method named operateOnAny that takes a Transformation?D as input.
* The Mutate1D.ModifiableReceiver, Mutate2D.ModifiableReceiver and MutateAnyD.ModifiableReceiver each got a new method named modifyAny that takes a Transformation?D as input.


## [47.1.0] – 2019-04-09

### Changed

#### org.ojalgo.constant

* Everything in this package has been moved to org.ojalgo.function.constant

#### org.ojalgo.data

* New package that currently only contains an (also new) class DataPreprocessors. The intention is that this is where various data preprocessors utilities will go.

#### org.ojalgo.function

* New package org.ojalgo.function.special with currently 4 new classes: CombinatorialFunctions, ErrorFunction, GammaFunction and MissingMath.
* New package org.ojalgo.function.constant with constants related to doing basic maths on different types.
* Moved constants defined in various classes to the new org.ojalgo.function.constant package, and deprecated a ffew others that will be made private.

#### org.ojalgo.matrix

* Fixed a problem with one of the Eigenvalue implementations - it would check for symmetric/hermitian but then failed to make use of the results.
* Fixed a problem with some of the Eigenvalue implementations regarding ordering of the eigenvales/eigenvectors – they were not always ordered in descending absolut order (used to consider the sign).
* The interface TransformationMatrix has been removed. Partly this functionality has been revoked, and partially replaced by the new Transformation2D interface.

#### org.ojalgo.optimisation

* Refactoring of the presolvers. Among other things there are now presolvers that perform integer rounding. Previously existing presolvers have also been improved. There is also a new presolver that removes (obviously) redundant constraints.
* Modified what happends when you relax an integer model. Now the variables are kept as integer variables, but the model set a flag that it is relaxed. This means the presolvers can now make use of the integer property and thus perform better.
* The MPS file parser, MathProgSysModel, has been modified to not strictly use field index ranges, but instead more freely interpret whitespace as a delimiter. This is in line with commonly used MPS format extensions and allows ojAlgo to correctly parse/use a larger set of models. Further MathProgSysModel is no longer a model – it no longer implements Optimisation.Model. This should/will be a model file parser, and nothinng else.
* Major extension and refactoring of optimisation test cases. In particular the test cases in ojAlgo are now available to the various solver integration modules in ojAlgo-extensions.
* When adding a solver integration to ExpressionsBasedModel it is now possible to differentiate between preferred and fallback solvers - addIntegration() has been replaced with addPreferredSolver() and addFallbackSolver().
* Fixed a concurrency related problem with the sparse simplex solver.
* There is now an options 'options.sparse' that control if sparse/iterative solvers should be favoured over dense/direct solvers, or not.
* Tweaking of ConvexSolver internals – several small changes that in combination makes a big difference on some numerically challenging problems.
* Fixed a bug in ConvexSolver (ActiveSetSolver) that caused the `suffice` stopping conditions to not be considered since the state was set to APPROXIMATE raher than FEASIBLE.

#### org.ojalgo.random

* New Cauchy distribution RandomNumber.
* Partial implementation of Student's TDistribution
* Deprecated the RandomUtils class and moved its various methods to classes in the new org.ojalgo.function.special package.
* For continuous distributions the getProbability methods has been renamed getDensity.
* Minor performance improvement to SampleSet when calling getStandardDeviation() repeatedly.

#### org.ojalgo.structure

* New interfaces Transformation1D, Transformation2D and TransformationAnyD as well as Mutate1D.Transformable, Mutate2D.Transformable and MutateAnyD.Transformable. The Transformation?D interfaces are functional. With them you can write custom "mutators" that can be used on everything that implements the Transformable interfaces.
* The interfaces Access1D.Elements, Access1D.IndexOf, Access2D.Elements, Access2D.IndexOf, AccessAnyD.Elements and AccessAnyD.IndexOf have been deprecated.


#### org.ojalgo.type

* Additions to Stopwatch that make it easier to compare with time limits in various forms.


## [47.0.0] – 2018-12-16

### Changed

#### org.ojalgo.array

* SparseArray: It is now possible to visit the nonzero elements in an index range with a functional callback interface - you can have a lambda called by each nonzero element in a range.

#### org.ojalgo.matrix

* The BasicMatrix interface has been removed. More precisely it has been merged with the abstract package private class AbstractMatrix (and that class was then renamed BasicMatrix). Further all supporting (nested) classes and interfaces as well as the MatrixFactory class has been refactored in a similar way. The various matrix implementations (PrimitiveMatrix, ComplexMatrix, RationalMatrix and QuaternionMatrix) are now entirely self-contained - not generic in any way.
* The MatrixUtils class has been deprecated. Everything in it has been moved to other (different) places. No features or functionality are removed.
* Reshuffled the declarations in Mutate1D, Mutate2D and MutateAnyD. Nothing is removed. This only affects those doing low-level ojAlgo programming.
* Internal refactoring and performance improvements in SparseStore.

#### org.ojalgo.netio

* Complete rewrite of ResourceLocator. It can still be used the same was as before (roughly the same API for that) but it now also support more advanced usage. ResourceLocator has taken steps towards becoming an "http client" with support for cookies, sessions, requests and responses.
* New interface BasicLogger.Printable to be used by classes that need detailed debug logging.

#### org.ojalgo.optimisation

* Iterations and time limits are now enforced for the LP solver. (Only worked for the QP and MIP solver before.)
* Changed how the initial solution, extracted from the model and supplied to the solvers, is derived. This primarily affects the ConvexSolver.
* Changed how the ConvexSolver utilises the supplied initial solution to derive a better set of initially active inequalities.
* Modified the ConvexSolver/ActiveSetSolver behaviour regarding failed subproblems and iteration limits. Re-solving a failed subproblem now counts as a separate iteration, and iteration and time limits are enforced when determining if a failed subproblem should be re-solved or not.
* ConvexSolver validation is now slightly less strict. (Tiny negative eigenvalues are now allowed.)

#### org.ojalgo.series

* The ´resample´ methods have been removed from the NaturallySequenced interface. Resampling is now only possible with the CalendarDateSeries implementation.

#### org.ojalgo.type

* Refactoring to CalendarDate, CalendarDateUnit and CalendarDateDuration; simplified implementations that are better aligned with the java.time classes.


## [46.3.0] – 2018-10-12

### Changed

* Now builds a separate test-jar artefact. It contains a test utilities class that can be used by libraries that extend ojAlgo to help test some ojAlgo specific types.
* Added a main method in org.ojalgo.OjAlgoUtils that output info about the environment.

#### org.ojalgo.matrix

* The BasicMatrix interface has been deprecated!!! The various implementations will remain - all of them - but you should use those implementations directly/explicitly rather than the interface.


## [46.2.0] – 2018-10-04

### Changed

Nothing in ojAlgo implements Serializable - a few odd classes used to declare that they did, but serialization has never been supported.

#### org.ojalgo.matrix

* Fixed a bug related to transposing ElementConsumer/Supplier
* Performance improvements on some SparseStore operations

#### org.ojalgo.netio

* Refactored the various IDX.print(...) methods

#### org.ojalgo.structure

* Access1D no longer extends Iterable. To iterate over the elements use `elements()`.


## [46.1.0] – 2018-09-17

### Changed

#### org.ojalgo.ann

* Refactoring, tuning and improvements.

#### org.ojalgo.array

* The Array1D, Array2D and ArrayAnyD factories now have specific makeSparse(...) methods. Previously the makeZero(...) methods would automatically switch to creating sparse internals when it was large enough. Users were not aware of this (didn't want/need sparse) and performance was very poor.

#### org.ojalgo.netio

* New class IDX with utilities to read, parse and print contents of IDX-files. (To access the MNIST database of handwritten digits: http://yann.lecun.com/exdb/mnist/)

#### org.ojalgo.scalar

* A new abstract class, ExactDecimal, to help implement exact decimal numbers (fixed scale) as well as an example implementation Money.

#### org.ojalgo.structure (previously org.ojalgo.access)

* Added default methods to get all primitive number types from Access1D, Access2D and AccessAnyD and to somewhat modified the ones in AccessScalar: `byteValue(), shortValue(), intValue(), longValue(), floatValue(), doubleValue()`.
* AccessAnyD now has a method `matrices()` that return a `Iterable<MatrixView<N>>`. On a multi-dimensional data structure you can iterate over its 2D (sub)matrices. Useful when you have a 3-dimensional (or more) data structure that is actually a collection of 2D matrices.


## [46.0.0] – 2018-08-19

### Changed

#### org.ojalgo.access

* package renamed org.ojalgo.structure

#### org.ojalgo.ann

* Rudimentary support for ArtificialNeuralNetwork. You can build, train and use feedforward neural networks.

#### org.ojalgo.array

* The BasicArray.factory(?) method has been removed. It should never have been public
* New indexOf(array, value) utility methods in Raw1D

#### org.ojalgo.constant

* New constants in BigMath and PrimitiveMath: TWO_THIRDS and THREE_QUARTERS

#### org.ojalgo.function

* New PredicateFunction interface.
* New PlainUnary interface.

#### org.ojalgo.matrix

* BigMatrix, BigDenseStore and ComplexDenseStore are removed. They were deprecated before - now they're actually gone!
* Fixed bug: The getEigenpair(int) method of the Eigenvalue interface threw an ArrayIndexOutOfBoundsException
* Fixed a couple of issues related to calculating the nullspace (using QR or SVD decompositions).
* Revised the BasicMatrix interface - cleaned up some old deprecated stuff.
* BasicMatrix.Builder interface has been renamed BasicMatrix.PhysicalBuilder and its feature set extended. In addition there is now a BasicMatrix.LogicalBuilder. Stuff that should be done via those builders are now deprecated in the main, BasicMatrix, interface.
* The various BasicMatrix implementations now implement Access2D.Collectable which allows them to be more efficiently used with MatrixDecomposition:s.

#### org.ojalgo.netio

* Improvements/extensions to the BasicParser interface - it is now possible to skip a header line.

#### org.ojalgo.optimisation

* New interface UpdatableSolver that will contain a selection of optional methods to do in-place updates of solvers. Currently there is only one such method - fixVariable(?).
* New class ExpressionsBasedModel.Intermediate used by the IntegerSolver to exploit the capabilities exposed by UpdatableSolver.
* Many thing internal to the IntegerSolver (MIP solver) have changed. In general things are cached, re-used and updated in-place more than before.
* New option 'mip_defer' that control an aspect of the branch-and-bound algorithm in IntegerSolver. (Read its javadoc.)

#### org.ojalgo.scalar

* There is now a ComplexNumber.NaN constant.

#### org.ojalgo.structure (previously org.ojalgo.access)

* New default methods aggregateDiagonal(..), sliceDiagonal(...), visitDiagonal(...), fillDiagonal(...) and modifyDiagonal(..) targeting the main diagonal.
* New default methods in Factory2D to make it easier to create 2D-structures of single rows or columns.
* Mutate2D.BiModifiable now (again) extends Mutate2D.Modifiable and defines additional methods modifyMatchingInRows(...) and modifyMatchingInColumns(...)

#### org.ojalgo.type

* New class ObjectPool
* The generics type parameter of NumberContext.Enforceable changed from `<N extends Number>` to `<T>`.


## [45.1.0] – 2018-04-13

### Changed

#### org.ojalgo.access

* 3 new interfaces Structure2D.ReducibleTo1D, StructureAnyD.ReducibleTo1D and StructureAnyD.ReducibleTo2D
* Most (all) of the *AnyD interfaces got new or updated methods "set" methods: aggregateSet(...), visitSet(...), fillSet(..), modifySet(...), sliceSet(...)
* New functional interface Structure1D.LoopCallback to be used when iterating through a set of subloops.

#### org.ojalgo.array

* Array1D now implements Access1D.Aggregatable
* Array2D now implements Access2D.Aggregatable as well as Structure2D.ReducibleTo1D
* ArrayAnyD now implements AccessAnyD.Aggregatable as well as StructureAnyD.ReducibleTo1D and StructureAnyD.ReducibleTo2D
* Additions or cleanup of the various methods relating subsets of elements: aggregateSet(...), visitSet(...), fillSet(..), modifySet(...), sliceSet(...)
* Fixed a bug regarding fillAll(...) on a SparseArray - it didn't fill all, just the currently set (already existing) elements. (Performing fillAll on a SparseArray is stupid.)

#### org.ojalgo.function

* New aggregator function AVERAGE. (The Aggregator enum has a new member, and the AggregatorSet class has new method.)

#### org.ojalgo.matrix

* BasicMatrix now implements Structure2D.ReducibleTo1D
* Improved firstInRow/Column and limitOfRow/Column logic of AboveBelowStore and LeftRightStore.
* MatrixStore now implements Structure2D.ReducibleTo1D. The rows/columns are reduced to ElementSupplier:s so you can continue working with the numbers before supplying the elements to some ElementsConsumer.

#### org.ojalgo.netio

* New class LineSplittingParser - a very simple csv parser
* New class TableData - used to create a "table" of values that can then be exported to a csv file.


## [45.0.0] – 2018-03-30

### Changed

>Switced to using JUnit 5!

#### org.ojalgo.access

* Methods Access1D.wrapAccess1D(...) has been renamed simply Access1D.wrap(...), and similarly Access2D.wrap(...)
* Add/restore fillMatching(...) methods to the Mutate1D.Fillable interface.

#### org.ojalgo.function

* New method getLinearFactors() in MultiaryFunction.TwiceDifferentiable that returns the gradient at 0.

#### org.ojalgo.matrix

>> ###### **Major Changes!!**

* Changed matrix multiplication code to be better on modern hardware & JVM:s (not fully verified to be better).
* Everything "Big" has been deprecated: BigMatrix, BigDenseStore and everything else using BigDecimal elements. This is intended to be replaced by the new RationalNumber based implementations. 
* The ComplexNumber related code (all of it) has been refactored/generalised to handle any Scalar implementation (ComplexNumber, RationalNumber, Quaternion and any other future implementations). ComplexDenseStore has been deprecated and replaced by GenericDenseStore<ComplexNumber>.
* New interfaces MatrixTransformation and MatrixTransformation.Transformable - an attempt to unify matrix transformation implementations.
* New package org.ojalgo.matrix.geometry containing mutable 3D vector math classes.
* Fixed a bug with sparse matrix multiplication – in some cases the result was wrong (depending on the internal structure of the nonzero elements). The bug was actually in the SparseArray class.
* Fixed a bug with incorrect pseudoinverse in RawSingularValue.
* Fixed correct sign on determinant in QR decompositions

#### org.ojalgo.netio

* Added default methods to BasicLogger.Printer to simplify creating custom implementations.

#### org.ojalgo.optimisation

* Added new methods getUnadjustedLowerLimit() and getUnadjustedUpperLimit() to the Variable and Expression classes.
* Optimisation.Options now allow to specify a solver specific configurator method. This is useful when creating 3:d party solvers.
* Experimental support for Special Ordered Sets (SOS) in ExpressionsBasedModel.
* Variable:s are now ordered (compared using) their indices rather than their names.
* New variants of addVariable() and addExpression() methods that don't require you to supply an entity name. (A name is generated for you.)
* Changes to presolver and validation code. Fixed a whole bunch of problems, mainly related to rounding errors.
* Refactoring in the IntegerSolver. It should now be more memory efficient. Also, somewhat, modified the branching strategy.
* Added the possibility to get progress logging from the solvers (Currently only implemented in IntegerSolver). `model.options.progress(IntegerSolver.class);`

>> **API breaking!**

* The 'slack', 'problem', 'objective' and 'integer' properties of Optimisation.Options have been unified and replaced by a new property 'feasibility'.

#### org.ojalgo.random

* It is now possible to setSeed(long) on any RandomNumber and Random1D instance.

#### org.ojalgo.scalar

* RationalNumber has been re-implemented using primitive long and numerator and denominator (they used to be BigInteger).
* RationalNumber can now be instatiated from a double without creating any objevts other than the resulting RationalNumber instance. There is also an alternative implementation using rational approximation.

#### org.ojalgo.type

* New TypeContext implementation, named TemporalContext, to handle the classes from Java's new date time API. The older DateContext is still available.
* Bug fixed in a NumberContext factory method - getPercent(int,Locale)


## [44.0.0] – 2017-09-27

### Changed

#### org.ojalgo.access

* Deprecated AccessUtils. All the various utility methods have been moved to other places - primarily to the Acess1D, Access2D or AccessAnyD interfaces.
* The generic declaration of the IndexMapper interface has been changed from <T extends Comparable<? super T>> to simply <T>, and it is now a nested interface of Structure1D. Similarly there are now nested interfaces RowColumnMapper and ReferenceMapper in Structure2D and StructureAnyD respectively.
* The ElementView1D interface no longer extends ListIterator, but only Iterator. Instead it now extends Spliterator, and there is now a metod stream(boolean).
* The Mutate1D interface now declares a method reset() that should reset the mutable structure to an (all zeros) initial state.
* The Factory_D interfaces now has new variants of the makeZero(...) and makeFilled(...) methods that take Structure_D instances as input.

#### org.ojalgo.array

* Deprecated ArrayUtils. All the various utility methods have been moved to other places - primarily to the new Raw1D, Raw2D or RawAnyD classes. (ArrayUtils was split into Raw1D, Raw2D and RawAnyD.)

#### org.ojalgo.concurency

* The DivideAndConquer class now has a limit on the total number of threads it will create. (If a program had multiple threads that each invoked some multithreaded part of ojAlgo, the total number of threads would multiply and grow out of control.)

#### org.ojalgo.constant

* New constant GOLDEN_RATIO

#### org.ojalgo.finance

* This entire package has been moved to the ojAlgo-finance repository/project/artefact !!!
* Fixed a bug related to downloading historical data from Google and/or Yahoo Finance. When parsing the initial header line failed it was still translated to an actual data item with all zero values at a default/dummy date.
* New version of YahooSymbol that works with Yahoo Finance's changes. (They deliberately changed/broke the previously existing method of downloading.)

#### org.ojalgo.matrix

* org.ojalgo.matrix.task.TaskException has been removed and replaced with org.ojalgo.RecoverableCondition.
* org.ojalgo.matrix.MatrixError has been removed and replaced with various standard java.lang.RuntimeException subclasses instantiated via factory methods in org.ojalgo.ProgrammingError.
* New interface MatrixDecomposition.RankRevealing that define two methods: getRank() and isFullRank(). Several of the existing decompositions now implement this interface. This also caused a review of the implementations of the isSolvable() method of the MatrixDecomposition.Solver interface.
* Deprecated isSquareAndNotSingular() of the LU interface.
* Improved the multiplication code of SparseStore, ZeroStore and IdentityStore. In particular sparse matrix multiplication is now parallelised.
* Moved (deprecated) the matrix size thresholds methods from org.ojalgo.matrix.MatrixUtils to org.ojalgo.matrix.store.operation.MatrixOperation.
* Altered the RowsSupplier and ColumnsSupplier classes to (always) use sparse rows/columns.

#### org.ojalgo.netio

* The parse(String) method of BasicParser now declares to throw a RecoverableCondition. Failure to parse an individual line now just results in that line being skipped, and the process moves on to the next line.
* The ResourceLocator class has been refactored. Essentially it's a URI/URL builder and it is now implemented using the builder pattern. The changes are API breaking this class is rarely used directly. It is mostly used indirectly via GoogleSymbol and YahooSymbol, and those classes' public API:s are intact.

#### org.ojalgo.optimisation

* Improved the ConvexSolver to better handle cases with not positive definite and/or rank deficient covariance matrices (the quadratic term).
* Improved the IntegerSolver to better handle cases with problem parameters with significant magnitude differences (it affected the branching strategy unfavourably).
* Fixed a problem with debug printing in the IntegerSolver.
* Refactored major parts of the LinearSolver. Among other things the internal data structures are now sometimes sparse depending on the problem size (and sparsity).
* Refactored parts of the ConvexSolver to make better use of sparsity (and other things).

#### org.ojalgo.series

* The declaration of the resample(...) methods of CalendarDateSeries have been moved to the BasicSeries.NaturallySequenced interface with generalised signatures.
* The TimeSeriesBuilder can now be configured using CalendarDate.Resolution rather than only CalendarDateDuration.

#### org.ojalgo.type

* New Stopwatch class
* The CalendarDate constructor with a String argument/parameter now declares to throw a RecoverableCondition.
* NumberContext now has specific format(double) and format(long) methods, and now formats decimals with a variable number of fraction digits.
* NumberContext now has new compare(double,double) and compare(float,float) that are alternatives to the compare(...) methods in Double and Float - the only difference is that these return 0 when the two input args are ==.


## [43.0.0] – 2017-04-22

### Changed

* It is now possible to turn off warnings related to missing hardware profiles. Set a system property 'shut.up.ojAlgo' to anything, not null, and you won't see those warnings. (It would be must better if you contributed your hardware profile to ojAlgo.)

#### org.ojalgo.access

* Added new interfaces Access_D.Collectable to be used as super interfaces to the Stream_D interfaces, and used as input parameter type for matrix tasks and decompositions. The new interfaces interacts with the Mutate_D.Receiver interfaces and to some extent replaces the Supplier_D interfaces removed with v42.
* There's a new package private interface FactorySupplement used as a common superinterface to the Facory_D interfaces. It declares methods that give access to FunctionSet, AggregatorSet and Scalar.Factory instances - all 1D, 2D and AnyD factories now have this.
* The Stream_D interfaces got some new utility variants of operateOnAll-methods.
* New interfaces Mutate_D.Mixable that allow aggregating individual elements using the supplied binary "mixer" function.
* New interface Mutate1D.Sortable

#### org.ojalgo.array

* Addedd a Collector (Java 8 streams) that creates NumberList instances.
* Deprecated all previously existing factory methods in NumberList, LongToNumberMap and SparseArray. They are replaced with new alternatives (1 each). The new factories are configurable using builder pattern.
* SegmentedArray now package private. If you had explicit references to this class you have a compilation error. Switch to using some of the BasicArray pr DenseArray factories. If necessary things will be segmented for you.
* BufferArray is now abstract and has two package private subclasses DoubleBufferArray and FloatBufferArray. You instantiate them via factories in BufferArray.

#### org.ojalgo.finance

* Yahoo now requires to use https rather http when downloading historical financial data. Both YahooSymbol and GoogleSymbol now use https.

#### org.ojalgo.function

* Two new additions to FunctionSet - "logistic" and "logit".

#### org.ojalgo.matrix

* Replaced all usage of ElementsSupplier as input parameter type with Access2D.Collectable.
* Removed all public/external usage of DecompositionStore and replaced it with PhysicalStore.
* Moved (deprecated) the various equals(...) and reconstruct(...) methods from MatrixUtils to the respective matrix decomposition interfaces.
* Deprecated Eigenvalue.getEigenvector(int) and replaced it with Eigenvalue.getEigenpair(int)
* Various internal improvements to the Eigenvalue and Singular Value implementations.
* Deprecated the Schur decomposition. Eigenvalue decompositions are of course still supported. It's just Schur "on its own" that is deprecated.

#### org.ojalgo.netio

* The default scheme of ResourceLocator is changed from http to https.  

#### org.ojalgo.optimisation

* Extremely large (absolute value) lower/upper limits on variables or expressions are now treated as "no limit" (null).
* Extremely small (absolute value) lower/upper limits on variables or expressions are now treated as exactly 0.0.

#### org.ojalgo.random

* Fixed a minor bug in SampleSet - calculations would fail when repeatedly using SampleSet with empty sample sets 

#### org.ojalgo.series

* Various refactoring to the BasicSeries implementations. There is also a new nested interface BasicSeries.NaturallySequenced and some declarations have been moved there.
* Added the concept of an accumulator that may be used to accumulate the values of multiple put operations on the same key.
* New class CoordinatedSet - a set of coordinated (same start, end & resolution) series.

#### org.ojalgo.tensor

* New package!
* New interface Tensor with an implementation and a factory method. Not much you can do with this yet - functionality will be expanded slowly.

#### org.ojalgo.type

* Refactoring and additions to CalendarDate, CalendarDateUnit and CalendarDateDuration. Among other things there is a now an interface CalendarDate.Resolution that both CalendarDateUnit and CalendarDateDuration implement.


## [42.0.0] – 2017-02-03

### Changed

#### org.ojalgo.access

* Added a method aggregateRange(...) to Access1D.Aggregatable and created new Access2D.Aggregatable and AccessAnyD.Aggregatable interfaces. Their set of methods now match what's available in the Visitable interfaces.
* The interfaces Consumer1D, Consumer2D, ConsumerAnyD, Supplier1D, Supplier2D and SupplierAnyD have been removed - they didn't add anything.
* New interfaces Stream1D, Stream2D and StreamAnyD. They're not real streams, they don't (yet) extend BaseStream, but are intended to be stream-like.
* New interfaces Mutate1D.Receiver, Mutate2D.Receiver and MutateAnyD.Receiver. They extend Mutate_D and all their nested interfaces respectively and extends Consumer. In part these are replacements for the removed Consumer_D interfaces.
* The Callback_D interfaces as well as the passMatching(...) methods in the Access_D and Mutate_D interfaces are deprecated. They're replaced by a collection of messages named loop_(...) in the Structure_D interfaces.
* The method indexOfLargestInDiagonal(long,long) in Access2D.IndexOf is deprecated and replaced by indexOfLargestOnDiagonal(long). The new alternative is restricted to work on the main diagonal only, but the returned index is easier to understand and use.

#### org.ojalgo.array

* PrimitveArray is now abstract but has 2 instantiable subclasses Primitive32Array and Primitive64Array.
* New factory methods in Array1D, Array2D and ArrayAnyD that can delegate to any BasicMatrix factory that you supply.
* NumberList now implements Access1D.Visitable.
* New package org.ojalgo.array.blas: The aim is to refactor the code base so that methods matching BLAS functionality should be moved to this new package.
* The Unsafe/off-heap array implementations have been moved to the new ojAlgo-unsafe project (part of ojAlgo-extensions).

#### org.ojalgo.constant

* The POWERS_OF_2 in PrimitiveMath were incorrectly calculated - it's fixed now. At the same time the type was changed from int[] to long[] and the number of entries extended.

#### org.ojalgo.finance

* New constructor in SimplePortfolio taking an array of double as input (representing individual asset weights).

#### org.ojalgo.function

* The AggregatorSet class has a new nethod get(...) that will return the correct AggregatorFunction for a specified Aggregator instance.
* BigAggregator, ComplexAggregator, PrimitiveAggregator, QuaternionAggregator and RationalAggregator all now extend AggregatorSet.
* All previously existing variations of getXXFunction(...) in Aggregator has been deprecated and are replaced by by 1 new variant.
* Added a (NumberContext) enforce method to the FunctionSet class. It returns a UnaryFunction that enforces a NumberContext on the the function's input argument.
* Added andThen(...) and compose(...) methods, where applicable, to all BasicFunction subinterfaces.

#### org.ojalgo.matrix

* Both BasicMatrix and MatrixStore now extends the new Access2D.Aggregatable rather than Access1D.Aggregatable.
* Tweaking of several of the matrix decomposition (and task) implementations to improve numerical stability.
* New classes RowsSupplier and ColumnsSupplier that can be instantiated from the PhysicalStore.Factory:s (experimental design)

#### org.ojalgo.type

* All previously existing variations of getXXFunction(...) in NumberContext has been deprecated and are replaced by by 1 new variant that takes a FunctionSet as input.
* New class NativeMemory used as single point to allocate, read or write native memory.


## [41.0.0] – 2016-11-13

### Changed

#### org.ojalgo.access

* Moved the modifyMatching(...) methods from Mutate1D.Modifiable to a new interface Mutate1D.BiModifiable and only those classes that absolutely need to (to preserve existing functionality) implements that new interface. (Potentially api-breaking, but most likely not.) There are also corresponding interfaces Mutate2D.BiModifiable and MutateAnyD.BiModifiable
* The fillMatching(..) methods in Mutate1D.Fillable are deprecated.
* New (functional) interfaces Callback1D, Callback2D & CallbackAnyD. The Access?D and Mutate?D interfaces have also gotten new default methods named passMathing(...) that makes use of those new interfaces.
* There's a new method elements() in Access1D that returns an Iterable of ElementView1D - it allows to iterate over the instance's element "positions" without actually extracting the elements (unless you explicitly do so). There a corresponding method in Access2D. That interface also has methods rows() and columns() that does similar things but with rows and columns.
* ElementView1D now implements ListIterator rather than Iterator.
* New interface IndexMapper translates back and forth between an arbitrary "key" and a long index. Among other things used to implement the new (time) series classes.

#### org.ojalgo.array

* The previously package private class ArrayFactory is now public, and the static factory instances of BigArray, ComplexArray, PrimitiveArray, QuaternionArray and RationalArray are now also public.
* There's been additions to the ArrayFactory regarding how to create sparse or segmented arrays.
* New class NumberList - essentially an "ArrayList" backed by ojAlgo's BasicArray hierarchy of classes.
* New class LongToNumberMap - a long -> Number map - backed by ojAlgo's array classes.
* The previously deprecated methods searchAscending() and searchDescending() are now actually deleted, but the corresponding sortAscending() and sortDescending() got new implementation and had their deprecations removed instead.

#### org.ojalgo.finance

* There is now a new class EfficientFrontier to complement MarkowitzModel. If you don't want/need to be able set constraints and/or a target return/variance (like you can with the MarkowitzModel) then this new class is more efficient. Particular in regards to reusing partial results when calculating several points along the efficient frontier.
* The MarkowitzModel class now has a method optimiser() that return an instance of Optimiser that enable turning validation and debugging of the underlying optimization algorithm on/off.
* It is now possible to normalize any FinancePortfolio to the precision and scale (NumberContext) of your choice.
* The optional "cleaning" functionality of FinanceUtils' toCorrelations(...) and toVolatilities(...) methods have been improved.
* The DataSource class now implements the new org.ojalgo.netio.BasicParser interface.

#### org.ojalgo.function

* Additions to FunctionSet: atan2, cbrt, ceil, floor & rint.
* Made sure ojAlgo consistently (internally) uses PrimitiveFunction rather than java.lang.Math directly
* Improved the BigDecimal implementations of sqrt, root and the new cbrt functions.

#### org.ojalgo.matrix

* The resolve methods in IterativeSolverTask.SparseDelegate and MutableSolver, respectively, now return double rather than void or MatrixStore<Double> - they return the magnitude of the solution error.
* The method factory() in ElementsSupplier is renamed (deprecated) physical(). In MatrixStore you now have methods logical() and physical() returning MatrixStore.LogicalBuilder and PhysicalStore.Factory respectively.
* The nested class org.ojalgo.matrix.decomposition.DecompositionStore.HouseholderReference has been moved to the org.ojalgo.matrix.transformation package. Further it is now an interface rather than a class.
* The method copyToBuilder() in BasicMatrix has been renamed copy()
* It is now possible to extract complex valued eigenvectors (actually having ComplexNumber elements) using the getEigenvetors() and getEigenvetor(int) methods.
* The eigenvalue array returned by getEigenvalues() is no longer required to always be sorted. If it is sorted or not is indicated by the isSorted() method.
* The solve(...) methods in MatrixDecomposition.Solver are renamed getSolution(...)

#### org.ojalgo.netio

* The 2 classes BufferedInputStreamReader and BufferedOutputStreamWriter have been removed - they didn't do anything other/more than the usual streams and reader/writer classes.
* The getStreamReader() method of ResourceLocator now simply return a Reader rather than a BufferedReader.

#### org.ojalgo.optimisation

* The model parameter rescaling feature of ExpressionsBasedModel has been modified. Previously it didn't work very well with extremely large or small model parameters. Now with very large or small model parameters the rescaling functionality is turned off.
* Improved ExpressionsBasedModel's presolve functionality to identify and handle some cases of unbounded and/or uncorrelated variables.

#### org.ojalgo.random

* Added quartiles to SampleSet: getQuartile1(), getQuartile2(), getQuartile3() and getInterquartileRange()

#### org.ojalgo.series

* New builder instances in the BasicSeries interface. If you use them they will return implementations, new to v41, backed by array classes from the org.ojalgo.array package. It is now possible to use just about any date/time related class as a time series key.
* The methods getDataSeries() and getPrimitiveValues() are deprecated, both replaced by the new method getPrimitiveSeries(). Further the modifyAll(UnaryFunction) method is deprecated. You should do modifications on the series returned by getPrimitiveSeries().


## [40.0.0] – 2016-06-20

### Changed

#### org.ojalgo.access

* The Access1D.Builder, Access2D.Builder and AccessAnyD.Builder interfaces have been removed. The API of the BasicMatrix builder have changed slightly as a consequence of this.
* Many of the nested interfaces within Access1D, Access2D and AccessAnyD have been moved/renamed to be normal top level interfaces (declared in their own files). Typically this just means that import, implements and extends declarations within ojAlgo have changed.
* New nested interface Access1D.Aggregatable defining a new method N aggregateAll(Aggregator)
* New methods in Access1D - dot(Access1D<?>) and daxpy(double,Mutate1D) that bring basic (primitive double) linear algebra functionality to any/all Access1D implementation. Those are very useful operations to "always" have available.

#### org.ojalgo.array

* It is now possible to specify the initial capacity (the number of nonzeros) of a SparseArray, and a SparseArray can now be emptied / reset to all zeros.

#### org.ojalgo.finance

* Fixed a bug that erroneously set null constraints (unbounded) to zero with the MarkowitzModel and PortfolioMixer classes. This was mostly a problem when defining custom constraints on MarkowitzModel instances with lower limits only (the upper limit was erroneously set to 0.0).
* Fixed a bug in MarkowitzModel: Portfolios with shorting allowed and a target return/variance were not always calculated correctly.

#### org.ojalgo.function

* Deprecated org.ojalgo.function.aggregator.AggregationResults as well as the snapshot() method of org.ojalgo.function.aggregator.AggregationFunction.

#### org.ojalgo.matrix

* There is a new interface BasicMatrix.Builder that specifies the API of the BasicMatrix builder. Previously this was specified by Access2D.Builder that is now removed. The API changed in that the various builder methods no longer return the builder instance, but void.
* Improved performance with sparse and/or structured matrices - refactored existing multiplication code to actually make use of the firstInRow/Column and limitOfRow/Column methods. (Also fixed a couple of bugs related to implementations of those methods.)
* New package org.ojalgo.matrix.task.iterative containing interative equation system solvers such as JacobiSolver, GaussSeidelSolver and ConjugateGradientSolver.
* Two new methods in MatrixStore.Builder - limits(int,int) and offsets(int,int) - that lets you treat a subregion of a matrix as a (full) matrix.
* Changes to BasicMatrix:
  * The method add(int,int,Number) has been removed. BasicMatrix instances are immutable! Use copyToBuilder() instead.
  * It now extends as much as possible from the org.ojalgo.access and org.ojalgo.algebra packages. Similar methods previously defined in BasicMatrix are now replaced by whatever is in the superinterfaces resulting in some (api-breaking) signature changes.
  * As much as possible has been moved up from BasicMatrix to the various interfaces in org.ojalgo.access
  * Lots of things have been deprecated to enabled changes (possible) changes in the next version.
* New matrix decomposition factory instances. There is now one factory interface for each of the matrix decompositions as well as standard instantiations for "BIG", "COMPLEX" and "PRIMITIVE".
* The method MatrixStore#multiplyLeft(Access1D) has been renamed premultiply(Access1D), and the signature of MatrixStore#multiply(Access1D) has changed to multiply(MatrixStore). That's because it is now declared in org.ojalgo.algebra.Opreation.Multiplication.
* The class MatrixStore.Builder has been renamed MatrixStore.LogicalBuilder and the method in MatrixStore that returned an instance of it has been renamed from MatrixStore.builder() to MatrixStore.logical(). Further the MatrixStore.LogicalBuilder#build() method has been deprecated in favor of get().
* Fixed accuracy problem with the SVD and pseudoinverse for larger matrices, as well as a problem that could cause indefinite iterations with the SVD decomposition.
* The multiply-method where you supply a target (product) matrix has changed signature. It now returns void, and the target is an ElementsConsumer rather than a PhysicalStore.
* SparseStore now implements ElementsConsumer.
* The signature of the MatrixTask factory methods have changed. You now have to specify boolean flags for symmetric/hermitian and positive definite independantly.

#### org.ojalgo.optimisation

* Improved ConvexSolver. It now has much better performance with larger models. Current tests indicate a 50x speed improvement on a model of roughly 4k variables. With smaller models, < 100 variables, there's no significant difference between the old and new versions. These are internal changes only, but "significant". All unit test pass, but you should expect some changed behaviour.
* Some internal modifications to LinearSolver.

#### org.ojalgo.series

* Fixed bugs in CoordinationSet related to pruning and resampling when the series did not have specified names.

#### org.ojalgo.type

* Renamed Colour to ColourData
* Fixed a bug in CalendarDate#toSqlDate(). The Date was 70 years off. (The bug was introduced in v39.)
* CalendarDate now implements Temporal
* CalendarDateUnit now implements TemporalUnit
* CalendarDateDuration now implements TemporalAmount


## [39.0.0] – 2015-11-28

### Changed

>Everything (wasn't much) that made use of code outside the JRE profile "compact1" has been removed from ojAlgo. In terms of library functionality nothing has been removed, but there could be incompatibilities.

#### org.ojalgo.access

* Each of Access1D, Access2D and AccessAnyD now has a new nested interface Settable. The "set" methods of the Fillable interfaces are moved to Settable. Fillable and Modifiable now both extend Settable. The Settable interface declares "add" methods to complement "set". The Fillable interface now declares a set of "fillMatching" methods (moved up from some lower level implementations).
* The structure() method of AccessAnyD is deprecated and replaced with shape() that does exactly the same thing.
* The previously package private interfaces Structure1D, Structure2D and StructureAnyD are now public.
* New interfaces Access1D.Sliceable, Access2D.Sliceable and AccessAnyD.Sliceable.

#### org.ojalgo.algebra

* New package containing abstract algebra interfaces. This doesn't add any new features to ojAlgo. It just formalises and unifies some of the definitions. There are interfaces for Group, Ring, Field, VectorSpace...

#### org.ojalgo.matrix

* BasicMatrix now extends NormedVectorSpace from the new algebra package.
* MatrixStore now extends NormedVectorSpace from the new algebra package.
  * The method scale(Number) is deprecated and replaced by multiply(Number).
  * Refactoring of the MatrixStore hierarchy (their methods) due to api changes caused by the new algebra package. There are some new implementations and methods have been moved up and down the hierarchy.
* The methods isLowerLeftShaded() and isUpperRightShaded() of MatrixStore are deprecated and replaced by firstInRow(int), firstInColumn(int), limitOfRow(int) and limitOfColumn(int).
* The roles of the ElementsConsumer and ElementsSupplier interfaces have been greatly expanded. ElementsSupplier is now a superinterface to MatrixStore and it gained additional features. The ElementsConsumer largely defines the extensions to MatrixStore that make out the PhysicalStore interface.
* Refactoring of the MatrixDecompostion hierarchy (the org.ojalgo.matrix.decomposition package):
  * The capabilities of the various decompositions have been factored out to new/separate interfaces.
  * Integrated/merged the decomposition implementations from JAMA. (They've always been part of ojAlgo, but they were now moved, renamed and refactored.)
  * Performance tuning.
  * Matrix decompositions can now accept ElementsSupplier:s as input.

>API-breaking!

* All MatrixStore implementations (except the PhysicalStore implementations) are now package private. All constructors, factory methods or instances are now either removed och made package private.
* There is a new MatrixStore.Factory interface (as well as implementations for BIG, COMPLEX and PRIMITIVE). Through this new factory, and the previously existing, MatrixStore.Builder, you can access all features available with/by the various MatrixStore implementations.
* The MatrixStore.Builder has been cleaned of any methods that would require calculations on the matrix elements.
* The method multiplyLeft now returns an ElementsSupplier rather than a MatrixStore (a MatrixStore is an ElementsSupplier and you get a MatrixStore from any ElementsSupplier by calling "get")
* Some methods defined in the MatrixDecomposition interface now take an ElementsSupplier as input rather than an Access2D or a MatrixStore.
* MatrixStore now extends Access2D.Sliceable.

>API-breaking!

* There is a new SparseStore class (a MatrixStore implementation)
* Additions to MatrixUtils that get/copy the real, imaginary, modulus and argument properties of ComplexNumber matrices into primitive double valued matrices.

#### org.ojalgo.netio

* Refactoring related to BasicLogger and CharacterRing. In particular it is now possible (easier) to use a CharacterRing as a buffering BasicLogger.Printer.

#### org.ojalgo.optimisation

* Fixed a problem where you could get a NullPointerException with debug logging in the ConvexSolver.
* Changed the behaviour of the ConvexSolver (ActiveSetSolver) initialisation so that it now initiates to the optimal solution of the linear part of the model rather than any other feasible solution.
* Improved the presolve functionality of ExpressionsBasedModel to identify and eliminate some degenerate constraints.
* Modified how the initial solution extracted from the ExpressionsBasedModel is composed. Variable constraints are now considered to ensure feasibility. This primarily effects how the ConvexSolver is initialised.
* It is now possible to register solver integrations with the ExpressionsBasedModel. In other words; it is now possible to use third party solvers with ojAlgo's modelling tools. We've already built a basic CPLEX integration. The plan is to build a couple more and to release them all as Open Source here at GitHub.
* Optimisation.Options.slack changed from 14,8 to 10,8 and the logic for how the ExpressionsBasedModel validates a solution changed slightly.
* The ConvexSolver is now deterministic! For many years the ConvexSolver (previously QuadraticSolver) incorporated an element of randomness to break out of possible indefinite cycles. With numerically difficult problems this "feature" could result in varying solutions between subsequent solves - confusing. This strategy has now been replaced by a deterministic one that seems to work equally well, and being deterministic it is obviously much better.
* Slightly modified how the model parameters are scaled before being sent to a solver.
* ExpressionsBasedModel now accepts presolver plugins. The existing presolve functionality has been refactored to plugin implementations that can be individually turned on/off. It is possible for anyone to write an additional plugin.
* Refactoring and deprecations in ExpressionsBasedModel. Among other things all the get/set-linear/quadratic-factor methods are deprecated. There simply called get/set now.
* All select-methods are deprecated and (will be) replaced by the new methods variables(), constraints() and bounds().

>API-breaking!

* The entire package org.ojalgo.optimisation.system has been deleted. Its functionality is now provided by the various solvers directly.

>API-breaking!

#### org.ojalgo.random

* SampleSet now has a method getStandardScore(index) that returns the normalized standard score (z-score) of that particular sample.
* It is now possible to swap/change the underlying data of a SampleSet using the swap(Access1D<?>) method.

#### org.ojalgo.scalar
* Scalar now extends the interfaces from the new algebra package
* Improved numerical accuracy of complex number division

>API-breaking!

* All public constructors are removed in favour of factory methods.

>API-breaking!


## [38.0.0]

### Changed

The first version to require Java 8!


## [37.0.0] / [37.1.0] / [37.1.1]

### Changed

The last version to not require Java 8! (Targets Java 7) No real new features compared to v36.

v37.1 contains a backport of the optimisation packages from the upcoming v38 (as it was 2015-01-31). It has a number of important improvements. Apart from that it is identical to v37, and still targets Java 7.
