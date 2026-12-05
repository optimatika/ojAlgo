/*
 * Copyright 1997-2026 Optimatika
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in
 * all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */
package org.ojalgo.optimisation.linear;

import static org.ojalgo.function.constant.PrimitiveMath.ONE;
import static org.ojalgo.function.constant.PrimitiveMath.ZERO;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Function;

import org.ojalgo.equation.Equation;
import org.ojalgo.netio.BasicLogger;
import org.ojalgo.optimisation.Equilibrator;
import org.ojalgo.optimisation.Optimisation;
import org.ojalgo.optimisation.Optimisation.Options;
import org.ojalgo.optimisation.integer.IntegerSolver;
import org.ojalgo.optimisation.linear.SimplexSolver.EnterInfo;
import org.ojalgo.optimisation.linear.SimplexSolver.ExitInfo;
import org.ojalgo.optimisation.linear.SimplexSolver.IterDescr;
import org.ojalgo.structure.Access1D;
import org.ojalgo.structure.Mutate1D;
import org.ojalgo.structure.Mutate2D;
import org.ojalgo.structure.Primitive1D;
import org.ojalgo.structure.Structure1D;
import org.ojalgo.type.EnumPartition;
import org.ojalgo.type.context.NumberContext;

/**
 * Abstract internal data structure shared by the simplex solver implementations. Holds the constraint matrix,
 * objective, variable bounds, basis partition, and current solution state needed to execute simplex
 * iterations.
 * <p>
 * Two concrete families extend this class:
 * <ul>
 * <li>{@link SimplexTableau} — stores the full (or sparse) simplex tableau explicitly. Used by
 * {@link SimplexTableauSolver}, and ({@link DenseTableau}) by {@link SimplexSolver} for small problems.
 * <li>{@link RevisedStore} — maintains the basis inverse in factored form via a {@link BasisRepresentation},
 * computing tableau elements on demand. Used by {@link SimplexSolver} and its subclasses (see
 * {@link #newStoreFactory(Options)}).
 * </ul>
 * Non-basic variables are partitioned into {@link ColumnState#LOWER}, {@link ColumnState#UPPER}, or
 * {@link ColumnState#UNBOUNDED}; basic variables are {@link ColumnState#BASIS}. The partition is updated on
 * each pivot.
 */
abstract class SimplexStore {

    enum ColumnState {

        /**
         * Basic variables
         */
        BASIS('B'),
        /**
         * Variables at their lower bound - may increase
         */
        LOWER('L'),
        /**
         * Used for unbounded variables that are not (yet) in the basis. Assigned value 0.0 and may either
         * increase or decrease.
         */
        UNBOUNDED('–'),
        /**
         * Variables at their upper bound – may decrease
         */
        UPPER('U');

        private final String myKey;

        ColumnState(final char key) {
            myKey = String.valueOf(key);
        }

        String key() {
            return myKey;
        }
    }

    /**
     * Restart the devex reference framework when the largest weight exceeds this, see
     * {@link #resetEdgeWeightsIfDegraded(double)}.
     */
    private static final double DEVEX_LIMIT = 1E8;
    /**
     * The devex weights are not updated when the pivot element is zero by this tolerance.
     */
    static final NumberContext DEVEX_PIVOT = NumberContext.ofScale(9);

    /**
     * The term of the variable at {@code index} in {@link #getStateHash()}: 0 if it is basic, otherwise the
     * SplitMix64 finaliser applied to 4 * index + {@link ColumnState#ordinal()}.
     */
    private static long hashState(final int index, final ColumnState state) {

        if (state == ColumnState.BASIS) {
            return 0L;
        }

        long hash = (4L * index + state.ordinal()) * 0x9E3779B97F4A7C15L;
        hash = (hash ^ hash >>> 30) * 0xBF58476D1CE4E5B9L;
        hash = (hash ^ hash >>> 27) * 0x94D049BB133111EBL;
        return hash ^ hash >>> 31;
    }

    /**
     * Unless {@link Options#sparse} says otherwise, chooses between the revised simplex
     * ({@link RevisedStore}) and the dense tableau ({@link DenseTableau}) based on the problem size (m*n) and
     * ratio (n/m), where m is the number of constraints and n the total number of variables (including slacks
     * and artificials). The revised store is used when the size is at least 150_000, the ratio at least 5, or
     * the size at least 30_000 with a ratio of at least 3.
     */
    static Function<LinearStructure, SimplexStore> newStoreFactory(final Options options) {

        return structure -> {

            if (Boolean.TRUE.equals(options.sparse)) {
                return new RevisedStore(structure);
            } else if (Boolean.FALSE.equals(options.sparse)) {
                return new DenseTableau(structure);
            }

            long size = structure.getProblemSize();
            double ratio = structure.getProblemRatio();

            if (size >= 150_000L || ratio >= 5.0 || size >= 30_000L && ratio >= 3.0) {
                return new RevisedStore(structure);
            } else {
                return new DenseTableau(structure);
            }
        };
    }

