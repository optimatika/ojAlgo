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

import java.math.BigDecimal;
import java.util.HashMap;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ojalgo.optimisation.ExpressionsBasedModel;
import org.ojalgo.optimisation.ModelFileTest;
import org.ojalgo.type.context.NumberContext;

/**
 * The LP relaxations of the MIPLIB models: every variable's integer property removed, the bounds kept. Each
 * test corresponds to one MPS file supplied by the {@code optimisation-models} test dependency, under
 * {@code optimisation/MIPLIB/} on the classpath – the models of all MIPLIB editions with at most 10,000 rows
 * and 10,000 columns. All of them are minimised.
 * <p>
 * The expected values are those of {@code miplib_lp.solu} in the ojAlgo-mathematical-programming-benchmark
 * project: the published values of the MIPLIB 3.0 catalog and the MIPLIB 2010 instance pages, and otherwise
 * values computed with HiGHS and SCIP – used where the two agree to 1E-6 (relative). Per-test javadoc gives
 * the size of the model, the MIPLIB editions it is in, and where its value comes from.
 * <p>
 * The optimal values are compared at 8 significant digits, and the solutions validated at 6 decimals, unless
 * a test's javadoc says otherwise, and why.
 * <p>
 * 38 of the models are integer infeasible, but no LP relaxation is: those tests expect an optimal value, as
 * the others. The 2 unbounded MIPs, {@code neos-4477313-unzha} and {@code neos-4954357-bednja}, have
 * unbounded relaxations, and their tests expect that.
 * <p>
 * The models {@code miplib_lp.solu} has no value for have no test here:
 * <ul>
 * <li>{@code control20-5-10-5} and {@code control30-5-10-4} — coefficients up to 6E23, which HiGHS does not
 * load.
 * <li>{@code dell} — HiGHS gives -2301.99 and CPLEX -2275.51, while SCIP and ojAlgo say it's infeasible.
 * <li>{@code breastcancer-regularized} — HiGHS gives 4.66562E-4, SCIP 4.66549E-4 and CPLEX 4.70631E-4.
 * </ul>
 * <ul>
 * <li>{@code @Tag("slow")} — solves, but takes more than 1 s.
 * <li>{@code @Tag("unstable")} — either doesn't solve at all or solves but the answer differs from the
 * expected value.
 * </ul>
 */
public class RelaxedMIPLIB extends OptimisationLinearTests implements ModelFileTest {

    /**
     * The default: the optimal value compared at 8 significant digits, the solution validated at 6 decimals.
     */
    private static final NumberContext ACCURACY = NumberContext.of(8, 6);

    private static void doTest(final String name, final String expMinValString, final String expMaxValString, final NumberContext accuracy) {

        ExpressionsBasedModel model = ModelFileTest.makeModel("MIPLIB", name, true);

        if (DEBUG) {
            // model.options.debug(Optimisation.Solver.class);
            // model.options.debug(IntegerSolver.class);
            // model.options.debug(ConvexSolver.class);
            // model.options.debug(LinearSolver.class);
            // model.options.progress(IntegerSolver.class);
            // model.options.validate = false;
            // model.options.mip_defer = 0.25;
            // model.options.mip_gap = 1.0E-5;
        }

        ModelFileTest.assertValues(model, expMinValString, expMaxValString, accuracy != null ? accuracy : ACCURACY);
    }

    /**
     * 10teams — 230 rows × 2025 columns, 14175 non-zeros, 1800 integer variables. In MIPLIB 3.0, 2003 and
     * 2017.
     * <ul>
     * <li>LP relaxation: 917 (MIPLIB 3.0 catalog).
     * </ul>
     */
    @Test
    public void test_10teams() {
        RelaxedMIPLIB.doTest("10teams.mps", "917", null, null);
    }

    /**
     * 22433 — 198 rows × 429 columns, 3409 non-zeros, 231 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 2.1240526171E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void test_22433() {
        RelaxedMIPLIB.doTest("22433.mps", "2.1240526171E+04", null, null);
    }

    /**
     * 23588 — 137 rows × 368 columns, 3702 non-zeros, 231 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 7.6498661338E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void test_23588() {
        RelaxedMIPLIB.doTest("23588.mps", "7.6498661338E+03", null, null);
    }

    /**
     * 50v-10 — 233 rows × 2013 columns, 4392 non-zeros, 1647 integer variables. In MIPLIB 2010 and 2017.
     * <ul>
     * <li>LP relaxation: 2879.065687 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void test_50v_10() {
        RelaxedMIPLIB.doTest("50v-10.mps", "2879.065687", null, null);
    }

    /**
     * a1c1s1 — 3312 rows × 3648 columns, 11618 non-zeros, 192 integer variables. In MIPLIB 2003, 2010 and
     * 2017.
     * <ul>
     * <li>LP relaxation: 997.529583 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testA1c1s1() {
        RelaxedMIPLIB.doTest("a1c1s1.mps", "997.529583", null, null);
    }

    /**
     * a2c1s1 — 3312 rows × 3648 columns, 11618 non-zeros, 192 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 7.3020750000E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testA2c1s1() {
        RelaxedMIPLIB.doTest("a2c1s1.mps", "7.3020750000E+02", null, null);
    }

    /**
     * ab71-20-100 — 6380 rows × 6689 columns, 48216 non-zeros, 6689 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: -1.0887769665E+10 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testAb71_20_100() {
        RelaxedMIPLIB.doTest("ab71-20-100.mps", "-1.0887769665E+10", null, null);
    }

    /**
     * acc-tight2 — 2520 rows × 1620 columns, 15328 non-zeros, 1620 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 0.0000000000E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testAcc_tight2() {
        RelaxedMIPLIB.doTest("acc-tight2.mps", "0.0000000000E+00", null, null);
    }

    /**
     * acc-tight4 — 3285 rows × 1620 columns, 17074 non-zeros, 1620 integer variables. In MIPLIB 2010 and
     * 2017.
     * <ul>
     * <li>LP relaxation: 0 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testAcc_tight4() {
        RelaxedMIPLIB.doTest("acc-tight4.mps", "0", null, null);
    }

    /**
     * acc-tight5 — 3052 rows × 1339 columns, 16135 non-zeros, 1339 integer variables. In MIPLIB 2010 and
     * 2017.
     * <ul>
     * <li>LP relaxation: 0 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testAcc_tight5() {
        RelaxedMIPLIB.doTest("acc-tight5.mps", "0", null, null);
    }

    /**
     * acc-tight6 — 3047 rows × 1335 columns, 16109 non-zeros, 1335 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 0 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testAcc_tight6() {
        RelaxedMIPLIB.doTest("acc-tight6.mps", "0", null, null);
    }

    /**
     * aflow30a — 479 rows × 842 columns, 2512 non-zeros, 421 integer variables. In MIPLIB 2003 and 2017.
     * <ul>
     * <li>LP relaxation: 9.8316742526E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testAflow30a() {
        RelaxedMIPLIB.doTest("aflow30a.mps", "9.8316742526E+02", null, null);
    }

    /**
     * aflow40b — 1442 rows × 2728 columns, 8147 non-zeros, 1364 integer variables. In MIPLIB 2003, 2010 and
     * 2017.
     * <ul>
     * <li>LP relaxation: 1005.664817 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testAflow40b() {
        RelaxedMIPLIB.doTest("aflow40b.mps", "1005.664817", null, null);
    }

    /**
     * air01 — 23 rows × 771 columns, 4986 non-zeros, 771 integer variables. In MIPLIB 2.0.
     * <ul>
     * <li>LP relaxation: 6.7430000000E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testAir01() {
        RelaxedMIPLIB.doTest("air01.mps", "6.7430000000E+03", null, null);
    }

    /**
     * air02 — 50 rows × 6774 columns, 68329 non-zeros, 6774 integer variables. In MIPLIB 2.0.
     * <ul>
     * <li>LP relaxation: 7.6400000000E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testAir02() {
        RelaxedMIPLIB.doTest("air02.mps", "7.6400000000E+03", null, null);
    }

    /**
     * air04 — 823 rows × 8904 columns, 81869 non-zeros, 8904 integer variables. In MIPLIB 2.0, 3.0, 2003,
     * 2010 and 2017.
     * <ul>
     * <li>LP relaxation: 55535.436388 (MIPLIB 3.0 catalog and MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testAir04() {
        RelaxedMIPLIB.doTest("air04.mps", "55535.436388", null, null);
    }

    /**
     * air05 — 426 rows × 7195 columns, 59316 non-zeros, 7195 integer variables. In MIPLIB 2.0, 3.0, 2003 and
     * 2017.
     * <ul>
     * <li>LP relaxation: 25877.609 (MIPLIB 3.0 catalog).
     * </ul>
     */
    @Test
    public void testAir05() {
        RelaxedMIPLIB.doTest("air05.mps", "25877.609", null, null);
    }

    /**
     * air06 — 825 rows × 8627 columns, 79433 non-zeros, 8627 integer variables. In MIPLIB 2.0.
     * <ul>
     * <li>LP relaxation: 4.9616363636E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testAir06() {
        RelaxedMIPLIB.doTest("air06.mps", "4.9616363636E+04", null, null);
    }

    /**
     * aligninq — 340 rows × 1831 columns, 15735 non-zeros, 1830 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 2.6547368022E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testAligninq() {
        RelaxedMIPLIB.doTest("aligninq.mps", "2.6547368022E+03", null, null);
    }

    /**
     * amaze22012-06-28i — 5895 rows × 4907 columns, 18791 non-zeros, 4786 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 0.0000000000E+00 (computed: HiGHS and SCIP agree).
     * <li>Has an INDICATORS section. The value is for the constraints with a big-M that the MPS reader makes
     * of the indicator constraints.
     * </ul>
     */
    @Test
    public void testAmaze22012_06_28i() {
        RelaxedMIPLIB.doTest("amaze22012-06-28i.mps", "0.0000000000E+00", null, null);
    }

    /**
     * app1-1 — 4926 rows × 2480 columns, 18298 non-zeros, 1225 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: -2.2824355359E+01 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testApp1_1() {
        RelaxedMIPLIB.doTest("app1-1.mps", "-2.2824355359E+01", null, null);
    }

    /**
     * app2-1 — 1038 rows × 3283 columns, 11935 non-zeros, 3283 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 1.9294125000E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testApp2_1() {
        RelaxedMIPLIB.doTest("app2-1.mps", "1.9294125000E+04", null, null);
    }

    /**
     * app2-2 — 335 rows × 1226 columns, 4356 non-zeros, 1226 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 2.1204035714E+05 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testApp2_2() {
        RelaxedMIPLIB.doTest("app2-2.mps", "2.1204035714E+05", null, null);
    }

    /**
     * app3 — 766 rows × 3080 columns, 17395 non-zeros, 100 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 5.6274122879E+06 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testApp3() {
        RelaxedMIPLIB.doTest("app3.mps", "5.6274122879E+06", null, null);
    }

    /**
     * arki001 — 1048 rows × 1388 columns, 20440 non-zeros, 538 integer variables. In MIPLIB 3.0, 2003 and
     * 2017.
     * <ul>
     * <li>LP relaxation: 7579599.80787 (MIPLIB 3.0 catalog).
     * </ul>
     */
    @Test
    public void testArki001() {
        RelaxedMIPLIB.doTest("arki001.mps", "7579599.80787", null, null);
    }

    /**
     * assign1-5-8 — 161 rows × 156 columns, 3746 non-zeros, 130 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 1.8336255497E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testAssign1_5_8() {
        RelaxedMIPLIB.doTest("assign1-5-8.mps", "1.8336255497E+02", null, null);
    }

    /**
     * atm20-100 — 4380 rows × 6480 columns, 62878 non-zeros, 2220 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 2141734.684878 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testAtm20_100() {
        RelaxedMIPLIB.doTest("atm20-100.mps", "2141734.684878", null, null);
    }

    /**
     * https://miplib.zib.de/instance_details_b-ball.html
     * <ul>
     * Mac Pro (Early 2009)
     * <li>2019-01-28: 300s suffice with optimal solution
     * </ul>
     */
    @Test
    public void testB_ball() {
        RelaxedMIPLIB.doTest("b-ball.mps", "-1.818181818181818", null, null);
    }

    /**
     * b1c1s1 — 3904 rows × 3872 columns, 12976 non-zeros, 288 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 2.8668562500E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testB1c1s1() {
        RelaxedMIPLIB.doTest("b1c1s1.mps", "2.8668562500E+03", null, null);
    }

    /**
     * b2c1s1 — 3904 rows × 3872 columns, 12976 non-zeros, 288 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 4.0342183333E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testB2c1s1() {
        RelaxedMIPLIB.doTest("b2c1s1.mps", "4.0342183333E+03", null, null);
    }

    /**
     * bc — 1913 rows × 1751 columns, 307659 non-zeros, 483 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 7.8283682346E-01 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testBc() {
        RelaxedMIPLIB.doTest("bc.mps", "7.8283682346E-01", null, null);
    }

    /**
     * bc1 — 1913 rows × 1751 columns, 307659 non-zeros, 252 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 7.8283682346E-01 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testBc1() {
        RelaxedMIPLIB.doTest("bc1.mps", "7.8283682346E-01", null, null);
    }

    /**
     * beasleyC1 — 1750 rows × 2500 columns, 6250 non-zeros, 1250 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 3.3250000000E+01 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testBeasleyC1() {
        RelaxedMIPLIB.doTest("beasleyC1.mps", "3.3250000000E+01", null, null);
    }

    /**
     * beasleyC2 — 1750 rows × 2500 columns, 6250 non-zeros, 1250 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 4.1111111111E+01 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testBeasleyC2() {
        RelaxedMIPLIB.doTest("beasleyC2.mps", "4.1111111111E+01", null, null);
    }

    /**
     * beasleyC3 — 1750 rows × 2500 columns, 6250 non-zeros, 1250 integer variables. In MIPLIB 2010 and 2017.
     * <ul>
     * <li>LP relaxation: 40.426829 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testBeasleyC3() {
        RelaxedMIPLIB.doTest("beasleyC3.mps", "40.426829", null, null);
    }

    /**
     * beavma — 372 rows × 390 columns, 1319 non-zeros, 195 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 1.5577762785E+05 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testBeavma() {
        RelaxedMIPLIB.doTest("beavma.mps", "1.5577762785E+05", null, null);
    }

    /**
     * bell3a — 123 rows × 133 columns, 441 non-zeros, 71 integer variables. In MIPLIB 2.0 and 3.0.
     * <ul>
     * <li>LP relaxation: 862578.64 (MIPLIB 3.0 catalog).
     * </ul>
     */
    @Test
    public void testBell3a() {
        RelaxedMIPLIB.doTest("bell3a.mps", "862578.64", null, null);
    }

    /**
     * bell3b — 123 rows × 133 columns, 441 non-zeros, 71 integer variables. In MIPLIB 2.0.
     * <ul>
     * <li>LP relaxation: 1.1404143886E+07 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testBell3b() {
        RelaxedMIPLIB.doTest("bell3b.mps", "1.1404143886E+07", null, null);
    }

    /**
     * bell4 — 105 rows × 117 columns, 385 non-zeros, 64 integer variables. In MIPLIB 2.0.
     * <ul>
     * <li>LP relaxation: 1.7984775914E+07 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testBell4() {
        RelaxedMIPLIB.doTest("bell4.mps", "1.7984775914E+07", null, null);
    }

    /**
     * bell5 — 91 rows × 104 columns, 340 non-zeros, 58 integer variables. In MIPLIB 2.0 and 3.0.
     * <ul>
     * <li>LP relaxation: 8608417.95 (MIPLIB 3.0 catalog).
     * </ul>
     */
    @Test
    public void testBell5() {
        RelaxedMIPLIB.doTest("bell5.mps", "8608417.95", null, null);
    }

    /**
     * berlin — 2704 rows × 5304 columns, 13260 non-zeros, 2652 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 1.3006666667E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testBerlin() {
        RelaxedMIPLIB.doTest("berlin.mps", "1.3006666667E+02", null, null);
    }

    /**
     * berlin_5_8_0 — 1532 rows × 1083 columns, 4556 non-zeros, 794 integer variables. In MIPLIB 2010 and
     * 2017.
     * <ul>
     * <li>LP relaxation: 52 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testBerlin_5_8_0() {
        RelaxedMIPLIB.doTest("berlin_5_8_0.mps", "52", null, null);
    }

    /**
     * biella1 — 1203 rows × 7328 columns, 78817 non-zeros, 6110 integer variables. In MIPLIB 2010 and 2017.
     * <ul>
     * <li>LP relaxation: 3060037.430763 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testBiella1() {
        RelaxedMIPLIB.doTest("biella1.mps", "3060037.430763", null, null);
    }

    /**
     * bienst1 — 576 rows × 505 columns, 2185 non-zeros, 28 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 1.1724137931E+01 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testBienst1() {
        RelaxedMIPLIB.doTest("bienst1.mps", "1.1724137931E+01", null, null);
    }

    /**
     * bienst2 — 576 rows × 505 columns, 2185 non-zeros, 35 integer variables. In MIPLIB 2010 and 2017.
     * <ul>
     * <li>LP relaxation: 11.724138 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testBienst2() {
        RelaxedMIPLIB.doTest("bienst2.mps", "11.724138", null, null);
    }

    /**
     * binkar10_1 — 1026 rows × 2298 columns, 6238 non-zeros, 170 integer variables. In MIPLIB 2010 and 2017.
     * <ul>
     * <li>LP relaxation: 6637.188027 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testBinkar10_1() {
        RelaxedMIPLIB.doTest("binkar10_1.mps", "6637.188027", null, null);
    }

    /**
     * blend2 — 274 rows × 353 columns, 1497 non-zeros, 264 integer variables. In MIPLIB 3.0 and 2017.
     * <ul>
     * <li>LP relaxation: 6.9156751140 (MIPLIB 3.0 catalog).
     * </ul>
     */
    @Test
    public void testBlend2() {
        RelaxedMIPLIB.doTest("blend2.mps", "6.9156751140", null, null);
    }

    /**
     * bley_xs2 — 2257 rows × 2515 columns, 22175 non-zeros, 2515 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 9.7250333454E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testBley_xs2() {
        RelaxedMIPLIB.doTest("bley_xs2.mps", "9.7250333454E+04", null, null);
    }

    /**
     * blp-ic97 — 923 rows × 9845 columns, 118150 non-zeros, 9753 integer variables. In MIPLIB 2010 and 2017.
     * <ul>
     * <li>LP relaxation: 3846.358667 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testBlp_ic97() {
        RelaxedMIPLIB.doTest("blp-ic97.mps", "3846.358667", null, null);
    }

    /**
     * blp-ir98 — 486 rows × 6097 columns, 79153 non-zeros, 6031 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 2.2352023231E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testBlp_ir98() {
        RelaxedMIPLIB.doTest("blp-ir98.mps", "2.2352023231E+03", null, null);
    }

    /**
     * bm23 — 20 rows × 27 columns, 505 non-zeros, 27 integer variables. In MIPLIB 2.0.
     * <ul>
     * <li>LP relaxation: 2.0570921763E+01 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testBm23() {
        RelaxedMIPLIB.doTest("bm23.mps", "2.0570921763E+01", null, null);
    }

    /**
     * bnatt350 — 4923 rows × 3150 columns, 19062 non-zeros, 3150 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 0 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testBnatt350() {
        RelaxedMIPLIB.doTest("bnatt350.mps", "0", null, null);
    }

    /**
     * bnatt400 — 5614 rows × 3600 columns, 21699 non-zeros, 3600 integer variables. In MIPLIB 2010 and 2017.
     * <ul>
     * <li>LP relaxation: 0 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testBnatt400() {
        RelaxedMIPLIB.doTest("bnatt400.mps", "0", null, null);
    }

    /**
     * bnatt500 — 7029 rows × 4500 columns, 27204 non-zeros, 4500 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 0.0000000000E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testBnatt500() {
        RelaxedMIPLIB.doTest("bnatt500.mps", "0.0000000000E+00", null, null);
    }

    /**
     * bppc4-08 — 111 rows × 1456 columns, 23966 non-zeros, 1454 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 5.1590000000E+01 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testBppc4_08() {
        RelaxedMIPLIB.doTest("bppc4-08.mps", "5.1590000000E+01", null, null);
    }

    /**
     * bppc8-02 — 59 rows × 232 columns, 4389 non-zeros, 230 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 4.8650000000E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testBppc8_02() {
        RelaxedMIPLIB.doTest("bppc8-02.mps", "4.8650000000E+02", null, null);
    }

    /**
     * bppc8-09 — 67 rows × 431 columns, 9053 non-zeros, 429 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 4.4443604651E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testBppc8_09() {
        RelaxedMIPLIB.doTest("bppc8-09.mps", "4.4443604651E+02", null, null);
    }

    /**
     * brasil — 3364 rows × 6612 columns, 16530 non-zeros, 3306 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 2.2087083333E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testBrasil() {
        RelaxedMIPLIB.doTest("brasil.mps", "2.2087083333E+03", null, null);
    }

    /**
     * cap6000 — 2176 rows × 6000 columns, 54244 non-zeros, 6000 integer variables. In MIPLIB 3.0, 2003 and
     * 2017.
     * <ul>
     * <li>LP relaxation: -2451537.325 (MIPLIB 3.0 catalog).
     * </ul>
     */
    @Test
    public void testCap6000() {
        RelaxedMIPLIB.doTest("cap6000.mps", "-2451537.325", null, null);
    }

