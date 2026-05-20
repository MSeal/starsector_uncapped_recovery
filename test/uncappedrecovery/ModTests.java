package uncappedrecovery;

import java.util.List;
import java.util.Map;

import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.util.Misc;

/**
 * Self-contained test harness — no JUnit / Mockito dependency, runs as a plain
 * Java {@code main}. Covers every conditional path in the Nexerelin-compat
 * router: the {@link UncappedMarketCMD} router itself, the
 * {@link DefaultNexCompat} strategy's enabled-check + delegate, and the
 * {@link UncappedRecoveryModPlugin}'s probe-driven active-flag decision.
 *
 * <p>Run via {@code test.ps1}. Exits with code 0 on all-pass, 1 on any failure.
 */
public class ModTests {

    private static int passed = 0;
    private static int failed = 0;

    public static void main(String[] args) {
        // --- UncappedMarketCMD router (3 paths) ----------------------------
        test("router: nexCompat returns null -> super.execute called, its result returned",
                ModTests::routerNullDelegatesToSuper);
        test("router: nexCompat returns TRUE -> returns true, super.execute NOT called",
                ModTests::routerTrueShortCircuits);
        test("router: nexCompat returns FALSE -> returns false, super.execute NOT called",
                ModTests::routerFalseShortCircuits);

        // --- DefaultNexCompat strategy (5 paths) ---------------------------
        test("compat: Nex disabled -> returns null, delegate NOT invoked",
                ModTests::compatNexDisabledReturnsNull);
        test("compat: isNexEnabled throws -> returns null, delegate NOT invoked (defensive catch)",
                ModTests::compatEnabledCheckThrowsReturnsNull);
        test("compat: Nex enabled + delegate returns TRUE -> returns TRUE",
                ModTests::compatEnabledDelegateTrueReturnsTrue);
        test("compat: Nex enabled + delegate returns FALSE -> returns FALSE",
                ModTests::compatEnabledDelegateFalseReturnsFalse);
        test("compat: Nex enabled + delegate throws LinkageError -> returns null (graceful fallback)",
                ModTests::compatEnabledDelegateThrowsReturnsNull);

        // --- UncappedRecoveryModPlugin probe outcomes (3 paths) ------------
        test("probe: Nex absent -> active=true, probeNexCompat NOT consulted",
                ModTests::probeNexAbsentActiveTrue);
        test("probe: Nex present + probe succeeds -> active=true",
                ModTests::probeNexOkActiveTrue);
        test("probe: Nex present + probe fails -> active=false (defers to Nex's rule)",
                ModTests::probeNexBrokenActiveFalse);

        System.out.println();
        System.out.println("Tests: " + (passed + failed)
                + " | Passed: " + passed + " | Failed: " + failed);
        System.exit(failed == 0 ? 0 : 1);
    }

    // ====================================================================
    // Test infrastructure
    // ====================================================================

    interface TestBody {
        void run() throws Exception;
    }

    private static void test(String name, TestBody body) {
        try {
            body.run();
            passed++;
            System.out.println("  PASS  " + name);
        } catch (Throwable t) {
            failed++;
            System.out.println("  FAIL  " + name);
            t.printStackTrace(System.out);
        }
    }