    private transient boolean myCachedOriginalBoundsValid = false;
    /**
     * Per-instance scratch for {@link #generateCutCandidates(boolean[], NumberContext, double)} when scaling
     * is active: model-variable bounds transformed back to original space (slack bounds copied through
     * unchanged). Invalidated by {@link #invalidateCachedOriginalBounds()} whenever the bounds change.
     */
    private transient double[] myCachedOriginalLowerBounds = null;
    private transient double[] myCachedOriginalUpperBounds = null;
    /**
     * Reverse map of {@link #excluded}: for column index {@code k}, holds the position in {@code excluded[]}
     * where {@code k} appears, or {@code -1} if {@code k} is currently in the basis. Used by
     * {@link RevisedStore#sliceBodyRow(int)} to provide O(1) {@code doubleValue(k)} on the returned view, and
     * by the row-wise PRICE. Built lazily by {@link #getExcludedReverseMap()}, patched by
     * {@link #updateBasis} and invalidated by {@link #invalidateExcludedReverseMap()} when the partition is
     * rebuilt ({@link #update}, {@link #resetBasis}).
     */
    private transient int[] myExcludedReverseMap = null;
    private transient boolean myExcludedReverseMapValid = false;
    private final double[] myLowerBounds;
    private final EnumPartition<SimplexStore.ColumnState> myPartition;
    private int myRemainingArtificials;
    /**
     * See {@link #getStateHash()}. Initially every variable is basic, and the hash is 0.
     */
    private long myStateHash = 0L;
    private final List<String> myToStringList = new ArrayList<>();
    private final double[] myUpperBounds;

    /**
     * Either the primal or dual devex edge weights, depending on the algorithm used. Sized so that it can
     * hold either.
     */
    final double[] edgeWeights;
    /**
     * Optional Ruiz-style scaling installed by the concrete store in
     * {@link #doneBuilding(Optimisation.Options)}. When non-null, the LP data has been scaled and
     * {@link #unscaleSolution(double[])} / {@link #unscaleDuals(double[])} map back to the original space.
     */
    Equilibrator<?> equilibrator = null;
    /**
     * excluded == not in the basis
     */
    final int[] excluded;
    /**
     * included == in the basis
     */
    final int[] included;
    /**
     * The number of constraints (upper, lower and equality)
     */
    final int m;
    /**
     * The number of variables totally (all kinds)
     */
    final int n;
    final LinearStructure structure;

    SimplexStore(final LinearStructure linearStructure) {

        super();

        structure = linearStructure;

        m = linearStructure.countConstraints();
        n = linearStructure.countVariablesTotally();

        myLowerBounds = new double[n];
        myUpperBounds = new double[n];

        excluded = Structure1D.newIncreasingRange(0, n - m);
        included = Structure1D.newIncreasingRange(n - m, m);

        myPartition = new EnumPartition<>(n, ColumnState.BASIS);

        myRemainingArtificials = linearStructure.nbArti;

        edgeWeights = new double[Math.max(m, n - m)];
    }

    @Override
    public String toString() {

        myToStringList.clear();

        for (int i = 0; i < myPartition.size(); i++) {
            myToStringList.add(myPartition.get(i).key());
        }

        return myToStringList.toString();
    }

    private final SimplexStore basis(final int index) {
        this.setState(index, ColumnState.BASIS);
        return this;
    }

    /**
     * Invalidate the cached original-space bounds used by
     * {@link #generateCutCandidates(boolean[], NumberContext, double)} when scaling is active. Called
     * whenever {@link #myLowerBounds} or {@link #myUpperBounds} are mutated.
     */
    private void invalidateCachedOriginalBounds() {
        myCachedOriginalBoundsValid = false;
    }

    /**
     * Invalidate {@link #myExcludedReverseMap}. Called when the partition is rebuilt ({@link #update},
     * {@link #resetBasis}); {@link #updateBasis} patches the map instead.
     */
    private void invalidateExcludedReverseMap() {
        myExcludedReverseMapValid = false;
    }

    private <S extends SimplexSolver> S newSolver(final BiFunction<Optimisation.Options, SimplexStore, S> constructor, final Optimisation.Options options,
            final int... basis) {
        this.doneBuilding(options);
        S solver = constructor.apply(options, this);
        if (basis.length > 0) {
            solver.basis(basis);
        }
        return solver;
    }

    /**
     * Sets the state of the variable at {@code index}, and updates {@link #getStateHash()}.
     */
    private void setState(final int index, final ColumnState state) {
        myStateHash ^= SimplexStore.hashState(index, myPartition.get(index)) ^ SimplexStore.hashState(index, state);
        myPartition.update(index, state);
    }