    /**
     * chromaticindex128-5 — 8447 rows × 9216 columns, 33784 non-zeros, 9216 integer variables. In MIPLIB
     * 2017.
     * <ul>
     * <li>LP relaxation: 3.0000000000E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testChromaticindex128_5() {
        RelaxedMIPLIB.doTest("chromaticindex128-5.mps", "3.0000000000E+00", null, null);
    }

    /**
     * chromaticindex32-8 — 2111 rows × 2304 columns, 8440 non-zeros, 2304 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 3.0000000000E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testChromaticindex32_8() {
        RelaxedMIPLIB.doTest("chromaticindex32-8.mps", "3.0000000000E+00", null, null);
    }

    /**
     * cod105 — 1024 rows × 1024 columns, 58368 non-zeros, 1024 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: -1.8285714286E+01 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testCod105() {
        RelaxedMIPLIB.doTest("cod105.mps", "-1.8285714286E+01", null, null);
    }

    /**
     * control30-3-2-3 — 512 rows × 332 columns, 1474 non-zeros, 90 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: -2.0763026788E+07 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testControl30_3_2_3() {
        RelaxedMIPLIB.doTest("control30-3-2-3.mps", "-2.0763026788E+07", null, null);
    }

    /**
     * cost266-UUE — 1446 rows × 4161 columns, 16473 non-zeros, 171 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 2.0161515664E+07 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testCost266_UUE() {
        RelaxedMIPLIB.doTest("cost266-UUE.mps", "2.0161515664E+07", null, null);
    }

    /**
     * cov1075 — 637 rows × 120 columns, 14400 non-zeros, 120 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 17.142857 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testCov1075() {
        RelaxedMIPLIB.doTest("cov1075.mps", "17.142857", null, null);
    }

    /**
     * cracpb1 — 143 rows × 572 columns, 4730 non-zeros, 572 integer variables. In MIPLIB 2.0.
     * <ul>
     * <li>LP relaxation: 2.2199000000E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testCracpb1() {
        RelaxedMIPLIB.doTest("cracpb1.mps", "2.2199000000E+04", null, null);
    }

    /**
     * csched007 — 351 rows × 1758 columns, 6429 non-zeros, 1457 integer variables. In MIPLIB 2010 and 2017.
     * <ul>
     * <li>LP relaxation: 269.251587 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testCsched007() {
        RelaxedMIPLIB.doTest("csched007.mps", "269.251587", null, null);
    }

    /**
     * csched008 — 351 rows × 1536 columns, 5688 non-zeros, 1284 integer variables. In MIPLIB 2010 and 2017.
     * <ul>
     * <li>LP relaxation: 171 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testCsched008() {
        RelaxedMIPLIB.doTest("csched008.mps", "171", null, null);
    }

    /**
     * csched010 — 351 rows × 1758 columns, 6426 non-zeros, 1457 integer variables. In MIPLIB 2010 and 2017.
     * <ul>
     * <li>LP relaxation: 332.422727 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testCsched010() {
        RelaxedMIPLIB.doTest("csched010.mps", "332.422727", null, null);
    }

    /**
     * cvrpsimple2i — 2762 rows × 1308 columns, 7592 non-zeros, 839 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 0.0000000000E+00 (computed: HiGHS and SCIP agree).
     * <li>Has an INDICATORS section. The value is for the constraints with a big-M that the MPS reader makes
     * of the indicator constraints.
     * </ul>
     */
    @Test
    public void testCvrpsimple2i() {
        RelaxedMIPLIB.doTest("cvrpsimple2i.mps", "0.0000000000E+00", null, null);
    }

    /**
     * cvs08r139-94 — 2398 rows × 1864 columns, 7568 non-zeros, 1864 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: -1.3900000000E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testCvs08r139_94() {
        RelaxedMIPLIB.doTest("cvs08r139-94.mps", "-1.3900000000E+02", null, null);
    }

    /**
     * cvs16r106-72 — 3608 rows × 2848 columns, 11584 non-zeros, 2848 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: -1.0600000000E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testCvs16r106_72() {
        RelaxedMIPLIB.doTest("cvs16r106-72.mps", "-1.0600000000E+02", null, null);
    }

    /**
     * cvs16r128-89 — 4633 rows × 3472 columns, 14576 non-zeros, 3472 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: -1.2800000000E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testCvs16r128_89() {
        RelaxedMIPLIB.doTest("cvs16r128-89.mps", "-1.2800000000E+02", null, null);
    }

    /**
     * cvs16r70-62 — 3278 rows × 2112 columns, 9632 non-zeros, 2112 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: -7.0000000000E+01 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testCvs16r70_62() {
        RelaxedMIPLIB.doTest("cvs16r70-62.mps", "-7.0000000000E+01", null, null);
    }

    /**
     * cvs16r89-60 — 3068 rows × 2384 columns, 9792 non-zeros, 2384 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: -8.9000000000E+01 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testCvs16r89_60() {
        RelaxedMIPLIB.doTest("cvs16r89-60.mps", "-8.9000000000E+01", null, null);
    }

    /**
     * danoint — 664 rows × 521 columns, 3233 non-zeros, 56 integer variables. In MIPLIB 3.0, 2003, 2010 and
     * 2017.
     * <ul>
     * <li>LP relaxation: 62.637280418 (MIPLIB 3.0 catalog and MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testDanoint() {
        RelaxedMIPLIB.doTest("danoint.mps", "62.637280418", null, null);
    }

    /**
     * dcmulti — 290 rows × 548 columns, 1833 non-zeros, 75 integer variables. In MIPLIB 2.0, 3.0 and 2017.
     * <ul>
     * <li>LP relaxation: 183975.5397 (MIPLIB 3.0 catalog).
     * </ul>
     */
    @Test
    public void testDcmulti() {
        RelaxedMIPLIB.doTest("dcmulti.mps", "183975.5397", null, null);
    }

    /**
     * dfn-gwin-UUM — 158 rows × 938 columns, 2723 non-zeros, 90 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 27467.257235 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testDfn_gwin_UUM() {
        RelaxedMIPLIB.doTest("dfn-gwin-UUM.mps", "27467.257235", null, null);
    }

    /**
     * diamond — 4 rows × 2 columns, 9 non-zeros, 2 integer variables. In MIPLIB 2.0.
     * <ul>
     * <li>LP relaxation: -1.0000000000E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testDiamond() {
        RelaxedMIPLIB.doTest("diamond.mps", "-1.0000000000E+00", null, null);
    }

    /**
     * disctom — 399 rows × 10000 columns, 40000 non-zeros, 10000 integer variables. In MIPLIB 2003 and 2017.
     * <ul>
     * <li>LP relaxation: -5.0000000000E+03 (computed: SCIP and ojAlgo agree, HiGHS doesn't solve it within 5
     * minutes).
     * </ul>
     */
    @Test
    public void testDisctom() {
        RelaxedMIPLIB.doTest("disctom.mps", "-5.0000000000E+03", null, null);
    }

    /**
     * dsbmip — 1182 rows × 1886 columns, 9768 non-zeros, 192 integer variables. In MIPLIB 2.0, 3.0 and 2017.
     * <ul>
     * <li>LP relaxation: -305.19817501 (MIPLIB 3.0 catalog).
     * </ul>
     */
    @Test
    public void testDsbmip() {
        RelaxedMIPLIB.doTest("dsbmip.mps", "-305.19817501", null, null);
    }

    /**
     * egout — 98 rows × 141 columns, 392 non-zeros, 55 integer variables. In MIPLIB 2.0 and 3.0.
     * <ul>
     * <li>LP relaxation: 149.589 (MIPLIB 3.0 catalog).
     * <li>Compared at 6 significant digits, not 8: the published value has 6, and is 2E-6 (relative) from the
     * optimum.
     * </ul>
     */
    @Test
    public void testEgout() {
        RelaxedMIPLIB.doTest("egout.mps", "149.589", null, NumberContext.of(6, 6));
    }

    /**
     * eil33-2 — 32 rows × 4516 columns, 48759 non-zeros, 4516 integer variables. In MIPLIB 2010 and 2017.
     * <ul>
     * <li>LP relaxation: 811.278996 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testEil33_2() {
        RelaxedMIPLIB.doTest("eil33-2.mps", "811.278996", null, null);
    }

    /**
     * eilB101 — 100 rows × 2818 columns, 26938 non-zeros, 2818 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 1075.247691 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testEilB101() {
        RelaxedMIPLIB.doTest("eilB101.mps", "1075.247691", null, null);
    }

    /**
     * https://miplib.zib.de/instance_details_ej.html
     * <ul>
     * Mac Pro (Early 2009)
     * <li>2019-01-28: 900s terminated without finding any feasible solution
     * </ul>
     */
    @Test
    public void testEj() {
        RelaxedMIPLIB.doTest("ej.mps", "1", null, null);
    }

    /**
     * enigma — 21 rows × 100 columns, 298 non-zeros, 100 integer variables. In MIPLIB 2.0 and 3.0.
     * <ul>
     * <li>LP relaxation: 0.0 (MIPLIB 3.0 catalog).
     * </ul>
     */
    @Test
    public void testEnigma() {
        RelaxedMIPLIB.doTest("enigma.mps", "0.0", null, null);
    }

    /**
     * enlight_hard — 100 rows × 200 columns, 660 non-zeros, 200 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 0.0000000000E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testEnlight_hard() {
        RelaxedMIPLIB.doTest("enlight_hard.mps", "0.0000000000E+00", null, null);
    }

    /**
     * enlight11 — 121 rows × 242 columns, 803 non-zeros, 242 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 0.0000000000E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testEnlight11() {
        RelaxedMIPLIB.doTest("enlight11.mps", "0.0000000000E+00", null, null);
    }

    /**
     * enlight13 — 169 rows × 338 columns, 1131 non-zeros, 338 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 0 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testEnlight13() {
        RelaxedMIPLIB.doTest("enlight13.mps", "0", null, null);
    }

    /**
     * enlight14 — 196 rows × 392 columns, 1316 non-zeros, 392 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 0 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testEnlight14() {
        RelaxedMIPLIB.doTest("enlight14.mps", "0", null, null);
    }

    /**
     * enlight15 — 225 rows × 450 columns, 1515 non-zeros, 450 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 0 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testEnlight15() {
        RelaxedMIPLIB.doTest("enlight15.mps", "0", null, null);
    }

    /**
     * enlight16 — 256 rows × 512 columns, 1728 non-zeros, 512 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 0 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testEnlight16() {
        RelaxedMIPLIB.doTest("enlight16.mps", "0", null, null);
    }

    /**
     * enlight4 — 16 rows × 32 columns, 96 non-zeros, 32 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 0.0000000000E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testEnlight4() {
        RelaxedMIPLIB.doTest("enlight4.mps", "0.0000000000E+00", null, null);
    }

    /**
     * enlight8 — 64 rows × 128 columns, 416 non-zeros, 128 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 0.0000000000E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testEnlight8() {
        RelaxedMIPLIB.doTest("enlight8.mps", "0.0000000000E+00", null, null);
    }

    /**
     * enlight9 — 81 rows × 162 columns, 531 non-zeros, 162 integer variables. In MIPLIB 2010 and 2017.
     * <ul>
     * <li>LP relaxation: 0 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testEnlight9() {
        RelaxedMIPLIB.doTest("enlight9.mps", "0", null, null);
    }

    /**
     * exp-1-500-5-5 — 550 rows × 990 columns, 2970 non-zeros, 250 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 2.8427048405E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testExp_1_500_5_5() {
        RelaxedMIPLIB.doTest("exp-1-500-5-5.mps", "2.8427048405E+04", null, null);
    }

    /**
     * f2gap201600 — 20 rows × 1600 columns, 4784 non-zeros, 1600 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 7.6429862296E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testF2gap201600() {
        RelaxedMIPLIB.doTest("f2gap201600.mps", "7.6429862296E+04", null, null);
    }

    /**
     * f2gap401600 — 40 rows × 1600 columns, 4793 non-zeros, 1600 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 8.2274237434E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testF2gap401600() {
        RelaxedMIPLIB.doTest("f2gap401600.mps", "8.2274237434E+04", null, null);
    }

    /**
     * f2gap40400 — 40 rows × 400 columns, 1197 non-zeros, 400 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 2.0650898154E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testF2gap40400() {
        RelaxedMIPLIB.doTest("f2gap40400.mps", "2.0650898154E+04", null, null);
    }

    /**
     * f2gap801600 — 80 rows × 1600 columns, 4793 non-zeros, 1600 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 8.6570120867E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testF2gap801600() {
        RelaxedMIPLIB.doTest("f2gap801600.mps", "8.6570120867E+04", null, null);
    }

    /**
     * fastxgemm-n2r6s0t2 — 5998 rows × 784 columns, 19584 non-zeros, 48 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 2.7000000000E+01 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testFastxgemm_n2r6s0t2() {
        RelaxedMIPLIB.doTest("fastxgemm-n2r6s0t2.mps", "2.7000000000E+01", null, null);
    }

    /**
     * fastxgemm-n2r7s4t1 — 6972 rows × 904 columns, 22816 non-zeros, 56 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 2.7000000000E+01 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testFastxgemm_n2r7s4t1() {
        RelaxedMIPLIB.doTest("fastxgemm-n2r7s4t1.mps", "2.7000000000E+01", null, null);
    }

    /**
     * fhnw-binpack4-18 — 650 rows × 520 columns, 2392 non-zeros, 481 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 0.0000000000E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testFhnw_binpack4_18() {
        RelaxedMIPLIB.doTest("fhnw-binpack4-18.mps", "0.0000000000E+00", null, null);
    }

    /**
     * fhnw-binpack4-4 — 620 rows × 520 columns, 2332 non-zeros, 481 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 0.0000000000E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testFhnw_binpack4_4() {
        RelaxedMIPLIB.doTest("fhnw-binpack4-4.mps", "0.0000000000E+00", null, null);
    }

    /**
     * fhnw-binpack4-48 — 4480 rows × 3710 columns, 17290 non-zeros, 3605 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 0.0000000000E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testFhnw_binpack4_48() {
        RelaxedMIPLIB.doTest("fhnw-binpack4-48.mps", "0.0000000000E+00", null, null);
    }

    /**
     * fhnw-binpack4-77 — 4922 rows × 3924 columns, 17726 non-zeros, 3816 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 0.0000000000E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testFhnw_binpack4_77() {
        RelaxedMIPLIB.doTest("fhnw-binpack4-77.mps", "0.0000000000E+00", null, null);
    }

    /**
     * fiber — 363 rows × 1298 columns, 4198 non-zeros, 1254 integer variables. In MIPLIB 3.0, 2003 and 2017.
     * <ul>
     * <li>LP relaxation: 156082.51759 (MIPLIB 3.0 catalog).
     * </ul>
     */
    @Test
    public void testFiber() {
        RelaxedMIPLIB.doTest("fiber.mps", "156082.51759", null, null);
    }

    /**
     * fillomino7x7-0i — 9638 rows × 6761 columns, 23744 non-zeros, 6676 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 0.0000000000E+00 (computed: HiGHS and SCIP agree).
     * <li>Has an INDICATORS section. The value is for the constraints with a big-M that the MPS reader makes
     * of the indicator constraints.
     * </ul>
     */
    @Test
    public void testFillomino7x7_0i() {
        RelaxedMIPLIB.doTest("fillomino7x7-0i.mps", "0.0000000000E+00", null, null);
    }

    /**
     * fixnet3 — 478 rows × 878 columns, 2631 non-zeros, 378 integer variables. In MIPLIB 2.0.
     * <ul>
     * <li>LP relaxation: 4.0717018000E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testFixnet3() {
        RelaxedMIPLIB.doTest("fixnet3.mps", "4.0717018000E+04", null, null);
    }

    /**
     * fixnet4 — 478 rows × 878 columns, 2621 non-zeros, 378 integer variables. In MIPLIB 2.0.
     * <ul>
     * <li>LP relaxation: 4.2579660000E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testFixnet4() {
        RelaxedMIPLIB.doTest("fixnet4.mps", "4.2579660000E+03", null, null);
    }

    /**
     * fixnet6 — 478 rows × 878 columns, 2550 non-zeros, 378 integer variables. In MIPLIB 2.0, 3.0 and 2003.
     * <ul>
     * <li>LP relaxation: 1200.88 (MIPLIB 3.0 catalog).
     * <li>Compared at 6 significant digits, not 8: the published value has 6, and is 3E-6 (relative) from the
     * optimum.
     * </ul>
     */
    @Test
    public void testFixnet6() {
        RelaxedMIPLIB.doTest("fixnet6.mps", "1200.88", null, NumberContext.of(6, 6));
    }

    /**
     * https://miplib.zib.de/instance_details_flugpl.html
     * <ul>
     * Mac Pro (Early 2009)
     * <li>2019-01-28: 1s finsihed with optimal solution
     * </ul>
     */
    @Test
    public void testFlugpl() {
        RelaxedMIPLIB.doTest("flugpl.mps", "1167185.7255923203", null, null);
    }

    /**
     * flugplinf — 19 rows × 18 columns, 82 non-zeros, 11 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 1.1671857256E+06 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testFlugplinf() {
        RelaxedMIPLIB.doTest("flugplinf.mps", "1.1671857256E+06", null, null);
    }

    /**
     * g200x740 — 940 rows × 1480 columns, 4440 non-zeros, 740 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 3.4077542667E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testG200x740() {
        RelaxedMIPLIB.doTest("g200x740.mps", "3.4077542667E+04", null, null);
    }

    /**
     * g503inf — 41 rows × 48 columns, 192 non-zeros, 24 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 1.9592377309E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testG503inf() {
        RelaxedMIPLIB.doTest("g503inf.mps", "1.9592377309E+02", null, null);
    }

    /**
     * gen — 780 rows × 870 columns, 3174 non-zeros, 150 integer variables. In MIPLIB 2.0, 3.0 and 2017.
     * <ul>
     * <li>LP relaxation: 112130.0 (MIPLIB 3.0 catalog).
     * <li>Compared at 7 significant digits, not 8: the published value has 7, and is 4E-7 (relative) from the
     * optimum.
     * </ul>
     */
    @Test
    public void testGen() {
        RelaxedMIPLIB.doTest("gen.mps", "112130.0", null, NumberContext.of(7, 6));
    }

    /**
     * https://miplib.zib.de/instance_details_gen-ip002.html
     * <ul>
     * Mac Pro (Early 2009)
     * <li>2019-01-28: 300s expected: <-4783.733392> but was: <-4778.1844607>
     * </ul>
     */
    @Test
    public void testGen_ip002() {
        RelaxedMIPLIB.doTest("gen-ip002.mps", "-4840.541961300889", null, null);
    }

    /**
     * gen-ip016 — 24 rows × 28 columns, 700 non-zeros, 28 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: -9.5056281728E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testGen_ip016() {
        RelaxedMIPLIB.doTest("gen-ip016.mps", "-9.5056281728E+03", null, null);
    }

    /**
     * https://miplib.zib.de/instance_details_gen-ip021.html
     * <ul>
     * Mac Pro (Early 2009)
     * <li>2019-01-28: 300s expected: <2361.45419519> but was: <2362.7631500641996>
     * </ul>
     */
    @Test
    public void testGen_ip021() {
        RelaxedMIPLIB.doTest("gen-ip021.mps", "2327.84258448875", null, null);
    }

