package uncappedrecovery;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Standalone test runner for the parts of the mod that can be exercised without
 * a running game — chiefly {@link RecoveryPaging} (the pure pagination and
 * selection logic) plus the guard behaviour of {@link RecoveryDialogReflector}.
 *
 * <p>No external test framework: run via {@code test.ps1}, which compiles this
 * with the mod sources and invokes {@code main}. Exit code is non-zero if any
 * check fails.
 *
 * <p>The game-coupled classes ({@code UncappedFleetInteractionDialogPlugin},
 * {@code UncappedFleetEncounterContext}) cannot be unit-tested outside the game;
 * extracting the logic into {@code RecoveryPaging} is what makes the core
 * integration logic testable here.
 */
public class ModTests {

    private static int passed = 0;
    private static int failed = 0;

    public static void main(String[] args) {
        testCeilDiv();
        testNeedsPaging();
        testNumPages();
        testNullAndEmptyLists();
        testSlicing();
        testIndependentStoryPaging();
        testNavigationClamping();
        testSelectionAccumulation();
        testSelectionReplacedOnRevisit();
        testSelectionClearedOnRevisit();
        testOffPageShipsIgnored();
        testTypedSelectionLists();
        testInvalidPageSize();
        testReflectorGuards();

        System.out.println();
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) {
            System.exit(1);
        }
    }

    // --- RecoveryPaging: arithmetic -----------------------------------------

    private static void testCeilDiv() {
        section("ceilDiv");
        eq("0 / 24", 0, RecoveryPaging.ceilDiv(0, 24));
        eq("1 / 24", 1, RecoveryPaging.ceilDiv(1, 24));
        eq("24 / 24", 1, RecoveryPaging.ceilDiv(24, 24));
        eq("25 / 24", 2, RecoveryPaging.ceilDiv(25, 24));
        eq("48 / 24", 2, RecoveryPaging.ceilDiv(48, 24));
        eq("49 / 24", 3, RecoveryPaging.ceilDiv(49, 24));
        eq("negative -> 0", 0, RecoveryPaging.ceilDiv(-5, 24));
    }

    private static void testNeedsPaging() {
        section("needsPaging");
        check("24 normal -> false", !RecoveryPaging.needsPaging(24, 0, 24));
        check("25 normal -> true", RecoveryPaging.needsPaging(25, 0, 24));
        check("25 story -> true", RecoveryPaging.needsPaging(0, 25, 24));
        check("24 + 24 -> false", !RecoveryPaging.needsPaging(24, 24, 24));
        check("0 + 0 -> false", !RecoveryPaging.needsPaging(0, 0, 24));
    }

    private static void testNumPages() {
        section("numPages");
        eq("50 normal, 0 story", 3, paging(range(0, 50), empty()).getNumPages());
        eq("24 normal, 0 story", 1, paging(range(0, 24), empty()).getNumPages());
        eq("0, 0 -> at least 1", 1, paging(empty(), empty()).getNumPages());
        eq("10 normal, 60 story (story drives)", 3,
                paging(range(0, 10), range(1000, 60)).getNumPages());
        eq("60 normal, 10 story (normal drives)", 3,
                paging(range(0, 60), range(1000, 10)).getNumPages());
    }

    private static void testNullAndEmptyLists() {
        section("null / empty lists");
        RecoveryPaging<Integer> p = new RecoveryPaging<Integer>(null, null, 24);
        eq("null lists -> 1 page", 1, p.getNumPages());
        eq("null lists -> 0 total", 0, p.totalCount());
        eq("null lists -> empty page", 0, p.currentNormalPage().size());
    }

    // --- RecoveryPaging: slicing --------------------------------------------

    private static void testSlicing() {
        section("page slicing");
        RecoveryPaging<Integer> p = paging(range(0, 50), empty());
        eq("page 0 size", 24, p.currentNormalPage().size());
        eq("page 0 first", 0, p.currentNormalPage().get(0));
        eq("page 0 last", 23, p.currentNormalPage().get(23));
        p.nextPage();
        eq("page 1 first", 24, p.currentNormalPage().get(0));
        eq("page 1 size", 24, p.currentNormalPage().size());
        p.nextPage();
        eq("page 2 size (remainder)", 2, p.currentNormalPage().size());
        eq("page 2 content", Arrays.asList(48, 49), p.currentNormalPage());
    }

    private static void testIndependentStoryPaging() {
        section("independent story paging");
        // 50 normal -> 3 pages; 10 story -> only fills page 0.
        RecoveryPaging<Integer> p = paging(range(0, 50), range(1000, 10));
        eq("page 0 story size", 10, p.currentStoryPage().size());
        p.nextPage();
        eq("page 1 story empty", 0, p.currentStoryPage().size());
        p.nextPage();
        eq("page 2 story empty", 0, p.currentStoryPage().size());
        eq("page 2 normal still present", 2, p.currentNormalPage().size());
    }

    // --- RecoveryPaging: navigation -----------------------------------------

    private static void testNavigationClamping() {
        section("navigation clamping");
        RecoveryPaging<Integer> p = paging(range(0, 50), empty()); // 3 pages
        check("start: no previous", !p.hasPreviousPage());
        check("start: has next", p.hasNextPage());
        p.previousPage();
        eq("previous clamps at 0", 0, p.getCurrentPage());
        p.nextPage();
        p.nextPage();
        eq("advanced to last page", 2, p.getCurrentPage());
        check("last: no next", !p.hasNextPage());
        p.nextPage();
        eq("next clamps at last", 2, p.getCurrentPage());
        p.previousPage();
        eq("previous steps back", 1, p.getCurrentPage());
    }

    // --- RecoveryPaging: selection ------------------------------------------

    private static void testSelectionAccumulation() {
        section("selection accumulates across pages");
        RecoveryPaging<Integer> p = paging(range(0, 50), empty());
        p.applyCurrentPageSelection(Arrays.asList(0, 1, 2));
        eq("after page 0: total selected", 3, p.selectedCount());
        eq("after page 0: on page", 3, p.selectedOnCurrentPage());
        p.nextPage();
        p.applyCurrentPageSelection(Arrays.asList(24, 25));
        eq("after page 1: total selected", 5, p.selectedCount());
        eq("after page 1: on page", 2, p.selectedOnCurrentPage());
        p.previousPage();
        eq("back on page 0: on page still 3", 3, p.selectedOnCurrentPage());
        eq("back on page 0: restore list", Arrays.asList(0, 1, 2),
                p.selectedOnCurrentPageList());
    }

    private static void testSelectionReplacedOnRevisit() {
        section("re-confirming a page replaces only that page");
        RecoveryPaging<Integer> p = paging(range(0, 50), empty());
        p.applyCurrentPageSelection(Arrays.asList(0, 1, 2));
        p.nextPage();
        p.applyCurrentPageSelection(Arrays.asList(24, 25, 26));
        p.previousPage();
        p.applyCurrentPageSelection(Arrays.asList(5)); // re-pick page 0
        eq("page 0 contribution replaced", 1, p.selectedOnCurrentPage());
        eq("total = page0(1) + page1(3)", 4, p.selectedCount());
        p.nextPage();
        eq("page 1 untouched by page 0 re-pick", 3, p.selectedOnCurrentPage());
    }

    private static void testSelectionClearedOnRevisit() {
        section("re-confirming a page with nothing clears it");
        RecoveryPaging<Integer> p = paging(range(0, 50), empty());
        p.applyCurrentPageSelection(Arrays.asList(0, 1, 2));
        p.nextPage();
        p.applyCurrentPageSelection(Arrays.asList(24));
        p.previousPage();
        p.applyCurrentPageSelection(Collections.<Integer>emptyList());
        eq("page 0 cleared", 0, p.selectedOnCurrentPage());
        eq("total now just page 1", 1, p.selectedCount());
    }

    private static void testOffPageShipsIgnored() {
        section("off-page ships ignored on apply");
        RecoveryPaging<Integer> p = paging(range(0, 50), empty());
        // On page 0, slip in ship 24 (belongs to page 1) - must be ignored.
        p.applyCurrentPageSelection(Arrays.asList(0, 24));
        eq("only the on-page ship counted", 1, p.selectedCount());
        check("kept on-page ship", p.getSelectedList().contains(0));
        check("dropped off-page ship", !p.getSelectedList().contains(24));
    }

    private static void testTypedSelectionLists() {
        section("normal vs story selection split");
        // 30 normal (0..29), 10 story (1000..1009) -> 2 pages.
        RecoveryPaging<Integer> p = paging(range(0, 30), range(1000, 10));
        p.applyCurrentPageSelection(Arrays.asList(0, 1, 1000, 1001)); // page 0: 2 normal, 2 story
        eq("page 0: story count", 2, p.selectedStoryCount());
        eq("page 0: selected normal", Arrays.asList(0, 1), p.getSelectedNormalList());
        eq("page 0: selected story", Arrays.asList(1000, 1001), p.getSelectedStoryList());
        p.nextPage();
        p.applyCurrentPageSelection(Arrays.asList(24, 25)); // page 1: 2 normal, no story
        eq("after page 1: story count unchanged", 2, p.selectedStoryCount());
        eq("after page 1: selected normal (priority order)",
                Arrays.asList(0, 1, 24, 25), p.getSelectedNormalList());
        eq("after page 1: selected story unchanged",
                Arrays.asList(1000, 1001), p.getSelectedStoryList());
        eq("after page 1: total selected", 6, p.selectedCount());
    }

    private static void testInvalidPageSize() {
        section("invalid page size");
        boolean threw = false;
        try {
            new RecoveryPaging<Integer>(range(0, 5), empty(), 0);
        } catch (IllegalArgumentException e) {
            threw = true;
        }
        check("pageSize 0 throws IllegalArgumentException", threw);
    }

    // --- RecoveryDialogReflector: guards ------------------------------------

    private static void testReflectorGuards() {
        section("reflector graceful guards");
        check("findRecoveryDialog(null) -> null",
                RecoveryDialogReflector.findRecoveryDialog(null) == null);
        check("findRecoveryDialog(String) -> null",
                RecoveryDialogReflector.findRecoveryDialog("not a dialog") == null);
        check("findRecoveryDialog(Object) -> null",
                RecoveryDialogReflector.findRecoveryDialog(new Object()) == null);
        boolean noException = true;
        try {
            RecoveryDialogReflector.selectShips(null, null);
            RecoveryDialogReflector.selectShips(null, new ArrayList<com.fs.starfarer.api.fleet.FleetMemberAPI>());
            RecoveryDialogReflector.selectShips(new Object(), new ArrayList<com.fs.starfarer.api.fleet.FleetMemberAPI>());
        } catch (Throwable t) {
            noException = false;
        }
        check("selectShips on bad input does not throw", noException);
    }

    // --- helpers ------------------------------------------------------------

    private static RecoveryPaging<Integer> paging(List<Integer> normal, List<Integer> story) {
        return new RecoveryPaging<Integer>(normal, story, 24);
    }

    private static List<Integer> range(int start, int count) {
        List<Integer> list = new ArrayList<Integer>();
        for (int i = 0; i < count; i++) {
            list.add(start + i);
        }
        return list;
    }

    private static List<Integer> empty() {
        return new ArrayList<Integer>();
    }

    private static void section(String name) {
        System.out.println(name);
    }

    private static void check(String name, boolean condition) {
        if (condition) {
            passed++;
            System.out.println("  PASS  " + name);
        } else {
            failed++;
            System.out.println("  FAIL  " + name);
        }
    }

    private static void eq(String name, Object expected, Object actual) {
        boolean ok = expected == null ? actual == null : expected.equals(actual);
        check(name + "  [expected=" + expected + " actual=" + actual + "]", ok);
    }
}