    /**
     * Translate a tableau body row from scaled space to original-space coefficients. For row i with basic
     * variable j_basic (caller must ensure j_basic is a model variable):
     *
     * <pre>{@code
     * row_orig[k] = primal.values[j_basic] / C_p[k] * row_scaled[k]
     * }</pre>
     *
     * where {@code C_p[k] = primal.values[k]} for model columns and {@code C_p[k] = 1 / dual.values[h]} for a
     * slack/artificial at home row {@code h = k - nbModelVars}. No-op when no scaling has been installed.
     */
    private Primitive1D unscaleBodyRow(final Primitive1D scaledRow, final int basicVar) {
        if (equilibrator == null) {
            return scaledRow;
        }
        final double[] primalScale = equilibrator.primal.values;
        final double[] dualScale = equilibrator.dual.values;
        final int nbModelVars = primalScale.length;
        // C_p[basicVar]: model column → primal.values; slack/artificial → 1 / dual.values[home]
        final double cBasic;
        if (basicVar < nbModelVars) {
            cBasic = primalScale[basicVar];
        } else {
            int homeRow = basicVar - nbModelVars;
            cBasic = homeRow < dualScale.length ? ONE / dualScale[homeRow] : ONE;
        }
        // The cut generator reads each entry once via doubleValue(k); a view that computes the unscaled
        // value on demand avoids a per-cut-row Primitive1D allocation and full-row copy.
        final int len = scaledRow.size();
        return new Primitive1D() {

            @Override
            public double doubleValue(final int k) {
                double v = scaledRow.doubleValue(k);
                if (v == ZERO) {
                    return ZERO;
                }
                if (k < nbModelVars) {
                    return v * cBasic / primalScale[k];
                }
                int homeRow = k - nbModelVars;
                if (homeRow < dualScale.length) {
                    return v * cBasic * dualScale[homeRow];
                }
                // Out of dualScale range (e.g. artificial beyond the row count); cK = 1.
                return v * cBasic;
            }

            @Override
            public void set(final int k, final double value) {
                throw new UnsupportedOperationException();
            }

            @Override
            public int size() {
                return len;
            }
        };
    }

    protected void pivot(final SimplexSolver.IterDescr iteration) {

        ExitInfo exit = iteration.exit;
        EnterInfo enter = iteration.enter;

        if (this.isArtificial(exit.column())) {
            --myRemainingArtificials;
        }

        this.updateBasis(exit.index, exit.to, enter.index);
    }

    /**
     * Directly set the internal (possibly shifted) bounds for a variable. For use by subclasses that manage
     * their own bound shifting.
     */
    protected void setBounds(final int index, final double lower, final double upper) {
        myLowerBounds[index] = lower;
        myUpperBounds[index] = upper;
        this.invalidateCachedOriginalBounds();
    }

    /**
     * Directly shift the internal bounds for a variable. For use by subclasses that implement shifting.
     */
    protected void shiftBounds(final int col, final double shift) {
        myLowerBounds[col] -= shift;
        myUpperBounds[col] -= shift;
        this.invalidateCachedOriginalBounds();
    }

    abstract void calculateDualDirection(ExitInfo exit);

    /**
     * Post-pivot processing: updates the basic solution and reduced costs after a pivot or bound flip.
     * Subclasses implement the mechanics appropriate to their representation.
     */
    abstract void calculateIteration(IterDescr iteration);

    abstract void calculatePrimalDirection(EnterInfo enter);

    /**
     * The simplex' constraints body (including the parts corresponding to slack and artificial variables).
     * Only for building: a store may release it in {@link #doneBuilding(Optimisation.Options)}, and then
     * throws {@link IllegalStateException} ({@link RevisedStore} does).
     */
    abstract Mutate2D constraintsBody();

    /**
     * The simplex' constraints RHS.
     */
    abstract Mutate1D constraintsRHS();

    abstract void copyBasicSolution(double[] solution);

    /**
     * The number of elements of the current dual direction (pivot row) to consider, see
     * {@link #getDualDirectionIndices()}.
     */
    int countDualDirection() {
        return excluded.length;
    }

    /**
     * The number of elements of the current primal direction (entering column) to consider, see
     * {@link #getPrimalDirectionIndices()}.
     */
    int countPrimalDirection() {
        return included.length;
    }

    /**
     * The number of artificial variables in the basis.
     */
    final int countRemainingArtificials() {
        return myRemainingArtificials;
    }