    /**
     * https://miplib.zib.de/instance_details_gen-ip036.html
     * <ul>
     * Mac Pro (Early 2009)
     * <li>2019-01-28: 300s expected: <-4606.67961> but was: <-4602.60643892>
     * </ul>
     */
    @Test
    public void testGen_ip036() {
        RelaxedMIPLIB.doTest("gen-ip036.mps", "-4632.29815287346", null, null);
    }

    /**
     * https://miplib.zib.de/instance_details_gen-ip054.html
     * <ul>
     * Mac Pro (Early 2009)
     * <li>2019-01-28: 300s expected: <6840.966> but was: <6852.1883509>
     * </ul>
     */
    @Test
    public void testGen_ip054() {
        RelaxedMIPLIB.doTest("gen-ip054.mps", "6765.2090427", null, null);
    }

    /**
     * gesa2 — 1392 rows × 1224 columns, 6000 non-zeros, 408 integer variables. In MIPLIB 3.0 and 2003.
     * <ul>
     * <li>LP relaxation: 25476489.678 (MIPLIB 3.0 catalog).
     * </ul>
     */
    @Test
    public void testGesa2() {
        RelaxedMIPLIB.doTest("gesa2.mps", "25476489.678", null, null);
    }

    /**
     * gesa2-o — 1248 rows × 1224 columns, 4608 non-zeros, 720 integer variables. In MIPLIB 2003.
     * <ul>
     * <li>LP relaxation: 2.5476489678E+07 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testGesa2_o() {
        RelaxedMIPLIB.doTest("gesa2-o.mps", "2.5476489678E+07", null, null);
    }

    /**
     * gesa3 — 1368 rows × 1152 columns, 5736 non-zeros, 384 integer variables. In MIPLIB 3.0.
     * <ul>
     * <li>LP relaxation: 27833632.451 (MIPLIB 3.0 catalog).
     * </ul>
     */
    @Test
    public void testGesa3() {
        RelaxedMIPLIB.doTest("gesa3.mps", "27833632.451", null, null);
    }

    /**
     * gesa3_o — 1224 rows × 1152 columns, 4416 non-zeros, 672 integer variables. In MIPLIB 3.0.
     * <ul>
     * <li>LP relaxation: 27833632.451 (MIPLIB 3.0 catalog).
     * </ul>
     */
    @Test
    public void testGesa3_o() {
        RelaxedMIPLIB.doTest("gesa3_o.mps", "27833632.451", null, null);
    }

    /**
     * glass-sc — 6119 rows × 214 columns, 64132 non-zeros, 214 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 1.4080295857E+01 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testGlass_sc() {
        RelaxedMIPLIB.doTest("glass-sc.mps", "1.4080295857E+01", null, null);
    }

    /**
     * glass4 — 396 rows × 322 columns, 1835 non-zeros, 302 integer variables. In MIPLIB 2003, 2010 and 2017.
     * <ul>
     * <li>LP relaxation: 800002400 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testGlass4() {
        RelaxedMIPLIB.doTest("glass4.mps", "800002400", null, null);
    }

    /**
     * gmu-35-40 — 424 rows × 1205 columns, 5893 non-zeros, 1200 integer variables. In MIPLIB 2010 and 2017.
     * <ul>
     * <li>LP relaxation: -2406943.556343 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testGmu_35_40() {
        RelaxedMIPLIB.doTest("gmu-35-40.mps", "-2406943.556343", null, null);
    }

    /**
     * gmu-35-50 — 435 rows × 1919 columns, 10407 non-zeros, 1914 integer variables. In MIPLIB 2010 and 2017.
     * <ul>
     * <li>LP relaxation: -2608070.315743 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testGmu_35_50() {
        RelaxedMIPLIB.doTest("gmu-35-50.mps", "-2608070.315743", null, null);
    }

    /**
     * go19 — 441 rows × 441 columns, 2246 non-zeros, 441 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 76.530222 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testGo19() {
        RelaxedMIPLIB.doTest("go19.mps", "76.530222", null, null);
    }

    /**
     * https://miplib.zib.de/instance_details_gr4x6.html
     * <ul>
     * Mac Pro (Early 2009)
     * <li>2019-01-28: 0s finsihed with optimal solution
     * </ul>
     */
    @Test
    public void testGr4x6() {
        RelaxedMIPLIB.doTest("gr4x6.mps", "185.55", null, null);
    }

    /**
     * graph20-20-1rand — 5587 rows × 2183 columns, 19314 non-zeros, 2183 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: -3.7000000000E+01 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testGraph20_20_1rand() {
        RelaxedMIPLIB.doTest("graph20-20-1rand.mps", "-3.7000000000E+01", null, null);
    }

    /**
     * graphdraw-domain — 865 rows × 254 columns, 2654 non-zeros, 200 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 1.2672000000E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testGraphdraw_domain() {
        RelaxedMIPLIB.doTest("graphdraw-domain.mps", "1.2672000000E+04", null, null);
    }

    /**
     * graphdraw-gemcutter — 474 rows × 166 columns, 1458 non-zeros, 128 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 4.3100000000E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testGraphdraw_gemcutter() {
        RelaxedMIPLIB.doTest("graphdraw-gemcutter.mps", "4.3100000000E+03", null, null);
    }

    /**
     * gsvm2rl3 — 180 rows × 241 columns, 4200 non-zeros, 60 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 1.2000000000E-02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testGsvm2rl3() {
        RelaxedMIPLIB.doTest("gsvm2rl3.mps", "1.2000000000E-02", null, null);
    }

    /**
     * gsvm2rl5 — 300 rows × 401 columns, 11000 non-zeros, 100 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 2.0000000000E-01 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testGsvm2rl5() {
        RelaxedMIPLIB.doTest("gsvm2rl5.mps", "2.0000000000E-01", null, null);
    }

    /**
     * gt2 — 29 rows × 188 columns, 468 non-zeros, 188 integer variables. In MIPLIB 3.0 and 2017.
     * <ul>
     * <li>LP relaxation: 13460.233074 (MIPLIB 3.0 catalog).
     * </ul>
     */
    @Test
    public void testGt2() {
        RelaxedMIPLIB.doTest("gt2.mps", "13460.233074", null, null);
    }

    /**
     * gus-sch — 5984 rows × 5475 columns, 34094 non-zeros, 5472 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: -1.2057303922E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testGus_sch() {
        RelaxedMIPLIB.doTest("gus-sch.mps", "-1.2057303922E+03", null, null);
    }

    /**
     * h50x2450 — 2549 rows × 4900 columns, 17052 non-zeros, 2450 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 1.1147731511E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testH50x2450() {
        RelaxedMIPLIB.doTest("h50x2450.mps", "1.1147731511E+04", null, null);
    }

    /**
     * haprp — 1048 rows × 1828 columns, 5363 non-zeros, 1828 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 3.6659632135E+06 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testHaprp() {
        RelaxedMIPLIB.doTest("haprp.mps", "3.6659632135E+06", null, null);
    }

    /**
     * harp2 — 112 rows × 2993 columns, 8833 non-zeros, 2993 integer variables. In MIPLIB 3.0, 2003 and 2010.
     * <ul>
     * <li>LP relaxation: -74353341.5023 (MIPLIB 3.0 catalog and MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testHarp2() {
        RelaxedMIPLIB.doTest("harp2.mps", "-74353341.5023", null, null);
    }

    /**
     * hypothyroid-k1 — 5195 rows × 2602 columns, 433888 non-zeros, 2602 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: -2.9028525856E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testHypothyroid_k1() {
        RelaxedMIPLIB.doTest("hypothyroid-k1.mps", "-2.9028525856E+03", null, null);
    }

    /**
     * ic97_potential — 1046 rows × 728 columns, 3418 non-zeros, 523 integer variables. In MIPLIB 2010 and
     * 2017.
     * <ul>
     * <li>LP relaxation: 3868 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testIc97_potential() {
        RelaxedMIPLIB.doTest("ic97_potential.mps", "3868", null, null);
    }

    /**
     * ic97_tension — 319 rows × 703 columns, 2264 non-zeros, 180 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 3.8920000000E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testIc97_tension() {
        RelaxedMIPLIB.doTest("ic97_tension.mps", "3.8920000000E+03", null, null);
    }

    /**
     * icir97_tension — 1203 rows × 2494 columns, 22741 non-zeros, 835 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 6.3020000000E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testIcir97_tension() {
        RelaxedMIPLIB.doTest("icir97_tension.mps", "6.3020000000E+03", null, null);
    }

    /**
     * iis-100-0-cov — 3831 rows × 100 columns, 23086 non-zeros, 100 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 16.666667 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testIis_100_0_cov() {
        RelaxedMIPLIB.doTest("iis-100-0-cov.mps", "16.666667", null, null);
    }

    /**
     * iis-bupa-cov — 4803 rows × 345 columns, 38737 non-zeros, 345 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 26.497217 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testIis_bupa_cov() {
        RelaxedMIPLIB.doTest("iis-bupa-cov.mps", "26.497217", null, null);
    }

    /**
     * iis-glass-cov — 5375 rows × 214 columns, 56347 non-zeros, 214 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 1.3460608515E+01 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testIis_glass_cov() {
        RelaxedMIPLIB.doTest("iis-glass-cov.mps", "1.3460608515E+01", null, null);
    }

    /**
     * iis-hc-cov — 9727 rows × 297 columns, 143268 non-zeros, 297 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 9.5170607742E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testIis_hc_cov() {
        RelaxedMIPLIB.doTest("iis-hc-cov.mps", "9.5170607742E+00", null, null);
    }

    /**
     * iis-pima-cov — 7201 rows × 768 columns, 72709 non-zeros, 768 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 26.620389 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testIis_pima_cov() {
        RelaxedMIPLIB.doTest("iis-pima-cov.mps", "26.620389", null, null);
    }

    /**
     * k16x240 — 256 rows × 480 columns, 1440 non-zeros, 240 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 2769.838 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testK16x240() {
        RelaxedMIPLIB.doTest("k16x240.mps", "2769.838", null, null);
    }

    /**
     * k16x240b — 256 rows × 480 columns, 1440 non-zeros, 240 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 3.3207710000E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testK16x240b() {
        RelaxedMIPLIB.doTest("k16x240b.mps", "3.3207710000E+03", null, null);
    }

    /**
     * khb05250 — 101 rows × 1350 columns, 3973 non-zeros, 24 integer variables. In MIPLIB 2.0, 3.0 and 2017.
     * <ul>
     * <li>LP relaxation: 95919464.0 (MIPLIB 3.0 catalog).
     * </ul>
     */
    @Test
    public void testKhb05250() {
        RelaxedMIPLIB.doTest("khb05250.mps", "95919464.0", null, null);
    }

    /**
     * l152lav — 97 rows × 1989 columns, 11911 non-zeros, 1989 integer variables. In MIPLIB 2.0 and 3.0.
     * <ul>
     * <li>LP relaxation: 4656.36 (MIPLIB 3.0 catalog).
     * <li>Compared at 7 significant digits, not 8: the published value has 6, and is 8E-7 (relative) from the
     * optimum.
     * </ul>
     */
    @Test
    public void testL152lav() {
        RelaxedMIPLIB.doTest("l152lav.mps", "4656.36", null, NumberContext.of(7, 6));
    }

    /**
     * leo1 — 593 rows × 6731 columns, 131219 non-zeros, 6730 integer variables. In MIPLIB 2010 and 2017.
     * <ul>
     * <li>LP relaxation: 388573315.509608 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testLeo1() {
        RelaxedMIPLIB.doTest("leo1.mps", "388573315.509608", null, null);
    }

    /**
     * liu — 2178 rows × 1156 columns, 10629 non-zeros, 1089 integer variables. In MIPLIB 2003.
     * <ul>
     * <li>LP relaxation: 3.4600000000E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testLiu() {
        RelaxedMIPLIB.doTest("liu.mps", "3.4600000000E+02", null, null);
    }

    /**
     * lotsize — 1920 rows × 2985 columns, 8955 non-zeros, 1195 integer variables. In MIPLIB 2010 and 2017.
     * <ul>
     * <li>LP relaxation: 348385.346551 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testLotsize() {
        RelaxedMIPLIB.doTest("lotsize.mps", "348385.346551", null, null);
    }

    /**
     * lp4l — 85 rows × 1086 columns, 5763 non-zeros, 1086 integer variables. In MIPLIB 2.0.
     * <ul>
     * <li>LP relaxation: 2.9425000000E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testLp4l() {
        RelaxedMIPLIB.doTest("lp4l.mps", "2.9425000000E+03", null, null);
    }

    /**
     * lrn — 8491 rows × 7253 columns, 52703 non-zeros, 2455 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 4.2329822031E+07 (computed: HiGHS and SCIP agree).
     * <li>ojAlgo, November 2026: OPTIMAL at 4.2481871E7, 0.36% above the optimum.
     * </ul>
     */
    @Test
    public void testLrn() {
        RelaxedMIPLIB.doTest("lrn.mps", "4.2329822031E+07", null, null);
    }

    /**
     * lseu — 28 rows × 89 columns, 394 non-zeros, 89 integer variables. In MIPLIB 2.0 and 3.0.
     * <ul>
     * <li>LP relaxation: 834.68 (MIPLIB 3.0 catalog).
     * <li>Compared at 6 significant digits, not 8: the published value has 5, and is 3E-6 (relative) from the
     * optimum.
     * </ul>
     */
    @Test
    public void testLseu() {
        RelaxedMIPLIB.doTest("lseu.mps", "834.68", null, NumberContext.of(6, 6));
    }

    /**
     * m100n500k4r1 — 100 rows × 500 columns, 2500 non-zeros, 500 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: -25 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testM100n500k4r1() {
        RelaxedMIPLIB.doTest("m100n500k4r1.mps", "-25", null, null);
    }

    /**
     * macrophage — 3164 rows × 2260 columns, 11074 non-zeros, 2260 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 0 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testMacrophage() {
        RelaxedMIPLIB.doTest("macrophage.mps", "0", null, null);
    }

    /**
     * There are 2 different objective function rows, "N F52" and "N F53". Must pick and use "F52".
     */
    @Test
    public void testMad() {
        RelaxedMIPLIB.doTest("mad.mps", "0", null, null);
    }

    /**
     * manna81 — 6480 rows × 3321 columns, 16281 non-zeros, 3321 integer variables. In MIPLIB 2003 and 2017.
     * <ul>
     * <li>LP relaxation: -1.3297000000E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testManna81() {
        RelaxedMIPLIB.doTest("manna81.mps", "-1.3297000000E+04", null, null);
    }

    /**
     * https://miplib.zib.de/instance_details_markshare_4_0.html
     * <ul>
     * Mac Pro (Early 2009)
     * <li>2019-01-28: 15s finsihed with optimal solution
     * </ul>
     */
    @Test
    public void testMarkshare_4_0() {
        RelaxedMIPLIB.doTest("markshare_4_0.mps", "0", null, null);
    }

    /**
     * <a href="http://miplib.zib.de/miplib2010/markshare_5_0.php">MIPLIB 2010</a>
     * https://miplib.zib.de/instance_details_markshare_5_0.html
     * <p>
     * N/A in MIPLIB 2003
     * <p>
     * LP: 0.00000000e+00
     * <p>
     * MIP: 1.00000000e+00
     */
    @Test
    public void testMarkshare_5_0() {
        RelaxedMIPLIB.doTest("markshare_5_0.mps", "0.00000000e+00", null, null);
    }

    /**
     * https://miplib.zib.de/instance_details_markshare1.html
     * <p>
     * N/A in MIPLIB 2010
     * <p>
     * <a href="http://miplib.zib.de/miplib2003/miplib2003/markshare1.php">MIPLIB 2003</a>
     * <p>
     * LP: 0.00000000e+00
     * <p>
     * MIP: 1.00000000e+00
     */
    @Test
    public void testMarkshare1() {
        RelaxedMIPLIB.doTest("markshare1.mps", "0", null, null);
    }

    /**
     * N/A in MIPLIB 2010
     * <p>
     * <a href="http://miplib.zib.de/miplib2003/miplib2003/markshare2.php">MIPLIB 2003</a>
     * <p>
     * LP: 0.00000000e+00
     * <p>
     * MIP: 1.00000000e+00
     */
    @Test
    public void testMarkshare2() {
        RelaxedMIPLIB.doTest("markshare2.mps", "0", null, null);
    }

    /**
     * mas74 — 13 rows × 151 columns, 1857 non-zeros, 150 integer variables. In MIPLIB 3.0, 2003 and 2017.
     * <ul>
     * <li>LP relaxation: 10482.795280 (MIPLIB 3.0 catalog).
     * </ul>
     */
    @Test
    public void testMas74() {
        RelaxedMIPLIB.doTest("mas74.mps", "10482.795280", null, null);
    }

    /**
     * N/A in MIPLIB 2010
     * <p>
     * <a href="http://miplib.zib.de/miplib2003/miplib2003/mas76.php">MIPLIB 2003</a>
     * <p>
     * LP: 3.88939036e+04
     * <p>
     * MIP: 4.00050541e+04
     */
    @Test
    public void testMas76() {
        RelaxedMIPLIB.doTest("mas76.mps", "3.88939036e+04", null, null);
    }

    /**
     * maxgasflow — 7160 rows × 7437 columns, 22893 non-zeros, 2456 integer variables. In MIPLIB 2010 and
     * 2017.
     * <ul>
     * <li>LP relaxation: -70929535.9 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testMaxgasflow() {
        RelaxedMIPLIB.doTest("maxgasflow.mps", "-70929535.9", null, null);
    }

    /**
     * mc11 — 1920 rows × 3040 columns, 7600 non-zeros, 1520 integer variables. In MIPLIB 2010 and 2017.
     * <ul>
     * <li>LP relaxation: 608.84434 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testMc11() {
        RelaxedMIPLIB.doTest("mc11.mps", "608.84434", null, null);
    }

    /**
     * mc7 — 1920 rows × 3040 columns, 7600 non-zeros, 1520 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 3.6775739645E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testMc7() {
        RelaxedMIPLIB.doTest("mc7.mps", "3.6775739645E+02", null, null);
    }

    /**
     * mc8 — 1920 rows × 3040 columns, 7600 non-zeros, 1520 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 9.1764705882E+01 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testMc8() {
        RelaxedMIPLIB.doTest("mc8.mps", "9.1764705882E+01", null, null);
    }

    /**
     * mcsched — 2107 rows × 1747 columns, 8089 non-zeros, 1745 integer variables. In MIPLIB 2010 and 2017.
     * <ul>
     * <li>LP relaxation: 193774.753707 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testMcsched() {
        RelaxedMIPLIB.doTest("mcsched.mps", "193774.753707", null, null);
    }

    /**
     * mik-250-1-100-1 — 151 rows × 251 columns, 5602 non-zeros, 250 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: -79842.423635 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testMik_250_1_100_1() {
        RelaxedMIPLIB.doTest("mik-250-1-100-1.mps", "-79842.423635", null, null);
    }

    /**
     * mik-250-20-75-1 — 195 rows × 270 columns, 9540 non-zeros, 250 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: -5.9156757374E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testMik_250_20_75_1() {
        RelaxedMIPLIB.doTest("mik-250-20-75-1.mps", "-5.9156757374E+04", null, null);
    }

    /**
     * mik-250-20-75-2 — 195 rows × 270 columns, 9540 non-zeros, 250 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: -5.9987196374E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testMik_250_20_75_2() {
        RelaxedMIPLIB.doTest("mik-250-20-75-2.mps", "-5.9987196374E+04", null, null);
    }

    /**
     * mik-250-20-75-3 — 195 rows × 270 columns, 9540 non-zeros, 250 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: -6.0670366638E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testMik_250_20_75_3() {
        RelaxedMIPLIB.doTest("mik-250-20-75-3.mps", "-6.0670366638E+04", null, null);
    }

    /**
     * mik-250-20-75-4 — 195 rows × 270 columns, 9540 non-zeros, 250 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: -6.1651227098E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testMik_250_20_75_4() {
        RelaxedMIPLIB.doTest("mik-250-20-75-4.mps", "-6.1651227098E+04", null, null);
    }

    /**
     * mik-250-20-75-5 — 195 rows × 270 columns, 9540 non-zeros, 250 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: -6.0527437212E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testMik_250_20_75_5() {
        RelaxedMIPLIB.doTest("mik-250-20-75-5.mps", "-6.0527437212E+04", null, null);
    }

    /**
     * milo-v12-6-r1-58-1 — 9540 rows × 4440 columns, 25368 non-zeros, 1500 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 4.1098664817E+05 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testMilo_v12_6_r1_58_1() {
        RelaxedMIPLIB.doTest("milo-v12-6-r1-58-1.mps", "4.1098664817E+05", null, null);
    }

    /**
     * milo-v12-6-r2-40-1 — 5628 rows × 2688 columns, 14814 non-zeros, 840 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 2.0553232227E+05 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testMilo_v12_6_r2_40_1() {
        RelaxedMIPLIB.doTest("milo-v12-6-r2-40-1.mps", "2.0553232227E+05", null, null);
    }

    /**
     * mine-166-5 — 8429 rows × 830 columns, 20242 non-zeros, 830 integer variables. In MIPLIB 2010 and 2017.
     * <ul>
     * <li>LP relaxation: -821763677.673139 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testMine_166_5() {
        RelaxedMIPLIB.doTest("mine-166-5.mps", "-821763677.673139", null, null);
    }

    /**
     * mine-90-10 — 6270 rows × 900 columns, 16307 non-zeros, 900 integer variables. In MIPLIB 2010 and 2017.
     * <ul>
     * <li>LP relaxation: -887165318.510226 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testMine_90_10() {
        RelaxedMIPLIB.doTest("mine-90-10.mps", "-887165318.510226", null, null);
    }

    /**
     * misc01 — 54 rows × 83 columns, 746 non-zeros, 82 integer variables. In MIPLIB 2.0.
     * <ul>
     * <li>LP relaxation: 5.7000000000E+01 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testMisc01() {
        RelaxedMIPLIB.doTest("misc01.mps", "5.7000000000E+01", null, null);
    }

    /**
     * misc02 — 39 rows × 59 columns, 414 non-zeros, 58 integer variables. In MIPLIB 2.0.
     * <ul>
     * <li>LP relaxation: 1.0100000000E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testMisc02() {
        RelaxedMIPLIB.doTest("misc02.mps", "1.0100000000E+03", null, null);
    }

    /**
     * misc03 — 96 rows × 160 columns, 2054 non-zeros, 159 integer variables. In MIPLIB 2.0 and 3.0.
     * <ul>
     * <li>LP relaxation: 1910.0 (MIPLIB 3.0 catalog).
     * </ul>
     */
    @Test
    public void testMisc03() {
        RelaxedMIPLIB.doTest("misc03.mps", "1910.0", null, null);
    }

