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

import java.util.List;
import java.util.function.Function;

import org.ojalgo.equation.Equation;
import org.ojalgo.optimisation.Expression;
import org.ojalgo.optimisation.ExpressionsBasedModel;
import org.ojalgo.optimisation.ExpressionsBasedModel.EntityMap;
import org.ojalgo.optimisation.ModelEntity;
import org.ojalgo.optimisation.Optimisation;
import org.ojalgo.optimisation.Optimisation.ConstraintType;
import org.ojalgo.structure.Structure1D.IntIndex;
import org.ojalgo.type.keyvalue.EntryPair;
import org.ojalgo.type.keyvalue.EntryPair.KeyedPrimitive;
import org.ojalgo.type.keyvalue.KeyValue;

abstract class OptimisationLinearTests {

    static final boolean DEBUG = false;

    static final List<KeyValue<String, ExpressionsBasedModel.Integration<LinearSolver>>> INTEGRATIONS = List
            .of(KeyValue.of("Dual-Sparse", LinearSolver.INTEGRATION.withOptionsModifier(opt -> {
                opt.linear().dual();
                opt.sparse = Boolean.TRUE;
            })), KeyValue.of("Dual-Default", LinearSolver.INTEGRATION.withOptionsModifier(opt -> {
                opt.linear().dual();
                opt.sparse = null;
            })), KeyValue.of("Dual-Dense", LinearSolver.INTEGRATION.withOptionsModifier(opt -> {
                opt.linear().dual();
                opt.sparse = Boolean.FALSE;
            })), KeyValue.of("Primal-Default", LinearSolver.INTEGRATION.withOptionsModifier(opt -> {
                opt.linear().primal();
                opt.sparse = null;
            })), KeyValue.of("Primal-Dense", LinearSolver.INTEGRATION.withOptionsModifier(opt -> {
                opt.linear().primal();
                opt.sparse = Boolean.FALSE;
            })), KeyValue.of("Primal-Sparse", LinearSolver.INTEGRATION.withOptionsModifier(opt -> {
                opt.linear().primal();
                opt.sparse = Boolean.TRUE;
            })), KeyValue.of("Default-Default", LinearSolver.INTEGRATION.withOptionsModifier(opt -> {
                opt.sparse = null;
            })), KeyValue.of("Default-Dense", LinearSolver.INTEGRATION.withOptionsModifier(opt -> {
                opt.sparse = Boolean.FALSE;
            })), KeyValue.of("Default-Sparse", LinearSolver.INTEGRATION.withOptionsModifier(opt -> {
                opt.sparse = Boolean.TRUE;
            })));

    static final List<Function<LinearStructure, SimplexStore>> STORE_FACTORIES = List.of(RevisedStore::new, DenseTableau::new, SparseTableau::new);

    static final List<Function<LinearStructure, SimplexTableau>> TABLEAU_FACTORIES = List.of(DenseTableau::new, SparseTableau::new);

    /**
     * The sum of the dual values reported with the constraint (a two-sided constraint may be reported as two
     * rows, its lower and its upper limit).
     */
    static double getDualValue(final Optimisation.Result result, final ModelEntity<?> constraint) {
        double retVal = 0.0;
        for (KeyedPrimitive<EntryPair<ModelEntity<?>, ConstraintType>> dual : result.getDualValues()) {
            if (dual.getKey().left() == constraint) {
                retVal += dual.doubleValue();
            }
        }
        return retVal;
    }

    /**
     * The sum of the dual values reported with the constraint, by name.
     */
    static double getDualValue(final Optimisation.Result result, final String name) {
        double retVal = 0.0;
        for (KeyedPrimitive<EntryPair<ModelEntity<?>, ConstraintType>> dual : result.getDualValues()) {
            if (dual.getKey().left().getName().equals(name)) {
                retVal += dual.doubleValue();
            }
        }
        return retVal;
    }

    /**
     * A cut (candidate) of a model with two variables, x and y, in model space: the coefficients on x and y
     * followed by the limit. The slack of an upper limit, or a two-sided row, is u − a·x, and that of a lower
     * limit a·x − l, as the GMI separator converts them.
     */
    static double[] toModelSpace(final Equation cut, final EntityMap map) {

        int nbModelVars = map.countModelVariables();

        double[] retVal = new double[3];
        retVal[2] = cut.getRHS();

        for (int j = 0; j < nbModelVars; j++) {
            retVal[map.indexOf(j)] += cut.doubleValue(j);
        }

        for (int j = 0; j < map.countSlackVariables(); j++) {
            double coefficient = cut.doubleValue(nbModelVars + j);
            if (coefficient != 0.0) {
                EntryPair<ModelEntity<?>, ConstraintType> slack = map.getSlack(j);
                Expression row = (Expression) slack.left();
                double factor = map.isSlackAdjusted(j) ? coefficient * row.getAdjustmentFactor() : coefficient;
                if (slack.right() == ConstraintType.LOWER) {
                    for (IntIndex key : row.getLinearKeySet()) {
                        retVal[key.index] += factor * row.doubleValue(key, false);
                    }
                    retVal[2] += factor * row.getLowerLimit().doubleValue();
                } else {
                    for (IntIndex key : row.getLinearKeySet()) {
                        retVal[key.index] -= factor * row.doubleValue(key, false);
                    }
                    retVal[2] -= factor * row.getUpperLimit().doubleValue();
                }
            }
        }

        return retVal;
    }

    protected List<ExpressionsBasedModel.Integration<?>> integrations() {
        return List.of(INTEGRATIONS.stream().map(KeyValue::getValue).toArray(ExpressionsBasedModel.Integration<?>[]::new));
    }

}