    /**
     * Called once after the constraint matrix, RHS, and objective have been fully populated and before any
     * solver operations (basis reset, shift, iteration). Subclasses may override to freeze mutable build-time
     * data structures into efficient solve-time representations.
     */
    void doneBuilding(final Optimisation.Options options) {

        int nbPrims = structure.countModelVariables();
        int nbDuals = m;
        int nbIters = options.linear().getEquilibrationIterations(options);

        if (nbIters <= 0 || nbPrims <= 0 || nbDuals <= 0) {
            equilibrator = null;
        } else {
            equilibrator = this.newEquilibrator(nbIters, nbPrims, nbDuals);
        }
    }

    /**
     * Extract the dual variables (Lagrange multipliers) for all constraints into the given array. The array
     * must have length {@link #m}.
     */
    final void extractDualValues(final double[] target) {
        Primitive1D duals = this.sliceDualValues();
        for (int i = 0; i < m; i++) {
            target[i] = duals.doubleValue(i);
        }
    }

    /**
     * Extract row {@code i} of the basis inverse into the given array, of length {@link #m}. If the basic
     * variable at {@code i} is outside its bounds, and no non-basic variable can bring it back (the dual
     * simplex concludes infeasibility), this is a dual ray: up to sign, the direction in which the dual
     * values of {@link #extractDualValues(double[])} can move without bound.
     */
    final void extractInverseRow(final int i, final double[] target) {
        Primitive1D row = this.sliceInverseRow(i);
        for (int k = 0; k < m; k++) {
            target[k] = row.doubleValue(k);
        }
    }

    /**
     * Extract the reduced costs for all variables into the given array. The array must have length
     * {@link #n}. Basic variables get 0; non-basic variables get their reduced cost from the excluded array.
     */
    final void extractReducedCosts(final double[] target) {
        for (int ji = 0; ji < included.length; ji++) {
            target[included[ji]] = ZERO;
        }
        for (int je = 0; je < excluded.length; je++) {
            target[excluded[je]] = this.getReducedCost(je);
        }
    }

    abstract double[] extractSolution();

    /**
     * Extract row {@code i} of the tableau, the basis inverse times the constraints body, into the given
     * array, of length {@link #n}. The basic variable at {@code i} gets 1, and the other basic variables 0.
     * The artificial variables, fixed at 0, also get 0. Along the dual ray of
     * {@link #extractInverseRow(int, double[])} the reduced costs of {@link #extractReducedCosts(double[])}
     * change in this direction, with the same sign.
     */
    final void extractTableauRow(final int i, final double[] target) {
        Primitive1D row = this.sliceBodyRow(i);
        for (int ji = 0; ji < included.length; ji++) {
            target[included[ji]] = ZERO;
        }
        for (int je = 0; je < excluded.length; je++) {
            int j = excluded[je];
            target[j] = this.isArtificial(j) ? ZERO : row.doubleValue(j);
        }
        target[included[i]] = ONE;
    }

    abstract double extractValue();

    Equation generateCut(final Primitive1D body, final int index, final double rhs, final double fractionality, final boolean[] integers, final double[] lowers,
            final double[] uppers, final boolean[] atUpper, final boolean relaxation) {

        Equation retVal = TableauCutGenerator.doGomoryMixedInteger(body, index, rhs, fractionality, excluded, integers, lowers, uppers, atUpper, relaxation);

        if (retVal != null) {
            int nbModelVars = structure.countModelVariables();
            double limit = retVal.getRHS();
            for (int je = 0; je < excluded.length; je++) {
                int j = excluded[je];
                if (j < nbModelVars) {
                    double cj = retVal.doubleValue(j);
                    if (cj != ZERO) {
                        if (atUpper[j]) {
                            limit -= cj * uppers[j];
                            retVal.set(j, -cj);
                        } else if (lowers[j] != ZERO) {
                            limit += cj * lowers[j];
                        }
                    }
                }
            }
            retVal.setRHS(limit);
        }

        return retVal;
    }