    /**
     * misc04 — 1725 rows × 4897 columns, 17253 non-zeros, 30 integer variables. In MIPLIB 2.0.
     * <ul>
     * <li>LP relaxation: 2.6564240002E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testMisc04() {
        RelaxedMIPLIB.doTest("misc04.mps", "2.6564240002E+03", null, null);
    }

    /**
     * misc04inf — 1726 rows × 4897 columns, 17254 non-zeros, 30 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 2.6564240002E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testMisc04inf() {
        RelaxedMIPLIB.doTest("misc04inf.mps", "2.6564240002E+03", null, null);
    }

    /**
     * misc05 — 300 rows × 136 columns, 2946 non-zeros, 74 integer variables. In MIPLIB 2.0.
     * <ul>
     * <li>LP relaxation: 2.9309000000E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testMisc05() {
        RelaxedMIPLIB.doTest("misc05.mps", "2.9309000000E+03", null, null);
    }

    /**
     * misc05inf — 301 rows × 136 columns, 2947 non-zeros, 74 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 2.9309000000E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testMisc05inf() {
        RelaxedMIPLIB.doTest("misc05inf.mps", "2.9309000000E+03", null, null);
    }

    /**
     * misc06 — 820 rows × 1808 columns, 5860 non-zeros, 112 integer variables. In MIPLIB 2.0 and 3.0.
     * <ul>
     * <li>LP relaxation: 12841.69 (MIPLIB 3.0 catalog).
     * <li>Expected value as published, 7 significant digits.
     * </ul>
     */
    @Test
    public void testMisc06() {
        RelaxedMIPLIB.doTest("misc06.mps", "12841.69", null, null);
    }

    /**
     * misc07 — 212 rows × 260 columns, 8620 non-zeros, 259 integer variables. In MIPLIB 2.0, 3.0, 2003 and
     * 2017.
     * <ul>
     * <li>LP relaxation: 1415.0 (MIPLIB 3.0 catalog).
     * </ul>
     */
    @Test
    public void testMisc07() {
        RelaxedMIPLIB.doTest("misc07.mps", "1415.0", null, null);
    }

    /**
     * mkc — 3411 rows × 5325 columns, 19984 non-zeros, 5323 integer variables. In MIPLIB 3.0 and 2003.
     * <ul>
     * <li>LP relaxation: -611.85000000 (MIPLIB 3.0 catalog).
     * </ul>
     */
    @Test
    public void testMkc() {
        RelaxedMIPLIB.doTest("mkc.mps", "-611.85000000", null, null);
    }

    /**
     * mkc1 — 3411 rows × 5325 columns, 19984 non-zeros, 3087 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: -6.1185000000E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testMkc1() {
        RelaxedMIPLIB.doTest("mkc1.mps", "-6.1185000000E+02", null, null);
    }

    /**
     * mod008 — 6 rows × 319 columns, 1562 non-zeros, 319 integer variables. In MIPLIB 2.0 and 3.0.
     * <ul>
     * <li>LP relaxation: 290.93 (MIPLIB 3.0 catalog).
     * <li>Compared at 6 significant digits, not 8: the published value has 5, and is 4E-6 (relative) from the
     * optimum.
     * </ul>
     */
    @Test
    public void testMod008() {
        RelaxedMIPLIB.doTest("mod008.mps", "290.93", null, NumberContext.of(6, 6));
    }

    /**
     * mod008inf — 7 rows × 319 columns, 1881 non-zeros, 319 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 2.9093107271E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testMod008inf() {
        RelaxedMIPLIB.doTest("mod008inf.mps", "2.9093107271E+02", null, null);
    }

    /**
     * mod010 — 146 rows × 2655 columns, 13858 non-zeros, 2655 integer variables. In MIPLIB 2.0, 3.0 and 2017.
     * <ul>
     * <li>LP relaxation: 6532.08 (MIPLIB 3.0 catalog).
     * <li>Compared at 7 significant digits, not 8: the published value has 6, and is 5E-7 (relative) from the
     * optimum.
     * </ul>
     */
    @Test
    public void testMod010() {
        RelaxedMIPLIB.doTest("mod010.mps", "6532.08", null, NumberContext.of(7, 6));
    }

    /**
     * mod013 — 62 rows × 96 columns, 288 non-zeros, 48 integer variables. In MIPLIB 2.0.
     * <ul>
     * <li>LP relaxation: 2.5601666667E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testMod013() {
        RelaxedMIPLIB.doTest("mod013.mps", "2.5601666667E+02", null, null);
    }

    /**
     * N/A in MIPLIB 2010
     * <p>
     * <a href="http://miplib.zib.de/miplib2003/miplib2003/modglob.php">MIPLIB 2003</a>
     * <p>
     * LP: 2.04309476e+07
     * <p>
     * MIP: 2.07405081e+07
     */
    @Test
    public void testModglob() {
        RelaxedMIPLIB.doTest("modglob.mps", "2.04309476e+07", null, null);
    }

    /**
     * mtest4ma — 1174 rows × 1950 columns, 6825 non-zeros, 975 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 3.3968065673E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testMtest4ma() {
        RelaxedMIPLIB.doTest("mtest4ma.mps", "3.3968065673E+04", null, null);
    }

    /**
     * mushroom-best — 8580 rows × 8468 columns, 197085 non-zeros, 8355 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 1.2682926829E-05 (computed: HiGHS and SCIP agree).
     * <li>ojAlgo, November 2026: the value is right, but the state is FEASIBLE, not OPTIMAL.
     * </ul>
     */
    @Test
    public void testMushroom_best() {
        RelaxedMIPLIB.doTest("mushroom-best.mps", "1.2682926829E-05", null, null);
    }

    /**
     * n13-3 — 1723 rows × 3472 columns, 16926 non-zeros, 186 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 4.2876470588E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testN13_3() {
        RelaxedMIPLIB.doTest("n13-3.mps", "4.2876470588E+03", null, null);
    }

    /**
     * n2seq36f — 285 rows × 8100 columns, 69048 non-zeros, 8100 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 5.2000000000E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testN2seq36f() {
        RelaxedMIPLIB.doTest("n2seq36f.mps", "5.2000000000E+04", null, null);
    }

    /**
     * n4-3 — 1236 rows × 3596 columns, 17574 non-zeros, 174 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 4080.882353 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testN4_3() {
        RelaxedMIPLIB.doTest("n4-3.mps", "4080.882353", null, null);
    }

    /**
     * n5-3 — 1062 rows × 2550 columns, 12400 non-zeros, 150 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 2.8838235294E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testN5_3() {
        RelaxedMIPLIB.doTest("n5-3.mps", "2.8838235294E+03", null, null);
    }

    /**
     * n6-3 — 2760 rows × 7178 columns, 35372 non-zeros, 222 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 6.3117647059E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testN6_3() {
        RelaxedMIPLIB.doTest("n6-3.mps", "6.3117647059E+03", null, null);
    }

    /**
     * n7-3 — 2336 rows × 5626 columns, 27724 non-zeros, 174 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 9.3805882353E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testN7_3() {
        RelaxedMIPLIB.doTest("n7-3.mps", "9.3805882353E+03", null, null);
    }

    /**
     * n9-3 — 2364 rows × 7644 columns, 37632 non-zeros, 252 integer variables. In MIPLIB 2010 and 2017.
     * <ul>
     * <li>LP relaxation: 7889.705882 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testN9_3() {
        RelaxedMIPLIB.doTest("n9-3.mps", "7889.705882", null, null);
    }

    /**
     * neos-1067731 — 3423 rows × 8779 columns, 37360 non-zeros, 6330 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 6.6905300000E+05 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_1067731() {
        RelaxedMIPLIB.doTest("neos-1067731.mps", "6.6905300000E+05", null, null);
    }

    /**
     * neos-1112782 — 2115 rows × 4140 columns, 12150 non-zeros, 2070 integer variables. In MIPLIB 2010 and
     * 2017.
     * <ul>
     * <li>LP relaxation: 499999999923.744629 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNeos_1112782() {
        RelaxedMIPLIB.doTest("neos-1112782.mps", "499999999923.744629", null, null);
    }

    /**
     * neos-1112787 — 1680 rows × 3280 columns, 9600 non-zeros, 1640 integer variables. In MIPLIB 2010 and
     * 2017.
     * <ul>
     * <li>LP relaxation: 499999999913.192322 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNeos_1112787() {
        RelaxedMIPLIB.doTest("neos-1112787.mps", "499999999913.192322", null, null);
    }

    /**
     * neos-1171692 — 4239 rows × 1638 columns, 43764 non-zeros, 819 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: -273 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNeos_1171692() {
        RelaxedMIPLIB.doTest("neos-1171692.mps", "-273", null, null);
    }

    /**
     * neos-1171737 — 4179 rows × 2340 columns, 59790 non-zeros, 1170 integer variables. In MIPLIB 2010 and
     * 2017.
     * <ul>
     * <li>LP relaxation: -195 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNeos_1171737() {
        RelaxedMIPLIB.doTest("neos-1171737.mps", "-195", null, null);
    }

    /**
     * neos-1223462 — 5890 rows × 5495 columns, 52535 non-zeros, 5495 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: -7.5100000001E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_1223462() {
        RelaxedMIPLIB.doTest("neos-1223462.mps", "-7.5100000001E+02", null, null);
    }

    /**
     * neos-1224597 — 3276 rows × 3395 columns, 28485 non-zeros, 3395 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: -428 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNeos_1224597() {
        RelaxedMIPLIB.doTest("neos-1224597.mps", "-428", null, null);
    }

    /**
     * neos-1225589 — 675 rows × 1300 columns, 3750 non-zeros, 650 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 200000000 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNeos_1225589() {
        RelaxedMIPLIB.doTest("neos-1225589.mps", "200000000", null, null);
    }

    /**
     * neos-1324574 — 5904 rows × 5256 columns, 20916 non-zeros, 5256 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 4.5000000000E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_1324574() {
        RelaxedMIPLIB.doTest("neos-1324574.mps", "4.5000000000E+00", null, null);
    }

    /**
     * neos-1330346 — 4248 rows × 2664 columns, 13068 non-zeros, 2664 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 4.5000000000E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_1330346() {
        RelaxedMIPLIB.doTest("neos-1330346.mps", "4.5000000000E+00", null, null);
    }

    /**
     * neos-1337307 — 5687 rows × 2840 columns, 32646 non-zeros, 2840 integer variables. In MIPLIB 2010 and
     * 2017.
     * <ul>
     * <li>LP relaxation: -203123.973856 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNeos_1337307() {
        RelaxedMIPLIB.doTest("neos-1337307.mps", "-203123.973856", null, null);
    }

    /**
     * neos-1396125 — 1494 rows × 1161 columns, 5769 non-zeros, 129 integer variables. In MIPLIB 2010 and
     * 2017.
     * <ul>
     * <li>LP relaxation: 388.5524 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNeos_1396125() {
        RelaxedMIPLIB.doTest("neos-1396125.mps", "388.5524", null, null);
    }

    /**
     * neos-1425699 — 89 rows × 105 columns, 508 non-zeros, 85 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 3.1752043646E+09 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_1425699() {
        RelaxedMIPLIB.doTest("neos-1425699.mps", "3.1752043646E+09", null, null);
    }

    /**
     * neos-1426635 — 796 rows × 520 columns, 3660 non-zeros, 260 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: -178 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNeos_1426635() {
        RelaxedMIPLIB.doTest("neos-1426635.mps", "-178", null, null);
    }

    /**
     * neos-1426662 — 1914 rows × 832 columns, 8464 non-zeros, 416 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: -52 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNeos_1426662() {
        RelaxedMIPLIB.doTest("neos-1426662.mps", "-52", null, null);
    }

    /**
     * neos-1430701 — 668 rows × 312 columns, 3024 non-zeros, 156 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: -7.8000000000E+01 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_1430701() {
        RelaxedMIPLIB.doTest("neos-1430701.mps", "-7.8000000000E+01", null, null);
    }

    /**
     * neos-1436709 — 1417 rows × 676 columns, 6552 non-zeros, 338 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: -129 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNeos_1436709() {
        RelaxedMIPLIB.doTest("neos-1436709.mps", "-129", null, null);
    }

    /**
     * neos-1440225 — 330 rows × 1285 columns, 15453 non-zeros, 1285 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 36 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNeos_1440225() {
        RelaxedMIPLIB.doTest("neos-1440225.mps", "36", null, null);
    }

    /**
     * neos-1440460 — 989 rows × 468 columns, 4536 non-zeros, 234 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: -180 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNeos_1440460() {
        RelaxedMIPLIB.doTest("neos-1440460.mps", "-180", null, null);
    }

    /**
     * neos-1442119 — 1524 rows × 728 columns, 7056 non-zeros, 364 integer variables. In MIPLIB 2010 and 2017.
     * <ul>
     * <li>LP relaxation: -182 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNeos_1442119() {
        RelaxedMIPLIB.doTest("neos-1442119.mps", "-182", null, null);
    }

    /**
     * neos-1442657 — 1310 rows × 624 columns, 6048 non-zeros, 312 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: -156 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNeos_1442657() {
        RelaxedMIPLIB.doTest("neos-1442657.mps", "-156", null, null);
    }

    /**
     * neos-1456979 — 6770 rows × 4605 columns, 40685 non-zeros, 4425 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 1.5400000000E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_1456979() {
        RelaxedMIPLIB.doTest("neos-1456979.mps", "1.5400000000E+02", null, null);
    }

    /**
     * neos-1516309 — 489 rows × 4500 columns, 34900 non-zeros, 4500 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 3.3432333333E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_1516309() {
        RelaxedMIPLIB.doTest("neos-1516309.mps", "3.3432333333E+04", null, null);
    }

    /**
     * neos-1599274 — 1237 rows × 4500 columns, 51300 non-zeros, 4500 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 3.1235742857E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_1599274() {
        RelaxedMIPLIB.doTest("neos-1599274.mps", "3.1235742857E+04", null, null);
    }

    /**
     * neos-1601936 — 3131 rows × 4446 columns, 73028 non-zeros, 3906 integer variables. In MIPLIB 2010 and
     * 2017.
     * <ul>
     * <li>LP relaxation: 1 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNeos_1601936() {
        RelaxedMIPLIB.doTest("neos-1601936.mps", "1", null, null);
    }

    /**
     * neos-1605061 — 3474 rows × 4111 columns, 93484 non-zeros, 3570 integer variables. In MIPLIB 2010 and
     * 2017.
     * <ul>
     * <li>LP relaxation: 6.150735 (MIPLIB 2010 instance page).
     * <li>Expected value as published, 7 significant digits.
     * </ul>
     */
    @Test
    public void testNeos_1605061() {
        RelaxedMIPLIB.doTest("neos-1605061.mps", "6.150735", null, null);
    }

    /**
     * neos-1605075 — 3467 rows × 4173 columns, 91905 non-zeros, 3633 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 3.214461 (MIPLIB 2010 instance page).
     * <li>Expected value as published, 7 significant digits.
     * </ul>
     */
    @Test
    public void testNeos_1605075() {
        RelaxedMIPLIB.doTest("neos-1605075.mps", "3.214461", null, null);
    }