    private static void assertEquals(Object expected, Object actual) {
        boolean eq = expected == null ? actual == null : expected.equals(actual);
        if (!eq) {
            throw new AssertionError("expected <" + expected + "> but was <" + actual + ">");
        }
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) {
            throw new AssertionError(msg);
        }
    }

    private static void assertFalse(boolean cond, String msg) {
        if (cond) {
            throw new AssertionError(msg);
        }
    }

    // ====================================================================
    // Router tests — verifies UncappedMarketCMD.execute branches correctly
    // on the NexCompat return value without invoking real MarketCMD code.
    // ====================================================================

    /**
     * Subclass that overrides {@link UncappedMarketCMD#callSuperExecute} to
     * record invocation and short-circuit before reaching vanilla
     * {@code MarketCMD.execute}, which would touch live game state.
     */
    private static final class RouterUnderTest extends UncappedMarketCMD {
        boolean superCalled = false;
        boolean superReturn = true;

        RouterUnderTest(NexCompat compat) {
            super(compat);
        }

        @Override
        boolean callSuperExecute(String ruleId, InteractionDialogAPI dialog,
                                 List<Misc.Token> params, Map<String, MemoryAPI> memoryMap) {
            superCalled = true;
            return superReturn;
        }
    }

    private static NexCompat stubCompat(final Boolean returnValue) {
        return new NexCompat() {
            @Override
            public Boolean tryDelegate(String ruleId, InteractionDialogAPI dialog,
                                       List<Misc.Token> params, Map<String, MemoryAPI> memoryMap) {
                return returnValue;
            }
        };
    }

    private static void routerNullDelegatesToSuper() {
        RouterUnderTest cmd = new RouterUnderTest(stubCompat(null));
        cmd.superReturn = true;
        boolean result = cmd.execute(null, null, null, null);
        assertTrue(cmd.superCalled, "super.execute should be called when compat returns null");
        assertTrue(result, "execute should return what super returned");
    }

    private static void routerTrueShortCircuits() {
        RouterUnderTest cmd = new RouterUnderTest(stubCompat(Boolean.TRUE));
        boolean result = cmd.execute(null, null, null, null);
        assertFalse(cmd.superCalled, "super.execute should NOT be called when compat returned non-null");
        assertTrue(result, "execute should return TRUE from compat");
    }

    private static void routerFalseShortCircuits() {
        RouterUnderTest cmd = new RouterUnderTest(stubCompat(Boolean.FALSE));
        boolean result = cmd.execute(null, null, null, null);
        assertFalse(cmd.superCalled, "super.execute should NOT be called when compat returned non-null");
        assertFalse(result, "execute should return FALSE from compat");
    }

    // ====================================================================
    // DefaultNexCompat tests — exercise each catch path and success path
    // by overriding the two protected isolation seams.
    // ====================================================================

    private static final class CompatUnderTest extends DefaultNexCompat {
        boolean enabledResult = false;
        boolean enabledThrows = false;
        Boolean delegateResult = null;
        boolean delegateThrows = false;
        boolean delegateCalled = false;

        @Override
        protected boolean isNexEnabled() {
            if (enabledThrows) {
                throw new RuntimeException("simulated isModEnabled failure");
            }
            return enabledResult;
        }

        @Override
        protected Boolean invokeNexDelegate(String ruleId, InteractionDialogAPI dialog,
                                            List<Misc.Token> params,
                                            Map<String, MemoryAPI> memoryMap) {
            delegateCalled = true;
            if (delegateThrows) {
                throw new NoClassDefFoundError("simulated Nex link failure");
            }
            return delegateResult;
        }
    }

    private static void compatNexDisabledReturnsNull() {
        CompatUnderTest c = new CompatUnderTest();
        c.enabledResult = false;
        Boolean r = c.tryDelegate(null, null, null, null);
        assertEquals(null, r);
        assertFalse(c.delegateCalled, "delegate should NOT be invoked when Nex disabled");
    }

    private static void compatEnabledCheckThrowsReturnsNull() {
        CompatUnderTest c = new CompatUnderTest();
        c.enabledThrows = true;
        Boolean r = c.tryDelegate(null, null, null, null);
        assertEquals(null, r);
        assertFalse(c.delegateCalled, "delegate should NOT be invoked when isNexEnabled threw");
    }

    private static void compatEnabledDelegateTrueReturnsTrue() {
        CompatUnderTest c = new CompatUnderTest();
        c.enabledResult = true;
        c.delegateResult = Boolean.TRUE;
        Boolean r = c.tryDelegate(null, null, null, null);
        assertEquals(Boolean.TRUE, r);
        assertTrue(c.delegateCalled, "delegate should be invoked");
    }

    private static void compatEnabledDelegateFalseReturnsFalse() {
        CompatUnderTest c = new CompatUnderTest();
        c.enabledResult = true;
        c.delegateResult = Boolean.FALSE;
        Boolean r = c.tryDelegate(null, null, null, null);
        assertEquals(Boolean.FALSE, r);
        assertTrue(c.delegateCalled, "delegate should be invoked");
    }

    private static void compatEnabledDelegateThrowsReturnsNull() {
        CompatUnderTest c = new CompatUnderTest();
        c.enabledResult = true;
        c.delegateThrows = true;
        Boolean r = c.tryDelegate(null, null, null, null);
        assertEquals(null, r);
        assertTrue(c.delegateCalled, "delegate is invoked, the LinkageError is then caught");
    }

    // ====================================================================
    // Probe outcome tests — verify UncappedRecoveryModPlugin.computeActive
    // makes the right decision for each Nex-presence / probe combination.
    // ====================================================================

    private static final class StubProbe implements NexProbe {
        final boolean installed;
        final boolean compatResult;
        boolean compatCalled = false;

        StubProbe(boolean installed, boolean compatResult) {
            this.installed = installed;
            this.compatResult = compatResult;
        }

        @Override
        public boolean isNexInstalled() {
            return installed;
        }

        @Override
        public boolean probeNexCompat() {
            compatCalled = true;
            return compatResult;
        }
    }

    private static void probeNexAbsentActiveTrue() {
        StubProbe p = new StubProbe(false, false /* irrelevant */);
        boolean active = UncappedRecoveryModPlugin.computeActive(p);
        assertTrue(active, "active should be true when Nex is absent");
        assertFalse(p.compatCalled, "probeNexCompat should NOT be called when Nex is absent");
    }

    private static void probeNexOkActiveTrue() {
        StubProbe p = new StubProbe(true, true);
        boolean active = UncappedRecoveryModPlugin.computeActive(p);
        assertTrue(active, "active should be true when Nex present and probe succeeded");
        assertTrue(p.compatCalled, "probeNexCompat should be called when Nex is present");
    }

    private static void probeNexBrokenActiveFalse() {
        StubProbe p = new StubProbe(true, false);
        boolean active = UncappedRecoveryModPlugin.computeActive(p);
        assertFalse(active, "active should be false when Nex present but probe failed");
        assertTrue(p.compatCalled, "probeNexCompat should be called when Nex is present");
    }
}