    /**
     * When {@link SimplexSolver} is used as node solver for {@link IntegerSolver} this method generates cut
     * candidates.
     */
    final Collection<Equation> generateCutCandidates(final boolean[] integer, final NumberContext accuracy, final double fractionality,
            final boolean relaxation) {

        if (myRemainingArtificials > 0) {
            return Collections.emptyList();
        }

        int nbVars = integer.length;

        if (nbVars != structure.countVariables()) {
            BasicLogger.debug("generateCutCandidates: integer.length != structure.countVariables()");
        }

        // When scaling is active, transform the scaled tableau quantities back to original-space coefficients
        // before passing to the cut generator. Cuts produced this way are in original-space and can be added
        // directly to the model. The transformation factors per column k:
        //   model var (k < nbModelVars):     C_p[k] = primal.values[k]
        //   slack/artificial (home h = k - nbModelVars): C_p[k] = 1 / dual.values[h]
        // For the basic variable j at row i (must be a model variable for an integer cut),
        //   rhs_orig    = primal.values[j] * rhs_scaled
        //   row_orig[k] = primal.values[j] / C_p[k] * row_scaled[k]
        //   bound_orig[k] = bound_scaled[k] * C_p[k]   (only model-var bounds were scaled at build time;
        //                                               slack bounds remain in original space already)
        boolean scaled = equilibrator != null;
        double[] primalScale = scaled ? equilibrator.primal.values : null;
        double[] dualScale = scaled ? equilibrator.dual.values : null;
        int nbModelVars = scaled ? primalScale.length : 0;

        double[] origLowerBounds = myLowerBounds;
        double[] origUpperBounds = myUpperBounds;
        if (scaled) {
            if (!myCachedOriginalBoundsValid) {
                int len = myLowerBounds.length;
                if (myCachedOriginalLowerBounds == null || myCachedOriginalLowerBounds.length != len) {
                    myCachedOriginalLowerBounds = new double[len];
                    myCachedOriginalUpperBounds = new double[len];
                }
                int limModel = Math.min(len, nbModelVars);
                for (int k = 0; k < limModel; k++) {
                    myCachedOriginalLowerBounds[k] = myLowerBounds[k] * primalScale[k];
                    myCachedOriginalUpperBounds[k] = myUpperBounds[k] * primalScale[k];
                }
                if (limModel < len) {
                    System.arraycopy(myLowerBounds, limModel, myCachedOriginalLowerBounds, limModel, len - limModel);
                    System.arraycopy(myUpperBounds, limModel, myCachedOriginalUpperBounds, limModel, len - limModel);
                }
                myCachedOriginalBoundsValid = true;
            }
            origLowerBounds = myCachedOriginalLowerBounds;
            origUpperBounds = myCachedOriginalUpperBounds;
        }

        boolean[] atUpper = new boolean[nbVars];
        for (int je = 0; je < excluded.length; je++) {
            int ej = excluded[je];
            if (ej < nbVars) {
                atUpper[ej] = this.getColumnState(ej) == ColumnState.UPPER;
            }
        }

        List<Equation> retVal = new ArrayList<>();

        for (int i = 0; i < m; i++) {
            int j = included[i];

            if (j < 0 || j >= nbVars || !integer[j]) {
                continue;
            }

            double rhs = this.getCurrentRHS(i);
            if (scaled) {
                if (j < nbModelVars) {
                    rhs *= primalScale[j];
                } else {
                    int homeRow = j - nbModelVars;
                    if (homeRow < dualScale.length) {
                        rhs /= dualScale[homeRow];
                    }
                }
            }

            if (!accuracy.isInteger(rhs)) {

                Primitive1D body = this.sliceBodyRow(i);
                if (scaled) {
                    body = this.unscaleBodyRow(body, j);
                }

                Equation maybe = this.generateCut(body, j, rhs, fractionality, integer, origLowerBounds, origUpperBounds, atUpper, relaxation);

                if (maybe != null) {
                    retVal.add(maybe);
                }
            }
        }

        return retVal;
    }

    final ColumnState getColumnState(final int index) {
        return myPartition.get(index);
    }

    abstract double getCost(int i);

    /**
     * The current (tableau) constraint body element.
     */
    abstract double getCurrentElement(ExitInfo exit, int je);

    /**
     * The current (tableau) constraint body element.
     */
    abstract double getCurrentElement(int i, EnterInfo enter);

    /**
     * The current (tableau) constraint RHS.
     */
    abstract double getCurrentRHS(int i);

    /**
     * The (excluded) indices of the possibly nonzero elements of the current dual direction (pivot row), the
     * first {@link #countDualDirection()} are valid. Null means all indices, in order.
     */
    int[] getDualDirectionIndices() {
        return null;
    }

    /**
     * Lazy accessor for {@link #myExcludedReverseMap}. Builds the reverse map on first call and after each
     * invalidation. Pivots patch it, so it is usually rebuilt only when the partition is.
     */
    final int[] getExcludedReverseMap() {
        if (!myExcludedReverseMapValid) {
            if (myExcludedReverseMap == null || myExcludedReverseMap.length != n) {
                myExcludedReverseMap = new int[n];
            }
            Arrays.fill(myExcludedReverseMap, -1);
            for (int je = 0; je < excluded.length; je++) {
                myExcludedReverseMap[excluded[je]] = je;
            }
            myExcludedReverseMapValid = true;
        }
        return myExcludedReverseMap;
    }

    abstract double getInfeasibility(int i);

    final double getLowerBound(final int index) {
        return myLowerBounds[index];
    }

    final double[] getLowerBounds() {
        return myLowerBounds;
    }