    /**
     * neos-1616732 — 1999 rows × 200 columns, 4198 non-zeros, 200 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 100 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNeos_1616732() {
        RelaxedMIPLIB.doTest("neos-1616732.mps", "100", null, null);
    }

    /**
     * neos-1620770 — 9296 rows × 792 columns, 19314 non-zeros, 792 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 1 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNeos_1620770() {
        RelaxedMIPLIB.doTest("neos-1620770.mps", "1", null, null);
    }

    /**
     * neos-2328163-agri — 1963 rows × 2236 columns, 14924 non-zeros, 2236 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 2.6069000000E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_2328163_agri() {
        RelaxedMIPLIB.doTest("neos-2328163-agri.mps", "2.6069000000E+04", null, null);
    }

    /**
     * neos-2624317-amur — 342 rows × 524 columns, 1722 non-zeros, 524 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 0.0000000000E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_2624317_amur() {
        RelaxedMIPLIB.doTest("neos-2624317-amur.mps", "0.0000000000E+00", null, null);
    }

    /**
     * neos-2626858-aoos — 342 rows × 524 columns, 1722 non-zeros, 524 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 2.3061887535E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_2626858_aoos() {
        RelaxedMIPLIB.doTest("neos-2626858-aoos.mps", "2.3061887535E+00", null, null);
    }

    /**
     * neos-2652786-brda — 342 rows × 524 columns, 1722 non-zeros, 524 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 0.0000000000E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_2652786_brda() {
        RelaxedMIPLIB.doTest("neos-2652786-brda.mps", "0.0000000000E+00", null, null);
    }

    /**
     * neos-2656603-coxs — 342 rows × 524 columns, 1722 non-zeros, 524 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 0.0000000000E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_2656603_coxs() {
        RelaxedMIPLIB.doTest("neos-2656603-coxs.mps", "0.0000000000E+00", null, null);
    }

    /**
     * neos-2657525-crna — 342 rows × 524 columns, 1722 non-zeros, 524 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 0.0000000000E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_2657525_crna() {
        RelaxedMIPLIB.doTest("neos-2657525-crna.mps", "0.0000000000E+00", null, null);
    }

    /**
     * neos-3024952-loue — 3705 rows × 3255 columns, 20385 non-zeros, 3255 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 2.2882000000E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_3024952_loue() {
        RelaxedMIPLIB.doTest("neos-3024952-loue.mps", "2.2882000000E+04", null, null);
    }

    /**
     * neos-3046601-motu — 563 rows × 308 columns, 1432 non-zeros, 289 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 1.8500000000E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_3046601_motu() {
        RelaxedMIPLIB.doTest("neos-3046601-motu.mps", "1.8500000000E+02", null, null);
    }

    /**
     * neos-3046615-murg — 498 rows × 274 columns, 1268 non-zeros, 256 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 1.9200000000E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_3046615_murg() {
        RelaxedMIPLIB.doTest("neos-3046615-murg.mps", "1.9200000000E+02", null, null);
    }

    /**
     * neos-3065804-namu — 3280 rows × 4741 columns, 577748 non-zeros, 2190 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 0.0000000000E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_3065804_namu() {
        RelaxedMIPLIB.doTest("neos-3065804-namu.mps", "0.0000000000E+00", null, null);
    }

    /**
     * neos-3072252-nete — 432 rows × 576 columns, 1436 non-zeros, 144 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 1.0593526000E+07 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_3072252_nete() {
        RelaxedMIPLIB.doTest("neos-3072252-nete.mps", "1.0593526000E+07", null, null);
    }

    /**
     * neos-3083784-nive — 2836 rows × 4779 columns, 12519 non-zeros, 3240 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 0.0000000000E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_3083784_nive() {
        RelaxedMIPLIB.doTest("neos-3083784-nive.mps", "0.0000000000E+00", null, null);
    }

    /**
     * neos-3083819-nubu — 4725 rows × 8644 columns, 27232 non-zeros, 8644 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 6.2905755528E+06 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_3083819_nubu() {
        RelaxedMIPLIB.doTest("neos-3083819-nubu.mps", "6.2905755528E+06", null, null);
    }

    /**
     * neos-3116779-oban — 328 rows × 5141 columns, 20562 non-zeros, 5140 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 0.0000000000E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_3116779_oban() {
        RelaxedMIPLIB.doTest("neos-3116779-oban.mps", "0.0000000000E+00", null, null);
    }

    /**
     * neos-3118745-obra — 144 rows × 1131 columns, 4522 non-zeros, 1130 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 2.5383333333E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_3118745_obra() {
        RelaxedMIPLIB.doTest("neos-3118745-obra.mps", "2.5383333333E+02", null, null);
    }

    /**
     * neos-3135526-osun — 1546 rows × 192 columns, 25751 non-zeros, 170 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 0.0000000000E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_3135526_osun() {
        RelaxedMIPLIB.doTest("neos-3135526-osun.mps", "0.0000000000E+00", null, null);
    }

    /**
     * neos-3216931-puriri — 5989 rows × 3555 columns, 93377 non-zeros, 3268 integer variables. In MIPLIB
     * 2017.
     * <ul>
     * <li>LP relaxation: 5.8817353066E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_3216931_puriri() {
        RelaxedMIPLIB.doTest("neos-3216931-puriri.mps", "5.8817353066E+04", null, null);
    }

    /**
     * neos-3218348-suir — 1320 rows × 7022 columns, 221882 non-zeros, 7006 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 1.6193464191E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_3218348_suir() {
        RelaxedMIPLIB.doTest("neos-3218348-suir.mps", "1.6193464191E+02", null, null);
    }

    /**
     * neos-3373491-avoca — 1570 rows × 2368 columns, 11590 non-zeros, 2368 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 1.0300904669E+10 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_3373491_avoca() {
        RelaxedMIPLIB.doTest("neos-3373491-avoca.mps", "1.0300904669E+10", null, null);
    }

    /**
     * neos-3381206-awhea — 479 rows × 2375 columns, 4750 non-zeros, 2375 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 4.1524000000E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_3381206_awhea() {
        RelaxedMIPLIB.doTest("neos-3381206-awhea.mps", "4.1524000000E+02", null, null);
    }

    /**
     * neos-3426085-ticino — 308 rows × 4688 columns, 9376 non-zeros, 4688 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 2.2178060000E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_3426085_ticino() {
        RelaxedMIPLIB.doTest("neos-3426085-ticino.mps", "2.2178060000E+02", null, null);
    }

    /**
     * neos-3530903-gauja — 220 rows × 2310 columns, 4620 non-zeros, 2310 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 1.6348010000E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_3530903_gauja() {
        RelaxedMIPLIB.doTest("neos-3530903-gauja.mps", "1.6348010000E+02", null, null);
    }

    /**
     * neos-3530905-gaula — 200 rows × 2090 columns, 4180 non-zeros, 2090 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 1.5065360000E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_3530905_gaula() {
        RelaxedMIPLIB.doTest("neos-3530905-gaula.mps", "1.5065360000E+02", null, null);
    }

    /**
     * neos-3592146-hawea — 995 rows × 4870 columns, 17980 non-zeros, 4870 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 7.2371448553E+06 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_3592146_hawea() {
        RelaxedMIPLIB.doTest("neos-3592146-hawea.mps", "7.2371448553E+06", null, null);
    }

    /**
     * neos-3610040-iskar — 335 rows × 430 columns, 1024 non-zeros, 85 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 3.3845277778E+01 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_3610040_iskar() {
        RelaxedMIPLIB.doTest("neos-3610040-iskar.mps", "3.3845277778E+01", null, null);
    }

    /**
     * neos-3610051-istra — 709 rows × 805 columns, 2000 non-zeros, 76 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 4.4555312500E+01 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_3610051_istra() {
        RelaxedMIPLIB.doTest("neos-3610051-istra.mps", "4.4555312500E+01", null, null);
    }

    /**
     * neos-3610173-itata — 747 rows × 844 columns, 2131 non-zeros, 77 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 1.3491559028E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_3610173_itata() {
        RelaxedMIPLIB.doTest("neos-3610173-itata.mps", "1.3491559028E+02", null, null);
    }

    /**
     * neos-3611447-jijia — 377 rows × 472 columns, 1146 non-zeros, 85 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 9.4216250000E+01 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_3611447_jijia() {
        RelaxedMIPLIB.doTest("neos-3611447-jijia.mps", "9.4216250000E+01", null, null);
    }

    /**
     * neos-3611689-kaihu — 323 rows × 421 columns, 1015 non-zeros, 88 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 1.0087875000E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_3611689_kaihu() {
        RelaxedMIPLIB.doTest("neos-3611689-kaihu.mps", "1.0087875000E+02", null, null);
    }

    /**
     * neos-3627168-kasai — 1655 rows × 1462 columns, 5161 non-zeros, 535 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 9.4580809556E+05 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_3627168_kasai() {
        RelaxedMIPLIB.doTest("neos-3627168-kasai.mps", "9.4580809556E+05", null, null);
    }

    /**
     * neos-3660371-kurow — 4758 rows × 4722 columns, 13992 non-zeros, 144 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 2.8653438344E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_3660371_kurow() {
        RelaxedMIPLIB.doTest("neos-3660371-kurow.mps", "2.8653438344E+02", null, null);
    }

    /**
     * neos-3661949-lesse — 1140 rows × 4775 columns, 19405 non-zeros, 4640 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 2.0043256336E+07 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_3661949_lesse() {
        RelaxedMIPLIB.doTest("neos-3661949-lesse.mps", "2.0043256336E+07", null, null);
    }

    /**
     * neos-3665875-lesum — 3184 rows × 3128 columns, 13152 non-zeros, 320 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 2.4832500000E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_3665875_lesum() {
        RelaxedMIPLIB.doTest("neos-3665875-lesum.mps", "2.4832500000E+02", null, null);
    }

    /**
     * neos-3696678-lyvia — 9004 rows × 7683 columns, 33960 non-zeros, 7683 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 4.4226622462E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_3696678_lyvia() {
        RelaxedMIPLIB.doTest("neos-3696678-lyvia.mps", "4.4226622462E+00", null, null);
    }

    /**
     * neos-3703351-marne — 4123 rows × 8827 columns, 60963 non-zeros, 1382 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 3.1705621039E+05 (computed: HiGHS and SCIP agree).
     * <li>Validated at 5 decimals, not 6: two equality rows end 1.5E-6 from their right hand side, 0. That is
     * round-off relative to their terms, which sum to 1.4E8.
     * </ul>
     */
    @Test
    public void testNeos_3703351_marne() {
        RelaxedMIPLIB.doTest("neos-3703351-marne.mps", "3.1705621039E+05", null, NumberContext.of(8, 5));
    }

    /**
     * neos-3734794-moppy — 4317 rows × 4418 columns, 25440 non-zeros, 1914 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 5.8920744E+09 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_3734794_moppy() {
        RelaxedMIPLIB.doTest("neos-3734794-moppy.mps", "5.8920744E+09", null, null);
    }

    /**
     * neos-3754480-nidda — 402 rows × 253 columns, 1741 non-zeros, 50 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: -1.2169232701E+06 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_3754480_nidda() {
        RelaxedMIPLIB.doTest("neos-3754480-nidda.mps", "-1.2169232701E+06", null, null);
    }

    /**
     * neos-3761878-oglio — 3871 rows × 6489 columns, 38913 non-zeros, 1312 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 4.2276902254E+05 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_3761878_oglio() {
        RelaxedMIPLIB.doTest("neos-3761878-oglio.mps", "4.2276902254E+05", null, null);
    }

    /**
     * neos-3762025-ognon — 2784 rows × 4673 columns, 27814 non-zeros, 948 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 6.0395574649E+05 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_3762025_ognon() {
        RelaxedMIPLIB.doTest("neos-3762025-ognon.mps", "6.0395574649E+05", null, null);
    }

    /**
     * neos-4333464-siret — 2880 rows × 2731 columns, 29073 non-zeros, 1363 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 6.7270600000E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_4333464_siret() {
        RelaxedMIPLIB.doTest("neos-4333464-siret.mps", "6.7270600000E+00", null, null);
    }

    /**
     * neos-4333596-skien — 812 rows × 1005 columns, 6544 non-zeros, 460 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: -1.4653956915E+07 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_4333596_skien() {
        RelaxedMIPLIB.doTest("neos-4333596-skien.mps", "-1.4653956915E+07", null, null);
    }

    /**
     * neos-4338804-snowy — 1701 rows × 1344 columns, 6363 non-zeros, 1302 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 1.4470000000E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_4338804_snowy() {
        RelaxedMIPLIB.doTest("neos-4338804-snowy.mps", "1.4470000000E+03", null, null);
    }

    /**
     * neos-4382714-ruvuma — 3645 rows × 6562 columns, 39367 non-zeros, 6561 integer variables. In MIPLIB
     * 2017.
     * <ul>
     * <li>LP relaxation: 0.0000000000E+00 (computed: SCIP and ojAlgo agree, HiGHS doesn't solve it within 5
     * minutes).
     * </ul>
     */
    @Tag("slow")
    @Test
    public void testNeos_4382714_ruvuma() {
        RelaxedMIPLIB.doTest("neos-4382714-ruvuma.mps", "0.0000000000E+00", null, null);
    }

    /**
     * neos-4387871-tavua — 4554 rows × 4004 columns, 25496 non-zeros, 2000 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 1.0143845395E+01 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_4387871_tavua() {
        RelaxedMIPLIB.doTest("neos-4387871-tavua.mps", "1.0143845395E+01", null, null);
    }

    /**
     * neos-4393408-tinui — 4554 rows × 4004 columns, 27496 non-zeros, 2000 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 3.2692443412E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_4393408_tinui() {
        RelaxedMIPLIB.doTest("neos-4393408-tinui.mps", "3.2692443412E+02", null, null);
    }

    /**
     * neos-4477313-unzha — 4174 rows × 2193 columns, 30401 non-zeros, 2016 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>Unbounded, as the MIP is.
     * </ul>
     */
    @Test
    public void testNeos_4477313_unzha() {
        RelaxedMIPLIB.doTest("neos-4477313-unzha.mps", "", null, null);
    }

    /**
     * neos-4650160-yukon — 1969 rows × 1412 columns, 6884 non-zeros, 624 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: -2.2688547680E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_4650160_yukon() {
        RelaxedMIPLIB.doTest("neos-4650160-yukon.mps", "-2.2688547680E+04", null, null);
    }

    /**
     * neos-4736745-arroux — 1827 rows × 6216 columns, 20337 non-zeros, 6216 integer variables. In MIPLIB
     * 2017.
     * <ul>
     * <li>LP relaxation: 7.1652993964E+07 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_4736745_arroux() {
        RelaxedMIPLIB.doTest("neos-4736745-arroux.mps", "7.1652993964E+07", null, null);
    }

    /**
     * neos-4738912-atrato — 1947 rows × 6216 columns, 20577 non-zeros, 6216 integer variables. In MIPLIB
     * 2017.
     * <ul>
     * <li>LP relaxation: 6.5143485994E+07 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_4738912_atrato() {
        RelaxedMIPLIB.doTest("neos-4738912-atrato.mps", "6.5143485994E+07", null, null);
    }

    /**
     * neos-480878 — 1321 rows × 534 columns, 44826 non-zeros, 189 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 4.5529879603E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_480878() {
        RelaxedMIPLIB.doTest("neos-480878.mps", "4.5529879603E+02", null, null);
    }

    /**
     * neos-4954357-bednja — 9641 rows × 3885 columns, 49446 non-zeros, 1231 integer variables. In MIPLIB
     * 2017.
     * <ul>
     * <li>Unbounded, as the MIP is.
     * </ul>
     */
    @Test
    public void testNeos_4954357_bednja() {
        RelaxedMIPLIB.doTest("neos-4954357-bednja.mps", "", null, null);
    }

    /**
     * neos-4954672-berkel — 1848 rows × 1533 columns, 8259 non-zeros, 630 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 1.1502291753E+06 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_4954672_berkel() {
        RelaxedMIPLIB.doTest("neos-4954672-berkel.mps", "1.1502291753E+06", null, null);
    }

    /**
     * neos-498623 — 2047 rows × 9861 columns, 156991 non-zeros, 8500 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 1.6000000000E+01 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_498623() {
        RelaxedMIPLIB.doTest("neos-498623.mps", "1.6000000000E+01", null, null);
    }

    /**
     * neos-503737 — 500 rows × 2850 columns, 17200 non-zeros, 2500 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 5.0000000000E+01 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_503737() {
        RelaxedMIPLIB.doTest("neos-503737.mps", "5.0000000000E+01", null, null);
    }

    /**
     * neos-5051588-culgoa — 4144 rows × 3918 columns, 31794 non-zeros, 3780 integer variables. In MIPLIB
     * 2017.
     * <ul>
     * <li>LP relaxation: 1.2875000000E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_5051588_culgoa() {
        RelaxedMIPLIB.doTest("neos-5051588-culgoa.mps", "1.2875000000E+02", null, null);
    }

    /**
     * neos-506422 — 6811 rows × 2527 columns, 34083 non-zeros, 63 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 0 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNeos_506422() {
        RelaxedMIPLIB.doTest("neos-506422.mps", "0", null, null);
    }

    /**
     * neos-5075914-elvire — 3720 rows × 5003 columns, 11549 non-zeros, 2638 integer variables. In MIPLIB
     * 2017.
     * <ul>
     * <li>LP relaxation: 2.7734188790E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_5075914_elvire() {
        RelaxedMIPLIB.doTest("neos-5075914-elvire.mps", "2.7734188790E+02", null, null);
    }

    /**
     * neos-5078479-escaut — 3442 rows × 3471 columns, 9173 non-zeros, 1330 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 7.2779869510E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_5078479_escaut() {
        RelaxedMIPLIB.doTest("neos-5078479-escaut.mps", "7.2779869510E+03", null, null);
    }

    /**
     * neos-5107597-kakapo — 6498 rows × 3114 columns, 19416 non-zeros, 2976 integer variables. In MIPLIB
     * 2017.
     * <ul>
     * <li>LP relaxation: 0.0000000000E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_5107597_kakapo() {
        RelaxedMIPLIB.doTest("neos-5107597-kakapo.mps", "0.0000000000E+00", null, null);
    }

    /**
     * neos-5115478-kaveri — 6498 rows × 3114 columns, 19416 non-zeros, 2976 integer variables. In MIPLIB
     * 2017.
     * <ul>
     * <li>LP relaxation: 0.0000000000E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_5115478_kaveri() {
        RelaxedMIPLIB.doTest("neos-5115478-kaveri.mps", "0.0000000000E+00", null, null);
    }

    /**
     * neos-5125849-lopori — 453 rows × 8130 columns, 20938 non-zeros, 8130 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 0.0000000000E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_5125849_lopori() {
        RelaxedMIPLIB.doTest("neos-5125849-lopori.mps", "0.0000000000E+00", null, null);
    }

    /**
     * neos-5140963-mincio — 184 rows × 196 columns, 1017 non-zeros, 183 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 8.8770000000E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_5140963_mincio() {
        RelaxedMIPLIB.doTest("neos-5140963-mincio.mps", "8.8770000000E+03", null, null);
    }

    /**
     * neos-5178119-nalagi — 6921 rows × 4167 columns, 74477 non-zeros, 4068 integer variables. In MIPLIB
     * 2017.
     * <ul>
     * <li>LP relaxation: 8.5698589522E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_5178119_nalagi() {
        RelaxedMIPLIB.doTest("neos-5178119-nalagi.mps", "8.5698589522E+00", null, null);
    }

    /**
     * neos-5182409-nasivi — 580 rows × 2005 columns, 14964 non-zeros, 1600 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 0.0000000000E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_5182409_nasivi() {
        RelaxedMIPLIB.doTest("neos-5182409-nasivi.mps", "0.0000000000E+00", null, null);
    }

    /**
     * neos-5192052-neckar — 57 rows × 180 columns, 725 non-zeros, 24 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: -1.1980000000E+07 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_5192052_neckar() {
        RelaxedMIPLIB.doTest("neos-5192052-neckar.mps", "-1.1980000000E+07", null, null);
    }

    /**
     * neos-555001 — 3474 rows × 3855 columns, 16657 non-zeros, 3855 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 9.1061920147E+05 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_555001() {
        RelaxedMIPLIB.doTest("neos-555001.mps", "9.1061920147E+05", null, null);
    }

    /**
     * neos-555343 — 3326 rows × 3815 columns, 16975 non-zeros, 3815 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 1.2415125494E+06 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_555343() {
        RelaxedMIPLIB.doTest("neos-555343.mps", "1.2415125494E+06", null, null);
    }

    /**
     * neos-555424 — 2676 rows × 3815 columns, 15675 non-zeros, 3815 integer variables. In MIPLIB 2010 and
     * 2017.
     * <ul>
     * <li>LP relaxation: 1196312.54944 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNeos_555424() {
        RelaxedMIPLIB.doTest("neos-555424.mps", "1196312.54944", null, null);
    }

    /**
     * neos-555884 — 4331 rows × 3815 columns, 19075 non-zeros, 3815 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 1.0261218361E+06 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_555884() {
        RelaxedMIPLIB.doTest("neos-555884.mps", "1.0261218361E+06", null, null);
    }

    /**
     * neos-574665 — 3790 rows × 740 columns, 16796 non-zeros, 248 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 4.9480734561E+06 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_574665() {
        RelaxedMIPLIB.doTest("neos-574665.mps", "4.9480734561E+06", null, null);
    }

    /**
     * neos-585192 — 2628 rows × 2597 columns, 72401 non-zeros, 1044 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: -1.9996901553E+06 (computed: HiGHS and SCIP agree).
     * <li>ojAlgo, November 2026: FAILED.
     * </ul>
     */
    @Test
    public void testNeos_585192() {
        RelaxedMIPLIB.doTest("neos-585192.mps", "-1.9996901553E+06", null, null);
    }