    /**
     * The "distance" from the current basic value to the lower bound.
     */
    final double getLowerGap(final int i) {

        double xi = this.getCurrentRHS(i);
        double lb = this.getLowerBound(included[i]);

        if (xi > lb) {
            return xi - lb;
        } else {
            return ZERO;
        }
    }

    /**
     * The lower bound in original (unshifted) space. Subclasses that shift bounds must override.
     */
    double getOriginalLowerBound(final int index) {
        return myLowerBounds[index];
    }

    /**
     * The constraint right-hand side in original (unshifted) space, as it was when building was done.
     */
    abstract double getOriginalRHS(int i);

    /**
     * The upper bound in original (unshifted) space. Subclasses that shift bounds must override.
     */
    double getOriginalUpperBound(final int index) {
        return myUpperBounds[index];
    }

    /**
     * The (included) indices of the possibly nonzero elements of the current primal direction (entering
     * column), the first {@link #countPrimalDirection()} are valid. Null means all indices, in order.
     */
    int[] getPrimalDirectionIndices() {
        return null;
    }

    /**
     * {@link #getUpperBound(int)} minus {@link #getLowerBound(int)}
     */
    final double getRange(final int index) {
        return myUpperBounds[index] - myLowerBounds[index];
    }

    abstract double getReducedCost(int je);

    /**
     * A hash of the partition: which variables are basic, and the state of each non-basic variable. The XOR
     * over all variables of a pseudo-random term per variable and state, 0 for basic variables. Equal
     * partitions have equal hashes.
     */
    final long getStateHash() {
        return myStateHash;
    }

    final double getUpperBound(final int index) {
        return myUpperBounds[index];
    }

    final double[] getUpperBounds() {
        return myUpperBounds;
    }

    /**
     * The "distance" from the current basic value to the upper bound.
     */
    final double getUpperGap(final int i) {

        double xi = this.getCurrentRHS(i);
        double ub = this.getUpperBound(included[i]);

        if (ub > xi) {
            return ub - xi;
        } else {
            return ZERO;
        }
    }

    /**
     * @return true if some variable has its lower bound above its upper bound (an infeasible problem, and a
     *         state the iterations cannot resolve)
     */
    final boolean isAnyBoundCrossed() {
        for (int j = 0; j < n; j++) {
            if (myLowerBounds[j] > myUpperBounds[j]) {
                return true;
            }
        }
        return false;
    }

    final boolean isArtificial(final int col) {
        return structure.isArtificialVariable(col);
    }

    /**
     * Is the basis (numerically) singular? Then solves with it are meaningless, and the iterations can not
     * continue. The default is false: a tableau is not factorised.
     */
    boolean isBasisSingular() {
        return false;
    }

    final boolean isExcluded(final int index) {
        return !myPartition.is(index, ColumnState.BASIS);
    }

    final boolean isIncluded(final int index) {
        return myPartition.is(index, ColumnState.BASIS);
    }

    final boolean isNegated(final int j) {
        return myUpperBounds[j] <= ZERO && myLowerBounds[j] < ZERO;
    }

    /**
     * Is a phase-1 objective installed, used instead of the original one?
     */
    abstract boolean isPhase1();

    /**
     * Is the pivot element of the basis update the same, when computed from the pivot row and from the
     * entering column? The default is true: a tableau computes it only once.
     */
    boolean isPivotAccurate(final IterDescr iteration) {
        return true;
    }

    /**
     * The problem is small enough to be explicitly printed/logged – log the entire tableau at each iteration
     * when debugging.
     */
    final boolean isPrintable() {
        return structure.countVariablesTotally() <= 32;
    }

    /**
     * Are there any artificial variables in the basis?
     */
    final boolean isRemainingArtificials() {
        return myRemainingArtificials > 0;
    }

    final SimplexStore lower(final int index) {
        this.setState(index, ColumnState.LOWER);
        return this;
    }

    final DualSimplexSolver newDualSimplexSolver(final Optimisation.Options options, final int... basis) {
        return this.newSolver(DualSimplexSolver::new, options, basis);

    }

    abstract Equilibrator<?> newEquilibrator(int nbIterations, int nbPrimals, int nbDuals);

    final PhasedSimplexSolver newPhasedSimplexSolver(final Optimisation.Options options, final int... basis) {
        return this.newSolver(PhasedSimplexSolver::new, options, basis);

    }

    final PrimalSimplexSolver newPrimalSimplexSolver(final Optimisation.Options options, final int... basis) {
        return this.newSolver(PrimalSimplexSolver::new, options, basis);
    }

    /**
     * The objective function.
     */
    abstract Mutate1D objective();

    /**
     * The phase-1 objective function.
     */
    abstract <T extends Mutate1D & Access1D<Double>> T phase1();

    /**
     * Install a copy of the objective as the phase-1 objective, keeping the basis. Those costs can then be
     * modified, see {@link #shiftCost(int, double)}, while the original ones are kept.
     * {@link #removePhase1()} switches back to the original costs.
     */
    abstract void phase1FromObjective();

    /**
     * Prepare the store for an iteration sequence. {@code warm == false} (cold solve) does the full prepare —
     * recompute duals and reduced costs and refresh the basic solution. {@code warm == true} (retained
     * optimal basis after a bound-only change) does the lean prepare — duals/reduced costs are unchanged so
     * they are kept; only the basic solution is refreshed.
     */
    abstract void prepareToIterate(boolean cold);

    /**
     * Recompute the values of the basic variables, from the right-hand side and the values of the non-basic
     * variables, with the current basis representation. The default does nothing.
     */
    void recomputeBasicSolution() {}

    /**
     * Refactorise the basis, if it has been updated since it was last factorised, and recompute the basic
     * solution, the duals and the reduced costs from scratch. The default does nothing: a tableau is not
     * factorised.
     *
     * @return true if the basis was refactorised (and a failed test may be worth repeating)
     */
    boolean refactorise() {
        return false;
    }

    abstract void removePhase1();

    /**
     * Everything that is not in the basis is set to be in at lower bound.
     */
    void resetBasis(final int[] newBasis) {

        if (newBasis.length != m) {
            throw new IllegalStateException();
        }

        myPartition.reset(ColumnState.LOWER);
        myStateHash = 0L;
        for (int j = 0; j < n; j++) {
            myStateHash ^= SimplexStore.hashState(j, ColumnState.LOWER);
        }

        for (int i = 0; i < newBasis.length; i++) {
            this.setState(newBasis[i], ColumnState.BASIS);
            included[i] = newBasis[i];
        }

        myPartition.extract(ColumnState.BASIS, true, excluded);
        this.invalidateExcludedReverseMap();
    }

    /**
     * Sets the bounds of the variable, in unshifted space, see {@link #getOriginalLowerBound(int)}. A
     * variable non-basic at its lower or upper bound is placed at the new one. Then the values of the basic
     * variables must be recomputed, see {@link #recomputeBasicSolution()}.
     */
    void resetBounds(final int col, final double lower, final double upper) {

        this.setBounds(col, lower, upper);

        ColumnState state = this.getColumnState(col);
        if (state == ColumnState.LOWER) {
            this.setToLower(col);
        } else if (state == ColumnState.UPPER) {
            this.setToUpper(col);
        }
    }

    void resetEdgeWeights() {
        Arrays.fill(edgeWeights, ONE);
    }

    /**
     * Devex reference weights are approximations that only ever grow between reference framework restarts.
     * Without a restart they degrade without bound - on QAP8 they reached ~1E304, at which point the
     * (infeasibility * infeasibility) / weight pricing score underflows to zero for every candidate and the
     * dual simplex stops selecting any exiting variable. Restarting when the largest weight passes this limit
     * is the standard remedy.
     */
    final void resetEdgeWeightsIfDegraded(final double largest) {
        if (largest > DEVEX_LIMIT) {
            this.resetEdgeWeights();
        }
    }

    final void scaleBounds(final double[] scalars) {

        for (int j = 0, limit = scalars.length; j < limit; j++) {
            double inv = scalars[j];
            if (inv != ONE) {
                myLowerBounds[j] *= inv;
                myUpperBounds[j] *= inv;
            }
        }
    }

    /**
     * Set the non-basic variable to its lower bound. Updates the partition and performs any subclass-specific
     * bookkeeping (e.g. shifting for tableau, value tracking for revised).
     */
    abstract void setToLower(int col);

    /**
     * Set the non-basic variable to its upper bound. Updates the partition and performs any subclass-specific
     * bookkeeping.
     */
    abstract void setToUpper(int col);

    abstract void setupClassicPhase1Objective();

    /**
     * Shift the phase-1 cost, and so the reduced cost, of the non-basic variable at {@code je} (its position
     * in {@link #excluded}). Requires a phase-1 objective, see {@link #phase1FromObjective()}.
     */
    abstract void shiftCost(int je, double shift);

    abstract Primitive1D sliceBodyRow(final int row);

    abstract Primitive1D sliceDualValues();

    /**
     * Row {@code row} of the basis inverse, of length {@link #m}.
     */
    abstract Primitive1D sliceInverseRow(int row);

    final SimplexStore unbounded(final int index) {
        this.setState(index, ColumnState.UNBOUNDED);
        return this;
    }