    /**
     * neos-585467 — 2166 rows × 2116 columns, 50062 non-zeros, 846 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: -1.9997117959E+06 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_585467() {
        RelaxedMIPLIB.doTest("neos-585467.mps", "-1.9997117959E+06", null, null);
    }

    /**
     * neos-595904 — 2452 rows × 4508 columns, 26872 non-zeros, 1148 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 5.8881050444E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_595904() {
        RelaxedMIPLIB.doTest("neos-595904.mps", "5.8881050444E+04", null, null);
    }

    /**
     * neos-619167 — 6800 rows × 3452 columns, 20021 non-zeros, 400 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 1.4812412342E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_619167() {
        RelaxedMIPLIB.doTest("neos-619167.mps", "1.4812412342E+00", null, null);
    }

    /**
     * neos-631517 — 351 rows × 1090 columns, 2974 non-zeros, 859 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 6.4949999999E+06 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_631517() {
        RelaxedMIPLIB.doTest("neos-631517.mps", "6.4949999999E+06", null, null);
    }

    /**
     * neos-686190 — 3664 rows × 3660 columns, 21625 non-zeros, 3660 integer variables. In MIPLIB 2010 and
     * 2017.
     * <ul>
     * <li>LP relaxation: 5134.81383 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNeos_686190() {
        RelaxedMIPLIB.doTest("neos-686190.mps", "5134.81383", null, null);
    }

    /**
     * neos-691058 — 2667 rows × 3006 columns, 30912 non-zeros, 1755 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 2.3400000000E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_691058() {
        RelaxedMIPLIB.doTest("neos-691058.mps", "2.3400000000E+02", null, null);
    }

    /**
     * neos-693347 — 3192 rows × 1576 columns, 113538 non-zeros, 1405 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 234 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNeos_693347() {
        RelaxedMIPLIB.doTest("neos-693347.mps", "234", null, null);
    }

    /**
     * neos-777800 — 479 rows × 6400 columns, 38400 non-zeros, 6400 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: -80 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNeos_777800() {
        RelaxedMIPLIB.doTest("neos-777800.mps", "-80", null, null);
    }

    /**
     * neos-785912 — 1714 rows × 1380 columns, 17870 non-zeros, 1380 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 42 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNeos_785912() {
        RelaxedMIPLIB.doTest("neos-785912.mps", "42", null, null);
    }

    /**
     * neos-807639 — 1541 rows × 1030 columns, 5580 non-zeros, 80 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 3.3292411745E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_807639() {
        RelaxedMIPLIB.doTest("neos-807639.mps", "3.3292411745E+02", null, null);
    }

    /**
     * neos-820146 — 830 rows × 600 columns, 3225 non-zeros, 600 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 0 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNeos_820146() {
        RelaxedMIPLIB.doTest("neos-820146.mps", "0", null, null);
    }

    /**
     * neos-820157 — 1015 rows × 1200 columns, 4875 non-zeros, 1200 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 0 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNeos_820157() {
        RelaxedMIPLIB.doTest("neos-820157.mps", "0", null, null);
    }

    /**
     * neos-820879 — 361 rows × 9522 columns, 81878 non-zeros, 9522 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 2.4874267857E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_820879() {
        RelaxedMIPLIB.doTest("neos-820879.mps", "2.4874267857E+04", null, null);
    }

    /**
     * neos-826650 — 2414 rows × 5912 columns, 20472 non-zeros, 5792 integer variables. In MIPLIB 2010 and
     * 2017.
     * <ul>
     * <li>LP relaxation: 28 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNeos_826650() {
        RelaxedMIPLIB.doTest("neos-826650.mps", "28", null, null);
    }

    /**
     * neos-826841 — 2354 rows × 5516 columns, 20412 non-zeros, 3488 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 28.0082 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNeos_826841() {
        RelaxedMIPLIB.doTest("neos-826841.mps", "28.0082", null, null);
    }

    /**
     * neos-831188 — 2185 rows × 4612 columns, 14726 non-zeros, 4612 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 1.7677204140E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_831188() {
        RelaxedMIPLIB.doTest("neos-831188.mps", "1.7677204140E+00", null, null);
    }

    /**
     * neos-849702 — 1041 rows × 1737 columns, 19308 non-zeros, 1737 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 0 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNeos_849702() {
        RelaxedMIPLIB.doTest("neos-849702.mps", "0", null, null);
    }

    /**
     * neos-850681 — 2067 rows × 2594 columns, 37908 non-zeros, 2495 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 2.0870000000E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_850681() {
        RelaxedMIPLIB.doTest("neos-850681.mps", "2.0870000000E+03", null, null);
    }

    /**
     * neos-859770 — 2065 rows × 2504 columns, 883240 non-zeros, 2504 integer variables. In MIPLIB 2010 and
     * 2017.
     * <ul>
     * <li>LP relaxation: 4500 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNeos_859770() {
        RelaxedMIPLIB.doTest("neos-859770.mps", "4500", null, null);
    }

    /**
     * neos-860300 — 850 rows × 1385 columns, 385714 non-zeros, 1384 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 1.6660685857E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_860300() {
        RelaxedMIPLIB.doTest("neos-860300.mps", "1.6660685857E+03", null, null);
    }

    /**
     * neos-911970 — 107 rows × 888 columns, 3456 non-zeros, 840 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 2.3260000000E+01 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_911970() {
        RelaxedMIPLIB.doTest("neos-911970.mps", "2.3260000000E+01", null, null);
    }

    /**
     * neos-916792 — 1909 rows × 1474 columns, 134704 non-zeros, 717 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 26.203596 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNeos_916792() {
        RelaxedMIPLIB.doTest("neos-916792.mps", "26.203596", null, null);
    }

    /**
     * neos-933562 — 3200 rows × 3032 columns, 28808 non-zeros, 3024 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 0.0000000000E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos_933562() {
        RelaxedMIPLIB.doTest("neos-933562.mps", "0.0000000000E+00", null, null);
    }

    /**
     * neos-935769 — 6741 rows × 9799 columns, 48084 non-zeros, 7020 integer variables. In MIPLIB 2010 and
     * 2017.
     * <ul>
     * <li>LP relaxation: 3010 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNeos_935769() {
        RelaxedMIPLIB.doTest("neos-935769.mps", "3010", null, null);
    }

    /**
     * neos-941262 — 6703 rows × 9480 columns, 46872 non-zeros, 6710 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 2790.5 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Tag("slow")
    @Test
    public void testNeos_941262() {
        RelaxedMIPLIB.doTest("neos-941262.mps", "2790.5", null, null);
    }

    /**
     * neos-942830 — 803 rows × 882 columns, 13338 non-zeros, 834 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 12 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNeos_942830() {
        RelaxedMIPLIB.doTest("neos-942830.mps", "12", null, null);
    }

    /**
     * neos-957389 — 5115 rows × 6036 columns, 355378 non-zeros, 6036 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 1.5 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNeos_957389() {
        RelaxedMIPLIB.doTest("neos-957389.mps", "1.5", null, null);
    }

    /**
     * neos-983171 — 6711 rows × 8965 columns, 47376 non-zeros, 6557 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 2.3585000000E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Tag("slow")
    @Test
    public void testNeos_983171() {
        RelaxedMIPLIB.doTest("neos-983171.mps", "2.3585000000E+03", null, null);
    }

    /**
     * neos15 — 552 rows × 792 columns, 2318 non-zeros, 160 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 29624.693694 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNeos15() {
        RelaxedMIPLIB.doTest("neos15.mps", "29624.693694", null, null);
    }

    /**
     * neos16 — 1018 rows × 377 columns, 2802 non-zeros, 377 integer variables. In MIPLIB 2010 and 2017.
     * <ul>
     * <li>LP relaxation: 429 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNeos16() {
        RelaxedMIPLIB.doTest("neos16.mps", "429", null, null);
    }

    /**
     * neos17 — 486 rows × 535 columns, 25270 non-zeros, 300 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 6.8149850150E-04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos17() {
        RelaxedMIPLIB.doTest("neos17.mps", "6.8149850150E-04", null, null);
    }

    /**
     * neos2 — 1103 rows × 2101 columns, 7330 non-zeros, 1040 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: -4.7176668481E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos2() {
        RelaxedMIPLIB.doTest("neos2.mps", "-4.7176668481E+03", null, null);
    }

    /**
     * neos22 — 5208 rows × 3240 columns, 14904 non-zeros, 454 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 4.1370000000E+05 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos22() {
        RelaxedMIPLIB.doTest("neos22.mps", "4.1370000000E+05", null, null);
    }

    /**
     * https://miplib.zib.de/instance_details_neos-3421095-cinca.html
     * <p>
     * LP: 36590350 (CLP)
     * <p>
     * MIP: 44269368.138
     * <p>
     * Big-M rows with -1E+17 coefficients. The LP optimum has binaries relaxed to values around 1E-13, and
     * rounding those to a fixed number of decimals violated the big-M rows by up to 494.
     */
    @Test
    public void testNeos3421095cinca() {
        RelaxedMIPLIB.doTest("neos-3421095-cinca.mps", "36590350", null, null);
    }

    /**
     * https://miplib.zib.de/instance_details_neos5.html
     * <ul>
     * Mac Pro (Early 2009)
     * <li>2019-01-28: 300s suffice with optimal solution
     * </ul>
     */
    @Test
    public void testNeos5() {
        RelaxedMIPLIB.doTest("neos5.mps", "13", null, null);
    }

    /**
     * neos6 — 1036 rows × 8786 columns, 252169 non-zeros, 8340 integer variables. In MIPLIB 2010 and 2017.
     * <ul>
     * <li>LP relaxation: 83 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNeos6() {
        RelaxedMIPLIB.doTest("neos6.mps", "83", null, null);
    }

    /**
     * neos788725 — 433 rows × 352 columns, 5008 non-zeros, 352 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: -44.65 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNeos788725() {
        RelaxedMIPLIB.doTest("neos788725.mps", "-44.65", null, null);
    }

    /**
     * neos858960 — 132 rows × 160 columns, 2930 non-zeros, 160 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 1 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNeos858960() {
        RelaxedMIPLIB.doTest("neos858960.mps", "1", null, null);
    }

    /**
     * neos859080 — 164 rows × 160 columns, 1360 non-zeros, 160 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 1.0000000000E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNeos859080() {
        RelaxedMIPLIB.doTest("neos859080.mps", "1.0000000000E+00", null, null);
    }

    /**
     * <a href="http://miplib.zib.de/miplib2010/neos-911880.php">MIPLIB 2010</a>
     * <p>
     * N/A in MIPLIB 2003
     * <p>
     * LP: 23.26
     * <p>
     * MIP: 54.76
     */
    @Test
    public void testNeos911880() {
        RelaxedMIPLIB.doTest("neos-911880.mps", "23.26", null, null);
    }

    /**
     * newdano — 576 rows × 505 columns, 2185 non-zeros, 56 integer variables. In MIPLIB 2010 and 2017.
     * <ul>
     * <li>LP relaxation: 11.724138 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNewdano() {
        RelaxedMIPLIB.doTest("newdano.mps", "11.724138", null, null);
    }

    /**
     * nexp-150-20-1-5 — 4620 rows × 4470 columns, 13410 non-zeros, 2235 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 5.6333333333E+01 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNexp_150_20_1_5() {
        RelaxedMIPLIB.doTest("nexp-150-20-1-5.mps", "5.6333333333E+01", null, null);
    }

    /**
     * nexp-50-20-1-1 — 540 rows × 490 columns, 1470 non-zeros, 245 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 1.2030303030E+01 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNexp_50_20_1_1() {
        RelaxedMIPLIB.doTest("nexp-50-20-1-1.mps", "1.2030303030E+01", null, null);
    }

    /**
     * nexp-50-20-4-2 — 540 rows × 1225 columns, 3675 non-zeros, 980 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 4.9090909091E+01 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNexp_50_20_4_2() {
        RelaxedMIPLIB.doTest("nexp-50-20-4-2.mps", "4.9090909091E+01", null, null);
    }

    /**
     * nh97_potential — 1916 rows × 1180 columns, 5984 non-zeros, 958 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 1.3940000000E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNh97_potential() {
        RelaxedMIPLIB.doTest("nh97_potential.mps", "1.3940000000E+03", null, null);
    }

    /**
     * nh97_tension — 737 rows × 1576 columns, 5388 non-zeros, 618 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 1.4140000000E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNh97_tension() {
        RelaxedMIPLIB.doTest("nh97_tension.mps", "1.4140000000E+03", null, null);
    }

    /**
     * no-ip-64999 — 2547 rows × 2232 columns, 13590 non-zeros, 2232 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 0.0000000000E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNo_ip_64999() {
        RelaxedMIPLIB.doTest("no-ip-64999.mps", "0.0000000000E+00", null, null);
    }

    /**
     * no-ip-65059 — 2547 rows × 2232 columns, 13590 non-zeros, 2232 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 0.0000000000E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNo_ip_65059() {
        RelaxedMIPLIB.doTest("no-ip-65059.mps", "0.0000000000E+00", null, null);
    }

    /**
     * nobel-eu-DBE — 879 rows × 3771 columns, 12952 non-zeros, 1639 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 570687.5 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNobel_eu_DBE() {
        RelaxedMIPLIB.doTest("nobel-eu-DBE.mps", "570687.5", null, null);
    }

    /**
     * N/A in MIPLIB 2010
     * <p>
     * <a href="http://miplib.zib.de/miplib2003/miplib2003/noswot.php">MIPLIB 2003</a>
     * <p>
     * LP: -4.30000000e+01
     * <p>
     * MIP: -4.10000000e+01
     */
    @Test
    public void testNoswot() {
        RelaxedMIPLIB.doTest("noswot.mps", "-43", null, null);
    }

    /**
     * ns1208400 — 4289 rows × 2883 columns, 81749 non-zeros, 2880 integer variables. In MIPLIB 2010 and 2017.
     * <ul>
     * <li>LP relaxation: 0 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNs1208400() {
        RelaxedMIPLIB.doTest("ns1208400.mps", "0", null, null);
    }

    /**
     * ns1606230 — 3503 rows × 4173 columns, 92673 non-zeros, 3633 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 13.225 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNs1606230() {
        RelaxedMIPLIB.doTest("ns1606230.mps", "13.225", null, null);
    }

    /**
     * ns1686196 — 4055 rows × 2738 columns, 68557 non-zeros, 2738 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 2 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNs1686196() {
        RelaxedMIPLIB.doTest("ns1686196.mps", "2", null, null);
    }

    /**
     * ns1688347 — 4191 rows × 2685 columns, 66943 non-zeros, 2685 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 2 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNs1688347() {
        RelaxedMIPLIB.doTest("ns1688347.mps", "2", null, null);
    }

    /**
     * ns1702808 — 1474 rows × 804 columns, 6516 non-zeros, 666 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 1700 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNs1702808() {
        RelaxedMIPLIB.doTest("ns1702808.mps", "1700", null, null);
    }

    /**
     * ns1745726 — 4687 rows × 3208 columns, 90311 non-zeros, 3208 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 3 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNs1745726() {
        RelaxedMIPLIB.doTest("ns1745726.mps", "3", null, null);
    }

    /**
     * ns1766074 — 182 rows × 100 columns, 756 non-zeros, 90 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 5833.8 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNs1766074() {
        RelaxedMIPLIB.doTest("ns1766074.mps", "5833.8", null, null);
    }

    /**
     * ns1769397 — 5527 rows × 3772 columns, 117422 non-zeros, 3772 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 3 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNs1769397() {
        RelaxedMIPLIB.doTest("ns1769397.mps", "3", null, null);
    }

    /**
     * ns1830653 — 2932 rows × 1629 columns, 101680 non-zeros, 1458 integer variables. In MIPLIB 2010 and
     * 2017.
     * <ul>
     * <li>LP relaxation: 6153 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNs1830653() {
        RelaxedMIPLIB.doTest("ns1830653.mps", "6153", null, null);
    }

    /**
     * ns2071214 — 6250 rows × 2720 columns, 21475 non-zeros, 2220 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 0.0000000000E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNs2071214() {
        RelaxedMIPLIB.doTest("ns2071214.mps", "0.0000000000E+00", null, null);
    }

    /**
     * ns2081729 — 1190 rows × 661 columns, 5681 non-zeros, 600 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 4.6 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNs2081729() {
        RelaxedMIPLIB.doTest("ns2081729.mps", "4.6", null, null);
    }

    /**
     * ns4-pr6 — 2639 rows × 6919 columns, 27787 non-zeros, 37 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 2.9145750000E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNs4_pr6() {
        RelaxedMIPLIB.doTest("ns4-pr6.mps", "2.9145750000E+04", null, null);
    }

    /**
     * ns894788 — 2279 rows × 3463 columns, 14388 non-zeros, 3463 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 6.304802 (MIPLIB 2010 instance page).
     * <li>Expected value as published, 7 significant digits.
     * </ul>
     */
    @Test
    public void testNs894788() {
        RelaxedMIPLIB.doTest("ns894788.mps", "6.304802", null, null);
    }

    /**
     * nsa — 1297 rows × 388 columns, 4205 non-zeros, 36 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 9.1447939609E+01 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNsa() {
        RelaxedMIPLIB.doTest("nsa.mps", "9.1447939609E+01", null, null);
    }

    /**
     * nsrand-ipx — 735 rows × 6621 columns, 223262 non-zeros, 6620 integer variables. In MIPLIB 2003 and
     * 2017.
     * <ul>
     * <li>LP relaxation: 4.8880000000E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNsrand_ipx() {
        RelaxedMIPLIB.doTest("nsrand-ipx.mps", "4.8880000000E+04", null, null);
    }

    /**
     * nu120-pr12 — 2313 rows × 5868 columns, 23580 non-zeros, 5868 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 3.8070000000E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNu120_pr12() {
        RelaxedMIPLIB.doTest("nu120-pr12.mps", "3.8070000000E+04", null, null);
    }

    /**
     * nu120-pr9 — 2220 rows × 7350 columns, 29526 non-zeros, 7350 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 1.9062500000E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNu120_pr9() {
        RelaxedMIPLIB.doTest("nu120-pr9.mps", "1.9062500000E+04", null, null);
    }

    /**
     * nu25-pr12 — 2313 rows × 5868 columns, 23580 non-zeros, 5868 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 5.2757500000E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNu25_pr12() {
        RelaxedMIPLIB.doTest("nu25-pr12.mps", "5.2757500000E+04", null, null);
    }

    /**
     * nu4-pr9 — 2220 rows × 7350 columns, 29526 non-zeros, 7350 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 3.5175000000E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testNu4_pr9() {
        RelaxedMIPLIB.doTest("nu4-pr9.mps", "3.5175000000E+04", null, null);
    }

    /**
     * nu60-pr9 — 2220 rows × 7350 columns, 29526 non-zeros, 7350 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 22850 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testNu60_pr9() {
        RelaxedMIPLIB.doTest("nu60-pr9.mps", "22850", null, null);
    }

    /**
     * opt1217 — 64 rows × 769 columns, 1543 non-zeros, 768 integer variables. In MIPLIB 2003 and 2017.
     * <ul>
     * <li>LP relaxation: -2.0021390374E+01 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testOpt1217() {
        RelaxedMIPLIB.doTest("opt1217.mps", "-2.0021390374E+01", null, null);
    }

    /**
     * p0033 — 16 rows × 33 columns, 131 non-zeros, 33 integer variables. In MIPLIB 2.0 and 3.0.
     * <ul>
     * <li>LP relaxation: 2520.57 (MIPLIB 3.0 catalog).
     * <li>Compared at 7 significant digits, not 8: the published value has 6, and is 7E-7 (relative) from the
     * optimum.
     * </ul>
     */
    @Test
    public void testP0033() {
        RelaxedMIPLIB.doTest("p0033.mps", "2520.57", null, NumberContext.of(7, 6));
    }

    /**
     * p0040 — 23 rows × 40 columns, 150 non-zeros, 40 integer variables. In MIPLIB 2.0.
     * <ul>
     * <li>LP relaxation: 6.1796545052E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testP0040() {
        RelaxedMIPLIB.doTest("p0040.mps", "6.1796545052E+04", null, null);
    }

    /**
     * p0201 — 133 rows × 201 columns, 2124 non-zeros, 201 integer variables. In MIPLIB 2.0, 3.0 and 2017.
     * <ul>
     * <li>LP relaxation: 6875.0 (MIPLIB 3.0 catalog).
     * </ul>
     */
    @Test
    public void testP0201() {
        RelaxedMIPLIB.doTest("p0201.mps", "6875.0", null, null);
    }

    /**
     * p0282 — 241 rows × 282 columns, 2248 non-zeros, 282 integer variables. In MIPLIB 2.0 and 3.0.
     * <ul>
     * <li>LP relaxation: 176867.50 (MIPLIB 3.0 catalog).
     * </ul>
     */
    @Test
    public void testP0282() {
        RelaxedMIPLIB.doTest("p0282.mps", "176867.50", null, null);
    }

    /**
     * p0291 — 252 rows × 291 columns, 2321 non-zeros, 291 integer variables. In MIPLIB 2.0.
     * <ul>
     * <li>LP relaxation: 1.7051287612E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testP0291() {
        RelaxedMIPLIB.doTest("p0291.mps", "1.7051287612E+03", null, null);
    }

    /**
     * p0548 — 176 rows × 548 columns, 2127 non-zeros, 548 integer variables. In MIPLIB 2.0 and 3.0.
     * <ul>
     * <li>LP relaxation: 3.1525490196E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testP0548() {
        RelaxedMIPLIB.doTest("p0548.mps", "3.1525490196E+02", null, null);
    }

    /**
     * p200x1188c — 1388 rows × 2376 columns, 5940 non-zeros, 1188 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 5.6786070886E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testP200x1188c() {
        RelaxedMIPLIB.doTest("p200x1188c.mps", "5.6786070886E+03", null, null);
    }

    /**
     * p2756 — 755 rows × 2756 columns, 11103 non-zeros, 2756 integer variables. In MIPLIB 2.0, 3.0 and 2003.
     * <ul>
     * <li>LP relaxation: 2688.75 (MIPLIB 3.0 catalog).
     * </ul>
     */
    @Test
    public void testP2756() {
        RelaxedMIPLIB.doTest("p2756.mps", "2688.75", null, null);
    }

    /**
     * <a href="http://miplib.zib.de/miplib2010/p2m2p1m1p0n100.php">MIPLIB 2010</a>
     * <p>
     * N/A in MIPLIB 2003
     * <p>
     * LP: 80424
     * <p>
     * MIP: Infeasible
     */
    @Test
    public void testP2m2p1m1p0n100() {
        RelaxedMIPLIB.doTest("p2m2p1m1p0n100.mps", "80424", null, null);
    }

    /**
     * p500x2988 — 3488 rows × 5976 columns, 17675 non-zeros, 2988 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 5.9130672900E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testP500x2988() {
        RelaxedMIPLIB.doTest("p500x2988.mps", "5.9130672900E+04", null, null);
    }

    /**
     * p500x2988c — 3488 rows × 5976 columns, 17649 non-zeros, 2988 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 1.4122962850E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testP500x2988c() {
        RelaxedMIPLIB.doTest("p500x2988c.mps", "1.4122962850E+04", null, null);
    }

    /**
     * p500x2988d — 3488 rows × 5976 columns, 14940 non-zeros, 2988 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 2.1618320611E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testP500x2988d() {
        RelaxedMIPLIB.doTest("p500x2988d.mps", "2.1618320611E+00", null, null);
    }

    /**
     * p6000 — 2176 rows × 6000 columns, 54244 non-zeros, 6000 integer variables. In MIPLIB 2.0.
     * <ul>
     * <li>LP relaxation: -2.4515373250E+06 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testP6000() {
        RelaxedMIPLIB.doTest("p6000.mps", "-2.4515373250E+06", null, null);
    }

    /**
     * p80x400b — 480 rows × 800 columns, 2370 non-zeros, 400 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 6418.8 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testP80x400b() {
        RelaxedMIPLIB.doTest("p80x400b.mps", "6418.8", null, null);
    }

    /**
     * peg-solitaire-a3 — 4587 rows × 4552 columns, 28424 non-zeros, 4552 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 1.0000000000E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testPeg_solitaire_a3() {
        RelaxedMIPLIB.doTest("peg-solitaire-a3.mps", "1.0000000000E+00", null, null);
    }

    /**
     * pg — 125 rows × 2700 columns, 7800 non-zeros, 100 integer variables. In MIPLIB 2010 and 2017.
     * <ul>
     * <li>LP relaxation: -11824.657382 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testPg() {
        RelaxedMIPLIB.doTest("pg.mps", "-11824.657382", null, null);
    }

    /**
     * pg5_34 — 225 rows × 2600 columns, 10300 non-zeros, 100 integer variables. In MIPLIB 2010 and 2017.
     * <ul>
     * <li>LP relaxation: -16646.586017 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testPg5_34() {
        RelaxedMIPLIB.doTest("pg5_34.mps", "-16646.586017", null, null);
    }

    /**
     * pigeon-08 — 601 rows × 344 columns, 5280 non-zeros, 272 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: -8.0000000000E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testPigeon_08() {
        RelaxedMIPLIB.doTest("pigeon-08.mps", "-8.0000000000E+03", null, null);
    }

    /**
     * pigeon-10 — 931 rows × 490 columns, 8280 non-zeros, 400 integer variables. In MIPLIB 2010 and 2017.
     * <ul>
     * <li>LP relaxation: -10000 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testPigeon_10() {
        RelaxedMIPLIB.doTest("pigeon-10.mps", "-10000", null, null);
    }

    /**
     * pigeon-11 — 1123 rows × 572 columns, 10032 non-zeros, 473 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: -11000 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testPigeon_11() {
        RelaxedMIPLIB.doTest("pigeon-11.mps", "-11000", null, null);
    }

    /**
     * pigeon-12 — 1333 rows × 660 columns, 11952 non-zeros, 552 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: -12000 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testPigeon_12() {
        RelaxedMIPLIB.doTest("pigeon-12.mps", "-12000", null, null);
    }

    /**
     * pigeon-13 — 1561 rows × 754 columns, 14040 non-zeros, 637 integer variables. In MIPLIB 2010 and 2017.
     * <ul>
     * <li>LP relaxation: -13000 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testPigeon_13() {
        RelaxedMIPLIB.doTest("pigeon-13.mps", "-13000", null, null);
    }

    /**
     * pigeon-16 — 2353 rows × 1072 columns, 21312 non-zeros, 928 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: -1.6000000000E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testPigeon_16() {
        RelaxedMIPLIB.doTest("pigeon-16.mps", "-1.6000000000E+04", null, null);
    }

    /**
     * pigeon-19 — 3307 rows × 1444 columns, 30096 non-zeros, 1273 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: -19000 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testPigeon_19() {
        RelaxedMIPLIB.doTest("pigeon-19.mps", "-19000", null, null);
    }

    /**
     * pigeon-20 — 3661 rows × 1580 columns, 33360 non-zeros, 1400 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: -2.0000000000E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testPigeon_20() {
        RelaxedMIPLIB.doTest("pigeon-20.mps", "-2.0000000000E+04", null, null);
    }

    /**
     * pipex — 25 rows × 48 columns, 240 non-zeros, 48 integer variables. In MIPLIB 2.0.
     * <ul>
     * <li>LP relaxation: 7.7375106197E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testPipex() {
        RelaxedMIPLIB.doTest("pipex.mps", "7.7375106197E+02", null, null);
    }

    /**
     * N/A in MIPLIB 2010
     * <p>
     * <a href="http://miplib.zib.de/miplib2003/miplib2003/pk1.php">MIPLIB 2003</a>
     * <p>
     * LP: 1.47389881e-09
     * <p>
     * MIP: 1.10000000e+01 https://miplib.zib.de/instance_details_pk1.html
     * <ul>
     * Mac Pro (Early 2009)
     * <li>2013-04-01: (suffice=4h abort=8h) Stopped with optimal integer solution after 1h50min
     * <li>2013-12-08: (suffice=4h abort=8h) Stopped with optimal integer solution after 412s
     * <li>2015-11-07: (suffice=4h abort=8h) Stopped with optimal integer solution after 372s
     * <li>2017-10-20: (suffice=4h abort=8h) Stopped with optimal integer solution after 796s
     * <li>2017-10-20: (suffice=5min abort=1h) Stopped with optimal integer solution after 5min
     * <li>2018-02-07: (suffice=5min, abort=15min, mip_gap=0.001) Suffice with optimal solution
     * <li>2018-02-07: (suffice=15min, abort=15min, mip_gap=0.001) Found optimal solution in 344s
     * <li>2018-04-47: (suffice=5min, abort=15min, mip_gap=0.001) Found optimal solution in 227s
     * <li>2018-08-16: sufficed: <11.0> but was: <14.0>
     * <li>2019-01-28: 300s expected: <11.0> but was: <11.999999999999979>
     * </ul>
     */
    @Test
    public void testPk1() {

        // Solution obtained from lp_solve_5.5.2.0 with relaxed integer constraints
        // apete$ lp_solve -noint -mps ./pk1.mps
        final HashMap<String, BigDecimal> tmpSolution = new HashMap<>();

        tmpSolution.put("x1", BigDecimal.valueOf(0));
        tmpSolution.put("x2", BigDecimal.valueOf(0.600797));
        tmpSolution.put("x3", BigDecimal.valueOf(0.321453));
        tmpSolution.put("x4", BigDecimal.valueOf(0));
        tmpSolution.put("x5", BigDecimal.valueOf(0.00226982));
        tmpSolution.put("x6", BigDecimal.valueOf(1));
        tmpSolution.put("x7", BigDecimal.valueOf(1));
        tmpSolution.put("x8", BigDecimal.valueOf(0.294429));
        tmpSolution.put("x9", BigDecimal.valueOf(0));
        tmpSolution.put("x10", BigDecimal.valueOf(1));
        tmpSolution.put("x11", BigDecimal.valueOf(0));
        tmpSolution.put("x12", BigDecimal.valueOf(1));
        tmpSolution.put("x13", BigDecimal.valueOf(0));
        tmpSolution.put("x14", BigDecimal.valueOf(0));
        tmpSolution.put("x15", BigDecimal.valueOf(0));
        tmpSolution.put("x16", BigDecimal.valueOf(0.460606));
        tmpSolution.put("x17", BigDecimal.valueOf(1));
        tmpSolution.put("x18", BigDecimal.valueOf(0.968373));
        tmpSolution.put("x19", BigDecimal.valueOf(0));
        tmpSolution.put("x20", BigDecimal.valueOf(1));
        tmpSolution.put("x21", BigDecimal.valueOf(0));
        tmpSolution.put("x22", BigDecimal.valueOf(0.997254));
        tmpSolution.put("x23", BigDecimal.valueOf(0.0698961));
        tmpSolution.put("x24", BigDecimal.valueOf(0.409359));
        tmpSolution.put("x25", BigDecimal.valueOf(1));
        tmpSolution.put("x26", BigDecimal.valueOf(1));
        tmpSolution.put("x27", BigDecimal.valueOf(0.330775));
        tmpSolution.put("x28", BigDecimal.valueOf(0));
        tmpSolution.put("x29", BigDecimal.valueOf(0));
        tmpSolution.put("x30", BigDecimal.valueOf(0.698349));
        tmpSolution.put("x31", BigDecimal.valueOf(0));
        tmpSolution.put("x32", BigDecimal.valueOf(0));
        tmpSolution.put("x33", BigDecimal.valueOf(0));
        tmpSolution.put("x34", BigDecimal.valueOf(0.13724));
        tmpSolution.put("x35", BigDecimal.valueOf(1));
        tmpSolution.put("x36", BigDecimal.valueOf(0.927129));
        tmpSolution.put("x37", BigDecimal.valueOf(1));
        tmpSolution.put("x38", BigDecimal.valueOf(1));
        tmpSolution.put("x39", BigDecimal.valueOf(0));
        tmpSolution.put("x40", BigDecimal.valueOf(0));
        tmpSolution.put("x41", BigDecimal.valueOf(0.381025));
        tmpSolution.put("x42", BigDecimal.valueOf(0));
        tmpSolution.put("x43", BigDecimal.valueOf(0));
        tmpSolution.put("x44", BigDecimal.valueOf(1));
        tmpSolution.put("x45", BigDecimal.valueOf(1));
        tmpSolution.put("x46", BigDecimal.valueOf(0));
        tmpSolution.put("x47", BigDecimal.valueOf(0));
        tmpSolution.put("x48", BigDecimal.valueOf(0.947062));
        tmpSolution.put("x49", BigDecimal.valueOf(0));
        tmpSolution.put("x50", BigDecimal.valueOf(0));
        tmpSolution.put("x51", BigDecimal.valueOf(0));
        tmpSolution.put("x52", BigDecimal.valueOf(1));
        tmpSolution.put("x53", BigDecimal.valueOf(1));
        tmpSolution.put("x54", BigDecimal.valueOf(0));
        tmpSolution.put("x55", BigDecimal.valueOf(1));
        tmpSolution.put("x56", BigDecimal.valueOf(0));
        tmpSolution.put("x57", BigDecimal.valueOf(0));
        tmpSolution.put("x58", BigDecimal.valueOf(0));
        tmpSolution.put("x59", BigDecimal.valueOf(0));
        tmpSolution.put("x60", BigDecimal.valueOf(0));
        tmpSolution.put("x61", BigDecimal.valueOf(0));
        tmpSolution.put("x62", BigDecimal.valueOf(0));
        tmpSolution.put("x63", BigDecimal.valueOf(0));
        tmpSolution.put("x64", BigDecimal.valueOf(0));
        tmpSolution.put("x65", BigDecimal.valueOf(0));
        tmpSolution.put("x66", BigDecimal.valueOf(0));
        tmpSolution.put("x67", BigDecimal.valueOf(0));
        tmpSolution.put("x68", BigDecimal.valueOf(0));
        tmpSolution.put("x69", BigDecimal.valueOf(0));
        tmpSolution.put("x70", BigDecimal.valueOf(0));
        tmpSolution.put("x71", BigDecimal.valueOf(0));
        tmpSolution.put("x72", BigDecimal.valueOf(0));
        tmpSolution.put("x73", BigDecimal.valueOf(0));
        tmpSolution.put("x74", BigDecimal.valueOf(0));
        tmpSolution.put("x75", BigDecimal.valueOf(0));
        tmpSolution.put("x76", BigDecimal.valueOf(0));
        tmpSolution.put("x77", BigDecimal.valueOf(0));
        tmpSolution.put("x78", BigDecimal.valueOf(0));
        tmpSolution.put("x79", BigDecimal.valueOf(0));
        tmpSolution.put("x80", BigDecimal.valueOf(0));
        tmpSolution.put("x81", BigDecimal.valueOf(0));
        tmpSolution.put("x82", BigDecimal.valueOf(0));
        tmpSolution.put("x83", BigDecimal.valueOf(0));
        tmpSolution.put("x84", BigDecimal.valueOf(0));
        tmpSolution.put("x85", BigDecimal.valueOf(0));
        tmpSolution.put("x86", BigDecimal.valueOf(0));

        RelaxedMIPLIB.doTest("pk1.mps", "0", null, null);
    }

    /**
     * ponderthis0517-inf — 78 rows × 975 columns, 2925 non-zeros, 975 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 0.0000000000E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testPonderthis0517_inf() {
        RelaxedMIPLIB.doTest("ponderthis0517-inf.mps", "0.0000000000E+00", null, null);
    }

    /**
     * N/A in MIPLIB 2010
     * <p>
     * <a href="http://miplib.zib.de/miplib2003/miplib2003/pp08a.php">MIPLIB 2003</a>
     * <p>
     * LP: 2.74834524e+03
     * <p>
     * MIP: 7.35000000e+03
     */
    @Test
    public void testPp08a() {
        RelaxedMIPLIB.doTest("pp08a.mps", "2.74834524e+03", null, null);
    }

    /**
     * N/A in MIPLIB 2010
     * <p>
     * <a href="http://miplib.zib.de/miplib2003/miplib2003/pp08aCUTS.php">MIPLIB 2003</a>
     * <p>
     * LP: 5.48060616e+03
     * <p>
     * MIP: 7.35000000e+03
     */
    @Test
    public void testPp08aCUTS() {
        RelaxedMIPLIB.doTest("pp08aCUTS.mps", "5.48060616e+03", null, null);
    }

    /**
     * prod1 — 208 rows × 250 columns, 5351 non-zeros, 149 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: -1.0000000000E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testProd1() {
        RelaxedMIPLIB.doTest("prod1.mps", "-1.0000000000E+02", null, null);
    }

    /**
     * prod2 — 211 rows × 301 columns, 10502 non-zeros, 200 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: -1.0000000000E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testProd2() {
        RelaxedMIPLIB.doTest("prod2.mps", "-1.0000000000E+02", null, null);
    }

    /**
     * protfold — 2112 rows × 1835 columns, 23611 non-zeros, 1835 integer variables. In MIPLIB 2003.
     * <ul>
     * <li>LP relaxation: -4.1957446809E+01 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testProtfold() {
        RelaxedMIPLIB.doTest("protfold.mps", "-4.1957446809E+01", null, null);
    }

    /**
     * pw-myciel4 — 8164 rows × 1059 columns, 17780 non-zeros, 1059 integer variables. In MIPLIB 2010 and
     * 2017.
     * <ul>
     * <li>LP relaxation: 0 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testPw_myciel4() {
        RelaxedMIPLIB.doTest("pw-myciel4.mps", "0", null, null);
    }

    /**
     * qap10 — 1820 rows × 4150 columns, 22250 non-zeros, 4150 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 3.3256622765E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testQap10() {
        RelaxedMIPLIB.doTest("qap10.mps", "3.3256622765E+02", null, null);
    }

    /**
     * qiu — 1192 rows × 840 columns, 3744 non-zeros, 48 integer variables. In MIPLIB 2.0, 3.0, 2003, 2010 and
     * 2017.
     * <ul>
     * <li>LP relaxation: -931.638857 (MIPLIB 3.0 catalog and MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testQiu() {
        RelaxedMIPLIB.doTest("qiu.mps", "-931.638857", null, null);
    }

    /**
     * qnet1 — 503 rows × 1541 columns, 4746 non-zeros, 1417 integer variables. In MIPLIB 3.0 and 2017.
     * <ul>
     * <li>LP relaxation: 14274.102667 (MIPLIB 3.0 catalog).
     * </ul>
     */
    @Test
    public void testQnet1() {
        RelaxedMIPLIB.doTest("qnet1.mps", "14274.102667", null, null);
    }

    /**
     * qnet1_o — 456 rows × 1541 columns, 4338 non-zeros, 1417 integer variables. In MIPLIB 3.0 and 2017.
     * <ul>
     * <li>LP relaxation: 12095.571667 (MIPLIB 3.0 catalog).
     * </ul>
     */
    @Test
    public void testQnet1_o() {
        RelaxedMIPLIB.doTest("qnet1_o.mps", "12095.571667", null, null);
    }

    /**
     * r50x360 — 410 rows × 720 columns, 2160 non-zeros, 360 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 5.5602000000E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testR50x360() {
        RelaxedMIPLIB.doTest("r50x360.mps", "5.5602000000E+02", null, null);
    }

    /**
     * railway_8_1_0 — 2527 rows × 1796 columns, 7202 non-zeros, 1177 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 3.9700000000E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testRailway_8_1_0() {
        RelaxedMIPLIB.doTest("railway_8_1_0.mps", "3.9700000000E+02", null, null);
    }

    /**
     * ran12x21 — 285 rows × 504 columns, 1512 non-zeros, 252 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 3.1573774420E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testRan12x21() {
        RelaxedMIPLIB.doTest("ran12x21.mps", "3.1573774420E+03", null, null);
    }

    /**
     * ran13x13 — 195 rows × 338 columns, 1014 non-zeros, 169 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 2.6914394689E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testRan13x13() {
        RelaxedMIPLIB.doTest("ran13x13.mps", "2.6914394689E+03", null, null);
    }

    /**
     * ran14x18 — 284 rows × 504 columns, 1512 non-zeros, 252 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 3016.944354 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testRan14x18() {
        RelaxedMIPLIB.doTest("ran14x18.mps", "3016.944354", null, null);
    }

    /**
     * ran14x18-disj-8 — 447 rows × 504 columns, 10781 non-zeros, 252 integer variables. In MIPLIB 2010 and
     * 2017.
     * <ul>
     * <li>LP relaxation: 3444.421066 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testRan14x18_disj_8() {
        RelaxedMIPLIB.doTest("ran14x18-disj-8.mps", "3444.421066", null, null);
    }

    /**
     * ran16x16 — 288 rows × 512 columns, 1536 non-zeros, 256 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 3116.429512 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testRan16x16() {
        RelaxedMIPLIB.doTest("ran16x16.mps", "3116.429512", null, null);
    }

    /**
     * reblock115 — 4735 rows × 1150 columns, 14874 non-zeros, 1150 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: -3.9365983337E+07 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testReblock115() {
        RelaxedMIPLIB.doTest("reblock115.mps", "-3.9365983337E+07", null, null);
    }

    /**
     * reblock67 — 2523 rows × 670 columns, 8165 non-zeros, 670 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: -39339910.923037 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testReblock67() {
        RelaxedMIPLIB.doTest("reblock67.mps", "-39339910.923037", null, null);
    }

    /**
     * rentacar — 6803 rows × 9557 columns, 42045 non-zeros, 55 integer variables. In MIPLIB 2.0, 3.0 and
     * 2017.
     * <ul>
     * <li>LP relaxation: 28806137.644 (MIPLIB 3.0 catalog).
     * </ul>
     */
    @Test
    public void testRentacar() {
        RelaxedMIPLIB.doTest("rentacar.mps", "28806137.644", null, null);
    }

    /**
     * rgn — 24 rows × 180 columns, 540 non-zeros, 100 integer variables. In MIPLIB 2.0 and 3.0.
     * <ul>
     * <li>LP relaxation: 48.7999 (MIPLIB 3.0 catalog).
     * <li>Compared at 6 significant digits, not 8: the published value has 6, and is 2E-6 (relative) from the
     * optimum.
     * </ul>
     */
    @Test
    public void testRgn() {
        RelaxedMIPLIB.doTest("rgn.mps", "48.7999", null, NumberContext.of(6, 6));
    }