    /**
     * Unscale dual multipliers from the scaled problem back to the original constraint space. No-op when no
     * scaling has been installed (i.e. {@link #equilibrator} is {@code null}).
     */
    final void unscaleDuals(final double[] duals) {
        if (equilibrator != null) {
            double[] dualScale = equilibrator.dual.values;
            int lim = Math.min(duals.length, dualScale.length);
            for (int i = 0; i < lim; i++) {
                duals[i] *= dualScale[i];
            }
            if (equilibrator.cost != ONE) {
                double inv = ONE / equilibrator.cost;
                for (int i = 0; i < duals.length; i++) {
                    duals[i] *= inv;
                }
            }
        }
    }

    /**
     * Unscale reduced costs (objective gradients) from the scaled problem back to the original cost space.
     * For a model variable: {@code RC_orig[j] = RC_scaled[j] / (primal.values[j] * cost)}. For a slack at its
     * home row {@code i}: {@code RC_orig[slack_i] = RC_scaled[slack_i] * dual.values[i] / cost}. No-op when
     * no scaling has been installed.
     */
    final void unscaleReducedCosts(final double[] gradients) {
        if (equilibrator != null) {
            double[] primalScale = equilibrator.primal.values;
            double[] dualScale = equilibrator.dual.values;
            double cost = equilibrator.cost;
            int nbModelVars = primalScale.length;
            int limModel = Math.min(gradients.length, nbModelVars);
            for (int j = 0; j < limModel; j++) {
                gradients[j] /= primalScale[j] * cost;
            }
            int limSlack = Math.min(gradients.length, nbModelVars + dualScale.length);
            for (int j = nbModelVars; j < limSlack; j++) {
                int homeRow = j - nbModelVars;
                gradients[j] *= dualScale[homeRow] / cost;
            }
        }
    }

    /**
     * Unscale the primal solution from the scaled problem back to the original variable space. Model
     * variables are multiplied by the column scaling factor; slack and artificial values are divided by the
     * row scaling factor of the constraint they belong to (their "home row" — where their ±1 coefficient
     * lives in the original tableau).
     */
    final void unscaleSolution(final double[] solution) {
        if (equilibrator != null) {
            double[] primalScale = equilibrator.primal.values;
            double[] dualScale = equilibrator.dual.values;
            int nbModelVars = primalScale.length;
            int limModel = Math.min(solution.length, nbModelVars);
            for (int j = 0; j < limModel; j++) {
                solution[j] *= primalScale[j];
            }
            // Slack/artificial variables: home-row dual scaling. For the SimplexSolver/DenseTableau path
            // (nbSlck == 0) the column at nbModelVars+i is the slack/artificial for row i. The scaled
            // value satisfies s_scaled = d_i * s_orig, so divide by d_i to recover the original.
            int limSlack = Math.min(solution.length, nbModelVars + dualScale.length);
            for (int j = nbModelVars; j < limSlack; j++) {
                int homeRow = j - nbModelVars;
                solution[j] /= dualScale[homeRow];
            }
        }
    }

    /**
     * Undo a pivot that made the basis singular, see {@link #isBasisSingular()}: the variable that entered is
     * at the bound it came from again, and the variable that left is basic again. The default does nothing: a
     * tableau is never singular.
     *
     * @return true if the pivot was undone
     */
    boolean undoPivot(final IterDescr iteration) {
        return false;
    }

    final void update(final int exit, final int exclEnter) {

        int inclExit = included[exit];
        if (inclExit >= 0) {
            this.lower(inclExit);
        }
        if (this.isArtificial(inclExit)) {
            --myRemainingArtificials;
        }

        if (exclEnter >= 0) {
            this.basis(exclEnter);
        }

        included[exit] = exclEnter;
        myPartition.extract(ColumnState.BASIS, true, excluded);
        this.invalidateExcludedReverseMap();
    }

    final void updateBasis(final int exit, final ColumnState exitToBound, final int enter) {

        int inclExit = included[exit];
        int exclEnter = excluded[enter];

        if (exitToBound == ColumnState.LOWER) {
            this.lower(inclExit);
        } else if (exitToBound == ColumnState.UPPER) {
            this.upper(inclExit);
        } else {
            throw new IllegalArgumentException();
        }

        this.basis(exclEnter);

        included[exit] = exclEnter;
        excluded[enter] = inclExit;
        if (myExcludedReverseMapValid) {
            myExcludedReverseMap[exclEnter] = -1;
            myExcludedReverseMap[inclExit] = enter;
        }
    }

    /**
     * Update edge weights for basic (included) variables.
     */
    abstract void updateDualEdgeWeights(final IterDescr iteration);

    /**
     * Update edge weights for non-basic (excluded) variables.
     */
    abstract void updatePrimalEdgeWeights(final IterDescr iteration);

    /**
     * Accepts bounds in original (unshifted) space and updates the internal representation.
     */
    abstract boolean updateRange(int index, double lower, double upper);

    final SimplexStore upper(final int index) {
        this.setState(index, ColumnState.UPPER);
        return this;
    }

}