    /**
     * rlp1 — 68 rows × 461 columns, 837 non-zeros, 450 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 1.3244444444E+01 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testRlp1() {
        RelaxedMIPLIB.doTest("rlp1.mps", "1.3244444444E+01", null, null);
    }

    /**
     * rmatr100-p10 — 7260 rows × 7359 columns, 29236 non-zeros, 100 integer variables. In MIPLIB 2010 and
     * 2017.
     * <ul>
     * <li>LP relaxation: 360.593308 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testRmatr100_p10() {
        RelaxedMIPLIB.doTest("rmatr100-p10.mps", "360.593308", null, null);
    }

    /**
     * rmatr100-p5 — 8685 rows × 8784 columns, 34936 non-zeros, 100 integer variables. In MIPLIB 2010 and
     * 2017.
     * <ul>
     * <li>LP relaxation: 762.040054 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testRmatr100_p5() {
        RelaxedMIPLIB.doTest("rmatr100-p5.mps", "762.040054", null, null);
    }

    /**
     * rmine6 — 7078 rows × 1096 columns, 19180 non-zeros, 1096 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: -462.305727 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testRmine6() {
        RelaxedMIPLIB.doTest("rmine6.mps", "-462.305727", null, null);
    }

    /**
     * rocI-3-11 — 8165 rows × 5132 columns, 20543 non-zeros, 4656 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: -1.1108667177E+05 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testRocI_3_11() {
        RelaxedMIPLIB.doTest("rocI-3-11.mps", "-1.1108667177E+05", null, null);
    }

    /**
     * rococoB10-011000 — 1667 rows × 4456 columns, 16518 non-zeros, 4456 integer variables. In MIPLIB 2010
     * and 2017.
     * <ul>
     * <li>LP relaxation: 8350.199468 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testRococoB10_011000() {
        RelaxedMIPLIB.doTest("rococoB10-011000.mps", "8350.199468", null, null);
    }

    /**
     * rococoC10-001000 — 1293 rows × 3117 columns, 11752 non-zeros, 3117 integer variables. In MIPLIB 2010
     * and 2017.
     * <ul>
     * <li>LP relaxation: 7515.271029 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testRococoC10_001000() {
        RelaxedMIPLIB.doTest("rococoC10-001000.mps", "7515.271029", null, null);
    }

    /**
     * rococoC11-011100 — 2367 rows × 6491 columns, 30473 non-zeros, 6491 integer variables. In MIPLIB 2010
     * and 2017.
     * <ul>
     * <li>LP relaxation: 9024.205406 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testRococoC11_011100() {
        RelaxedMIPLIB.doTest("rococoC11-011100.mps", "9024.205406", null, null);
    }

    /**
     * roi2alpha3n4 — 1251 rows × 6816 columns, 878986 non-zeros, 6642 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: -8.3880993276E+01 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testRoi2alpha3n4() {
        RelaxedMIPLIB.doTest("roi2alpha3n4.mps", "-8.3880993276E+01", null, null);
    }

    /**
     * roll3000 — 2295 rows × 1166 columns, 29387 non-zeros, 738 integer variables. In MIPLIB 2003, 2010 and
     * 2017.
     * <ul>
     * <li>LP relaxation: 11097.127677 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testRoll3000() {
        RelaxedMIPLIB.doTest("roll3000.mps", "11097.127677", null, null);
    }

    /**
     * rout — 291 rows × 556 columns, 2432 non-zeros, 315 integer variables. In MIPLIB 3.0, 2003 and 2017.
     * <ul>
     * <li>LP relaxation: 981.86428571 (MIPLIB 3.0 catalog).
     * </ul>
     */
    @Test
    public void testRout() {
        RelaxedMIPLIB.doTest("rout.mps", "981.86428571", null, null);
    }

    /**
     * sample2 — 45 rows × 67 columns, 179 non-zeros, 21 integer variables. In MIPLIB 2.0.
     * <ul>
     * <li>LP relaxation: 2.4700000000E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testSample2() {
        RelaxedMIPLIB.doTest("sample2.mps", "2.4700000000E+02", null, null);
    }

    /**
     * satellites1-25 — 5996 rows × 9013 columns, 59379 non-zeros, 8509 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: -20 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testSatellites1_25() {
        RelaxedMIPLIB.doTest("satellites1-25.mps", "-20", null, null);
    }

    /**
     * sct2 — 2151 rows × 5885 columns, 23648 non-zeros, 2872 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: -2.3111696382E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testSct2() {
        RelaxedMIPLIB.doTest("sct2.mps", "-2.3111696382E+02", null, null);
    }

    /**
     * sct31 — 3932 rows × 8515 columns, 68458 non-zeros, 5520 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: -3.1962662198E+01 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testSct31() {
        RelaxedMIPLIB.doTest("sct31.mps", "-3.1962662198E+01", null, null);
    }

    /**
     * sentoy — 30 rows × 60 columns, 1860 non-zeros, 60 integer variables. In MIPLIB 2.0.
     * <ul>
     * <li>LP relaxation: -7.8392780180E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testSentoy() {
        RelaxedMIPLIB.doTest("sentoy.mps", "-7.8392780180E+03", null, null);
    }

    /**
     * set1al — 492 rows × 712 columns, 1884 non-zeros, 240 integer variables. In MIPLIB 2.0.
     * <ul>
     * <li>LP relaxation: 1.1145628625E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testSet1al() {
        RelaxedMIPLIB.doTest("set1al.mps", "1.1145628625E+04", null, null);
    }

    /**
     * set1ch — 492 rows × 712 columns, 1884 non-zeros, 240 integer variables. In MIPLIB 2.0, 3.0 and 2003.
     * <ul>
     * <li>LP relaxation: 32007.73 (MIPLIB 3.0 catalog).
     * </ul>
     */
    @Test
    public void testSet1ch() {
        RelaxedMIPLIB.doTest("set1ch.mps", "32007.73", null, null);
    }

    /**
     * set1cl — 492 rows × 712 columns, 1884 non-zeros, 240 integer variables. In MIPLIB 2.0.
     * <ul>
     * <li>LP relaxation: 1.6719587630E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testSet1cl() {
        RelaxedMIPLIB.doTest("set1cl.mps", "1.6719587630E+03", null, null);
    }

    /**
     * seymour — 4944 rows × 1372 columns, 34921 non-zeros, 1372 integer variables. In MIPLIB 3.0, 2003, 2010
     * and 2017.
     * <ul>
     * <li>LP relaxation: 403.84647413 (MIPLIB 3.0 catalog and MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testSeymour() {
        RelaxedMIPLIB.doTest("seymour.mps", "403.84647413", null, null);
    }

    /**
     * seymour1 — 4944 rows × 1372 columns, 34921 non-zeros, 451 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 4.0384647413E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testSeymour1() {
        RelaxedMIPLIB.doTest("seymour1.mps", "4.0384647413E+02", null, null);
    }

    /**
     * sp150x300d — 450 rows × 600 columns, 1500 non-zeros, 300 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 4.8911118399E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testSp150x300d() {
        RelaxedMIPLIB.doTest("sp150x300d.mps", "4.8911118399E+00", null, null);
    }

    /**
     * sp98ir — 1531 rows × 1680 columns, 73384 non-zeros, 1680 integer variables. In MIPLIB 2010 and 2017.
     * <ul>
     * <li>LP relaxation: 216663444.589936 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testSp98ir() {
        RelaxedMIPLIB.doTest("sp98ir.mps", "216663444.589936", null, null);
    }

    /**
     * splice1k1 — 6505 rows × 3253 columns, 1761017 non-zeros, 3253 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: -1.6467779790E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Tag("slow")
    @Test
    public void testSplice1k1() {
        RelaxedMIPLIB.doTest("splice1k1.mps", "-1.6467779790E+03", null, null);
    }

    /**
     * stein15 — 36 rows × 15 columns, 135 non-zeros, 15 integer variables. In MIPLIB 2.0.
     * <ul>
     * <li>LP relaxation: 7.0000000000E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testStein15() {
        RelaxedMIPLIB.doTest("stein15.mps", "7.0000000000E+00", null, null);
    }

    /**
     * stein15inf — 37 rows × 15 columns, 150 non-zeros, 15 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 7.0000000000E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testStein15inf() {
        RelaxedMIPLIB.doTest("stein15inf.mps", "7.0000000000E+00", null, null);
    }

    /**
     * stein27 — 118 rows × 27 columns, 405 non-zeros, 27 integer variables. In MIPLIB 2.0 and 3.0.
     * <ul>
     * <li>LP relaxation: 13.0 (MIPLIB 3.0 catalog).
     * </ul>
     */
    @Test
    public void testStein27() {
        RelaxedMIPLIB.doTest("stein27.mps", "13.0", null, null);
    }

    /**
     * stein45 — 331 rows × 45 columns, 1079 non-zeros, 45 integer variables. In MIPLIB 2.0 and 3.0.
     * <ul>
     * <li>LP relaxation: 22.0 (MIPLIB 3.0 catalog).
     * </ul>
     */
    @Test
    public void testStein45() {
        RelaxedMIPLIB.doTest("stein45.mps", "22.0", null, null);
    }

    /**
     * stein45inf — 332 rows × 45 columns, 1124 non-zeros, 45 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 2.2000000000E+01 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testStein45inf() {
        RelaxedMIPLIB.doTest("stein45inf.mps", "2.2000000000E+01", null, null);
    }

    /**
     * stein9 — 13 rows × 9 columns, 54 non-zeros, 9 integer variables. In MIPLIB 2.0.
     * <ul>
     * <li>LP relaxation: 4.0000000000E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testStein9() {
        RelaxedMIPLIB.doTest("stein9.mps", "4.0000000000E+00", null, null);
    }

    /**
     * stein9inf — 14 rows × 9 columns, 63 non-zeros, 9 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 4.0000000000E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testStein9inf() {
        RelaxedMIPLIB.doTest("stein9inf.mps", "4.0000000000E+00", null, null);
    }

    /**
     * supportcase14 — 234 rows × 304 columns, 1433 non-zeros, 304 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 2.7200000000E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testSupportcase14() {
        RelaxedMIPLIB.doTest("supportcase14.mps", "2.7200000000E+02", null, null);
    }

    /**
     * supportcase16 — 130 rows × 319 columns, 1395 non-zeros, 319 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 2.7200000000E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testSupportcase16() {
        RelaxedMIPLIB.doTest("supportcase16.mps", "2.7200000000E+02", null, null);
    }

    /**
     * supportcase17 — 2108 rows × 1381 columns, 5254 non-zeros, 967 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 0.0000000000E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testSupportcase17() {
        RelaxedMIPLIB.doTest("supportcase17.mps", "0.0000000000E+00", null, null);
    }

    /**
     * supportcase20 — 903 rows × 903 columns, 46956 non-zeros, 300 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 2.4421440119E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testSupportcase20() {
        RelaxedMIPLIB.doTest("supportcase20.mps", "2.4421440119E+03", null, null);
    }

    /**
     * supportcase21i — 7536 rows × 24 columns, 95314 non-zeros, 24 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 6.2500000000E-02 (computed: HiGHS and SCIP agree).
     * <li>Has an INDICATORS section. The value is for the constraints with a big-M that the MPS reader makes
     * of the indicator constraints.
     * </ul>
     */
    @Test
    public void testSupportcase21i() {
        RelaxedMIPLIB.doTest("supportcase21i.mps", "6.2500000000E-02", null, null);
    }

    /**
     * supportcase25 — 6673 rows × 6769 columns, 25561 non-zeros, 576 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 3.6932439634E-02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testSupportcase25() {
        RelaxedMIPLIB.doTest("supportcase25.mps", "3.6932439634E-02", null, null);
    }

    /**
     * supportcase26 — 870 rows × 436 columns, 2532 non-zeros, 396 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 1.2881021611E+03 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testSupportcase26() {
        RelaxedMIPLIB.doTest("supportcase26.mps", "1.2881021611E+03", null, null);
    }

    /**
     * supportcase27i — 3008 rows × 2281 columns, 6150 non-zeros, 1867 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 0.0000000000E+00 (computed: HiGHS and SCIP agree).
     * <li>Has an INDICATORS section. The value is for the constraints with a big-M that the MPS reader makes
     * of the indicator constraints.
     * </ul>
     */
    @Test
    public void testSupportcase27i() {
        RelaxedMIPLIB.doTest("supportcase27i.mps", "0.0000000000E+00", null, null);
    }

    /**
     * supportcase28i — 7536 rows × 24 columns, 86275 non-zeros, 24 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 6.6666666667E-02 (computed: HiGHS and SCIP agree).
     * <li>Has an INDICATORS section. The value is for the constraints with a big-M that the MPS reader makes
     * of the indicator constraints.
     * </ul>
     */
    @Test
    public void testSupportcase28i() {
        RelaxedMIPLIB.doTest("supportcase28i.mps", "6.6666666667E-02", null, null);
    }

    /**
     * supportcase4 — 9492 rows × 3162 columns, 38036 non-zeros, 3162 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 0.0000000000E+00 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testSupportcase4() {
        RelaxedMIPLIB.doTest("supportcase4.mps", "0.0000000000E+00", null, null);
    }

    /**
     * swath — 884 rows × 6805 columns, 34966 non-zeros, 6724 integer variables. In MIPLIB 3.0 and 2003.
     * <ul>
     * <li>LP relaxation: 334.4968581 (MIPLIB 3.0 catalog).
     * </ul>
     */
    @Test
    public void testSwath() {
        RelaxedMIPLIB.doTest("swath.mps", "334.4968581", null, null);
    }

    /**
     * swath1 — 884 rows × 6805 columns, 34966 non-zeros, 2306 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 3.3449685810E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testSwath1() {
        RelaxedMIPLIB.doTest("swath1.mps", "3.3449685810E+02", null, null);
    }

    /**
     * swath2 — 884 rows × 6805 columns, 34966 non-zeros, 2406 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 3.3449685810E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testSwath2() {
        RelaxedMIPLIB.doTest("swath2.mps", "3.3449685810E+02", null, null);
    }

    /**
     * swath3 — 884 rows × 6805 columns, 34966 non-zeros, 2706 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 3.3449685810E+02 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testSwath3() {
        RelaxedMIPLIB.doTest("swath3.mps", "3.3449685810E+02", null, null);
    }

    /**
     * ta1-UUM — 439 rows × 2288 columns, 6259 non-zeros, 605 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 3.6936745592E+06 (computed: HiGHS and SCIP agree).
     * <li>ojAlgo, November 2026: OPTIMAL at 3.6955525E6, 0.05% above the optimum.
     * </ul>
     */
    @Test
    public void testTa1_UUM() {
        RelaxedMIPLIB.doTest("ta1-UUM.mps", "3.6936745592E+06", null, null);
    }

    /**
     * ta2-UUE — 2687 rows × 9241 columns, 27722 non-zeros, 1188 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 3.6964014241E+07 (computed: HiGHS and SCIP agree).
     * <li>ojAlgo, November 2026: OPTIMAL at 3.7001453E7, 0.10% above the optimum.
     * </ul>
     */
    @Test
    public void testTa2_UUE() {
        RelaxedMIPLIB.doTest("ta2-UUE.mps", "3.6964014241E+07", null, null);
    }

    /**
     * tanglegram2 — 8980 rows × 4714 columns, 31430 non-zeros, 4714 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 0 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testTanglegram2() {
        RelaxedMIPLIB.doTest("tanglegram2.mps", "0", null, null);
    }

    /**
     * <a href="http://miplib.zib.de/miplib2010/timtab1.php">MIPLIB 2010</a>
     * <p>
     * <a href="http://miplib.zib.de/miplib2003/miplib2003/timtab1.php">MIPLIB 2003</a>
     * <p>
     * LP: 28694
     * <p>
     * MIP: 764772
     */
    @Test
    public void testTimtab1() {
        RelaxedMIPLIB.doTest("timtab1.mps", "2.86940000e+04", null, null);
    }

    /**
     * timtab1CUTS — 371 rows × 397 columns, 1870 non-zeros, 171 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 6.1359009543E+05 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testTimtab1CUTS() {
        RelaxedMIPLIB.doTest("timtab1CUTS.mps", "6.1359009543E+05", null, null);
    }

    /**
     * timtab2 — 294 rows × 675 columns, 1731 non-zeros, 294 integer variables. In MIPLIB 2003.
     * <ul>
     * <li>LP relaxation: 8.3592000000E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testTimtab2() {
        RelaxedMIPLIB.doTest("timtab2.mps", "8.3592000000E+04", null, null);
    }

    /**
     * toll-like — 4408 rows × 2883 columns, 15428 non-zeros, 2883 integer variables. In MIPLIB 2010 and 2017.
     * <ul>
     * <li>LP relaxation: 0 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testToll_like() {
        RelaxedMIPLIB.doTest("toll-like.mps", "0", null, null);
    }

    /**
     * tr12-30 — 750 rows × 1080 columns, 3228 non-zeros, 360 integer variables. In MIPLIB 2003 and 2017.
     * <ul>
     * <li>LP relaxation: 1.4210426521E+04 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testTr12_30() {
        RelaxedMIPLIB.doTest("tr12-30.mps", "1.4210426521E+04", null, null);
    }

    /**
     * transportmoment — 9616 rows × 9685 columns, 32717 non-zeros, 2456 integer variables. In MIPLIB 2010 and
     * 2017.
     * <ul>
     * <li>LP relaxation: -70929535815.37999 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testTransportmoment() {
        RelaxedMIPLIB.doTest("transportmoment.mps", "-70929535815.37999", null, null);
    }

    /**
     * trento1 — 1265 rows × 7687 columns, 101258 non-zeros, 6415 integer variables. In MIPLIB 2017.
     * <ul>
     * <li>LP relaxation: 5.1827588481E+06 (computed: HiGHS and SCIP agree).
     * </ul>
     */
    @Test
    public void testTrento1() {
        RelaxedMIPLIB.doTest("trento1.mps", "5.1827588481E+06", null, null);
    }

    /**
     * uct-subprob — 1973 rows × 2256 columns, 11492 non-zeros, 379 integer variables. In MIPLIB 2010 and
     * 2017.
     * <ul>
     * <li>LP relaxation: 242 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testUct_subprob() {
        RelaxedMIPLIB.doTest("uct-subprob.mps", "242", null, null);
    }

    /**
     * umts — 4465 rows × 2947 columns, 25819 non-zeros, 2874 integer variables. In MIPLIB 2010 and 2017.
     * <ul>
     * <li>LP relaxation: 29129565.161344 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testUmts() {
        RelaxedMIPLIB.doTest("umts.mps", "29129565.161344", null, null);
    }

    /**
     * vpm1 — 234 rows × 378 columns, 917 non-zeros, 168 integer variables. In MIPLIB 2.0 and 3.0.
     * <ul>
     * <li>LP relaxation: 15.4167 (MIPLIB 3.0 catalog).
     * <li>Compared at 6 significant digits, not 8: the published value has 6, and is 2E-6 (relative) from the
     * optimum.
     * </ul>
     */
    @Test
    public void testVpm1() {
        RelaxedMIPLIB.doTest("vpm1.mps", "15.4167", null, NumberContext.of(6, 6));
    }

    /**
     * N/A in MIPLIB 2010
     * <p>
     * <a href="http://miplib.zib.de/miplib2003/miplib2003/vpm2.php">MIPLIB 2003</a>
     * <p>
     * LP: 9.88926460e+00
     * <p>
     * MIP: 1.37500000e+01
     */
    @Test
    public void testVpm2() {
        RelaxedMIPLIB.doTest("vpm2.mps", "9.88926460e+00", null, null);
    }

    /**
     * wachplan — 1553 rows × 3361 columns, 89362 non-zeros, 3361 integer variables. In MIPLIB 2010 and 2017.
     * <ul>
     * <li>LP relaxation: -9 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testWachplan() {
        RelaxedMIPLIB.doTest("wachplan.mps", "-9", null, null);
    }

    /**
     * zib54-UUE — 1809 rows × 5150 columns, 15369 non-zeros, 81 integer variables. In MIPLIB 2010.
     * <ul>
     * <li>LP relaxation: 3875862.862589 (MIPLIB 2010 instance page).
     * </ul>
     */
    @Test
    public void testZib54_UUE() {
        RelaxedMIPLIB.doTest("zib54-UUE.mps", "3875862.862589", null, null);
    }

}
